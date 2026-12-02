package me.napim.gomod.features;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.Assert.*;

/**
 * Unit tests for in-place chest route renaming (preserving palette color order) and
 * Replay hotbar Slot 2 / Slot 8 action routing.
 */
public final class ChestRouteRenameAndReplayHotbarTest {

    @Test
    public void renameKeyInPlacePreservesInsertionOrderAndRejectsInvalidOrDuplicateTargets() {
        Map<String, String> paths = new LinkedHashMap<>();
        paths.put("main", "data_a");
        paths.put("alt", "data_b");
        paths.put("backup", "data_c");

        assertTrue(ChestRouteStorage.renameKeyInPlace(paths, "alt", "north_rush"));
        assertEquals(Arrays.asList("main", "north_rush", "backup"), new ArrayList<>(paths.keySet()));
        assertEquals("data_b", paths.get("north_rush"));

        // Reject missing source, same name, empty name, and duplicate target without mutating order.
        assertFalse(ChestRouteStorage.renameKeyInPlace(paths, "missing", "x"));
        assertFalse(ChestRouteStorage.renameKeyInPlace(paths, "main", "main"));
        assertFalse(ChestRouteStorage.renameKeyInPlace(paths, "main", ""));
        assertFalse(ChestRouteStorage.renameKeyInPlace(paths, "main", "backup"));
        assertEquals(Arrays.asList("main", "north_rush", "backup"), new ArrayList<>(paths.keySet()));
    }

    @Test
    public void routesSlot2AndEditorSlot8ActionsCorrectlyAcrossStates() {
        int slot2 = ChestRouteReplayHotbar.ROUTES_SLOT_INDEX;
        int slot8 = ChestRouteReplayHotbar.EDITOR_SLOT_INDEX;

        // Slot 2: Left = Open GUI, Right = Toggle Show/Hide
        assertEquals(ChestRouteReplayHotbar.ReplayAction.OPEN_ROUTES_GUI,
                ChestRouteReplayHotbar.resolveAction(slot2, true, false, false, false, 0));
        assertEquals(ChestRouteReplayHotbar.ReplayAction.OPEN_ROUTES_GUI,
                ChestRouteReplayHotbar.resolveAction(slot2, true, true, true, true, 3));
        assertEquals(ChestRouteReplayHotbar.ReplayAction.TOGGLE_SHOW_MAP_ROUTES,
                ChestRouteReplayHotbar.resolveAction(slot2, false, false, false, false, 0));
        assertEquals(ChestRouteReplayHotbar.ReplayAction.TOGGLE_SHOW_MAP_ROUTES,
                ChestRouteReplayHotbar.resolveAction(slot2, false, false, false, true, 0));

        // Slot 8 when Edit Mode is OFF:
        // - Right-click turns Edit Mode ON
        // - Left-click opens Settings when draft is empty, or Save/Draft GUI when checkpoints exist
        assertEquals(ChestRouteReplayHotbar.ReplayAction.TOGGLE_EDIT_ON,
                ChestRouteReplayHotbar.resolveAction(slot8, false, false, false, false, 0));
        assertEquals(ChestRouteReplayHotbar.ReplayAction.OPEN_SETTINGS_GUI,
                ChestRouteReplayHotbar.resolveAction(slot8, true, false, false, false, 0));
        assertEquals(ChestRouteReplayHotbar.ReplayAction.OPEN_SAVE_DRAFT_GUI,
                ChestRouteReplayHotbar.resolveAction(slot8, true, false, false, false, 2));

        // Slot 8 when Edit Mode is ON:
        // - Right-click places checkpoint; Shift+Right-click stops editing
        // - Left-click edits targeted checkpoint or opens Save/Draft GUI; Shift+Left-click undoes
        assertEquals(ChestRouteReplayHotbar.ReplayAction.PLACE_CHECKPOINT,
                ChestRouteReplayHotbar.resolveAction(slot8, false, true, false, false, 2));
        assertEquals(ChestRouteReplayHotbar.ReplayAction.TOGGLE_EDIT_OFF,
                ChestRouteReplayHotbar.resolveAction(slot8, false, true, true, false, 2));
        assertEquals(ChestRouteReplayHotbar.ReplayAction.CHECKPOINT_EDIT_OR_SAVE_GUI,
                ChestRouteReplayHotbar.resolveAction(slot8, true, true, false, false, 2));
        assertEquals(ChestRouteReplayHotbar.ReplayAction.UNDO_DRAFT,
                ChestRouteReplayHotbar.resolveAction(slot8, true, true, true, false, 2));

        // Unrelated slots do nothing
        assertEquals(ChestRouteReplayHotbar.ReplayAction.NONE,
                ChestRouteReplayHotbar.resolveAction(0, true, false, false, false, 0));
    }

    @Test
    public void localSwingRestartsOnlyWhenIdleNegativeOrPastMidpoint() {
        assertTrue(ChestRouteReplayHotbar.shouldRestartLocalSwing(false, 0, 6));
        assertTrue(ChestRouteReplayHotbar.shouldRestartLocalSwing(false, 2, 6));
        assertTrue(ChestRouteReplayHotbar.shouldRestartLocalSwing(true, -1, 6));
        assertTrue(ChestRouteReplayHotbar.shouldRestartLocalSwing(true, 3, 6));
        assertTrue(ChestRouteReplayHotbar.shouldRestartLocalSwing(true, 5, 6));

        assertFalse(ChestRouteReplayHotbar.shouldRestartLocalSwing(true, 0, 6));
        assertFalse(ChestRouteReplayHotbar.shouldRestartLocalSwing(true, 1, 6));
        assertFalse(ChestRouteReplayHotbar.shouldRestartLocalSwing(true, 2, 6));
    }

    @Test
    public void editorSaveDefaultsAndOverwritePromptFollowEditingSource() {
        // Explicit existing field text (even empty user-cleared text) wins over source & fallback.
        assertEquals("custom", ChestRouteManager.resolveEditorFieldDefault("custom", "1", "hamani"));
        assertEquals("", ChestRouteManager.resolveEditorFieldDefault("", "1", "hamani"));

        // When no existing field text is present, editing source takes precedence over fallback.
        assertEquals("1", ChestRouteManager.resolveEditorFieldDefault(null, "1", "fallback"));
        assertEquals("hamani", ChestRouteManager.resolveEditorFieldDefault(null, "hamani", "caelum"));

        // Falls back cleanly when not editing an existing route.
        assertEquals("caelum", ChestRouteManager.resolveEditorFieldDefault(null, null, "caelum"));
        assertEquals("caelum", ChestRouteManager.resolveEditorFieldDefault(null, "", "caelum"));
        assertEquals("", ChestRouteManager.resolveEditorFieldDefault(null, null, null));

        // Loading into draft requires confirm only when draft already has checkpoints.
        assertFalse(ChestRouteManager.shouldConfirmLoadIntoDraft(0));
        assertFalse(ChestRouteManager.shouldConfirmLoadIntoDraft(-1));
        assertTrue(ChestRouteManager.shouldConfirmLoadIntoDraft(1));
        assertTrue(ChestRouteManager.shouldConfirmLoadIntoDraft(12));
    }
}
