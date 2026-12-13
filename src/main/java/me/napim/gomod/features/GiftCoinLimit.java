package me.napim.gomod.features;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.time.Instant;
import java.time.ZoneId;
import java.util.HashMap;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

/** Only a positive reward signal can hide gifts. Missing chat never implies a cap. */
final class GiftCoinLimit {
    private static final ZoneId RESET_ZONE = ZoneId.of("America/New_York");
    private static final Pattern XP = Pattern.compile(
            "(?i)\\+[\\d,]+ Hypixel (?:Experience|XP|EXP)!?(?: \\([^()]*\\))*");
    private static final Pattern COINS = Pattern.compile("\\+[\\d,]+ coins!.*\\(Seasonal Event\\)");
    private final Map<UUID, Long> resets = new HashMap<>();
    private UUID pending;
    private long foundAt;

    static long nextReset(long now) {
        return Instant.ofEpochMilli(now).atZone(RESET_ZONE).toLocalDate().plusDays(1)
                .atStartOfDay(RESET_ZONE).toInstant().toEpochMilli();
    }

    synchronized boolean reached(UUID account, long now) {
        Long until = resets.get(account);
        return until != null && now < until;
    }

    synchronized boolean observe(UUID account, String name, String line, long now) {
        if (ChestGifts.isAnnouncement(line)) {
            pending = line.startsWith("You found ") || line.regionMatches(true, 0, name + " found ", 0, name.length() + 7)
                    ? account : null;
            foundAt = now;
            return false;
        }
        // A seasonal coin payout also corrects the state if the server resets earlier.
        if (COINS.matcher(line).matches()) {
            pending = null;
            return resets.remove(account) != null;
        }
        if (!account.equals(pending) || now < foundAt || now - foundAt > 2000L
                || !XP.matcher(line).matches()) return false;
        pending = null;
        long reset = nextReset(foundAt);
        if (now >= reset || reached(account, now)) return false;
        resets.put(account, reset);
        return true;
    }

    synchronized JsonObject snapshot(long now) {
        JsonObject saved = new JsonObject();
        resets.forEach((id, until) -> {
            if (until > now) saved.addProperty(id.toString(), until);
        });
        return saved;
    }

    synchronized void restore(JsonElement saved, long now) {
        pending = null;
        resets.clear();
        if (saved == null || !saved.isJsonObject()) return;
        long reset = nextReset(now);
        for (Map.Entry<String, JsonElement> entry : saved.getAsJsonObject().entrySet()) {
            try {
                if (entry.getValue().isJsonPrimitive() && entry.getValue().getAsLong() == reset) {
                    resets.put(UUID.fromString(entry.getKey()), reset);
                }
            } catch (IllegalArgumentException ignored) {
                // Ignore invalid account IDs and timestamps.
            }
        }
    }
}
