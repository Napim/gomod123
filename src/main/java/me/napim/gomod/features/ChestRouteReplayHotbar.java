package me.napim.gomod.features;

import me.napim.gomod.Main;
import me.napim.gomod.gui.ChestRouteSaveGUI;
import me.napim.gomod.gui.ChestRoutesMapDetailGUI;
import me.napim.gomod.gui.ChestRoutesMapsGUI;
import me.napim.gomod.gui.ChestRoutesSettingsGUI;
import me.napim.gomod.util.ClientInputHelper;
import me.napim.gomod.util.GameContext;
import net.minecraft.client.Minecraft;
import net.minecraft.client.entity.EntityPlayerSP;
import net.minecraft.client.gui.inventory.GuiContainer;
import net.minecraft.init.Blocks;
import net.minecraft.init.Items;
import net.minecraft.inventory.Slot;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.nbt.NBTTagCompound;
import net.minecraft.nbt.NBTTagList;
import net.minecraft.nbt.NBTTagString;
import net.minecraft.util.EnumChatFormatting;

/**
 * Client-only hotbar items placed in Hypixel Replays so chest routes can be viewed, toggled,
 * and edited without typing commands:
 * <ul>
 *   <li>Slot 2 (index 1): Chest Routes — Left-Click opens the Chest Routes GUI; Right-Click shows/hides routes for the replay map.</li>
 *   <li>Slot 8 (index 7): Route Editor — Right-Click toggles Edit Mode (or places checkpoints while ON; Shift+Right stops editing);
 *       Left-Click opens Settings / Save Draft (or deletes/drags checkpoints while aiming at a number; Shift+Left undoes).</li>
 * </ul>
 * <p>Never overwrites existing server items and cancels all vanilla click/drop packets for our slots.</p>
 */
public final class ChestRouteReplayHotbar {

    public static final int ROUTES_SLOT_INDEX = 1; // Hotbar slot 2
    public static final int EDITOR_SLOT_INDEX = 7; // Hotbar slot 8

    private static final String ROUTES_MARKER = "gomod_replay_chest_routes";
    private static final String EDITOR_MARKER = "gomod_replay_chest_editor";
    private static final int DEFAULT_ARM_SWING_ANIMATION_END = 6;

    enum ReplayAction {
        NONE,
        OPEN_ROUTES_GUI,
        TOGGLE_SHOW_MAP_ROUTES,
        OPEN_SETTINGS_GUI,
        OPEN_SAVE_DRAFT_GUI,
        TOGGLE_EDIT_ON,
        TOGGLE_EDIT_OFF,
        PLACE_CHECKPOINT,
        CHECKPOINT_EDIT_OR_SAVE_GUI,
        UNDO_DRAFT
    }

    private static EntityPlayerSP itemOwner;
    private static int ownedRoutesSlot = -1;
    private static int ownedEditorSlot = -1;
    private static ItemStack displacedRoutesStack;
    private static ItemStack displacedEditorStack;
    private static boolean activeReplay;
    private static boolean usePressConsumed;
    private static boolean attackPressConsumed;

    private ChestRouteReplayHotbar() {
    }

    public static void onClientTick(Minecraft mc) {
        if (!ClientInputHelper.isUseItemHeld(mc)) {
            usePressConsumed = false;
        }
        if (!ClientInputHelper.isAttackHeld(mc)) {
            attackPressConsumed = false;
        }

        if (mc == null || mc.thePlayer == null || mc.theWorld == null || !isReplayHotbarContext(mc)) {
            deactivate();
            return;
        }

        EntityPlayerSP player = mc.thePlayer;
        if (itemOwner != player) {
            restoreAllOwnedSlots();
            itemOwner = player;
        }

        activeReplay = true;

        String detectedMap = ChestRouteManager.resolveCurrentMapKeyOrSavedMatch(mc);
        boolean routesShown = ChestRouteManager.hasLoadedOverlays();
        boolean editOn = ChestRouteManager.isEditMode();
        int draftSize = ChestRouteManager.getDraftSize();
        String editingPath = ChestRouteManager.getEditingSourcePathName();

        // Slot 2: Chest Routes viewer
        ItemStack currentRoutes = player.inventory.getStackInSlot(ROUTES_SLOT_INDEX);
        if (ownedRoutesSlot == ROUTES_SLOT_INDEX || currentRoutes == null || isRoutesItem(currentRoutes)) {
            if (ownedRoutesSlot != ROUTES_SLOT_INDEX) {
                displacedRoutesStack = copyUnlessOurs(currentRoutes);
                ownedRoutesSlot = ROUTES_SLOT_INDEX;
            }
            ItemStack desiredRoutes = makeRoutesItem(routesShown, detectedMap);
            if (!ItemStack.areItemStacksEqual(currentRoutes, desiredRoutes)) {
                player.inventory.setInventorySlotContents(ROUTES_SLOT_INDEX, desiredRoutes);
            }
        }

        // Slot 8: Route Editor
        ItemStack currentEditor = player.inventory.getStackInSlot(EDITOR_SLOT_INDEX);
        if (ownedEditorSlot == EDITOR_SLOT_INDEX || currentEditor == null || isEditorItem(currentEditor)) {
            if (ownedEditorSlot != EDITOR_SLOT_INDEX) {
                displacedEditorStack = copyUnlessOurs(currentEditor);
                ownedEditorSlot = EDITOR_SLOT_INDEX;
            }
            ItemStack desiredEditor = makeEditorItem(editOn, draftSize, detectedMap, editingPath);
            if (!ItemStack.areItemStacksEqual(currentEditor, desiredEditor)) {
                player.inventory.setInventorySlotContents(EDITOR_SLOT_INDEX, desiredEditor);
            }
        }
    }

    public static boolean isHoldingReplayItem(Minecraft mc) {
        return isHoldingRoutesSlot(mc) || isHoldingEditorSlot(mc);
    }

    public static boolean isHoldingRoutesSlot(Minecraft mc) {
        if (!activeReplay || mc == null || mc.thePlayer == null || itemOwner != mc.thePlayer
                || ownedRoutesSlot < 0 || mc.thePlayer.inventory.currentItem != ownedRoutesSlot) {
            return false;
        }
        return isRoutesItem(mc.thePlayer.getHeldItem());
    }

    public static boolean isHoldingEditorSlot(Minecraft mc) {
        if (!activeReplay || mc == null || mc.thePlayer == null || itemOwner != mc.thePlayer
                || ownedEditorSlot < 0 || mc.thePlayer.inventory.currentItem != ownedEditorSlot) {
            return false;
        }
        return isEditorItem(mc.thePlayer.getHeldItem());
    }

    /**
     * Handles Right-Click while holding Slot 2 or Slot 8 in a Hypixel Replay.
     *
     * @return true when this feature owns the held slot and the click must be cancelled
     */
    public static boolean tryHandleRightClick(Minecraft mc) {
        if (!canProcessWorldClick(mc)) {
            return false;
        }
        int slot = mc.thePlayer.inventory.currentItem;
        ItemStack held = mc.thePlayer.getHeldItem();
        if (!isOwnedHeldSlot(slot, held)) {
            return false;
        }
        if (usePressConsumed) {
            return true;
        }
        usePressConsumed = true;

        ReplayAction action = resolveAction(
                slot,
                false,
                ChestRouteManager.isEditMode(),
                ClientInputHelper.isLocalSneakHeld(mc),
                ChestRouteManager.hasLoadedOverlays(),
                ChestRouteManager.getDraftSize()
        );
        executeAction(mc, action);
        return true;
    }

    /**
     * Handles Left-Click while holding Slot 2 or Slot 8 in a Hypixel Replay.
     *
     * @return true when this feature owns the held slot and the click must be cancelled
     */
    public static boolean tryHandleLeftClick(Minecraft mc) {
        if (!canProcessWorldClick(mc)) {
            return false;
        }
        int slot = mc.thePlayer.inventory.currentItem;
        ItemStack held = mc.thePlayer.getHeldItem();
        if (!isOwnedHeldSlot(slot, held)) {
            return false;
        }
        if (attackPressConsumed) {
            return true;
        }
        attackPressConsumed = true;

        ReplayAction action = resolveAction(
                slot,
                true,
                ChestRouteManager.isEditMode(),
                ClientInputHelper.isLocalSneakHeld(mc),
                ChestRouteManager.hasLoadedOverlays(),
                ChestRouteManager.getDraftSize()
        );
        if (action != ReplayAction.NONE) {
            triggerLocalArmSwing(mc.thePlayer);
        }
        executeAction(mc, action);
        return true;
    }

    static boolean shouldRestartLocalSwing(boolean isSwingInProgress, int swingProgressInt, int swingAnimationEnd) {
        return !isSwingInProgress || swingProgressInt >= swingAnimationEnd / 2 || swingProgressInt < 0;
    }

    private static void triggerLocalArmSwing(EntityPlayerSP player) {
        if (player == null) {
            return;
        }
        if (shouldRestartLocalSwing(player.isSwingInProgress, player.swingProgressInt, DEFAULT_ARM_SWING_ANIMATION_END)) {
            player.swingProgressInt = -1;
            player.isSwingInProgress = true;
        }
    }

    /**
     * Handles clicking our client-only replay hotbar items inside an open container/inventory screen.
     *
     * @return true when the click belongs to our item and the server windowClick packet must be cancelled
     */
    public static boolean tryHandleContainerClick(Minecraft mc, int slotId, int mouseButtonClicked, int mode) {
        if (mc == null || mc.thePlayer == null || mc.theWorld == null
                || !(mc.currentScreen instanceof GuiContainer)
                || !activeReplay || itemOwner != mc.thePlayer
                || !isReplayHotbarContext(mc)
                || mc.thePlayer.openContainer == null
                || slotId < 0 || slotId >= mc.thePlayer.openContainer.inventorySlots.size()) {
            return false;
        }
        Slot clickedSlot = mc.thePlayer.openContainer.getSlot(slotId);
        if (clickedSlot == null || clickedSlot.inventory != mc.thePlayer.inventory) {
            return false;
        }
        int slotIdx = clickedSlot.getSlotIndex();
        ItemStack stack = mc.thePlayer.inventory.getStackInSlot(slotIdx);
        boolean ownsRoutes = slotIdx == ownedRoutesSlot && isRoutesItem(stack);
        boolean ownsEditor = slotIdx == ownedEditorSlot && isEditorItem(stack);
        if (!ownsRoutes && !ownsEditor) {
            return false;
        }
        if (mode == 0 && (mouseButtonClicked == 0 || mouseButtonClicked == 1)) {
            ReplayAction action = resolveAction(
                    slotIdx,
                    mouseButtonClicked == 0,
                    ChestRouteManager.isEditMode(),
                    ClientInputHelper.isLocalSneakHeld(mc),
                    ChestRouteManager.hasLoadedOverlays(),
                    ChestRouteManager.getDraftSize()
            );
            executeAction(mc, action);
        }
        return true;
    }

    /**
     * Pure decision helper mapping (slot, mouse button, editor/overlay state) to an action.
     * Package-private for unit testing without Minecraft classes.
     */
    static ReplayAction resolveAction(int slotIndex, boolean leftClick, boolean editMode,
                                      boolean sneaking, boolean hasLoadedRoutes, int draftSize) {
        if (slotIndex == ROUTES_SLOT_INDEX) {
            return leftClick ? ReplayAction.OPEN_ROUTES_GUI : ReplayAction.TOGGLE_SHOW_MAP_ROUTES;
        }
        if (slotIndex == EDITOR_SLOT_INDEX) {
            if (!editMode) {
                if (leftClick) {
                    return draftSize > 0 ? ReplayAction.OPEN_SAVE_DRAFT_GUI : ReplayAction.OPEN_SETTINGS_GUI;
                }
                return ReplayAction.TOGGLE_EDIT_ON;
            }
            if (!leftClick) {
                return sneaking ? ReplayAction.TOGGLE_EDIT_OFF : ReplayAction.PLACE_CHECKPOINT;
            }
            return sneaking ? ReplayAction.UNDO_DRAFT : ReplayAction.CHECKPOINT_EDIT_OR_SAVE_GUI;
        }
        return ReplayAction.NONE;
    }

    private static void executeAction(Minecraft mc, ReplayAction action) {
        switch (action) {
            case OPEN_ROUTES_GUI:
                openRoutesGui(mc);
                break;
            case TOGGLE_SHOW_MAP_ROUTES:
                toggleShowMapRoutes(mc);
                break;
            case OPEN_SETTINGS_GUI:
                mc.displayGuiScreen(new ChestRoutesSettingsGUI(new ChestRoutesMapsGUI(null)));
                break;
            case OPEN_SAVE_DRAFT_GUI:
                mc.displayGuiScreen(new ChestRouteSaveGUI(null));
                break;
            case TOGGLE_EDIT_ON:
                ChestRouteManager.setEditMode(true);
                mc.thePlayer.playSound("note.pling", 0.45F, 1.5F);
                Main.sendMessage(Main.CHAT_PREFIX + EnumChatFormatting.GREEN
                        + "Route Edit ON" + EnumChatFormatting.GRAY
                        + " — RMB: place, LMB on #: delete/drag, LMB: Save menu, Shift+RMB: stop.");
                break;
            case TOGGLE_EDIT_OFF:
                ChestRouteManager.setEditMode(false);
                mc.thePlayer.playSound("note.pling", 0.40F, 0.9F);
                Main.sendMessage(Main.CHAT_PREFIX + EnumChatFormatting.YELLOW + "Route Edit OFF.");
                break;
            case PLACE_CHECKPOINT:
                ChestRouteManager.tryLongRayCheckpointOnRightClick(mc);
                break;
            case CHECKPOINT_EDIT_OR_SAVE_GUI:
                if (!ChestRouteManager.tryLeftClickCheckpointInteraction(mc)) {
                    mc.displayGuiScreen(new ChestRouteSaveGUI(null));
                }
                break;
            case UNDO_DRAFT: {
                String err = ChestRouteManager.undoDraft();
                if (err != null) {
                    Main.sendMessage(Main.CHAT_PREFIX + EnumChatFormatting.RED + err);
                } else {
                    Main.sendMessage(Main.CHAT_PREFIX + EnumChatFormatting.GREEN + "Undid last draft edit.");
                }
                break;
            }
            case NONE:
            default:
                break;
        }
    }

    private static void openRoutesGui(Minecraft mc) {
        ChestRoutesMapsGUI mapsGui = new ChestRoutesMapsGUI(null);
        String mapKey = ChestRouteManager.resolveCurrentMapKeyOrSavedMatch(mc);
        if (mapKey != null && ChestRouteStorage.hasRoute(mapKey)) {
            mc.displayGuiScreen(new ChestRoutesMapDetailGUI(mapsGui, mapKey));
        } else {
            mc.displayGuiScreen(mapsGui);
        }
    }

    private static void toggleShowMapRoutes(Minecraft mc) {
        if (ChestRouteManager.hasLoadedOverlays()) {
            ChestRouteManager.unloadRoute();
            Main.sendMessage(Main.CHAT_PREFIX + EnumChatFormatting.GRAY + "Chest routes hidden.");
            return;
        }
        String mapKey = ChestRouteManager.resolveCurrentMapKeyOrSavedMatch(mc);
        if (mapKey == null || !ChestRouteStorage.hasRoute(mapKey)) {
            Main.sendMessage(Main.CHAT_PREFIX + EnumChatFormatting.YELLOW
                    + (mapKey == null ? "Could not detect map from replay — pick one from the menu."
                    : "No saved routes for \"" + mapKey + "\" — pick a map from the menu."));
            mc.displayGuiScreen(new ChestRoutesMapsGUI(null));
            return;
        }
        String err = ChestRouteManager.loadAllPathsForMap(mapKey, null);
        if (err != null) {
            Main.sendMessage(Main.CHAT_PREFIX + EnumChatFormatting.RED + err);
        } else {
            int count = ChestRouteStorage.listPathNames(mapKey).size();
            Main.sendMessage(Main.CHAT_PREFIX + EnumChatFormatting.GREEN + "Showing " + count
                    + " route(s) for " + mapKey + ".");
        }
    }

    private static boolean canProcessWorldClick(Minecraft mc) {
        return mc != null && mc.thePlayer != null && mc.theWorld != null
                && mc.currentScreen == null
                && activeReplay && itemOwner == mc.thePlayer
                && isReplayHotbarContext(mc);
    }

    private static boolean isOwnedHeldSlot(int slot, ItemStack held) {
        if (slot == ownedRoutesSlot && isRoutesItem(held)) {
            return true;
        }
        return slot == ownedEditorSlot && isEditorItem(held);
    }

    private static boolean isReplayHotbarContext(Minecraft mc) {
        return mc != null && mc.thePlayer != null && mc.theWorld != null
                && GameContext.isHypixelReplayWatching(mc);
    }

    private static ItemStack makeRoutesItem(boolean shown, String detectedMap) {
        ItemStack stack = new ItemStack(Item.getItemFromBlock(Blocks.chest), 1, 0);
        stack.setStackDisplayName((shown
                ? EnumChatFormatting.GREEN + "Chest Routes: Shown "
                : EnumChatFormatting.AQUA + "Chest Routes ")
                + EnumChatFormatting.GRAY + "(L: Menu | R: " + (shown ? "Hide" : "Show") + ")");
        String mapLabel = detectedMap != null ? detectedMap : "auto";
        setLore(stack,
                EnumChatFormatting.GRAY + "Left Click: " + EnumChatFormatting.WHITE + "Open Chest Routes menu",
                EnumChatFormatting.GRAY + "Right Click: " + EnumChatFormatting.WHITE
                        + (shown ? "Hide loaded routes" : "Show routes (" + mapLabel + ")"));
        return markItem(stack, ROUTES_MARKER, shown);
    }

    private static ItemStack makeEditorItem(boolean editOn, int draftSize, String detectedMap, String editingPath) {
        ItemStack stack = new ItemStack(Items.writable_book, 1, 0);
        if (editOn) {
            stack.setStackDisplayName(EnumChatFormatting.GREEN + "Route Edit: ON "
                    + EnumChatFormatting.GRAY + "(L: Save | R: Place)");
            String firstLine = editingPath != null
                    ? EnumChatFormatting.YELLOW + "Editing: " + EnumChatFormatting.WHITE + editingPath
                            + EnumChatFormatting.DARK_GRAY + " (" + draftSize + " pts)"
                    : EnumChatFormatting.GRAY + "Draft checkpoints: " + EnumChatFormatting.WHITE + draftSize;
            setLore(stack,
                    firstLine,
                    EnumChatFormatting.GRAY + "Right Click: " + EnumChatFormatting.WHITE + "Place checkpoint",
                    EnumChatFormatting.GRAY + "Left Click on #: " + EnumChatFormatting.WHITE + "Delete / Hold to drag",
                    EnumChatFormatting.GRAY + "Left Click: " + EnumChatFormatting.WHITE + "Save / Draft menu",
                    EnumChatFormatting.GRAY + "Shift+Right: " + EnumChatFormatting.YELLOW + "Stop editing"
                            + EnumChatFormatting.DARK_GRAY + " | "
                            + EnumChatFormatting.GRAY + "Shift+Left: " + EnumChatFormatting.YELLOW + "Undo");
        } else {
            String leftLabel = draftSize > 0 ? "Save/Draft" : "Settings";
            stack.setStackDisplayName(EnumChatFormatting.YELLOW + "Route Editor "
                    + EnumChatFormatting.GRAY + "(L: " + leftLabel + " | R: Edit ON)");
            String firstLine;
            if (editingPath != null && draftSize > 0) {
                firstLine = EnumChatFormatting.YELLOW + "Editing: " + EnumChatFormatting.WHITE + editingPath
                        + EnumChatFormatting.DARK_GRAY + " | " + EnumChatFormatting.GRAY + "Draft: " + draftSize;
            } else {
                firstLine = EnumChatFormatting.GRAY + "Map: " + EnumChatFormatting.WHITE + (detectedMap != null ? detectedMap : "auto")
                        + (draftSize > 0 ? EnumChatFormatting.DARK_GRAY + " | " + EnumChatFormatting.GRAY + "Draft: " + draftSize : "");
            }
            setLore(stack,
                    firstLine,
                    EnumChatFormatting.GRAY + "Right Click: " + EnumChatFormatting.WHITE + "Start editing route",
                    EnumChatFormatting.GRAY + "Left Click: " + EnumChatFormatting.WHITE
                            + (draftSize > 0 ? "Open Save / Draft dialog" : "Open Chest Routes settings"));
        }
        return markItem(stack, EDITOR_MARKER, editOn);
    }

    private static void setLore(ItemStack stack, String... lines) {
        NBTTagCompound tag = stack.getTagCompound();
        if (tag == null) {
            tag = new NBTTagCompound();
        }
        NBTTagCompound display = tag.getCompoundTag("display");
        NBTTagList lore = new NBTTagList();
        for (String line : lines) {
            lore.appendTag(new NBTTagString(line));
        }
        display.setTag("Lore", lore);
        tag.setTag("display", display);
        stack.setTagCompound(tag);
    }

    private static ItemStack markItem(ItemStack stack, String marker, boolean glint) {
        NBTTagCompound tag = stack.getTagCompound();
        if (tag == null) {
            tag = new NBTTagCompound();
        }
        tag.setBoolean(marker, true);
        if (glint) {
            tag.setTag("ench", new NBTTagList());
        }
        stack.setTagCompound(tag);
        return stack;
    }

    private static boolean isRoutesItem(ItemStack stack) {
        return stack != null && stack.hasTagCompound() && stack.getTagCompound().getBoolean(ROUTES_MARKER);
    }

    private static boolean isEditorItem(ItemStack stack) {
        return stack != null && stack.hasTagCompound() && stack.getTagCompound().getBoolean(EDITOR_MARKER);
    }

    private static boolean isAnyOurItem(ItemStack stack) {
        return isRoutesItem(stack) || isEditorItem(stack);
    }

    private static ItemStack copyUnlessOurs(ItemStack stack) {
        return stack == null || isAnyOurItem(stack) ? null : stack.copy();
    }

    private static void deactivate() {
        restoreAllOwnedSlots();
        activeReplay = false;
        usePressConsumed = false;
        attackPressConsumed = false;
    }

    private static void restoreAllOwnedSlots() {
        if (itemOwner != null && ownedRoutesSlot >= 0
                && isRoutesItem(itemOwner.inventory.getStackInSlot(ownedRoutesSlot))) {
            itemOwner.inventory.setInventorySlotContents(
                    ownedRoutesSlot, displacedRoutesStack == null ? null : displacedRoutesStack.copy());
        }
        ownedRoutesSlot = -1;
        displacedRoutesStack = null;

        if (itemOwner != null && ownedEditorSlot >= 0
                && isEditorItem(itemOwner.inventory.getStackInSlot(ownedEditorSlot))) {
            itemOwner.inventory.setInventorySlotContents(
                    ownedEditorSlot, displacedEditorStack == null ? null : displacedEditorStack.copy());
        }
        ownedEditorSlot = -1;
        displacedEditorStack = null;

        itemOwner = null;
    }
}
