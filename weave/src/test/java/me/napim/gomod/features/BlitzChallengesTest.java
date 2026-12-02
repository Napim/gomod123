package me.napim.gomod.features;

import me.napim.gomod.features.BlitzChallenges.ChallengeId;
import me.napim.gomod.features.BlitzChallenges.SidebarRow;
import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.*;

/** Unit tests for all 7 BlitzChallenges state machines, bug fixes, and sidebar HUD rows. */
public final class BlitzChallengesTest {

    private static final long T0 = 1_000_000L;

    @Before
    public void setUp() {
        BlitzChallenges.resetForTest(false);
    }

    @After
    public void tearDown() {
        BlitzChallenges.resetForTest(true);
    }

    private static void tickPregame(long t, String gameId, Object world) {
        BlitzChallenges.handleTickState(t, true, false, false, false, true, false, false, true, gameId, world);
    }

    private static void tickCages(long t, String gameId, Object world) {
        BlitzChallenges.handleTickState(t, true, true, false, false, true, false, false, true, gameId, world);
    }

    private static void tickActive(long t, boolean waitingForKits, String gameId, Object world) {
        BlitzChallenges.handleTickState(t, true, false, true, false, false, false, waitingForKits, true, gameId, world);
    }

    private static void tickGameOver(long t, String gameId, Object world) {
        BlitzChallenges.handleTickState(t, true, false, false, true, false, false, false, true, gameId, world);
    }

    private static void tickLobby(long t, Object world) {
        BlitzChallenges.handleTickState(t, true, false, false, false, false, true, false, true, null, world);
    }

    @Test
    public void bloodHourTracksAcrossGamesCompletesExpiresAndDetectsDodge() {
        Object w1 = new Object();
        Object w2 = new Object();
        assertTrue(BlitzChallenges.startChallengeInternal(ChallengeId.BLOOD_HOUR, 0));
        assertTrue(BlitzChallenges.isWaitingForFirstCageOpen());

        tickPregame(T0, "m101AA", w1);
        tickCages(T0 + 1000L, "m101AA", w1);
        tickActive(T0 + 2000L, true, "m101AA", w1);
        assertFalse(BlitzChallenges.isWaitingForFirstCageOpen());
        assertEquals(T0 + 2000L + ChallengeId.BLOOD_HOUR.getTimeLimitMs(), BlitzChallenges.getTimerDeadlineMs());

        for (int i = 0; i < 6; i++) {
            BlitzChallenges.handleLocalKill(false);
        }
        assertEquals(6, BlitzChallenges.getSessionTotalKills());
        assertTrue(BlitzChallenges.hasActiveChallenge());

        // Second game adds remaining 4 kills -> completes Tier I (10 kills)
        tickGameOver(T0 + 30_000L, "m101AA", w1);
        tickPregame(T0 + 40_000L, "m202BB", w2);
        tickCages(T0 + 45_000L, "m202BB", w2);
        tickActive(T0 + 46_000L, true, "m202BB", w2);
        for (int i = 0; i < 4; i++) {
            BlitzChallenges.handleLocalKill(false);
        }
        assertFalse(BlitzChallenges.hasActiveChallenge());
        assertTrue(BlitzChallenges.isTierCompleted(ChallengeId.BLOOD_HOUR, 0));

        // Tier II: verify time expiry
        assertTrue(BlitzChallenges.startChallengeInternal(ChallengeId.BLOOD_HOUR, 1));
        tickCages(T0 + 100_000L, "m303CC", w1);
        tickActive(T0 + 101_000L, true, "m303CC", w1);
        tickActive(T0 + 101_000L + ChallengeId.BLOOD_HOUR.getTimeLimitMs(), true, "m303CC", w1);
        assertFalse(BlitzChallenges.hasActiveChallenge());
        assertFalse(BlitzChallenges.isTierCompleted(ChallengeId.BLOOD_HOUR, 1));

        // Tier II retry: verify queue dodge fails
        assertTrue(BlitzChallenges.startChallengeInternal(ChallengeId.BLOOD_HOUR, 1));
        tickPregame(T0 + 200_000L, "m404DD", w1);
        tickPregame(T0 + 201_000L, "m505EE", w2);
        assertFalse(BlitzChallenges.hasActiveChallenge());
        assertFalse(BlitzChallenges.isTierCompleted(ChallengeId.BLOOD_HOUR, 1));
    }

    @Test
    public void massacreRequiresSingleGameAndFailsOnEndOrWorldSwitchShortOfTarget() {
        Object w1 = new Object();
        Object w2 = new Object();
        assertTrue(BlitzChallenges.startChallengeInternal(ChallengeId.MASSACRE, 0));
        tickCages(T0, "m111AA", w1);
        tickActive(T0 + 1000L, true, "m111AA", w1);
        for (int i = 0; i < 4; i++) {
            BlitzChallenges.handleLocalKill(false);
        }
        assertTrue(BlitzChallenges.hasActiveChallenge());

        // Ending the game with 4/5 fails
        tickGameOver(T0 + 5000L, "m111AA", w1);
        assertFalse(BlitzChallenges.hasActiveChallenge());
        assertFalse(BlitzChallenges.isTierCompleted(ChallengeId.MASSACRE, 0));

        // World switch without game over also fails if short
        assertTrue(BlitzChallenges.startChallengeInternal(ChallengeId.MASSACRE, 0));
        tickCages(T0 + 10_000L, "m222BB", w1);
        tickActive(T0 + 11_000L, true, "m222BB", w1);
        BlitzChallenges.handleLocalKill(false);
        tickLobby(T0 + 12_000L, w2);
        assertFalse(BlitzChallenges.hasActiveChallenge());

        // Reaching 5 kills in one game completes
        assertTrue(BlitzChallenges.startChallengeInternal(ChallengeId.MASSACRE, 0));
        tickCages(T0 + 20_000L, "m333CC", w1);
        tickActive(T0 + 21_000L, true, "m333CC", w1);
        for (int i = 0; i < 5; i++) {
            BlitzChallenges.handleLocalKill(false);
        }
        assertFalse(BlitzChallenges.hasActiveChallenge());
        assertTrue(BlitzChallenges.isTierCompleted(ChallengeId.MASSACRE, 0));
    }

    @Test
    public void rampageCountsOnlyDeathmatchKills() {
        Object w1 = new Object();
        assertTrue(BlitzChallenges.startChallengeInternal(ChallengeId.RAMPAGE, 0));
        tickCages(T0, "m100AA", w1);
        tickActive(T0 + 1000L, false, "m100AA", w1);

        // Non-DM kills do not count toward Rampage
        BlitzChallenges.handleLocalKill(false);
        BlitzChallenges.handleLocalKill(false);
        assertEquals(0, BlitzChallenges.getDeathmatchKillsThisGame());
        assertTrue(BlitzChallenges.hasActiveChallenge());

        // 2 DM kills complete Tier I
        BlitzChallenges.handleLocalKill(true);
        assertEquals(1, BlitzChallenges.getDeathmatchKillsThisGame());
        assertTrue(BlitzChallenges.hasActiveChallenge());
        BlitzChallenges.handleLocalKill(true);
        assertFalse(BlitzChallenges.hasActiveChallenge());
        assertTrue(BlitzChallenges.isTierCompleted(ChallengeId.RAMPAGE, 0));

        // Ending game with only 1/3 DM kills fails Tier II
        assertTrue(BlitzChallenges.startChallengeInternal(ChallengeId.RAMPAGE, 1));
        tickCages(T0 + 10_000L, "m100BB", w1);
        tickActive(T0 + 11_000L, false, "m100BB", w1);
        BlitzChallenges.handleLocalKill(true);
        tickGameOver(T0 + 15_000L, "m100BB", w1);
        assertFalse(BlitzChallenges.hasActiveChallenge());
        assertFalse(BlitzChallenges.isTierCompleted(ChallengeId.RAMPAGE, 1));
    }

    @Test
    public void firstBloodDoesNotCloseOnCountdownMessageAndClosesOnKitGrantedOrScoreboard() {
        Object w1 = new Object();
        assertTrue(BlitzChallenges.startChallengeInternal(ChallengeId.FIRST_BLOOD, 0));
        tickCages(T0, "m120AA", w1);
        tickActive(T0 + 1000L, true, "m120AA", w1);
        assertTrue(BlitzChallenges.isFirstBloodWindowOpen());

        // Regression test: "You will receive your <kit> kit in 60 seconds!" must NOT close window
        BlitzChallenges.handleChatMessage("You will receive your Scout kit in 60 seconds!", "PlayerOne", true, false);
        assertTrue(BlitzChallenges.isFirstBloodWindowOpen());

        BlitzChallenges.handleLocalKill(false);
        assertEquals(1, BlitzChallenges.getFirstBloodKillsThisGame());
        assertTrue(BlitzChallenges.hasActiveChallenge());

        // Second pre-kit kill completes Tier I (2 kills)
        BlitzChallenges.handleLocalKill(false);
        assertFalse(BlitzChallenges.hasActiveChallenge());
        assertTrue(BlitzChallenges.isTierCompleted(ChallengeId.FIRST_BLOOD, 0));

        // Tier II: verify actual kit granted closes window so later kills do not count
        assertTrue(BlitzChallenges.startChallengeInternal(ChallengeId.FIRST_BLOOD, 1));
        tickCages(T0 + 10_000L, "m121BB", w1);
        tickActive(T0 + 11_000L, true, "m121BB", w1);
        BlitzChallenges.handleLocalKill(false);
        BlitzChallenges.handleChatMessage("You have received your Scout kit!", "PlayerOne", true, false);
        assertFalse(BlitzChallenges.isFirstBloodWindowOpen());
        BlitzChallenges.handleLocalKill(false);
        BlitzChallenges.handleLocalKill(false);
        assertEquals(1, BlitzChallenges.getFirstBloodKillsThisGame());
        assertTrue(BlitzChallenges.hasActiveChallenge());

        // Scoreboard fallback: waitingForKits true -> false also closes the window
        Object w2 = new Object();
        tickGameOver(T0 + 20_000L, "m121BB", w1);
        tickCages(T0 + 30_000L, "m122CC", w2);
        tickActive(T0 + 31_000L, true, "m122CC", w2);
        assertTrue(BlitzChallenges.isFirstBloodWindowOpen());
        tickActive(T0 + 91_000L, false, "m122CC", w2);
        assertFalse(BlitzChallenges.isFirstBloodWindowOpen());
    }

    @Test
    public void noMercyAllowsUpToTwoGamesWithinThirtyMinutes() {
        Object w1 = new Object();
        Object w2 = new Object();
        assertTrue(BlitzChallenges.startChallengeInternal(ChallengeId.NO_MERCY, 0));

        // Game 1: 3 kills
        tickCages(T0, "m200AA", w1);
        tickActive(T0 + 1000L, true, "m200AA", w1);
        BlitzChallenges.handleLocalKill(false);
        BlitzChallenges.handleLocalKill(false);
        BlitzChallenges.handleLocalKill(false);
        tickGameOver(T0 + 10_000L, "m200AA", w1);
        assertTrue(BlitzChallenges.hasActiveChallenge());
        assertEquals(1, BlitzChallenges.getGamesCompletedThisSession());

        // Game 2: 2 more kills -> completes Tier I (5 kills)
        tickCages(T0 + 20_000L, "m200BB", w2);
        tickActive(T0 + 21_000L, true, "m200BB", w2);
        BlitzChallenges.handleLocalKill(false);
        BlitzChallenges.handleLocalKill(false);
        assertFalse(BlitzChallenges.hasActiveChallenge());
        assertTrue(BlitzChallenges.isTierCompleted(ChallengeId.NO_MERCY, 0));

        // Tier II (10 kills): finishing 2 games short fails
        assertTrue(BlitzChallenges.startChallengeInternal(ChallengeId.NO_MERCY, 1));
        tickCages(T0 + 50_000L, "m201AA", w1);
        tickActive(T0 + 51_000L, true, "m201AA", w1);
        BlitzChallenges.handleLocalKill(false);
        tickGameOver(T0 + 60_000L, "m201AA", w1);
        assertTrue(BlitzChallenges.hasActiveChallenge());

        tickCages(T0 + 70_000L, "m201BB", w2);
        tickActive(T0 + 71_000L, true, "m201BB", w2);
        BlitzChallenges.handleLocalKill(false);
        tickGameOver(T0 + 80_000L, "m201BB", w2);
        assertFalse(BlitzChallenges.hasActiveChallenge());
        assertFalse(BlitzChallenges.isTierCompleted(ChallengeId.NO_MERCY, 1));
    }

    @Test
    public void killStreakCarriesAcrossGamesAndFailsOnDeath() {
        Object w1 = new Object();
        Object w2 = new Object();
        assertTrue(BlitzChallenges.startChallengeInternal(ChallengeId.KILL_STREAK, 0));

        tickCages(T0, "m300AA", w1);
        tickActive(T0 + 1000L, false, "m300AA", w1);
        BlitzChallenges.handleLocalKill(false);
        BlitzChallenges.handleLocalKill(false);
        tickGameOver(T0 + 5000L, "m300AA", w1);

        tickCages(T0 + 10_000L, "m300BB", w2);
        tickActive(T0 + 11_000L, false, "m300BB", w2);
        BlitzChallenges.handleLocalKill(false);
        assertEquals(3, BlitzChallenges.getCrossGameKillStreak());

        // Death fails Kill Streaker
        BlitzChallenges.handleLocalDeath();
        assertFalse(BlitzChallenges.hasActiveChallenge());
        assertFalse(BlitzChallenges.isTierCompleted(ChallengeId.KILL_STREAK, 0));

        // 5 kills without dying completes Tier I
        assertTrue(BlitzChallenges.startChallengeInternal(ChallengeId.KILL_STREAK, 0));
        tickCages(T0 + 20_000L, "m300CC", w1);
        tickActive(T0 + 21_000L, false, "m300CC", w1);
        for (int i = 0; i < 5; i++) {
            BlitzChallenges.handleLocalKill(false);
        }
        assertFalse(BlitzChallenges.hasActiveChallenge());
        assertTrue(BlitzChallenges.isTierCompleted(ChallengeId.KILL_STREAK, 0));
    }

    @Test
    public void hotStreakHandlesEarlyWinBonusDeduplicatesWinnerChatAndFailsOnLoss() {
        Object w1 = new Object();
        Object w2 = new Object();
        assertTrue(BlitzChallenges.startChallengeInternal(ChallengeId.HOT_STREAK, 0));

        // Game 1: (Win Bonus) arrives BEFORE game over; Winner line also arrives -> must count once and NOT fail 6s later
        tickCages(T0, "m400AA", w1);
        tickActive(T0 + 1000L, false, "m400AA", w1);
        BlitzChallenges.handleChatMessage("+250 coins! (Win Bonus)", "TestUser", true, false);
        BlitzChallenges.handleChatMessage("Winner - [MVP+] TestUser (Scout X)", "TestUser", true, false);
        assertEquals(1, BlitzChallenges.getWinStreak());

        tickGameOver(T0 + 5000L, "m400AA", w1);
        tickLobby(T0 + 15_000L, w2);
        assertTrue("Win Streaker should stay active 10s after a won game", BlitzChallenges.hasActiveChallenge());
        assertEquals(1, BlitzChallenges.getWinStreak());

        // Game 2: Win via Winning Team announcement after game over
        tickCages(T0 + 20_000L, "m400BB", w1);
        tickActive(T0 + 21_000L, false, "m400BB", w1);
        tickGameOver(T0 + 25_000L, "m400BB", w1);
        BlitzChallenges.handleChatMessage("Winning Team - AllyPlayer, TestUser", "TestUser", true, false);
        assertFalse(BlitzChallenges.hasActiveChallenge());
        assertTrue(BlitzChallenges.isTierCompleted(ChallengeId.HOT_STREAK, 0));

        // Tier II: losing a game fails after 5s grace window
        assertTrue(BlitzChallenges.startChallengeInternal(ChallengeId.HOT_STREAK, 1));
        tickCages(T0 + 40_000L, "m400CC", w1);
        tickActive(T0 + 41_000L, false, "m400CC", w1);
        tickGameOver(T0 + 45_000L, "m400CC", w1);
        assertTrue(BlitzChallenges.hasActiveChallenge());
        tickLobby(T0 + 51_000L, w2);
        assertFalse(BlitzChallenges.hasActiveChallenge());
        assertFalse(BlitzChallenges.isTierCompleted(ChallengeId.HOT_STREAK, 1));
    }

    @Test
    public void extractsHypixelGameIdAndBuildsSidebarRows() {
        List<String> lines = Arrays.asList("04/19/26  m184AQ", "Kills: 3", "Taunt: AVAILABLE");
        assertEquals("m184AQ", BlitzChallenges.extractGameIdFromLines(lines));
        assertNull(BlitzChallenges.extractGameIdFromLines(Arrays.asList("www.hypixel.net", "Lobby #1")));

        List<SidebarRow> preview = BlitzChallenges.buildPreviewSidebarRows();
        assertEquals(3, preview.size());
        assertEquals("Challenge", preview.get(0).label);
        assertEquals("Blood Hour I", preview.get(0).value);

        assertTrue(BlitzChallenges.startChallengeInternal(ChallengeId.NO_MERCY, 0));
        List<SidebarRow> waitingRows = BlitzChallenges.buildSidebarRows(T0);
        assertEquals(4, waitingRows.size());
        assertEquals("Status", waitingRows.get(3).label);
        assertEquals("Waiting...", waitingRows.get(3).value);

        Object w1 = new Object();
        tickCages(T0, "m500AA", w1);
        tickActive(T0 + 1000L, false, "m500AA", w1);
        BlitzChallenges.handleLocalKill(false);
        List<SidebarRow> activeRows = BlitzChallenges.buildSidebarRows(T0 + 61_000L);
        assertEquals(4, activeRows.size());
        assertEquals("Kills", activeRows.get(1).label);
        assertEquals("1/5", activeRows.get(1).value);
        assertEquals("Games", activeRows.get(2).label);
        assertEquals("0/2", activeRows.get(2).value);
        assertEquals("Time Left", activeRows.get(3).label);
        assertEquals("29:00", activeRows.get(3).value);
    }
}
