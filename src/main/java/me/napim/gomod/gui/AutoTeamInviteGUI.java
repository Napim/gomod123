package me.napim.gomod.gui;

import me.napim.gomod.features.ConfigManager;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.util.EnumChatFormatting;
import org.lwjgl.input.Keyboard;

import java.io.IOException;
import java.util.List;

public final class AutoTeamInviteGUI extends GuiScreen implements GomodMenuKeyboardCaptureGuard {
    private static final int BUTTON_HEIGHT = 20;
    private static final int ROW_HEIGHT = 20;
    private static final int HEAD_SIZE = 12;
    private static final int ROW_PADDING = 6;
    private static final String REMOVE_LABEL = "Remove";
    private static final int MASTER_TOGGLE_Y = 50;
    private static final int ACCEPT_EVERYONE_Y = 74;
    private static final int INPUT_Y = 98;
    private static final int LIST_TOP = 139;

    private final GuiScreen parent;
    private final GuiSmoothScroll scroll = new GuiSmoothScroll().setWheelTuning(ROW_HEIGHT * 2, ROW_HEIGHT * 6, 4);
    private GuiTextField playerName;
    private int left;
    private int right;
    private int listBottom;
    private String feedback = "";

    public AutoTeamInviteGUI(GuiScreen parent) {
        this.parent = parent;
    }

    @Override
    public void initGui() {
        int panelWidth = Math.min(228, width - 16);
        left = (width - panelWidth) / 2;
        right = left + panelWidth;
        listBottom = GuiHeader.contentBottomAboveBackBar(height, BUTTON_HEIGHT, 8);
        String pendingName = playerName == null ? "" : playerName.getText();
        playerName = new GuiTextField(3, fontRendererObj, left, INPUT_Y, panelWidth - 57, BUTTON_HEIGHT);
        playerName.setMaxStringLength(64);
        playerName.setText(pendingName);
        buttonList.clear();
        buttonList.add(new GuiButton(1, right - 64, MASTER_TOGGLE_Y, 64, BUTTON_HEIGHT,
                toggleLabel(ConfigManager.isAutoTeamInviteEnabled())));
        buttonList.add(new GuiButton(2, right - 52, INPUT_Y, 52, BUTTON_HEIGHT, "Add"));
        buttonList.add(new GuiButton(3, right - 64, ACCEPT_EVERYONE_Y, 64, BUTTON_HEIGHT,
                toggleLabel(ConfigManager.isAutoTeamInviteAcceptEveryone())));
        buttonList.add(new GuiButton(0, left, GuiHeader.backButtonY(height, BUTTON_HEIGHT), panelWidth,
                BUTTON_HEIGHT, EnumChatFormatting.GRAY + "Back"));
        Keyboard.enableRepeatEvents(true);
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();
        GuiHeader.drawTopLeft(this);
        GuiHeader.drawTitleCenteredWithShadow(fontRendererObj, EnumChatFormatting.GREEN + "Auto Team Accept",
                width, GuiHeader.STANDARD_TITLE_Y, 0xFFFFFF);
        drawCenteredString(fontRendererObj, "Hypixel Blitz Teams", width / 2, 36, 0xAAAAAA);
        drawString(fontRendererObj, "Auto-accept invites", left, MASTER_TOGGLE_Y + 6, 0xFFFFFF);
        drawString(fontRendererObj, "Accept from everyone", left, ACCEPT_EVERYONE_Y + 6, 0xFFFFFF);
        playerName.drawTextBox();
        if (playerName.getText().isEmpty() && !playerName.isFocused()) {
            drawString(fontRendererObj, "Minecraft username", left + 4, INPUT_Y + 6, 0xAAAAAA);
        }
        String listLabel = ConfigManager.isAutoTeamInviteAcceptEveryone()
                ? "Selected players (list inactive)" : "Selected players";
        drawString(fontRendererObj, feedback.isEmpty() ? listLabel : feedback, left, LIST_TOP - 14, 0xFFFFFF);

        List<String> players = ConfigManager.getAutoTeamInvitePlayers();
        updateListBounds(players.size());
        scroll.tick();
        if (players.isEmpty()) {
            drawCenteredString(fontRendererObj, "No players selected", (left + right) / 2, LIST_TOP + 6, 0xAAAAAA);
        } else {
            drawPlayerRows(players, mouseX, mouseY);
        }
        scroll.drawScrollbarAt(right - 4, mouseY);
        super.drawScreen(mouseX, mouseY, partialTicks);
        GomodSearchHighlight.draw(buttonList, AutoTeamInviteGUI.class);
    }

    private void drawPlayerRows(List<String> players, int mouseX, int mouseY) {
        int rowRight = right - 8;
        int removeX = removeButtonX();
        int hoveredRow = hoveredPlayerRow(mouseY);
        int offset = scroll.getOffset();
        SocialDraw.enableScissor(left, LIST_TOP, rowRight, listBottom);
        try {
            for (int i = offset / ROW_HEIGHT; i < players.size(); i++) {
                int y = LIST_TOP + i * ROW_HEIGHT - offset;
                if (y >= listBottom) {
                    break;
                }
                String name = players.get(i);
                boolean rowHovered = i == hoveredRow && mouseX >= left && mouseX < rowRight;
                boolean removeHovered = rowHovered && mouseX >= removeX;
                drawRect(left, y, rowRight, y + ROW_HEIGHT - 1, rowHovered ? 0x66333333 : 0x48000000);

                int headX = left + ROW_PADDING;
                int headY = y + (ROW_HEIGHT - HEAD_SIZE) / 2;
                drawRect(headX - 1, headY - 1, headX + HEAD_SIZE + 1, headY + HEAD_SIZE + 1, 0xFF343434);
                PlayerHeadTextureUtil.drawMinotarAvatar(name, headX, headY, HEAD_SIZE);
                int textY = y + (ROW_HEIGHT - fontRendererObj.FONT_HEIGHT) / 2;
                drawString(fontRendererObj, name, headX + HEAD_SIZE + ROW_PADDING, textY, 0xFFFFFF);

                if (removeHovered) {
                    drawRect(removeX, y + 2, rowRight - 2, y + ROW_HEIGHT - 3, 0x66A63333);
                }
                drawString(fontRendererObj, REMOVE_LABEL, removeX + ROW_PADDING, textY,
                        removeHovered ? 0xFFBBBB : 0xAAAAAA);
            }
        } finally {
            SocialDraw.disableScissor();
        }
    }

    private int removeButtonX() {
        return right - 8 - fontRendererObj.getStringWidth(REMOVE_LABEL) - ROW_PADDING * 2;
    }

    private int hoveredPlayerRow(int mouseY) {
        if (mouseY < LIST_TOP || mouseY >= listBottom) {
            return -1;
        }
        return (mouseY - LIST_TOP + scroll.getOffset()) / ROW_HEIGHT;
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        if (button.id == 0) {
            mc.displayGuiScreen(parent);
        } else if (button.id == 1) {
            ConfigManager.setAutoTeamInviteEnabled(!ConfigManager.isAutoTeamInviteEnabled());
            button.displayString = toggleLabel(ConfigManager.isAutoTeamInviteEnabled());
        } else if (button.id == 2) {
            addPlayer();
        } else if (button.id == 3) {
            ConfigManager.setAutoTeamInviteAcceptEveryone(!ConfigManager.isAutoTeamInviteAcceptEveryone());
            button.displayString = toggleLabel(ConfigManager.isAutoTeamInviteAcceptEveryone());
        }
    }

    private static String toggleLabel(boolean enabled) {
        return enabled ? EnumChatFormatting.GREEN + "On" : EnumChatFormatting.RED + "Off";
    }

    private void updateListBounds(int playerCount) {
        scroll.updateBounds(LIST_TOP, LIST_TOP + playerCount * ROW_HEIGHT, LIST_TOP, listBottom);
    }

    private void addPlayer() {
        String name = playerName.getText().trim();
        playerName.setFocused(true);
        if (ConfigManager.addAutoTeamInvitePlayer(name)) {
            playerName.setText("");
            feedback = "";
            updateListBounds(ConfigManager.getAutoTeamInvitePlayers().size());
            scroll.setOffsetClamped(scroll.getMaxScroll());
        } else {
            feedback = EnumChatFormatting.RED + "Enter a valid, new Minecraft username.";
        }
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) throws IOException {
        if (keyCode == Keyboard.KEY_ESCAPE) {
            mc.displayGuiScreen(parent);
        } else if (playerName.isFocused() && (keyCode == Keyboard.KEY_RETURN || keyCode == Keyboard.KEY_NUMPADENTER)) {
            addPlayer();
        } else if (playerName.textboxKeyTyped(typedChar, keyCode)) {
            feedback = "";
        } else {
            super.keyTyped(typedChar, keyCode);
        }
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) throws IOException {
        playerName.mouseClicked(mouseX, mouseY, mouseButton);
        if (scroll.mouseClicked(mouseX, mouseY, mouseButton)) {
            return;
        }
        int row = hoveredPlayerRow(mouseY);
        if (mouseButton == 0 && mouseX >= removeButtonX() && mouseX < right - 8 && row >= 0) {
            List<String> players = ConfigManager.getAutoTeamInvitePlayers();
            if (row < players.size()) {
                ConfigManager.removeAutoTeamInvitePlayer(players.get(row));
                feedback = "";
                updateListBounds(players.size() - 1);
                return;
            }
        }
        super.mouseClicked(mouseX, mouseY, mouseButton);
    }

    @Override
    public void handleMouseInput() throws IOException {
        super.handleMouseInput();
        scroll.handleMouseWheel();
    }

    @Override
    protected void mouseReleased(int mouseX, int mouseY, int state) {
        scroll.mouseReleased(state);
        super.mouseReleased(mouseX, mouseY, state);
    }

    @Override
    public void updateScreen() {
        playerName.updateCursorCounter();
    }

    @Override
    public void onGuiClosed() {
        Keyboard.enableRepeatEvents(false);
        scroll.cancelInteraction();
    }

    @Override
    public boolean shouldBlockGomodMenuMovementAndDragLook() {
        return playerName != null && playerName.isFocused();
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }
}
