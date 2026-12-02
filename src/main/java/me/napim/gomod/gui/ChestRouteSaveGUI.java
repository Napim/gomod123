package me.napim.gomod.gui;

import me.napim.gomod.Main;
import me.napim.gomod.features.ChestRouteManager;
import me.napim.gomod.features.HypixelScoreboardMapResolver;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.util.EnumChatFormatting;
import org.lwjgl.input.Keyboard;

/**
 * Replay/in-world quick dialog for managing and saving the current chest-route draft without typing commands.
 */
public class ChestRouteSaveGUI extends GuiScreen implements GomodMenuKeyboardCaptureGuard {

    private static final int BOX_W = 286;
    private static final int BOX_H = 210;

    private final GuiScreen parent;
    private GuiTextField routeNameField;
    private GuiTextField mapKeyField;
    private GuiButton saveButton;
    private GuiButton placeFeetButton;
    private GuiButton undoButton;
    private GuiButton clearButton;
    private GuiButton stopEditButton;
    private GuiButton backButton;
    private String errorMessage;

    public ChestRouteSaveGUI(GuiScreen parent) {
        this.parent = parent;
    }

    @Override
    public void initGui() {
        buttonList.clear();
        Keyboard.enableRepeatEvents(true);
        int cx = width / 2;
        int cy = height / 2;
        int top = cy - BOX_H / 2;
        int left = cx - BOX_W / 2;
        int fieldW = BOX_W - 28;
        int fieldX = left + 14;

        String prevName = ChestRouteManager.resolveEditorFieldDefault(
                routeNameField != null ? routeNameField.getText() : null,
                ChestRouteManager.getEditingSourcePathName(),
                "");
        String detectedMap = ChestRouteManager.resolveCurrentMapKeyOrSavedMatch(mc);
        String prevMap = ChestRouteManager.resolveEditorFieldDefault(
                mapKeyField != null ? mapKeyField.getText() : null,
                ChestRouteManager.getEditingSourceMapKey(),
                detectedMap);

        routeNameField = new GuiTextField(0, fontRendererObj, fieldX, top + 48, fieldW, 18);
        routeNameField.setMaxStringLength(32);
        routeNameField.setFocused(true);
        routeNameField.setText(prevName);

        mapKeyField = new GuiTextField(1, fontRendererObj, fieldX, top + 84, fieldW, 18);
        mapKeyField.setMaxStringLength(32);
        mapKeyField.setFocused(false);
        mapKeyField.setText(prevMap);

        int halfW = (fieldW - 6) / 2;
        saveButton = new GuiButton(10, fieldX, top + 114, fieldW, 20, "");
        placeFeetButton = new GuiButton(11, fieldX, top + 138, halfW, 20, EnumChatFormatting.AQUA + "Place at Feet");
        undoButton = new GuiButton(12, fieldX + halfW + 6, top + 138, fieldW - halfW - 6, 20,
                EnumChatFormatting.YELLOW + "Undo");
        clearButton = new GuiButton(13, fieldX, top + 162, halfW, 20, EnumChatFormatting.RED + "Clear Draft");
        stopEditButton = new GuiButton(14, fieldX + halfW + 6, top + 162, fieldW - halfW - 6, 20, "");
        backButton = new GuiButton(15, fieldX, top + 186, fieldW, 20, EnumChatFormatting.GRAY + "Back");

        buttonList.add(saveButton);
        buttonList.add(placeFeetButton);
        buttonList.add(undoButton);
        buttonList.add(clearButton);
        buttonList.add(stopEditButton);
        buttonList.add(backButton);
        refreshDynamicButtons();
    }

    private void refreshDynamicButtons() {
        int count = ChestRouteManager.getDraftSize();
        if (saveButton != null) {
            saveButton.enabled = count >= 2;
            saveButton.displayString = count >= 2
                    ? EnumChatFormatting.GREEN + "Save Route (" + count + " checkpoints)"
                    : EnumChatFormatting.GRAY + "Save Route (need 2+ checkpoints)";
        }
        if (placeFeetButton != null) {
            placeFeetButton.enabled = ChestRouteManager.isEditMode();
        }
        if (undoButton != null) {
            undoButton.enabled = count > 0;
        }
        if (clearButton != null) {
            clearButton.enabled = count > 0;
        }
        if (stopEditButton != null) {
            stopEditButton.displayString = ChestRouteManager.isEditMode()
                    ? EnumChatFormatting.RED + "Stop Editing"
                    : EnumChatFormatting.GREEN + "Resume Editing";
        }
    }

    @Override
    public void onGuiClosed() {
        Keyboard.enableRepeatEvents(false);
    }

    @Override
    public void updateScreen() {
        if (routeNameField != null) {
            routeNameField.updateCursorCounter();
        }
        if (mapKeyField != null) {
            mapKeyField.updateCursorCounter();
        }
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) throws java.io.IOException {
        if (keyCode == Keyboard.KEY_TAB) {
            boolean routeFocused = routeNameField != null && routeNameField.isFocused();
            if (routeNameField != null) {
                routeNameField.setFocused(!routeFocused);
            }
            if (mapKeyField != null) {
                mapKeyField.setFocused(routeFocused);
            }
            return;
        }
        if (keyCode == Keyboard.KEY_RETURN || keyCode == Keyboard.KEY_NUMPADENTER) {
            attemptSave();
            return;
        }
        if (keyCode == Keyboard.KEY_ESCAPE) {
            goBack();
            return;
        }
        if (routeNameField != null && routeNameField.isFocused() && isAllowedChar(typedChar, keyCode)) {
            if (routeNameField.textboxKeyTyped(typedChar, keyCode)) {
                errorMessage = null;
                return;
            }
        }
        if (mapKeyField != null && mapKeyField.isFocused() && isAllowedChar(typedChar, keyCode)) {
            if (mapKeyField.textboxKeyTyped(typedChar, keyCode)) {
                errorMessage = null;
                return;
            }
        }
        super.keyTyped(typedChar, keyCode);
    }

    private static boolean isAllowedChar(char typedChar, int keyCode) {
        if (keyCode == Keyboard.KEY_BACK || keyCode == Keyboard.KEY_DELETE
                || keyCode == Keyboard.KEY_LEFT || keyCode == Keyboard.KEY_RIGHT
                || keyCode == Keyboard.KEY_HOME || keyCode == Keyboard.KEY_END
                || Character.isISOControl(typedChar)) {
            return true;
        }
        return Character.isLetterOrDigit(typedChar) || typedChar == '_' || typedChar == '-' || typedChar == ' ';
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) throws java.io.IOException {
        super.mouseClicked(mouseX, mouseY, mouseButton);
        if (routeNameField != null) {
            routeNameField.mouseClicked(mouseX, mouseY, mouseButton);
        }
        if (mapKeyField != null) {
            mapKeyField.mouseClicked(mouseX, mouseY, mouseButton);
        }
    }

    @Override
    public void actionPerformed(GuiButton button) {
        if (button == null) {
            return;
        }
        switch (button.id) {
            case 10:
                attemptSave();
                break;
            case 11: {
                String msg = ChestRouteManager.addDraftCheckpointAtFeet(mc);
                if (msg != null) {
                    Main.sendMessage(Main.CHAT_PREFIX + EnumChatFormatting.GREEN + msg);
                }
                refreshDynamicButtons();
                break;
            }
            case 12: {
                String err = ChestRouteManager.undoDraft();
                if (err != null) {
                    errorMessage = err;
                } else {
                    errorMessage = null;
                    Main.sendMessage(Main.CHAT_PREFIX + EnumChatFormatting.GREEN + "Undid last draft edit.");
                }
                refreshDynamicButtons();
                break;
            }
            case 13:
                ChestRouteManager.clearDraft();
                errorMessage = null;
                Main.sendMessage(Main.CHAT_PREFIX + EnumChatFormatting.GRAY + "Draft cleared.");
                refreshDynamicButtons();
                break;
            case 14:
                ChestRouteManager.setEditMode(!ChestRouteManager.isEditMode());
                refreshDynamicButtons();
                break;
            case 15:
                goBack();
                break;
            default:
                break;
        }
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();
        int cx = width / 2;
        int cy = height / 2;
        int left = cx - BOX_W / 2;
        int top = cy - BOX_H / 2;
        int right = left + BOX_W;
        int bottom = top + BOX_H + 10;

        Gui.drawRect(left, top, right, bottom, 0xCC000000);
        Gui.drawRect(left, top, right, top + 1, 0xFF4CAF50);
        Gui.drawRect(left, bottom - 1, right, bottom, 0xFF4CAF50);
        Gui.drawRect(left, top, left + 1, bottom, 0xFF4CAF50);
        Gui.drawRect(right - 1, top, right, bottom, 0xFF4CAF50);

        GuiHeader.drawTitleCenteredAtWithShadow(fontRendererObj,
                EnumChatFormatting.GOLD + "" + EnumChatFormatting.BOLD + "Chest Route Editor",
                cx, top + 10, 0xFFFFFF);
        String editingName = ChestRouteManager.getEditingSourcePathName();
        String subPrefix = editingName != null
                ? EnumChatFormatting.YELLOW + "Editing \"" + editingName + "\"" + EnumChatFormatting.DARK_GRAY + " | "
                + EnumChatFormatting.WHITE + ChestRouteManager.getDraftSize() + EnumChatFormatting.GRAY + " pts"
                : EnumChatFormatting.GRAY + "Draft checkpoints: " + EnumChatFormatting.WHITE + ChestRouteManager.getDraftSize();
        GuiHeader.drawTitleCenteredAtWithShadow(fontRendererObj,
                subPrefix
                        + (ChestRouteManager.isEditMode()
                        ? EnumChatFormatting.GREEN + " (Edit ON)"
                        : EnumChatFormatting.RED + " (Edit OFF)"),
                cx, top + 22, 0xCCCCCC);

        int fieldX = left + 14;
        fontRendererObj.drawString(EnumChatFormatting.GRAY + "Route Name", fieldX, top + 37, 0xAAAAAA);
        fontRendererObj.drawString(EnumChatFormatting.GRAY + "Map Key", fieldX, top + 73, 0xAAAAAA);

        if (routeNameField != null) {
            routeNameField.drawTextBox();
        }
        if (mapKeyField != null) {
            mapKeyField.drawTextBox();
        }
        if (errorMessage != null && !errorMessage.isEmpty()) {
            GuiHeader.drawTitleCenteredAtWithShadow(fontRendererObj,
                    EnumChatFormatting.RED + errorMessage,
                    cx, top + 104, 0xFF5555);
        }
        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    private void attemptSave() {
        String name = routeNameField == null ? "" : routeNameField.getText().trim();
        String map = mapKeyField == null ? "" : mapKeyField.getText().trim();
        String fallbackMap = ChestRouteManager.getEditingSourceMapKey();
        String err = ChestRouteManager.saveDraft(map.isEmpty() ? null : map, name);
        if (err != null) {
            errorMessage = err;
            return;
        }
        String mapSlug;
        if (!map.isEmpty()) {
            mapSlug = HypixelScoreboardMapResolver.slugify(map);
        } else {
            mapSlug = fallbackMap != null && !fallbackMap.isEmpty()
                    ? fallbackMap
                    : ChestRouteManager.resolveCurrentMapKeyOrSavedMatch(mc);
        }
        String routeSlug = HypixelScoreboardMapResolver.slugify(name);
        Main.sendMessage(Main.CHAT_PREFIX + EnumChatFormatting.GREEN + "Saved route \""
                + EnumChatFormatting.WHITE + routeSlug + EnumChatFormatting.GREEN + "\" on map \""
                + EnumChatFormatting.WHITE + (mapSlug == null ? "?" : mapSlug) + EnumChatFormatting.GREEN + "\".");
        goBack();
    }

    private void goBack() {
        if (mc != null) {
            mc.displayGuiScreen(parent);
        }
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }

    @Override
    public boolean shouldBlockGomodMenuMovementAndDragLook() {
        return GomodMenuKeyboardCaptureGuards.anyTextFieldFocused(routeNameField, mapKeyField);
    }
}
