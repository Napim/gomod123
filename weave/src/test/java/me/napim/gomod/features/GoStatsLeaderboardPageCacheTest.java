package me.napim.gomod.features;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpHandler;
import com.sun.net.httpserver.HttpServer;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

public class GoStatsLeaderboardPageCacheTest {
    private HttpServer server;
    private String previousUrl;

    @Before
    public void setUp() {
        previousUrl = System.getProperty("gomod123.gostatsUrl");
        GoStatsLeaderboardClient.invalidatePageCache();
    }

    @After
    public void tearDown() {
        GoStatsLeaderboardClient.invalidatePageCache();
        if (server != null) {
            server.stop(0);
            server = null;
        }
        if (previousUrl == null) {
            System.clearProperty("gomod123.gostatsUrl");
        } else {
            System.setProperty("gomod123.gostatsUrl", previousUrl);
        }
    }

    @Test
    public void cachesFreshPagesRevalidatesWithEtag304AndUpdatesOnRevisionChange() throws Exception {
        final AtomicReference<String> currentEtag = new AtomicReference<String>("W/\"rev1\"");
        final AtomicInteger currentKills = new AtomicInteger(1000);
        final AtomicInteger httpRequests = new AtomicInteger();
        final AtomicReference<String> lastIfNoneMatch = new AtomicReference<String>("");

        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/blitz/data", new HttpHandler() {
            @Override
            public void handle(HttpExchange exchange) throws IOException {
                httpRequests.incrementAndGet();
                String inm = exchange.getRequestHeaders().getFirst("If-None-Match");
                lastIfNoneMatch.set(inm == null ? "" : inm);
                String etag = currentEtag.get();
                if (etag.equals(inm)) {
                    exchange.getResponseHeaders().set("ETag", etag);
                    exchange.getResponseHeaders().set("Cache-Control", "no-cache");
                    exchange.sendResponseHeaders(304, -1);
                    exchange.close();
                    return;
                }
                int kills = currentKills.get();
                String body = "{\"offset\":0,\"total\":1,\"generated_at\":\"2026-11-25T22:00:00Z\",\"players\":[{"
                        + "\"rank\":1,\"uuid\":\"0123456789abcdef0123456789abcdef\",\"username\":\"CacheTester\","
                        + "\"metric_value\":" + kills + ",\"stats\":{\"kills\":" + kills + "}}]}";
                byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                exchange.getResponseHeaders().set("Content-Type", "application/json");
                exchange.getResponseHeaders().set("ETag", etag);
                exchange.getResponseHeaders().set("Cache-Control", "no-cache");
                exchange.sendResponseHeaders(200, bytes.length);
                try (OutputStream out = exchange.getResponseBody()) {
                    out.write(bytes);
                }
            }
        });
        server.start();
        System.setProperty("gomod123.gostatsUrl", "http://127.0.0.1:" + server.getAddress().getPort());

        // 1. Cold fetch hits the server and populates the fresh cache.
        GoStatsLeaderboardClient.Page first = fetchBlocking(0, false);
        assertNotNull(first);
        assertFalse(first.notModified);
        assertEquals(1, first.players.size());
        assertEquals(1000L, first.players.get(0).kills);
        assertEquals(1, httpRequests.get());

        GoStatsLeaderboardClient.CachedPageLookup peekFresh = GoStatsLeaderboardClient.peekCachedPage(
                0, "overall", "kills", "", "", 100, null, "");
        assertNotNull(peekFresh);
        assertTrue(peekFresh.fresh);
        assertEquals("W/\"rev1\"", peekFresh.etag);

        // 2. Second non-forced fetch within fresh window uses cache with zero HTTP calls.
        GoStatsLeaderboardClient.Page second = fetchBlocking(0, false);
        assertNotNull(second);
        assertTrue(second.notModified);
        assertEquals(1000L, second.players.get(0).kills);
        assertEquals(1, httpRequests.get());

        // 3. After fresh window expires, forced revalidation sends If-None-Match and receives 304.
        GoStatsLeaderboardClient.expireFreshWindowForTests();
        GoStatsLeaderboardClient.CachedPageLookup peekStale = GoStatsLeaderboardClient.peekCachedPage(
                0, "overall", "kills", "", "", 100, null, "");
        assertNotNull(peekStale);
        assertFalse(peekStale.fresh);

        GoStatsLeaderboardClient.Page revalidated = fetchBlocking(0, true);
        assertNotNull(revalidated);
        assertTrue(revalidated.notModified);
        assertEquals(1000L, revalidated.players.get(0).kills);
        assertEquals(2, httpRequests.get());
        assertEquals("W/\"rev1\"", lastIfNoneMatch.get());

        // 304 refreshes the fresh window.
        GoStatsLeaderboardClient.CachedPageLookup peekAfter304 = GoStatsLeaderboardClient.peekCachedPage(
                0, "overall", "kills", "", "", 100, null, "");
        assertNotNull(peekAfter304);
        assertTrue(peekAfter304.fresh);

        // 4. When DB revision advances, conditional request receives 200 with updated stats.
        currentEtag.set("W/\"rev2\"");
        currentKills.set(1234);
        GoStatsLeaderboardClient.Page updated = fetchBlocking(0, true);
        assertNotNull(updated);
        assertFalse(updated.notModified);
        assertEquals(1234L, updated.players.get(0).kills);
        assertEquals(3, httpRequests.get());
        assertEquals("W/\"rev1\"", lastIfNoneMatch.get());

        // 5. Invalidation clears cache so next request sends no If-None-Match.
        GoStatsLeaderboardClient.invalidatePageCache();
        assertNull(GoStatsLeaderboardClient.peekCachedPage(0, "overall", "kills", "", "", 100, null, ""));
        GoStatsLeaderboardClient.Page afterInvalidate = fetchBlocking(0, false);
        assertNotNull(afterInvalidate);
        assertFalse(afterInvalidate.notModified);
        assertEquals("", lastIfNoneMatch.get());
        assertEquals(4, httpRequests.get());
    }

    private static GoStatsLeaderboardClient.Page fetchBlocking(int offset, boolean forceRevalidate) throws Exception {
        final CountDownLatch latch = new CountDownLatch(1);
        final AtomicReference<GoStatsLeaderboardClient.Page> pageRef = new AtomicReference<GoStatsLeaderboardClient.Page>();
        final AtomicReference<String> errorRef = new AtomicReference<String>();
        GoStatsLeaderboardClient.fetchPage(offset, "overall", "kills", "", "", 100, null, forceRevalidate,
                new GoStatsLeaderboardClient.Callback() {
                    @Override
                    public void onComplete(GoStatsLeaderboardClient.Page page, String error) {
                        pageRef.set(page);
                        errorRef.set(error);
                        latch.countDown();
                    }
                });
        assertTrue("Timed out waiting for leaderboard fetch", latch.await(10, TimeUnit.SECONDS));
        assertNull("Unexpected fetch error: " + errorRef.get(), errorRef.get());
        return pageRef.get();
    }
}
