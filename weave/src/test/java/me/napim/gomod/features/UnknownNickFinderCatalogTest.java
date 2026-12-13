package me.napim.gomod.features;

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
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class UnknownNickFinderCatalogTest {
    private Path tempDir;
    private String previousDataDir;
    private String previousGostatsUrl;
    private HttpServer server;

    @Before
    public void setUp() throws Exception {
        tempDir = Files.createTempDirectory("unickfind-catalog-test");
        previousDataDir = System.getProperty("gomod123.unknownNickFinderDataDir");
        previousGostatsUrl = System.getProperty("gomod123.gostatsUrl");
        System.setProperty("gomod123.unknownNickFinderDataDir", tempDir.toAbsolutePath().toString());
        UnknownNickFinderCatalog.resetForTests();
        GoStatsLeaderboardClient.invalidatePageCache();
    }

    @After
    public void tearDown() throws Exception {
        UnknownNickFinderCatalog.resetForTests();
        GoStatsLeaderboardClient.invalidatePageCache();
        if (server != null) {
            server.stop(0);
            server = null;
        }
        if (previousDataDir == null) {
            System.clearProperty("gomod123.unknownNickFinderDataDir");
        } else {
            System.setProperty("gomod123.unknownNickFinderDataDir", previousDataDir);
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
    public void mvpPlusPlusOutweighsHighKillNonMvpPlusPlus() {
        List<UnknownNickFinderCatalog.Entry> entries = Arrays.asList(
                new UnknownNickFinderCatalog.Entry("zackpro", false, false, 350_000L),
                new UnknownNickFinderCatalog.Entry("quinnmvp", true, false, 1_500L)
        );
        char[] order = UnknownNickFinderCatalog.buildSearchOrder(
                entries, "", Collections.<String>emptySet(), "myign", UnknownNickFinder.SEARCH_ORDER);
        assertEquals('q', order[0]);
        assertEquals('z', order[1]);
    }

    @Test
    public void higherKillsPrioritizedWithinMvpPlusPlusTier() {
        List<UnknownNickFinderCatalog.Entry> entries = Arrays.asList(
                new UnknownNickFinderCatalog.Entry("kyle1", true, false, 5_000L),
                new UnknownNickFinderCatalog.Entry("kyle2", true, false, 5_000L),
                new UnknownNickFinderCatalog.Entry("xduckduck", true, false, 320_000L)
        );
        char[] order = UnknownNickFinderCatalog.buildSearchOrder(
                entries, "", Collections.<String>emptySet(), null, UnknownNickFinder.SEARCH_ORDER);
        assertEquals('x', order[0]);
        assertEquals('k', order[1]);
    }

    @Test
    public void prefixConditionalNextLettersChangePerDepth() {
        List<UnknownNickFinderCatalog.Entry> entries = Arrays.asList(
                new UnknownNickFinderCatalog.Entry("xduck", true, false, 500_000L),
                new UnknownNickFinderCatalog.Entry("dragon", true, false, 1_000L),
                new UnknownNickFinderCatalog.Entry("drake", true, false, 20_000L),
                new UnknownNickFinderCatalog.Entry("dream", true, false, 500L)
        );

        char[] depth0 = UnknownNickFinderCatalog.buildSearchOrder(
                entries, "", Collections.<String>emptySet(), null, UnknownNickFinder.SEARCH_ORDER);
        assertEquals('x', depth0[0]);
        assertEquals('d', depth0[1]);

        char[] depth1 = UnknownNickFinderCatalog.buildSearchOrder(
                entries, "d", Collections.<String>emptySet(), null, UnknownNickFinder.SEARCH_ORDER);
        assertEquals('r', depth1[0]);

        char[] depth2 = UnknownNickFinderCatalog.buildSearchOrder(
                entries, "dr", Collections.<String>emptySet(), null, UnknownNickFinder.SEARCH_ORDER);
        assertEquals('a', depth2[0]);
        assertEquals('e', depth2[1]);
    }

    @Test
    public void excludesVisibleTabPlayersAndLocalIgnWhileKeepingTabLettersLast() {
        List<UnknownNickFinderCatalog.Entry> entries = Arrays.asList(
                new UnknownNickFinderCatalog.Entry("visiblemvp", true, false, 250_000L),
                new UnknownNickFinderCatalog.Entry("localplayer", true, false, 240_000L),
                new UnknownNickFinderCatalog.Entry("hiddenmvp", true, false, 50_000L)
        );
        Set<String> tabNames = new HashSet<String>(Arrays.asList("VisibleMvp", "LocalPlayer", "SomeoneElse"));

        char[] order = UnknownNickFinderCatalog.buildSearchOrder(
                entries, "", tabNames, "LocalPlayer", UnknownNickFinder.SEARCH_ORDER);

        assertEquals('h', order[0]);
        // Tab letters ('v', 'l', 's') must be placed at the very end after all non-tab letters
        int tailStart = order.length - 3;
        Set<Character> tail = new HashSet<Character>(Arrays.asList(
                order[tailStart], order[tailStart + 1], order[tailStart + 2]));
        assertEquals(new HashSet<Character>(Arrays.asList('v', 'l', 's')), tail);
    }

    @Test
    public void emptyCatalogFallsBackToStaticSearchOrderWithTabAvoidance() {
        Set<String> tabNames = new HashSet<String>(Arrays.asList("Example"));
        char[] order = UnknownNickFinderCatalog.buildSearchOrder(
                Collections.<UnknownNickFinderCatalog.Entry>emptyList(),
                "", tabNames, null, UnknownNickFinder.SEARCH_ORDER);

        assertEquals(UnknownNickFinder.SEARCH_ORDER.length, order.length);
        assertEquals('a', order[0]);
        assertEquals('e', order[order.length - 1]);

        char[] noTab = UnknownNickFinderCatalog.buildSearchOrder(
                Collections.<UnknownNickFinderCatalog.Entry>emptyList(),
                "", Collections.<String>emptySet(), null, UnknownNickFinder.SEARCH_ORDER);
        assertArrayEquals(UnknownNickFinder.SEARCH_ORDER, noTab);
    }

    @Test
    public void syncBlockingFetchesPagesDeduplicatesAndPersistsDiskCache() throws Exception {
        final AtomicInteger superstarRequests = new AtomicInteger();
        final AtomicInteger overallRequests = new AtomicInteger();

        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/blitz/data", new HttpHandler() {
            @Override
            public void handle(HttpExchange exchange) throws IOException {
                String query = exchange.getRequestURI().getRawQuery();
                String body;
                if (query != null && query.contains("ranks=SUPERSTAR")) {
                    superstarRequests.incrementAndGet();
                    body = "{\"offset\":0,\"total\":2,\"generated_at\":\"2026-12-09T18:00:00Z\",\"players\":["
                            + "{\"rank\":1,\"uuid\":\"11111111111111111111111111111111\",\"username\":\"xDUCKDUCK\","
                            + "\"rank_info\":{\"display\":\"MVP++\",\"tag\":\"MVP++\"},"
                            + "\"metric_value\":324111,\"stats\":{\"kills\":324111}},"
                            + "{\"rank\":2,\"uuid\":\"22222222222222222222222222222222\",\"username\":\"ZackMvp\","
                            + "\"rank_info\":{\"display\":\"MVP++\",\"tag\":\"MVP++\"},"
                            + "\"metric_value\":40000,\"stats\":{\"kills\":40000}}"
                            + "]}";
                } else {
                    overallRequests.incrementAndGet();
                    body = "{\"offset\":0,\"total\":2,\"generated_at\":\"2026-12-09T18:00:00Z\",\"players\":["
                            + "{\"rank\":1,\"uuid\":\"11111111111111111111111111111111\",\"username\":\"xDUCKDUCK\","
                            + "\"rank_info\":{\"display\":\"MVP++\",\"tag\":\"MVP++\"},"
                            + "\"metric_value\":324111,\"stats\":{\"kills\":324111}},"
                            + "{\"rank\":2,\"uuid\":\"33333333333333333333333333333333\",\"username\":\"NonMvpHigh\","
                            + "\"rank_info\":{\"display\":\"MVP+\",\"tag\":\"[MVP+]\"},"
                            + "\"metric_value\":500000,\"stats\":{\"kills\":500000}}"
                            + "]}";
                }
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

        assertTrue(UnknownNickFinderCatalog.syncBlocking());
        assertEquals(1, superstarRequests.get());
        assertEquals(1, overallRequests.get());
        assertEquals(3, UnknownNickFinderCatalog.getEntryCount());
        assertEquals(2, UnknownNickFinderCatalog.getMvpPlusPlusCount());
        assertTrue(UnknownNickFinderCatalog.getSnapshotVersion() > 0L);

        // Reset in-memory state and confirm lazy disk reload restores the catalog and bumps version
        UnknownNickFinderCatalog.resetForTests();
        assertEquals(0L, UnknownNickFinderCatalog.getSnapshotVersion());
        assertEquals(3, UnknownNickFinderCatalog.getEntryCount());
        assertEquals(2, UnknownNickFinderCatalog.getMvpPlusPlusCount());
        assertTrue(UnknownNickFinderCatalog.getSnapshotVersion() > 0L);

        char[] order = UnknownNickFinderCatalog.buildSearchOrder(
                "", Collections.<String>emptySet(), null, UnknownNickFinder.SEARCH_ORDER);
        assertEquals('x', order[0]);
        assertEquals('z', order[1]);
        assertEquals('n', order[2]);
    }

    @Test
    public void recentlyFoundPlayersOutweighUnfoundOrOlderPlayers() {
        long now = 1_760_000_000_000L;
        List<UnknownNickFinderCatalog.Entry> entries = Arrays.asList(
                new UnknownNickFinderCatalog.Entry("veteranmvp", true, false, 100_000L),
                new UnknownNickFinderCatalog.Entry("olderfound", true, false, 15_000L),
                new UnknownNickFinderCatalog.Entry("recentfound", true, false, 15_000L)
        );
        Map<String, Long> recentlyFound = new HashMap<String, Long>();
        recentlyFound.put("recentfound", now - 60L * 60L * 1000L);
        recentlyFound.put("olderfound", now - 30L * 24L * 60L * 60L * 1000L);

        char[] order = UnknownNickFinderCatalog.buildSearchOrder(
                entries, recentlyFound, now, "", Collections.<String>emptySet(), null,
                null, UnknownNickFinder.SEARCH_ORDER);
        assertEquals('r', order[0]);
        assertEquals('v', order[1]);
        assertEquals('o', order[2]);
    }

    @Test
    public void recentlyActivePlayersOutweighInactivePlayersWithSameKills() {
        long now = 1_760_000_000_000L;
        List<UnknownNickFinderCatalog.Entry> entries = Arrays.asList(
                new UnknownNickFinderCatalog.Entry("inactivemvp", true, false, 50_000L, now - 365L * 86_400_000L),
                new UnknownNickFinderCatalog.Entry("activemvp", true, false, 50_000L, now - 3_600_000L)
        );

        char[] order = UnknownNickFinderCatalog.buildSearchOrder(
                entries, Collections.<String, Long>emptyMap(), now, "", Collections.<String>emptySet(), null,
                null, UnknownNickFinder.SEARCH_ORDER);
        assertEquals('a', order[0]);
        assertEquals('i', order[1]);
    }

    @Test
    public void midLevelSwitchExcludesAlreadyTriedLettersAndPrioritizesRemainingDbLetters() {
        long now = 1_760_000_000_000L;
        Set<Character> triedFallback = new HashSet<Character>(Arrays.asList('e', 'a', 'r'));

        char[] fallbackRemaining = UnknownNickFinderCatalog.buildSearchOrder(
                Collections.<UnknownNickFinderCatalog.Entry>emptyList(),
                Collections.<String, Long>emptyMap(), now, "",
                Collections.<String>emptySet(), null, triedFallback, UnknownNickFinder.SEARCH_ORDER);
        assertEquals('i', fallbackRemaining[0]);

        List<UnknownNickFinderCatalog.Entry> loadedDb = Arrays.asList(
                new UnknownNickFinderCatalog.Entry("eagle", true, false, 500_000L),
                new UnknownNickFinderCatalog.Entry("xduckduck", true, false, 320_000L),
                new UnknownNickFinderCatalog.Entry("zackmvp", true, false, 40_000L)
        );

        char[] switchedOrder = UnknownNickFinderCatalog.buildSearchOrder(
                loadedDb, Collections.<String, Long>emptyMap(), now, "",
                Collections.<String>emptySet(), null, triedFallback, UnknownNickFinder.SEARCH_ORDER);
        assertEquals('x', switchedOrder[0]);
        assertEquals('z', switchedOrder[1]);
        for (char c : switchedOrder) {
            assertFalse("Already tried letter should stay excluded: " + c, triedFallback.contains(c));
        }
    }
}
