package me.napim.gomod.features;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonObject;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.File;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Instant;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class TeamSpamPassiveSyncTest {
    private Path tempDir;
    private String previousDataDir;
    private String previousGostatsUrl;
    private HttpServer server;

    @Before
    public void setUp() throws Exception {
        tempDir = Files.createTempDirectory("tspam-passive-sync-test");
        previousDataDir = System.getProperty("gomod123.teamSpamDataDir");
        previousGostatsUrl = System.getProperty("gomod123.gostatsUrl");
        System.setProperty("gomod123.teamSpamDataDir", tempDir.toAbsolutePath().toString());
        TeamSpamManager.resetForTests();
        GoStatsLeaderboardClient.invalidatePageCache();
    }

    @After
    public void tearDown() throws Exception {
        TeamSpamManager.resetForTests();
        GoStatsLeaderboardClient.invalidatePageCache();
        if (server != null) {
            server.stop(0);
            server = null;
        }
        if (previousDataDir == null) {
            System.clearProperty("gomod123.teamSpamDataDir");
        } else {
            System.setProperty("gomod123.teamSpamDataDir", previousDataDir);
        }
        if (previousGostatsUrl == null) {
            System.clearProperty("gomod123.gostatsUrl");
        } else {
            System.setProperty("gomod123.gostatsUrl", previousGostatsUrl);
        }
        if (tempDir != null && Files.exists(tempDir)) {
            Files.walk(tempDir)
                    .sorted(Comparator.reverseOrder())
                    .map(Path::toFile)
                    .forEach(File::delete);
        }
    }

    @Test
    public void leaderboardPageFetchUpdatesMatchingPlayerWithoutExtraNetworkCalls() throws Exception {
        TeamSpamManager.Player target = new TeamSpamManager.Player(
                "OldName", "01234567-89ab-cdef-0123-456789abcdef");
        target.setRank("MVP++");
        target.setHasMVPPlusPlus(true);
        target.setRankPlusColor("GOLD");
        target.setMonthlyRankColor("GOLD");

        TeamSpamManager.Player unrelated = new TeamSpamManager.Player(
                "UnchangedPlayer", "99999999-9999-9999-9999-999999999999");
        unrelated.setRank("VIP+");
        unrelated.setHasMVPPlusPlus(false);

        seedTeamSpamList(target, unrelated);

        final AtomicInteger httpRequests = new AtomicInteger();
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/blitz/data", new HttpHandler() {
            @Override
            public void handle(HttpExchange exchange) throws IOException {
                httpRequests.incrementAndGet();
                String body = "{\"offset\":0,\"total\":1,\"generated_at\":\"2026-11-28T20:00:00Z\",\"players\":[{"
                        + "\"rank\":1,\"uuid\":\"0123456789abcdef0123456789abcdef\",\"username\":\"NewName\","
                        + "\"fetched_at\":\"2026-11-28T20:00:00Z\","
                        + "\"rank_info\":{\"display\":\"MVP+\",\"tag\":\"[MVP+]\",\"rank_plus_color\":\"DARK_RED\",\"monthly_rank_color\":\"\"},"
                        + "\"metric_value\":5000,\"stats\":{\"kills\":5000}}]}";
                byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.sendResponseHeaders(200, bytes.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(bytes);
                }
            }
        });
        server.start();
        System.setProperty("gomod123.gostatsUrl", "http://127.0.0.1:" + server.getAddress().getPort());

        GoStatsLeaderboardClient.Page page = fetchLeaderboardPageBlocking();
        assertNotNull(page);
        assertEquals(1, httpRequests.get());

        TeamSpamManager.flushPendingPassiveSaveForTests();

        assertNull(TeamSpamManager.findPlayerByName("OldName"));
        TeamSpamManager.Player updated = TeamSpamManager.findPlayerByName("NewName");
        assertNotNull(updated);
        assertEquals("MVP+", updated.getRank());
        assertFalse(updated.hasMVPPlusPlus());
        assertEquals("DARK_RED", updated.getRankPlusColor());
        assertEquals("", updated.getMonthlyRankColor());

        TeamSpamManager.resetForTests();
        TeamSpamManager.loadPlayers();
        TeamSpamManager.Player reloaded = TeamSpamManager.findPlayerByName("NewName");
        assertNotNull(reloaded);
        assertEquals("MVP+", reloaded.getRank());
        assertFalse(reloaded.hasMVPPlusPlus());
        assertEquals("DARK_RED", reloaded.getRankPlusColor());
        assertEquals("", reloaded.getMonthlyRankColor());

        TeamSpamManager.Player untouched = TeamSpamManager.findPlayerByName("UnchangedPlayer");
        assertNotNull(untouched);
        assertEquals("VIP+", untouched.getRank());
        assertFalse(untouched.hasMVPPlusPlus());
    }

    @Test
    public void goStatsPlayerJsonUpdatesColorsAndIgnoresUnknownOrBlankRank() throws Exception {
        TeamSpamManager.Player player = new TeamSpamManager.Player(
                "ColorChanger", "abcdef01-2345-6789-abcd-ef0123456789");
        player.setRank("MVP++");
        player.setHasMVPPlusPlus(true);
        player.setRankPlusColor("GOLD");
        player.setMonthlyRankColor("GOLD");
        seedTeamSpamList(player);

        JsonObject payload = new JsonObject();
        payload.addProperty("uuid", "abcdef0123456789abcdef0123456789");
        payload.addProperty("username", "ColorChanger");
        payload.addProperty("fetched_at", "2026-11-28T21:00:00Z");
        JsonObject rankInfo = new JsonObject();
        rankInfo.addProperty("display", "MVP++");
        rankInfo.addProperty("tag", "[MVP++]");
        rankInfo.addProperty("rank_plus_color", "aqua");
        rankInfo.addProperty("monthly_rank_color", "dark_purple");
        payload.add("rank_info", rankInfo);

        assertTrue(TeamSpamManager.syncFromGoStatsPlayerJson(payload));
        TeamSpamManager.flushPendingPassiveSaveForTests();

        TeamSpamManager.Player updated = TeamSpamManager.findPlayerByName("ColorChanger");
        assertNotNull(updated);
        assertEquals("MVP++", updated.getRank());
        assertTrue(updated.hasMVPPlusPlus());
        assertEquals("AQUA", updated.getRankPlusColor());
        assertEquals("DARK_PURPLE", updated.getMonthlyRankColor());

        JsonObject incomplete = new JsonObject();
        incomplete.addProperty("uuid", "abcdef0123456789abcdef0123456789");
        incomplete.addProperty("username", "Unknown");
        incomplete.addProperty("fetched_at", "2026-11-28T21:30:00Z");
        incomplete.add("rank_info", new JsonObject());

        assertFalse(TeamSpamManager.syncFromGoStatsPlayerJson(incomplete));
        TeamSpamManager.Player preserved = TeamSpamManager.findPlayerByName("ColorChanger");
        assertNotNull(preserved);
        assertEquals("MVP++", preserved.getRank());
        assertEquals("AQUA", preserved.getRankPlusColor());
        assertEquals("DARK_PURPLE", preserved.getMonthlyRankColor());
    }

    @Test
    public void hypixelPlayerDataCacheIngestUpdatesNameRankAndColors() throws Exception {
        TeamSpamManager.Player player = new TeamSpamManager.Player(
                "BeforeHypixel", "11112222-3333-4444-5555-666677778888");
        player.setRank("VIP");
        player.setHasMVPPlusPlus(false);
        seedTeamSpamList(player);

        JsonObject mvpPlusPlusProfile = new JsonObject();
        mvpPlusPlusProfile.addProperty("uuid", "11112222333344445555666677778888");
        mvpPlusPlusProfile.addProperty("displayname", "AfterHypixel");
        mvpPlusPlusProfile.addProperty("monthlyPackageRank", "SUPERSTAR");
        mvpPlusPlusProfile.addProperty("rankPlusColor", "RED");
        mvpPlusPlusProfile.addProperty("monthlyRankColor", "AQUA");
        HypixelPlayerRequests.tag(mvpPlusPlusProfile, false, "Hypixel",
                Instant.parse("2026-11-28T20:10:00Z").toEpochMilli(), false);

        HypixelPlayerDataCache.ingest("AfterHypixel", mvpPlusPlusProfile);
        TeamSpamManager.flushPendingPassiveSaveForTests();

        assertNull(TeamSpamManager.findPlayerByName("BeforeHypixel"));
        TeamSpamManager.Player upgraded = TeamSpamManager.findPlayerByName("AfterHypixel");
        assertNotNull(upgraded);
        assertEquals("MVP++", upgraded.getRank());
        assertTrue(upgraded.hasMVPPlusPlus());
        assertEquals("RED", upgraded.getRankPlusColor());
        assertEquals("AQUA", upgraded.getMonthlyRankColor());

        JsonObject staffProfile = new JsonObject();
        staffProfile.addProperty("uuid", "11112222333344445555666677778888");
        staffProfile.addProperty("displayname", "AfterHypixel");
        staffProfile.addProperty("rank", "STAFF");
        staffProfile.addProperty("rankPlusColor", "RED");
        staffProfile.addProperty("monthlyRankColor", "AQUA");
        HypixelPlayerRequests.tag(staffProfile, false, "Hypixel",
                Instant.parse("2026-11-28T20:20:00Z").toEpochMilli(), false);

        HypixelPlayerDataCache.ingest("AfterHypixel", staffProfile);
        TeamSpamManager.flushPendingPassiveSaveForTests();

        TeamSpamManager.Player staff = TeamSpamManager.findPlayerByName("AfterHypixel");
        assertNotNull(staff);
        assertEquals("STAFF", staff.getRank());
        assertFalse(staff.hasMVPPlusPlus());
        assertEquals("", staff.getRankPlusColor());
        assertEquals("", staff.getMonthlyRankColor());
    }

    @Test
    public void staleDatabaseSnapshotDoesNotOverwriteFresherLocalRefresh() throws Exception {
        TeamSpamManager.Player player = new TeamSpamManager.Player(
                "FreshName", "22223333-4444-5555-6666-777788889999");
        player.setRank("MVP++");
        player.setHasMVPPlusPlus(true);
        player.setRankPlusColor("LIGHT_PURPLE");
        player.setMonthlyRankColor("GOLD");
        player.setLastProfileUpdatedTimestamp(Instant.parse("2026-11-28T21:00:00Z").toEpochMilli());
        seedTeamSpamList(player);

        JsonObject olderSnapshot = new JsonObject();
        olderSnapshot.addProperty("uuid", "22223333444455556666777788889999");
        olderSnapshot.addProperty("username", "OlderName");
        olderSnapshot.addProperty("fetched_at", "2026-11-28T19:00:00Z");
        JsonObject rankInfo = new JsonObject();
        rankInfo.addProperty("display", "MVP+");
        rankInfo.addProperty("rank_plus_color", "RED");
        olderSnapshot.add("rank_info", rankInfo);

        assertFalse(TeamSpamManager.syncFromGoStatsPlayerJson(olderSnapshot));

        JsonObject missingTimestamp = new JsonObject();
        missingTimestamp.addProperty("uuid", "22223333444455556666777788889999");
        missingTimestamp.addProperty("username", "OlderName");
        missingTimestamp.add("rank_info", rankInfo);

        assertFalse(TeamSpamManager.syncFromGoStatsPlayerJson(missingTimestamp));

        TeamSpamManager.Player preserved = TeamSpamManager.findPlayerByName("FreshName");
        assertNotNull(preserved);
        assertEquals("MVP++", preserved.getRank());
        assertTrue(preserved.hasMVPPlusPlus());
        assertEquals("LIGHT_PURPLE", preserved.getRankPlusColor());
        assertEquals("GOLD", preserved.getMonthlyRankColor());
    }

    @Test
    public void nonMatchingUuidIsIgnoredAndMissingListFileIsNotCreated() throws Exception {
        File listFile = tempDir.resolve("tspam_list.json").toFile();
        assertFalse(listFile.exists());

        JsonObject payload = new JsonObject();
        payload.addProperty("uuid", "33334444555566667777888899990000");
        payload.addProperty("username", "Stranger");
        payload.addProperty("fetched_at", "2026-11-28T21:00:00Z");
        JsonObject rankInfo = new JsonObject();
        rankInfo.addProperty("display", "MVP+");
        payload.add("rank_info", rankInfo);

        assertFalse(TeamSpamManager.syncFromGoStatsPlayerJson(payload));
        assertFalse(listFile.exists());

        TeamSpamManager.Player existing = new TeamSpamManager.Player(
                "OnlyMember", "44445555-6666-7777-8888-999900001111");
        existing.setRank("MVP");
        existing.setHasMVPPlusPlus(false);
        seedTeamSpamList(existing);

        assertFalse(TeamSpamManager.syncFromGoStatsPlayerJson(payload));
        List<TeamSpamManager.Player> current = TeamSpamManager.getPlayers();
        assertEquals(1, current.size());
        assertEquals("OnlyMember", current.get(0).getUsername());
    }

    private void seedTeamSpamList(TeamSpamManager.Player... entries) throws IOException {
        File listFile = tempDir.resolve("tspam_list.json").toFile();
        String json = new GsonBuilder().setPrettyPrinting().create().toJson(java.util.Arrays.asList(entries));
        Files.write(listFile.toPath(), json.getBytes(StandardCharsets.UTF_8));
        TeamSpamManager.resetForTests();
        TeamSpamManager.loadPlayers();
    }

    private static GoStatsLeaderboardClient.Page fetchLeaderboardPageBlocking() throws Exception {
        final CountDownLatch latch = new CountDownLatch(1);
        final AtomicReference<GoStatsLeaderboardClient.Page> pageRef = new AtomicReference<GoStatsLeaderboardClient.Page>();
        final AtomicReference<String> errorRef = new AtomicReference<String>();
        GoStatsLeaderboardClient.fetchPage(0, "overall", "kills", "", "", 100, null, false,
                new GoStatsLeaderboardClient.Callback() {
                    @Override
                    public void onComplete(GoStatsLeaderboardClient.Page page, String error) {
                        pageRef.set(page);
                        errorRef.set(error);
                        latch.countDown();
                    }
                });
        assertTrue("Timed out waiting for leaderboard page", latch.await(5, TimeUnit.SECONDS));
        assertNull(errorRef.get());
        return pageRef.get();
    }
}
