package me.napim.gomod.features;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import me.napim.gomod.util.GomodPaths;

import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.InputStreamReader;
import java.io.OutputStreamWriter;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicLong;

/**
 * GoStats123-backed player catalog and prefix-aware character priority builder for {@link UnknownNickFinder}.
 * Prioritizes MVP++ players (and other nick-capable ranks) weighted by Blitz kills.
 */
public final class UnknownNickFinderCatalog {
    static final long CACHE_TTL_MS = 6L * 60L * 60L * 1000L;
    static final long FAILURE_BACKOFF_MS = 5L * 60L * 1000L;
    static final int PAGE_SIZE = 500;
    static final int MAX_MVP_PLUS_PLUS_PAGES = 8;
    static final int MAX_OVERALL_PAGES = 3;
    private static final String CACHE_FILE_NAME = "unknown-nick-finder-gostats-cache.json";

    private static final ExecutorService SYNC_EXECUTOR = Executors.newSingleThreadExecutor(new ThreadFactory() {
        @Override
        public Thread newThread(Runnable runnable) {
            Thread thread = new Thread(runnable, "gomod-nickfinder-gostats-sync");
            thread.setDaemon(true);
            return thread;
        }
    });

    private static final Object DISK_LOAD_LOCK = new Object();
    private static volatile boolean diskLoaded = false;
    private static volatile Snapshot currentSnapshot = Snapshot.EMPTY;
    private static final AtomicLong SNAPSHOT_VERSION = new AtomicLong(0L);
    private static final AtomicBoolean syncing = new AtomicBoolean(false);
    private static volatile long lastFailureAtMs = 0L;
    private static volatile String lastError = "";

    private UnknownNickFinderCatalog() {
    }

    /** Immutable player record used for prefix-conditional letter scoring. */
    public static final class Entry {
        public final String lowerName;
        public final boolean mvpPlusPlus;
        public final boolean otherNickRank;
        public final long kills;
        public final long lastActiveMs;

        public Entry(String lowerName, boolean mvpPlusPlus, boolean otherNickRank, long kills) {
            this(lowerName, mvpPlusPlus, otherNickRank, kills, 0L);
        }

        public Entry(String lowerName, boolean mvpPlusPlus, boolean otherNickRank, long kills, long lastActiveMs) {
            this.lowerName = lowerName == null ? "" : lowerName.trim().toLowerCase(Locale.ROOT);
            this.mvpPlusPlus = mvpPlusPlus;
            this.otherNickRank = otherNickRank;
            this.kills = Math.max(0L, kills);
            this.lastActiveMs = Math.max(0L, lastActiveMs);
        }
    }

    private static final class Snapshot {
        static final Snapshot EMPTY = new Snapshot(Collections.<Entry>emptyList(), 0, 0L);

        final List<Entry> entries;
        final int mvpPlusPlusCount;
        final long updatedAtMs;

        Snapshot(List<Entry> entries, int mvpPlusPlusCount, long updatedAtMs) {
            this.entries = Collections.unmodifiableList(new ArrayList<Entry>(entries));
            this.mvpPlusPlusCount = Math.max(0, mvpPlusPlusCount);
            this.updatedAtMs = Math.max(0L, updatedAtMs);
        }
    }

    /**
     * Ensures the disk cache is loaded once into memory and triggers a background sync if missing or stale.
     */
    public static void warmUpAsync() {
        ensureDiskLoaded();
        Snapshot snapshot = currentSnapshot;
        long now = System.currentTimeMillis();
        boolean missingOrStale = snapshot.entries.isEmpty()
                || snapshot.updatedAtMs <= 0L
                || (now - snapshot.updatedAtMs) > CACHE_TTL_MS;
        if (missingOrStale && (now - lastFailureAtMs) > FAILURE_BACKOFF_MS) {
            refreshAsync(false);
        }
    }

    /**
     * Triggers an asynchronous refresh from GoStats123.
     *
     * @param force if true, bypasses TTL and failure backoff
     * @return true if a new background sync was scheduled, false if already syncing or still fresh
     */
    public static boolean refreshAsync(final boolean force) {
        ensureDiskLoaded();
        long now = System.currentTimeMillis();
        if (!force) {
            Snapshot snapshot = currentSnapshot;
            if (!snapshot.entries.isEmpty() && snapshot.updatedAtMs > 0L
                    && (now - snapshot.updatedAtMs) <= CACHE_TTL_MS) {
                return false;
            }
            if ((now - lastFailureAtMs) <= FAILURE_BACKOFF_MS) {
                return false;
            }
        }
        if (!syncing.compareAndSet(false, true)) {
            return false;
        }
        SYNC_EXECUTOR.execute(new Runnable() {
            @Override
            public void run() {
                try {
                    syncBlockingInternal();
                } catch (Exception e) {
                    lastFailureAtMs = System.currentTimeMillis();
                    lastError = safeMessage(e);
                    System.err.println("[UnknownNickFinderCatalog] Sync failed: " + lastError);
                } finally {
                    syncing.set(false);
                }
            }
        });
        return true;
    }

    /**
     * Runs a synchronous GoStats123 fetch, merges entries, updates the in-memory snapshot, and writes disk cache.
     * Package-private for deterministic tests.
     */
    static boolean syncBlocking() {
        ensureDiskLoaded();
        if (!syncing.compareAndSet(false, true)) {
            return false;
        }
        try {
            return syncBlockingInternal();
        } catch (Exception e) {
            lastFailureAtMs = System.currentTimeMillis();
            lastError = safeMessage(e);
            return false;
        } finally {
            syncing.set(false);
        }
    }

    private static boolean syncBlockingInternal() throws Exception {
        Map<String, Entry> merged = new LinkedHashMap<String, Entry>();
        GoStatsLeaderboardClient.KitFilters mvpPlusPlusFilters =
                new GoStatsLeaderboardClient.KitFilters("", "", "", "", "", "", "SUPERSTAR");

        boolean fetchedAny = false;
        Exception firstFailure = null;

        // 1. Fetch MVP++ players sorted by kills descending
        for (int pageIdx = 0; pageIdx < MAX_MVP_PLUS_PLUS_PAGES; pageIdx++) {
            int offset = pageIdx * PAGE_SIZE;
            try {
                GoStatsLeaderboardClient.Page page = fetchPageWithRetry(
                        offset, "overall", "kills", "", "", PAGE_SIZE, mvpPlusPlusFilters);
                if (page == null || page.players == null || page.players.isEmpty()) {
                    break;
                }
                fetchedAny = true;
                mergePlayers(merged, page.players, true);
                if (pageIdx == 0 && !merged.isEmpty()) {
                    publishSnapshot(merged, System.currentTimeMillis());
                }
                if (page.total > 0 && offset + page.players.size() >= page.total) {
                    break;
                }
                if (page.players.size() < PAGE_SIZE) {
                    break;
                }
            } catch (Exception e) {
                if (firstFailure == null) {
                    firstFailure = e;
                }
                break;
            }
        }

        // 2. Fetch top overall Blitz players sorted by kills descending
        for (int pageIdx = 0; pageIdx < MAX_OVERALL_PAGES; pageIdx++) {
            int offset = pageIdx * PAGE_SIZE;
            try {
                GoStatsLeaderboardClient.Page page = fetchPageWithRetry(
                        offset, "overall", "kills", "", "", PAGE_SIZE, null);
                if (page == null || page.players == null || page.players.isEmpty()) {
                    break;
                }
                fetchedAny = true;
                mergePlayers(merged, page.players, false);
                if (page.total > 0 && offset + page.players.size() >= page.total) {
                    break;
                }
                if (page.players.size() < PAGE_SIZE) {
                    break;
                }
            } catch (Exception e) {
                if (firstFailure == null) {
                    firstFailure = e;
                }
                break;
            }
        }

        if (!fetchedAny || merged.isEmpty()) {
            if (firstFailure != null) {
                throw firstFailure;
            }
            return false;
        }

        long now = System.currentTimeMillis();
        Snapshot snapshot = publishSnapshot(merged, now);
        lastFailureAtMs = 0L;
        lastError = "";
        saveCacheToDisk(snapshot);
        return true;
    }

    private static GoStatsLeaderboardClient.Page fetchPageWithRetry(
            int offset, String scope, String metric, String kit, String search, int limit,
            GoStatsLeaderboardClient.KitFilters filters) throws Exception {
        try {
            return GoStatsLeaderboardClient.fetchPageBlocking(offset, scope, metric, kit, search, limit, filters);
        } catch (Exception firstError) {
            try {
                Thread.sleep(1500L);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
                throw firstError;
            }
            return GoStatsLeaderboardClient.fetchPageBlocking(offset, scope, metric, kit, search, limit, filters);
        }
    }

    private static void mergePlayers(Map<String, Entry> target,
                                     List<GoStatsLeaderboardClient.Player> players,
                                     boolean forceMvpPlusPlus) {
        if (players == null) {
            return;
        }
        for (GoStatsLeaderboardClient.Player player : players) {
            if (player == null || player.username == null) {
                continue;
            }
            String lowerName = player.username.trim().toLowerCase(Locale.ROOT);
            if (lowerName.isEmpty() || lowerName.length() > 16) {
                continue;
            }
            String normalizedRank = TeamSpamManager.normalizeExternalRank(player.rankDisplay, player.rankTag);
            boolean mvpPlusPlus = forceMvpPlusPlus || "MVP++".equals(normalizedRank);
            boolean otherNickRank = !mvpPlusPlus && isOtherNickRank(normalizedRank);
            long kills = Math.max(0L, player.kills);
            long lastActiveMs = Math.max(player.lastLoginMs, parseIsoTimestampMs(player.communityObservedAt));

            Entry existing = target.get(lowerName);
            if (existing == null) {
                target.put(lowerName, new Entry(lowerName, mvpPlusPlus, otherNickRank, kills, lastActiveMs));
            } else {
                boolean combinedMvpPlusPlus = existing.mvpPlusPlus || mvpPlusPlus;
                boolean combinedOtherNick = !combinedMvpPlusPlus && (existing.otherNickRank || otherNickRank);
                long combinedKills = Math.max(existing.kills, kills);
                long combinedActiveMs = Math.max(existing.lastActiveMs, lastActiveMs);
                target.put(lowerName, new Entry(lowerName, combinedMvpPlusPlus, combinedOtherNick,
                        combinedKills, combinedActiveMs));
            }
        }
    }

    private static long parseIsoTimestampMs(String isoText) {
        if (isoText == null) {
            return 0L;
        }
        String trimmed = isoText.trim();
        if (trimmed.isEmpty()) {
            return 0L;
        }
        try {
            return Math.max(0L, Instant.parse(trimmed).toEpochMilli());
        } catch (Exception ignored) {
            return 0L;
        }
    }

    private static boolean isOtherNickRank(String normalizedRank) {
        return "YOUTUBER".equals(normalizedRank)
                || "STAFF".equals(normalizedRank)
                || "ADMIN".equals(normalizedRank)
                || "OWNER".equals(normalizedRank);
    }

    private static Snapshot publishSnapshot(Map<String, Entry> merged, long updatedAtMs) {
        List<Entry> list = new ArrayList<Entry>(merged.values());
        int mvpCount = 0;
        for (Entry entry : list) {
            if (entry.mvpPlusPlus) {
                mvpCount++;
            }
        }
        Snapshot snapshot = new Snapshot(list, mvpCount, updatedAtMs);
        currentSnapshot = snapshot;
        SNAPSHOT_VERSION.incrementAndGet();
        return snapshot;
    }

    /**
     * Computes character priority weight for a player entry.
     * MVP++ always outweighs non-MVP++, and higher kills strictly outweigh lower kills within each tier.
     */
    static double computePlayerWeight(Entry entry) {
        return computePlayerWeight(entry, 0L, System.currentTimeMillis());
    }

    static double computePlayerWeight(Entry entry, long lastFoundMs, long nowMs) {
        if (entry == null) {
            return 0.0D;
        }
        long kills = Math.max(0L, entry.kills);
        double killFactor = 1.0D + Math.log1p((double) kills) + Math.sqrt((double) kills) / 10.0D;
        double rankMultiplier = entry.mvpPlusPlus ? 12.0D : (entry.otherNickRank ? 8.0D : 1.0D);
        double foundRecencyMultiplier = 1.0D;
        if (lastFoundMs > 0L) {
            double ageHours = Math.max(0.0D, (double) (nowMs - lastFoundMs) / 3_600_000.0D);
            foundRecencyMultiplier = 1.0D + 10.0D / (1.0D + ageHours / 24.0D);
        }
        double activityMultiplier = 1.0D;
        if (entry.lastActiveMs > 0L) {
            double ageDays = Math.max(0.0D, (double) (nowMs - entry.lastActiveMs) / 86_400_000.0D);
            activityMultiplier = 1.0D + 2.0D / (1.0D + ageDays / 7.0D);
        }
        return rankMultiplier * killFactor * foundRecencyMultiplier * activityMultiplier;
    }

    /**
     * Builds the character search order for {@code prefix} using the currently loaded GoStats123 snapshot,
     * keeping characters that do not match visible tab players at the next index first.
     */
    public static char[] buildSearchOrder(String prefix, Set<String> tabNames, String localIgn, char[] fallbackOrder) {
        return buildSearchOrder(prefix, tabNames, localIgn, null, fallbackOrder);
    }

    /**
     * Builds the character search order for {@code prefix}, excluding any characters already tried at this prefix
     * and weighting recently-found / active MVP++ players higher.
     */
    public static char[] buildSearchOrder(String prefix, Set<String> tabNames, String localIgn,
                                          Set<Character> excludedChars, char[] fallbackOrder) {
        ensureDiskLoaded();
        List<Entry> baseEntries = currentSnapshot.entries;
        Map<String, Long> recentlyFoundMs = new HashMap<String, Long>();
        List<Entry> combinedEntries = null;
        try {
            List<TeamSpamManager.Player> teamSpamPlayers = TeamSpamManager.getPlayers();
            if (teamSpamPlayers != null && !teamSpamPlayers.isEmpty()) {
                Set<String> existingNames = new HashSet<String>(baseEntries.size() * 2 + 16);
                for (Entry entry : baseEntries) {
                    if (entry != null && !entry.lowerName.isEmpty()) {
                        existingNames.add(entry.lowerName);
                    }
                }
                for (TeamSpamManager.Player player : teamSpamPlayers) {
                    if (player == null || player.getUsername() == null) {
                        continue;
                    }
                    long foundAt = player.getLastFoundTimestamp();
                    if (foundAt <= 0L) {
                        continue;
                    }
                    String lower = player.getUsername().trim().toLowerCase(Locale.ROOT);
                    if (lower.isEmpty() || lower.length() > 16) {
                        continue;
                    }
                    Long prev = recentlyFoundMs.get(lower);
                    if (prev == null || foundAt > prev.longValue()) {
                        recentlyFoundMs.put(lower, foundAt);
                    }
                    if (!existingNames.contains(lower) && player.hasMVPPlusPlus()) {
                        if (combinedEntries == null) {
                            combinedEntries = new ArrayList<Entry>(baseEntries.size() + 16);
                            combinedEntries.addAll(baseEntries);
                        }
                        combinedEntries.add(new Entry(lower, true, false, 0L, foundAt));
                        existingNames.add(lower);
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        List<Entry> effectiveEntries = combinedEntries != null ? combinedEntries : baseEntries;
        return buildSearchOrder(effectiveEntries, recentlyFoundMs, System.currentTimeMillis(),
                prefix, tabNames, localIgn, excludedChars, fallbackOrder);
    }

    /** Package-private overload for deterministic unit tests without network or disk I/O. */
    static char[] buildSearchOrder(List<Entry> entries, String prefix, Set<String> tabNames,
                                   String localIgn, char[] fallbackOrder) {
        return buildSearchOrder(entries, Collections.<String, Long>emptyMap(), System.currentTimeMillis(),
                prefix, tabNames, localIgn, null, fallbackOrder);
    }

    static char[] buildSearchOrder(List<Entry> entries, Map<String, Long> recentlyFoundMs, long nowMs,
                                   String prefix, Set<String> tabNames, String localIgn,
                                   Set<Character> excludedChars, char[] fallbackOrder) {
        if (fallbackOrder == null || fallbackOrder.length == 0) {
            return new char[0];
        }
        String prefixLower = prefix == null ? "" : prefix.toLowerCase(Locale.ROOT);
        String localIgnLower = localIgn == null ? "" : localIgn.trim().toLowerCase(Locale.ROOT);

        Set<Character> excludedLower = new HashSet<Character>();
        if (excludedChars != null) {
            for (Character c : excludedChars) {
                if (c != null) {
                    excludedLower.add(Character.toLowerCase(c.charValue()));
                }
            }
        }

        Set<String> tabNamesLower = new HashSet<String>();
        Set<Character> tabLettersAtPosition = new HashSet<Character>();
        if (tabNames != null) {
            for (String rawName : tabNames) {
                if (rawName == null) {
                    continue;
                }
                String lower = rawName.trim().toLowerCase(Locale.ROOT);
                if (lower.isEmpty()) {
                    continue;
                }
                tabNamesLower.add(lower);
                if (lower.length() > prefixLower.length() && lower.startsWith(prefixLower)) {
                    tabLettersAtPosition.add(lower.charAt(prefixLower.length()));
                }
            }
        }

        final Map<Character, Double> scores = new HashMap<Character, Double>();
        if (entries != null && !entries.isEmpty()) {
            int pos = prefixLower.length();
            for (Entry entry : entries) {
                if (entry == null || entry.lowerName.isEmpty()) {
                    continue;
                }
                if (!localIgnLower.isEmpty() && entry.lowerName.equals(localIgnLower)) {
                    continue;
                }
                if (tabNamesLower.contains(entry.lowerName)) {
                    continue;
                }
                if (entry.lowerName.length() > pos && entry.lowerName.startsWith(prefixLower)) {
                    char nextChar = entry.lowerName.charAt(pos);
                    if (excludedLower.contains(nextChar)) {
                        continue;
                    }
                    Long foundAt = recentlyFoundMs == null ? null : recentlyFoundMs.get(entry.lowerName);
                    long lastFound = foundAt == null ? 0L : foundAt.longValue();
                    Double prev = scores.get(nextChar);
                    double added = computePlayerWeight(entry, lastFound, nowMs);
                    scores.put(nextChar, prev == null ? added : prev.doubleValue() + added);
                }
            }
        }

        final Map<Character, Integer> fallbackIndex = new HashMap<Character, Integer>(fallbackOrder.length * 2);
        List<Character> notInTab = new ArrayList<Character>(fallbackOrder.length);
        List<Character> inTab = new ArrayList<Character>();
        for (int i = 0; i < fallbackOrder.length; i++) {
            char c = fallbackOrder[i];
            if (excludedLower.contains(Character.toLowerCase(c))) {
                continue;
            }
            fallbackIndex.put(c, i);
            if (tabLettersAtPosition.contains(c)) {
                inTab.add(c);
            } else {
                notInTab.add(c);
            }
        }

        Comparator<Character> comparator = new Comparator<Character>() {
            @Override
            public int compare(Character a, Character b) {
                double scoreA = scores.containsKey(a) ? scores.get(a).doubleValue() : 0.0D;
                double scoreB = scores.containsKey(b) ? scores.get(b).doubleValue() : 0.0D;
                int cmp = Double.compare(scoreB, scoreA);
                if (cmp != 0) {
                    return cmp;
                }
                int idxA = fallbackIndex.containsKey(a) ? fallbackIndex.get(a).intValue() : Integer.MAX_VALUE;
                int idxB = fallbackIndex.containsKey(b) ? fallbackIndex.get(b).intValue() : Integer.MAX_VALUE;
                return Integer.compare(idxA, idxB);
            }
        };

        Collections.sort(notInTab, comparator);
        Collections.sort(inTab, comparator);

        char[] result = new char[notInTab.size() + inTab.size()];
        int idx = 0;
        for (Character c : notInTab) {
            result[idx++] = c.charValue();
        }
        for (Character c : inTab) {
            result[idx++] = c.charValue();
        }
        return result;
    }

    public static long getSnapshotVersion() {
        return SNAPSHOT_VERSION.get();
    }

    public static int getEntryCount() {
        ensureDiskLoaded();
        return currentSnapshot.entries.size();
    }

    public static int getMvpPlusPlusCount() {
        ensureDiskLoaded();
        return currentSnapshot.mvpPlusPlusCount;
    }

    public static boolean isSyncing() {
        return syncing.get();
    }

    public static String getLastError() {
        return lastError;
    }

    public static long getUpdatedAtMs() {
        ensureDiskLoaded();
        return currentSnapshot.updatedAtMs;
    }

    static void resetForTests() {
        synchronized (DISK_LOAD_LOCK) {
            diskLoaded = false;
            currentSnapshot = Snapshot.EMPTY;
            SNAPSHOT_VERSION.set(0L);
            lastFailureAtMs = 0L;
            lastError = "";
        }
    }

    private static void ensureDiskLoaded() {
        if (diskLoaded) {
            return;
        }
        synchronized (DISK_LOAD_LOCK) {
            if (diskLoaded) {
                return;
            }
            try {
                Snapshot loaded = loadCacheFromDisk();
                if (loaded != null && !loaded.entries.isEmpty()) {
                    currentSnapshot = loaded;
                    SNAPSHOT_VERSION.incrementAndGet();
                }
            } catch (Exception ignored) {
            } finally {
                diskLoaded = true;
            }
        }
    }

    private static File resolveDataDir() {
        String override = System.getProperty("gomod123.unknownNickFinderDataDir");
        if (override != null && !override.trim().isEmpty()) {
            return new File(override.trim()).getAbsoluteFile();
        }
        return GomodPaths.getGomod123Dir();
    }

    private static File cacheFile() {
        return new File(resolveDataDir(), CACHE_FILE_NAME);
    }

    private static Snapshot loadCacheFromDisk() {
        File file = cacheFile();
        if (!file.isFile()) {
            return null;
        }
        try (Reader reader = new InputStreamReader(new FileInputStream(file), StandardCharsets.UTF_8)) {
            JsonElement parsed = new JsonParser().parse(reader);
            if (parsed == null || !parsed.isJsonObject()) {
                return null;
            }
            JsonObject root = parsed.getAsJsonObject();
            long updatedAtMs = root.has("updatedAtMs") && !root.get("updatedAtMs").isJsonNull()
                    ? root.get("updatedAtMs").getAsLong() : 0L;
            JsonElement entriesEl = root.get("entries");
            if (entriesEl == null || !entriesEl.isJsonArray()) {
                return null;
            }
            JsonArray arr = entriesEl.getAsJsonArray();
            List<Entry> list = new ArrayList<Entry>(arr.size());
            int mvpCount = 0;
            for (JsonElement element : arr) {
                if (element == null || !element.isJsonArray()) {
                    continue;
                }
                JsonArray row = element.getAsJsonArray();
                if (row.size() < 3) {
                    continue;
                }
                String name = row.get(0).isJsonNull() ? "" : row.get(0).getAsString();
                if (name == null || name.trim().isEmpty()) {
                    continue;
                }
                int rankCode = row.get(1).isJsonNull() ? 0 : row.get(1).getAsInt();
                long kills = row.get(2).isJsonNull() ? 0L : row.get(2).getAsLong();
                long lastActiveMs = row.size() >= 4 && !row.get(3).isJsonNull() ? row.get(3).getAsLong() : 0L;
                boolean mvpPlusPlus = rankCode == 2;
                boolean otherNick = rankCode == 1;
                if (mvpPlusPlus) {
                    mvpCount++;
                }
                list.add(new Entry(name, mvpPlusPlus, otherNick, kills, lastActiveMs));
            }
            return new Snapshot(list, mvpCount, updatedAtMs);
        } catch (Exception e) {
            return null;
        }
    }

    private static void saveCacheToDisk(Snapshot snapshot) {
        if (snapshot == null || snapshot.entries.isEmpty()) {
            return;
        }
        File file = cacheFile();
        File parent = file.getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }
        File temp = new File(parent, CACHE_FILE_NAME + ".tmp." + Thread.currentThread().getId());
        try {
            JsonObject root = new JsonObject();
            root.addProperty("updatedAtMs", snapshot.updatedAtMs);
            JsonArray entriesArr = new JsonArray();
            for (Entry entry : snapshot.entries) {
                JsonArray row = new JsonArray();
                row.add(new JsonPrimitive(entry.lowerName));
                int rankCode = entry.mvpPlusPlus ? 2 : (entry.otherNickRank ? 1 : 0);
                row.add(new JsonPrimitive(rankCode));
                row.add(new JsonPrimitive(entry.kills));
                row.add(new JsonPrimitive(entry.lastActiveMs));
                entriesArr.add(row);
            }
            root.add("entries", entriesArr);

            try (Writer writer = new OutputStreamWriter(new FileOutputStream(temp), StandardCharsets.UTF_8)) {
                writer.write(root.toString());
            }
            try {
                Files.move(temp.toPath(), file.toPath(),
                        StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException ignored) {
                Files.move(temp.toPath(), file.toPath(), StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (Exception e) {
            System.err.println("[UnknownNickFinderCatalog] Failed to save disk cache: " + safeMessage(e));
        } finally {
            if (temp.exists()) {
                temp.delete();
            }
        }
    }

    private static String safeMessage(Exception e) {
        if (e == null || e.getMessage() == null || e.getMessage().trim().isEmpty()) {
            return e == null ? "unknown error" : e.getClass().getSimpleName();
        }
        return e.getMessage().trim();
    }
}
