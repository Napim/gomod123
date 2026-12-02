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
 * Modal prompt for renaming a saved chest route while preserving its palette color order.
 */
public class ChestRouteRenameGUI extends GuiScreen implements GomodMenuKeyboardCaptureGuard {

    private static final int BOX_W = 248;
    private static final int BOX_H = 126;

    private final GuiScreen parent;
    private final String mapKey;
    private final String currentPathName;
    private GuiTextField nameField;
    private GuiButton renameButton;
    private GuiButton cancelButton;
    private String errorMessage;

    public ChestRouteRenameGUI(GuiScreen parent, String mapKey, String currentPathName) {
        this.parent = parent;
        this.mapKey = mapKey;
        this.currentPathName = currentPathName == null ? "" : currentPathName;
    }

    @Override
    public void initGui() {
        buttonList.clear();
        Keyboard.enableRepeatEvents(true);
        int cx = width / 2;
        int cy = height / 2;
        nameField = new GuiTextField(0, fontRendererObj, cx - 102, cy - 12, 204, 20);
        nameField.setMaxStringLength(32);
        nameField.setFocused(true);
        nameField.setText(currentPathName);
        nameField.setCursorPositionEnd();

        renameButton = new GuiButton(1, cx - 102, cy + 28, 99, 20, EnumChatFormatting.GREEN + "Rename");
        cancelButton = new GuiButton(2, cx + 3, cy + 28, 99, 20, EnumChatFormatting.GRAY + "Cancel");
        buttonList.add(renameButton);
        buttonList.add(cancelButton);
    }

    @Override
    public void onGuiClosed() {
        Keyboard.enableRepeatEvents(false);
    }

    @Override
    public void updateScreen() {
        if (nameField != null) {
            nameField.updateCursorCounter();
        }
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) throws java.io.IOException {
        if (keyCode == Keyboard.KEY_RETURN || keyCode == Keyboard.KEY_NUMPADENTER) {
            submitRename();
            return;
        }
        if (keyCode == Keyboard.KEY_ESCAPE) {
            goBack();
            return;
        }
        if (nameField != null && isAllowedRouteChar(typedChar, keyCode) && nameField.textboxKeyTyped(typedChar, keyCode)) {
            errorMessage = null;
            return;
        }
        super.keyTyped(typedChar, keyCode);
    }

    private static boolean isAllowedRouteChar(char typedChar, int keyCode) {
        if (keyCode == Keyboard.KEY_BACK || keyCode == Keyboard.KEY_DELETE
                || keyCode == Keyboard.KEY_LEFT || keyCode == Keyboard.KEY_RIGHT
                || keyCode == Keyboard.KEY_HOME || keyCode == Keyboard.KEY_END) {
            return true;
        }
        if (Character.isISOControl(typedChar)) {
            return true;
        }
        return Character.isLetterOrDigit(typedChar) || typedChar == '_' || typedChar == '-' || typedChar == ' ';
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) throws java.io.IOException {
        super.mouseClicked(mouseX, mouseY, mouseButton);
        if (nameField != null) {
            nameField.mouseClicked(mouseX, mouseY, mouseButton);
        }
    }

    @Override
    public void actionPerformed(GuiButton button) {
        if (button == null) {
            return;
        }
        if (button.id == 1) {
            submitRename();
        } else if (button.id == 2) {
            goBack();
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
        int bottom = top + BOX_H;

        Gui.drawRect(left, top, right, bottom, 0xCC000000);
        Gui.drawRect(left, top, right, top + 1, 0xFF33B5E5);
        Gui.drawRect(left, bottom - 1, right, bottom, 0xFF33B5E5);
        Gui.drawRect(left, top, left + 1, bottom, 0xFF33B5E5);
        Gui.drawRect(right - 1, top, right, bottom, 0xFF33B5E5);

        GuiHeader.drawTitleCenteredAtWithShadow(fontRendererObj,
                EnumChatFormatting.AQUA + "" + EnumChatFormatting.BOLD + "Rename Route",
                cx, top + 10, 0xFFFFFF);
        GuiHeader.drawTitleCenteredAtWithShadow(fontRendererObj,
                EnumChatFormatting.GRAY + "Current: " + EnumChatFormatting.WHITE + currentPathName,
                cx, top + 24, 0xCCCCCC);

        if (nameField != null) {
            nameField.drawTextBox();
        }
        if (errorMessage != null && !errorMessage.isEmpty()) {
            GuiHeader.drawTitleCenteredAtWithShadow(fontRendererObj,
                    EnumChatFormatting.RED + errorMessage,
                    cx, cy + 12, 0xFF5555);
        }
        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    private void submitRename() {
        String raw = nameField == null ? "" : nameField.getText().trim();
        if (raw.isEmpty()) {
            errorMessage = "Enter a route name.";
            return;
        }
        String err = ChestRouteManager.renameSavedPath(mapKey, currentPathName, raw);
        if (err != null) {
            errorMessage = err;
            return;
        }
        String newSlug = HypixelScoreboardMapResolver.slugify(raw);
        if (!newSlug.equals(currentPathName)) {
            Main.sendMessage(Main.CHAT_PREFIX + EnumChatFormatting.GREEN + "Renamed \"" + currentPathName
                    + "\" to \"" + newSlug + "\".");
        }
        goBack();
    }

    private void goBack() {
        Minecraft mc = Minecraft.getMinecraft();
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
        return GomodMenuKeyboardCaptureGuards.anyTextFieldFocused(nameField);
    }
}
