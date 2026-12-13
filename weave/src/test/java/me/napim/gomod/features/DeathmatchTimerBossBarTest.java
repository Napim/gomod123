package me.napim.gomod.features;

import me.napim.gomod.util.GameContext;
import me.napim.gomod.util.GameContext.BlitzCountdown;
import me.napim.gomod.util.GameContext.BlitzEvent;
import net.minecraft.entity.boss.BossStatus;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.Assert.*;

/**
 * Unit tests for Blitz deathmatch {@code Game End:} sidebar parsing, smooth countdown
 * interpolation, threshold gating, and boss-bar ownership/cleanup.
 */
public final class DeathmatchTimerBossBarTest {
    @Test
    public void lunarWidgetKeepsOneRowOfHeightWithOrWithoutCompass() {
        float rowHeight = 16.0F;
        assertEquals(rowHeight, DeathmatchTimerBossBar.lunarBossWidgetHeight(0.0F, rowHeight, true), 0.0F);
        assertEquals(rowHeight, DeathmatchTimerBossBar.lunarBossWidgetHeight(rowHeight, rowHeight, true), 0.0F);
        assertEquals(32.0F, DeathmatchTimerBossBar.lunarBossWidgetHeight(32.0F, rowHeight, true), 0.0F);
        assertEquals(0.0F, DeathmatchTimerBossBar.lunarBossWidgetHeight(0.0F, rowHeight, false), 0.0F);
    }


    @Test public void gameModeUsesOneNativeBarEvenWithoutCompass() {
        assertFalse(DeathmatchTimerBossBar.drawExtraBar(true));
        assertTrue(DeathmatchTimerBossBar.drawExtraBar(false));
        DeathmatchTimerBossBar.borrowGameBar(0.35F);
        try {
            assertTrue(BossStatus.statusBarTime > 0);
            assertTrue(DeathmatchTimerBossBar.matchesBossText("  ", BossStatus.bossName));
            assertEquals(0.35F, BossStatus.healthScale, 0F);
        } finally {
            DeathmatchTimerBossBar.restoreGameBar();
        }
        assertNull(BossStatus.bossName);
    }

    @Test public void recognizesBossTextWithFormattingAndPreservesSpacing() {
        assertTrue(DeathmatchTimerBossBar.matchesBossText("v   v       x", "\u00a7ev   v       x"));
        assertFalse(DeathmatchTimerBossBar.matchesBossText("v v x", "v   v       x"));
        assertFalse(DeathmatchTimerBossBar.matchesBossText("Other", null));
        assertFalse(DeathmatchTimerBossBar.matchesBossText(" ", " "));
    }

    @Test public void gameBarPreservesMessageAndExpiryAndRestoresFill() {
        String oldName = BossStatus.bossName;
        int oldTime = BossStatus.statusBarTime;
        float oldFill = BossStatus.healthScale;
        try {
            BossStatus.bossName = "Server instructions";
            BossStatus.statusBarTime = 1;
            BossStatus.healthScale = 0.8F;
            DeathmatchTimerBossBar.borrowGameBar(0.25F);
            assertEquals("Server instructions", BossStatus.bossName);
            assertEquals(0.25F, BossStatus.healthScale, 0F);
            assertEquals(1, BossStatus.statusBarTime);
            BossStatus.statusBarTime--;
            assertTrue(DeathmatchTimerBossBar.restoreGameBar());
            assertEquals(0.8F, BossStatus.healthScale, 0F);
            assertEquals(0, BossStatus.statusBarTime);
            DeathmatchTimerBossBar.borrowGameBar(0.4F);
            assertTrue(DeathmatchTimerBossBar.restoreGameBar());
            assertEquals("Server instructions", BossStatus.bossName);
            assertEquals(0, BossStatus.statusBarTime);
            BossStatus.statusBarTime = 20;
            DeathmatchTimerBossBar.borrowGameBar(0.4F);
            BossStatus.bossName = "New instructions";
            BossStatus.healthScale = 0.6F;
            DeathmatchTimerBossBar.restoreGameBar();
            assertEquals(0.6F, BossStatus.healthScale, 0F);
        } finally {
            DeathmatchTimerBossBar.restoreGameBar();
            BossStatus.bossName = oldName;
            BossStatus.statusBarTime = oldTime;
            BossStatus.healthScale = oldFill;
        }
    }

    @Test public void placesTimerBelowGameBarAndAboveExtraBar() {
        assertEquals(22, DeathmatchTimerBossBar.textY(12, true));
        assertEquals(59, DeathmatchTimerBossBar.textY(69, false));
    }

    private static final class RecordingSink implements DeathmatchTimerBossBar.BossBarSink {
        String bossName;
        float healthScale;
        int statusBarTime;
        boolean hasColorModifier;

        @Override
        public void apply(String bossName, float healthScale, int statusBarTime, boolean hasColorModifier) {
            this.bossName = bossName;
            this.healthScale = healthScale;
            this.statusBarTime = statusBarTime;
            this.hasColorModifier = hasColorModifier;
        }

        @Override
        public void clear() {
            this.bossName = null;
            this.healthScale = 0.0F;
            this.statusBarTime = 0;
            this.hasColorModifier = false;
        }
    }

    private RecordingSink sink;

    private static long gameEndMs(String title, String internal, java.util.List<String> lines, boolean replay) {
        BlitzCountdown next = GameContext.parseBlitzEventFromSidebar(title, internal, lines, replay);
        if (next == null) return -1L;
        assertEquals(BlitzEvent.GAME_END, next.event);
        return next.remainingMs;
    }

    private static BlitzCountdown event(String... rows) {
        return GameContext.parseBlitzEventFromSidebar("blitz sg", "blitz", Arrays.asList(rows), false);
    }

    @Test
    public void selectsNearestTimedEventAndIgnoresUnrelatedRows() {
        assertEquals(BlitzEvent.KITS, event("next event:", "get kits: 00:45").event);
        assertEquals(BlitzEvent.KITS, event("get kit: 5s").event);
        assertEquals(BlitzEvent.REFILL, event("next event: chests refill: 1:15").event);
        BlitzCountdown next = event("game end: 02:00", "blitz star:", "00:20", "deathmatch: 35s");
        assertEquals(BlitzEvent.STAR, next.event);
        assertEquals(20000L, next.remainingMs);
        assertEquals(BlitzEvent.STAR, event("blitz star: 1:25").event);
        assertNull(event("solo wins: 3", "teams wins: 4", "blitz star: 1:25"));
        assertNull(event("blitz star: 0:75", "kit: knight", "time left: 3s"));
        assertNull(GameContext.parseBlitzEventFromSidebar("skywars", "skywars",
                Arrays.asList("next event:", "refill: 1:00", "kit: knight"), false));
    }

    @Test
    public void fullCountdownResetsWhenEventChangesAtSameSecond() {
        Object world = new Object();
        int always = DeathmatchTimerBossBar.ALWAYS;
        DeathmatchTimerBossBar.updateFromParsedSidebar(world, true, event("refill: 2:00"), always, 0, sink);
        assertEquals(1F, sink.healthScale, 0.001F);
        DeathmatchTimerBossBar.updateFromParsedSidebar(world, true, event("refill: 1:00"), always, 60000, sink);
        assertEquals(0.5F, sink.healthScale, 0.001F);
        DeathmatchTimerBossBar.updateFromParsedSidebar(world, true, event("deathmatch: 1:00"), always, 60700, sink);
        assertEquals(1F, sink.healthScale, 0.001F);
        assertTrue(sink.bossName.contains("Deathmatch: "));
    }

    @Before
    public void setUp() {
        sink = new RecordingSink();
        DeathmatchTimerBossBar.resetForTests(sink);
    }

    @After
    public void tearDown() {
        DeathmatchTimerBossBar.resetForTests(sink);
    }

    @Test
    public void parsesBlitzDeathmatchSidebarAndRejectsNonBlitzOrGameOver() {
        assertEquals(60_000L, gameEndMs(
                "blitz sg", "blitz",
                Arrays.asList("next event:", "game end: 01:00", "kills: 3", "players: 2", "kit: horseman"),
                false));

        assertEquals(30_000L, gameEndMs(
                "blitz sg", "blitz",
                Arrays.asList("game end: 00:30", "kills: 1", "players: 2"),
                false));

        assertEquals(15_000L, gameEndMs(
                "blitz sg", "blitz",
                Arrays.asList("game end: 0:15", "kills: 1", "players: 2"),
                false));

        assertEquals(22_000L, gameEndMs(
                "blitz sg", "blitz",
                Arrays.asList("game end: 22s", "kills: 1", "players: 2"),
                false));

        assertEquals(60_000L, gameEndMs(
                "blitz sg", "blitz",
                Arrays.asList("game end 01:00", "kills: 1", "players: 2"),
                false));

        assertEquals(22_000L, gameEndMs(
                "blitz sg", "blitz",
                Arrays.asList("game end 22s", "kills: 1", "players: 2"),
                false));

        assertEquals(15_000L, gameEndMs(
                "blitz sg", "blitz",
                Arrays.asList("game end: 00 : 15", "kills: 1", "players: 2"),
                false));

        assertEquals(45_000L, gameEndMs(
                "blitz sg", "blitz",
                Arrays.asList("next event:", "game end:", "00:45", "kills: 2", "kit: knight"),
                false));

        assertEquals(30_000L, gameEndMs(
                "blitz sg", "blitz",
                Arrays.asList("game end", "0:30", "kills: 2", "kit: knight"),
                false));

        assertEquals(-1L, gameEndMs(
                "blitz sg", "blitz",
                Arrays.asList("game over!", "game end:", "00:05", "kills: 2", "kit: knight"),
                false));

        assertEquals(25_000L, gameEndMs(
                "replay", "replay",
                Arrays.asList("replay from xyz", "game end: 00:25", "kills: 2", "kit: knight"),
                true));

        assertEquals(-1L, gameEndMs(
                "blitz sg", "blitz",
                Arrays.asList("game over!", "game end: 00:05", "kills: 2", "kit: knight"),
                false));

        assertEquals(-1L, gameEndMs(
                "skywars", "skywars",
                Arrays.asList("game end: 00:25", "kills: 2", "players left: 2"),
                false));

        assertEquals(-1L, gameEndMs(
                "blitz lobby", "lobby",
                Collections.singletonList("game end: 00:25"),
                false));
    }

    @Test
    public void countdownSurvivesHypixelScoreEntryDecorations() {
        // Captured via /sdebug: the emoji is the score entry between the team prefix and suffix.
        assertEquals(148_000L, gameEndMs(
                "blitz sg", "blitz", Collections.singletonList("game end: 02:2\uD83D\uDC7D8"), false));

        BlitzCountdown remaining = GameContext.parseBlitzEventFromSidebar(
                "blitz sg", "blitz", Collections.singletonList("game end: 00:2\uD83D\uDC7D8"), false);
        assertTrue("The in-threshold countdown must reach the overlay", DeathmatchTimerBossBar.updateFromParsedSidebar(
                new Object(), true, remaining, 60, 1_000L, sink));
        assertEquals("\u00a76Game End: \u00a7e0:28", sink.bossName);
    }

    @Test
    public void activatesAtThresholdSmoothlyCountsDownAndClearsCleanly() {
        Object world = new Object();

        // Above 30s threshold: must stay inactive and leave any existing server boss bar untouched.
        sink.bossName = "Lobby Dragon";
        sink.healthScale = 0.75F;
        sink.statusBarTime = 80;
        assertFalse(DeathmatchTimerBossBar.updateFromParsedSidebar(world, true, event("game end: 60s"), 30, 1_000L, sink));
        assertFalse(DeathmatchTimerBossBar.updateFromParsedSidebar(world, true, event("game end: 31s"), 30, 2_000L, sink));
        assertEquals("Lobby Dragon", sink.bossName);
        assertEquals(80, sink.statusBarTime);

        // At 00:30: takes ownership of the Ender Dragon boss bar.
        assertTrue(DeathmatchTimerBossBar.updateFromParsedSidebar(world, true, event("game end: 30s"), 30, 3_000L, sink));
        assertEquals(1.0F, sink.healthScale, 0.0001F);
        assertTrue(sink.statusBarTime > 0);
        assertTrue(sink.hasColorModifier);
        assertEquals("\u00a76Game End: \u00a7e0:30", sink.bossName);

        // 500ms later while sidebar still says 00:30: bar drains smoothly, text stays 0:30.
        assertTrue(DeathmatchTimerBossBar.updateFromParsedSidebar(world, true, event("game end: 30s"), 30, 3_500L, sink));
        assertEquals(29_500.0F / 30_000.0F, sink.healthScale, 0.001F);
        assertEquals("\u00a76Game End: \u00a7e0:30", sink.bossName);

        // If server lags past 1s on 00:30, clamp before 0:29 rather than drifting ahead.
        assertTrue(DeathmatchTimerBossBar.updateFromParsedSidebar(world, true, event("game end: 30s"), 30, 4_400L, sink));
        assertEquals(29_050.0F / 30_000.0F, sink.healthScale, 0.001F);
        assertEquals("\u00a76Game End: \u00a7e0:30", sink.bossName);

        // At 10s or below: urgent bold formatting with tenths precision.
        assertTrue(DeathmatchTimerBossBar.updateFromParsedSidebar(world, true, event("game end: 10s"), 30, 23_000L, sink));
        assertTrue(DeathmatchTimerBossBar.updateFromParsedSidebar(world, true, event("game end: 10s"), 30, 23_500L, sink));
        assertEquals("\u00a7c\u00a7lGame End: \u00a7f\u00a7l9.5s", sink.bossName);
        assertEquals(9_500.0F / 30_000.0F, sink.healthScale, 0.001F);

        // At 00:00: bar reaches empty and displays 0.0s.
        assertTrue(DeathmatchTimerBossBar.updateFromParsedSidebar(world, true, event("game end: 0s"), 30, 33_000L, sink));
        assertEquals(0.0F, sink.healthScale, 0.0001F);
        assertEquals("\u00a7c\u00a7lGame End: \u00a7f\u00a7l0.0s", sink.bossName);

        // When game ends / sidebar disappears: owned boss bar is cleared immediately.
        assertFalse(DeathmatchTimerBossBar.updateFromParsedSidebar(world, true, null, 30, 33_500L, sink));
        assertNull(sink.bossName);
        assertEquals(0, sink.statusBarTime);
        assertEquals(0.0F, sink.healthScale, 0.0001F);
        assertFalse(sink.hasColorModifier);
    }

    @Test
    public void respectsCustomThresholdAndDisablingMidCountdown() {
        Object world = new Object();
        assertFalse(DeathmatchTimerBossBar.updateFromParsedSidebar(world, true, event("game end: 20s"), 15, 1_000L, sink));
        assertTrue(DeathmatchTimerBossBar.updateFromParsedSidebar(world, true, event("game end: 15s"), 15, 6_000L, sink));
        assertEquals(1.0F, sink.healthScale, 0.0001F);

        // Turning the module off clears our owned boss bar immediately.
        assertFalse(DeathmatchTimerBossBar.updateFromParsedSidebar(world, false, event("game end: 14s"), 15, 7_000L, sink));
        assertNull(sink.bossName);
        assertEquals(0, sink.statusBarTime);
    }

    @Test
    public void usesPacketArrivalTimestampInsteadOfTickPollTime() {
        Object world = new Object();
        assertTrue(DeathmatchTimerBossBar.updateFromParsedSidebar(
                world, true, event("game end: 30s"), 30, 3_045L, 3_000L, sink));
        assertEquals(29_955.0F / 30_000.0F, sink.healthScale, 0.001F);
        assertEquals("\u00a76Game End: \u00a7e0:30", sink.bossName);
    }

    @Test
    public void adaptsToSlowServerTpsWithoutPrematureStall() {
        Object world = new Object();
        long t = 0L;
        for (int sec = 50; sec >= 30; sec--) {
            DeathmatchTimerBossBar.updateFromParsedSidebar(
                    world, true, event("game end: " + sec + "s"), 30, t, t, sink);
            t += 1_080L;
        }
        // Now at sec = 30, t was incremented by 1080ms after the 30s update; rewind to check within sec = 30:
        long sec30ChangedAt = 20L * 1_080L;
        // Halfway through the 1080ms slow second (+540ms): normalized remaining should be ~29.5s.
        assertTrue(DeathmatchTimerBossBar.updateFromParsedSidebar(
                world, true, event("game end: 30s"), 30, sec30ChangedAt + 540L, sec30ChangedAt, sink));
        assertEquals(29_500.0F / 30_000.0F, sink.healthScale, 0.015F);

        // At +1000ms (before the next slow packet arrives at +1080ms): still smoothly above the 950ms floor clamp.
        assertTrue(DeathmatchTimerBossBar.updateFromParsedSidebar(
                world, true, event("game end: 30s"), 30, sec30ChangedAt + 1_000L, sec30ChangedAt, sink));
        float floorScale = 29_050.0F / 30_000.0F;
        assertTrue("Expected smooth scale above 950ms floor clamp, got " + sink.healthScale,
                sink.healthScale > floorScale + 0.0004F);
    }

    @Test
    public void absorbsPacketJitterWithoutJumpingAheadOrSnapping() {
        Object world = new Object();
        long t = 0L;
        for (int sec = 40; sec >= 30; sec--) {
            assertTrue(DeathmatchTimerBossBar.updateFromParsedSidebar(
                    world, true, event("game end: " + sec + "s"), 60, t, t, sink)
                    || sec > 30);
            t += 1_000L;
        }
        // Baseline: 30s arrived at 10_000L; 29s arrives late by +220ms at 11_220L.
        assertTrue(DeathmatchTimerBossBar.updateFromParsedSidebar(
                world, true, event("game end: 29s"), 60, 11_220L, 11_220L, sink));
        float atLateArrival = sink.healthScale;
        // Halfway to the true next tick (11_500L), check scale hasn't shifted by the full +220ms.
        assertTrue(DeathmatchTimerBossBar.updateFromParsedSidebar(
                world, true, event("game end: 29s"), 60, 11_500L, 11_220L, sink));
        float atMidSecond = sink.healthScale;
        assertTrue("Timer should continue draining forward", atMidSecond <= atLateArrival);
        // Should be closer to 28.5s (true phase) than 28.72s (full +220ms shift).
        float predictedMs = atMidSecond * 60_000.0F;
        assertTrue("Expected phase-locked prediction < 28620ms after +220ms jitter spike, got " + predictedMs,
                predictedMs < 28_620.0F && predictedMs >= 28_450.0F);

        // Next packet (28s) arrives back on schedule at 12_000L; verify monotonic drain (no backward jump).
        assertTrue(DeathmatchTimerBossBar.updateFromParsedSidebar(
                world, true, event("game end: 28s"), 60, 12_000L, 12_000L, sink));
        assertTrue("Timer should not jump backward on recovery packet", sink.healthScale <= atMidSecond);
    }

    @Test
    public void midSecondFirstObservationDoesNotCorruptPeriodEstimate() {
        Object world = new Object();
        // Observed mid-second at t=0 (30s), then real 29s boundary at t=400, then 28s at t=1400.
        assertTrue(DeathmatchTimerBossBar.updateFromParsedSidebar(
                world, true, event("game end: 30s"), 30, 0L, 0L, sink));
        assertTrue(DeathmatchTimerBossBar.updateFromParsedSidebar(
                world, true, event("game end: 29s"), 30, 400L, 400L, sink));
        assertTrue(DeathmatchTimerBossBar.updateFromParsedSidebar(
                world, true, event("game end: 28s"), 30, 1_400L, 1_400L, sink));
        // 500ms after 28s boundary (t=1900): should be ~27.5s, NOT distorted by the 400ms first interval.
        assertTrue(DeathmatchTimerBossBar.updateFromParsedSidebar(
                world, true, event("game end: 28s"), 30, 1_900L, 1_400L, sink));
        assertEquals(27_500.0F / 30_000.0F, sink.healthScale, 0.005F);
    }

    @Test
    public void resyncsImmediatelyOnLargeCountdownJump() {
        Object world = new Object();
        assertFalse(DeathmatchTimerBossBar.updateFromParsedSidebar(
                world, true, event("deathmatch: 180s"), 45, 0L, 0L, sink));
        assertFalse(DeathmatchTimerBossBar.updateFromParsedSidebar(
                world, true, event("deathmatch: 179s"), 45, 1_000L, 1_000L, sink));
        assertFalse(DeathmatchTimerBossBar.updateFromParsedSidebar(
                world, true, event("deathmatch: 178s"), 45, 2_000L, 2_000L, sink));

        // Early deathmatch acceleration jumps straight from 178s to 45s.
        assertTrue(DeathmatchTimerBossBar.updateFromParsedSidebar(
                world, true, event("deathmatch: 45s"), 45, 2_500L, 2_500L, sink));
        assertEquals(1.0F, sink.healthScale, 0.0001F);
        assertTrue(sink.bossName.contains("0:45"));
    }

    @Test
    public void formatsCeilingTenthsAndReusesCachedBossTextString() {
        assertEquals("\u00a7c\u00a7lGame End: \u00a7f\u00a7l10.0s",
                DeathmatchTimerBossBar.formatBossBarText(BlitzEvent.GAME_END, 10_000L));
        assertEquals("\u00a7c\u00a7lGame End: \u00a7f\u00a7l10.0s",
                DeathmatchTimerBossBar.formatBossBarText(BlitzEvent.GAME_END, 9_950L));
        assertEquals("\u00a7c\u00a7lGame End: \u00a7f\u00a7l9.1s",
                DeathmatchTimerBossBar.formatBossBarText(BlitzEvent.GAME_END, 9_050L));
        assertEquals("\u00a7c\u00a7lGame End: \u00a7f\u00a7l0.1s",
                DeathmatchTimerBossBar.formatBossBarText(BlitzEvent.GAME_END, 50L));
        assertEquals("\u00a7c\u00a7lGame End: \u00a7f\u00a7l0.0s",
                DeathmatchTimerBossBar.formatBossBarText(BlitzEvent.GAME_END, 0L));

        Object world = new Object();
        assertTrue(DeathmatchTimerBossBar.updateFromParsedSidebar(
                world, true, event("game end: 9s"), 30, 1_000L, 1_000L, sink));
        String firstRef = sink.bossName;
        assertTrue(DeathmatchTimerBossBar.updateFromParsedSidebar(
                world, true, event("game end: 9s"), 30, 1_040L, 1_000L, sink));
        assertSame("Expected cached bossName String instance within same tenth", firstRef, sink.bossName);
    }
}
