package me.napim.gomod.features;

import org.junit.Test;

import static org.junit.Assert.*;

/**
 * Unit tests for {@link CageChestOverlay.ChestOpenState} and Blitz Star hidden message matching.
 * Verifies that chests already left buggy/open before the Blitz Star event do not automatically
 * turn red, while chests opened after the event starts (including re-opened buggy chests) do.
 */
public final class CageChestOverlayTest {

    @Test
    public void blitzStarWindowIgnoresPreviouslyBuggyOrOpenChestsUntilNewlyOpened() {
        CageChestOverlay.ChestOpenState state = new CageChestOverlay.ChestOpenState();
        long tStart = 100_000L;

        // Pre-event explicit open before Blitz Star spawns must not leak into the Blitz Star window.
        state.markOpenedExplicitly(tStart - 500L, "10,64,10");

        // Blitz Star spawns!
        state.startBlitzStarWindow(tStart, CageChestOverlay.WINDOW_MS);
        assertTrue(state.isBlitzStarWindowActive(tStart));
        assertTrue(state.shouldIgnorePreOpenedChests(tStart));

        // Buggy chest that was already stuck open before the Blitz Star event starts: stays NOT red across frames.
        assertFalse(state.observeChestLidState(tStart + 50L, "10,64,10", true));
        assertFalse(state.observeChestLidState(tStart + 500L, "10,64,10", true));
        assertFalse(state.observeChestLidState(tStart + 2_000L, "10,64,10", true));
        assertFalse(state.isMarkedOpened("10,64,10"));

        // Another buggy chest that first streams into render distance mid-window already open: stays NOT red.
        assertFalse(state.observeChestLidState(tStart + 3_000L, "25,64,-8", true));
        assertFalse(state.isMarkedOpened("25,64,-8"));

        // A chest that was closing when Blitz Star started (open -> closed) must also stay NOT red.
        assertFalse(state.observeChestLidState(tStart + 100L, "12,64,10", true));
        assertFalse(state.observeChestLidState(tStart + 400L, "12,64,10", false));
        assertFalse(state.isMarkedOpened("12,64,10"));

        // If someone later genuinely opens that previously-buggy chest (S24 packet or local right-click), it turns red!
        state.markOpenedExplicitly(tStart + 4_000L, "10,64,10");
        assertTrue(state.observeChestLidState(tStart + 4_050L, "10,64,10", true));
        assertTrue(state.isMarkedOpened("10,64,10"));
        assertFalse(state.isMarkedBlitzStar("10,64,10"));

        // If the chest that finished closing is later opened again, lid transition catches it even without a packet.
        assertTrue(state.observeChestLidState(tStart + 5_000L, "12,64,10", true));
        assertTrue(state.isMarkedOpened("12,64,10"));
    }

    @Test
    public void blitzStarWindowHighlightsNormalPostEventOpensAndGreenStarChest() {
        CageChestOverlay.ChestOpenState state = new CageChestOverlay.ChestOpenState();
        long tStart = 200_000L;
        state.startBlitzStarWindow(tStart, CageChestOverlay.WINDOW_MS);

        // Chest starts closed, then opens via lid transition.
        assertFalse(state.observeChestLidState(tStart + 50L, "1,64,1", false));
        assertTrue(state.observeChestLidState(tStart + 200L, "1,64,1", true));
        // Stays red even after the player closes the lid.
        assertTrue(state.observeChestLidState(tStart + 1_500L, "1,64,1", false));

        // Chest opened immediately via S24 packet before render ever saw it closed.
        state.markOpenedExplicitly(tStart + 10L, "2,64,2");
        assertTrue(state.observeChestLidState(tStart + 20L, "2,64,2", true));

        // Previously buggy chest that turns out to hold the Blitz Star turns green when we open it.
        assertFalse(state.observeChestLidState(tStart + 100L, "3,64,3", true));
        state.markBlitzStarChest(tStart + 2_000L, "3,64,3");
        assertTrue(state.observeChestLidState(tStart + 2_050L, "3,64,3", true));
        assertTrue(state.isMarkedBlitzStar("3,64,3"));

        // Window expires cleanly after 15 seconds.
        long afterWindow = tStart + CageChestOverlay.WINDOW_MS + 1L;
        assertFalse(state.isAnyWindowActive(afterWindow));
        assertFalse(state.observeChestLidState(afterWindow, "1,64,1", true));
    }

    @Test
    public void cageWindowStillMarksImmediateOpensWhileDeathmatchIgnoresPreOpenedChests() {
        CageChestOverlay.ChestOpenState state = new CageChestOverlay.ChestOpenState();
        long tCages = 10_000L;

        // Cages open: chests opening right as cages drop (even before first closed frame) turn red.
        state.startCageWindow(tCages, CageChestOverlay.WINDOW_MS);
        assertFalse(state.shouldIgnorePreOpenedChests(tCages));
        assertTrue(state.observeChestLidState(tCages + 50L, "0,64,0", true));

        // Deathmatch start: clears old marks and ignores already-buggy mid chests until newly opened.
        long tDm = 300_000L;
        state.startDeathmatchWindow(tDm, CageChestOverlay.WINDOW_MS);
        assertTrue(state.shouldIgnorePreOpenedChests(tDm));
        assertFalse(state.observeChestLidState(tDm + 50L, "0,64,0", true));
        state.markOpenedExplicitly(tDm + 1_000L, "0,64,0");
        assertTrue(state.observeChestLidState(tDm + 1_050L, "0,64,0", true));
    }

    @Test
    public void matchesBlitzStarHiddenMessageWithOrWithoutColorCodes() {
        assertTrue(CageChestOverlay.isBlitzStarHiddenMessage(
                "The Blitz Star has been hidden in a random chest!"));
        assertTrue(CageChestOverlay.isBlitzStarHiddenMessage(
                "\u00a7eThe Blitz Star has been hidden in a random chest!"));
        assertTrue(CageChestOverlay.isBlitzStarHiddenMessage(
                "  \u00a76The Blitz Star  has been hidden in a random chest!  "));
        assertFalse(CageChestOverlay.isBlitzStarHiddenMessage(
                "The Blitz Star will be released in 3 minutes!"));
        assertFalse(CageChestOverlay.isBlitzStarHiddenMessage(null));
    }
}
