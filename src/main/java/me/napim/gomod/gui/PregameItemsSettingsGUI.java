package me.napim.gomod.gui;

import me.napim.gomod.features.BlitzPregamePlayerToggle;
import me.napim.gomod.features.ConfigManager;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.init.Items;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumChatFormatting;

import java.util.Collections;

/**
 * Miscellaneous -> Pre-game tools: toggles and an interactive 9-slot hotbar
 * preview (drag-and-drop or click-to-place across slots 3-8; slots 1, 2, 9 reserved).
 */
public class PregameItemsSettingsGUI extends HotbarItemsSettingsGUI<PregameItemsSettingsGUI.PregameItem> {

    enum PregameItem {
        VISIBILITY("Player visibility button", new ItemStack(Items.dye, 1, 10)),
        QSTATUS("Queue status button", BlitzPregamePlayerToggle.createQueueStatusIcon(false)),
        REQUEUE("Requeue button", new ItemStack(Items.paper, 1, 0)),
        STATUS("Status changer button", null);

        private static final ItemStack QSTATUS_TEAMS_ICON = BlitzPregamePlayerToggle.createQueueStatusIcon(true);

        final String label;
        final ItemStack icon;

        PregameItem(String label, ItemStack icon) {
            this.label = label;
            this.icon = icon;
        }

        ItemStack getDisplayIcon(net.minecraft.client.Minecraft mc) {
            if (this == QSTATUS && BlitzPregamePlayerToggle.isTeamsPregame(mc)) {
                return QSTATUS_TEAMS_ICON;
            }
            if (this == STATUS) {
                return BlitzPregamePlayerToggle.createStatusIcon(
                        BlitzPregamePlayerToggle.getCurrentHypixelStatus());
            }
            return icon;
        }

        boolean isEnabled() {
            switch (this) {
                case VISIBILITY: return ConfigManager.isBlitzPregamePlayerToggleEnabled();
                case QSTATUS: return ConfigManager.isBlitzPregameQueueStatusItemEnabled();
                case REQUEUE: return ConfigManager.isBlitzPregameRequeueItemEnabled();
                case STATUS: return ConfigManager.isBlitzPregameStatusItemEnabled();
            }
            return false;
        }

        int getSlot() {
            switch (this) {
                case VISIBILITY: return ConfigManager.getBlitzPregamePlayerToggleSlot();
                case QSTATUS: return ConfigManager.getBlitzPregameQueueStatusSlot();
                case REQUEUE: return ConfigManager.getBlitzPregameRequeueSlot();
                case STATUS: return ConfigManager.getBlitzPregameStatusSlot();
            }
            return 3;
        }

        void setSlot(int slot) {
            switch (this) {
                case VISIBILITY:
                    ConfigManager.setBlitzPregamePlayerToggleSlot(slot);
                    break;
                case QSTATUS:
                    ConfigManager.setBlitzPregameQueueStatusSlot(slot);
                    break;
                case REQUEUE:
                    ConfigManager.setBlitzPregameRequeueSlot(slot);
                    break;
                case STATUS:
                    ConfigManager.setBlitzPregameStatusSlot(slot);
                    break;
            }
            BlitzPregamePlayerToggle.onModuleSettingChanged();
        }
    }

    private static final int BUTTON_WIDTH = 220;
    private static final int BUTTON_HEIGHT = 20;
    private static final int GAP = 8;

    private static final ItemStack RESERVED_SLOT_1_ICON = new ItemStack(Items.bow, 1, 0);
    private static final ItemStack RESERVED_SLOT_2_ICON = new ItemStack(Items.golden_sword, 1, 0);
    private static final ItemStack RESERVED_SLOT_9_ICON = new ItemStack(Items.bed, 1, 0);

    private final GuiScreen parent;
    private GuiButton playerVisibilityButton;
    private GuiButton queueStatusButton;
    private GuiButton requeueButton;
    private GuiButton statusButton;
    private GuiButton backButton;

    public PregameItemsSettingsGUI(GuiScreen parent) {
        this.parent = parent;
    }

    @Override
    public void initGui() {
        super.initGui();
        ScaledResolution sr = new ScaledResolution(mc);
        int cx = sr.getScaledWidth() / 2;
        int sh = sr.getScaledHeight();
        int backY = GuiHeader.backButtonY(sh, BUTTON_HEIGHT);
        int contentTop = GuiHeader.standardContentTopAfterSubtitle(fontRendererObj) + 6;
        int contentBottom = backY - 12;

        int togglesHeight = 4 * BUTTON_HEIGHT + 3 * GAP;
        int hotbarSectionHeight = 16 + HOTBAR_HEIGHT;
        int sectionGap = 18;
        int totalHeight = togglesHeight + sectionGap + hotbarSectionHeight;
        int y = contentTop + Math.max(0, (contentBottom - contentTop - totalHeight) / 2);

        playerVisibilityButton = new GuiButton(1, cx - BUTTON_WIDTH / 2, y, BUTTON_WIDTH, BUTTON_HEIGHT,
                getPlayerVisibilityText());
        y += BUTTON_HEIGHT + GAP;

        queueStatusButton = new GuiButton(2, cx - BUTTON_WIDTH / 2, y, BUTTON_WIDTH, BUTTON_HEIGHT,
                getQueueStatusText());
        y += BUTTON_HEIGHT + GAP;

        requeueButton = new GuiButton(3, cx - BUTTON_WIDTH / 2, y, BUTTON_WIDTH, BUTTON_HEIGHT,
                getRequeueText());
        y += BUTTON_HEIGHT + GAP;

        statusButton = new GuiButton(4, cx - BUTTON_WIDTH / 2, y, BUTTON_WIDTH, BUTTON_HEIGHT,
                getStatusText());
        y += BUTTON_HEIGHT + sectionGap;

        positionHotbar(cx, y + 14);

        backButton = new GuiButton(0, cx - BUTTON_WIDTH / 2, backY, BUTTON_WIDTH, BUTTON_HEIGHT,
                EnumChatFormatting.GRAY + "Back");

        buttonList.clear();
        buttonList.add(playerVisibilityButton);
        buttonList.add(queueStatusButton);
        buttonList.add(requeueButton);
        buttonList.add(statusButton);
        buttonList.add(backButton);
    }

    private String getPlayerVisibilityText() {
        return toggleText("Player visibility button", ConfigManager.isBlitzPregamePlayerToggleEnabled());
    }

    private String getQueueStatusText() {
        return toggleText("Queue status button", ConfigManager.isBlitzPregameQueueStatusItemEnabled());
    }

    private String getRequeueText() {
        return toggleText("Requeue button", ConfigManager.isBlitzPregameRequeueItemEnabled());
    }

    private String getStatusText() {
        return toggleText("Status changer button", ConfigManager.isBlitzPregameStatusItemEnabled());
    }

    private String toggleText(String label, boolean enabled) {
        return EnumChatFormatting.WHITE + label + ": "
                + (enabled ? EnumChatFormatting.GREEN + "ON" : EnumChatFormatting.RED + "OFF");
    }

    @Override
    protected boolean isReservedSlot(int slot) {
        return slot < ConfigManager.BLITZ_PREGAME_MIN_SLOT || slot > ConfigManager.BLITZ_PREGAME_MAX_SLOT;
    }

    @Override
    protected ItemStack reservedIcon(int slot) {
        if (slot == 1) return RESERVED_SLOT_1_ICON;
        if (slot == 2) return RESERVED_SLOT_2_ICON;
        return RESERVED_SLOT_9_ICON;
    }

    @Override
    protected String reservedLabel(int slot) {
        String rightClick = EnumChatFormatting.GRAY + " (Right Click)";
        if (slot == 1) return EnumChatFormatting.GREEN + "Kit Selector" + rightClick;
        if (slot == 2) return EnumChatFormatting.GREEN + "Kit Effect Selector" + rightClick;
        return EnumChatFormatting.RED + "" + EnumChatFormatting.BOLD + "Return to Lobby"
                + EnumChatFormatting.RESET + rightClick;
    }

    @Override
    protected PregameItem itemAtSlot(int slot) {
        for (PregameItem item : PregameItem.values()) {
            if (item.getSlot() == slot) return item;
        }
        return null;
    }

    @Override
    protected int getSlot(PregameItem item) {
        return item.getSlot();
    }

    @Override
    protected boolean isItemEnabled(PregameItem item) {
        return item.isEnabled();
    }

    @Override
    protected ItemStack getItemIcon(PregameItem item) {
        return item.getDisplayIcon(mc);
    }

    @Override
    protected String getItemLabel(PregameItem item) {
        return item.label;
    }

    @Override
    protected void moveItem(PregameItem item, int slot) {
        item.setSlot(slot);
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();
        GuiHeader.drawTopLeft(this);
        ScaledResolution sr = new ScaledResolution(mc);

        String title = EnumChatFormatting.GOLD + "" + EnumChatFormatting.BOLD + "Pre-game tools" + EnumChatFormatting.RESET;
        GuiHeader.drawTitleCenteredWithShadow(fontRendererObj, title, sr.getScaledWidth(), GuiHeader.STANDARD_TITLE_Y, 0xFFFFFF);

        String subtitle = EnumChatFormatting.GRAY + "Configure your Blitz pre-game hotbar buttons:";
        GuiHeader.drawTitleCenteredWithShadow(fontRendererObj, subtitle, sr.getScaledWidth(), GuiHeader.STANDARD_SUBTITLE_Y, 0xFFFFFF);

        super.drawScreen(mouseX, mouseY, partialTicks);
        drawHotbarPicker(mouseX, mouseY);
        GomodSearchHighlight.draw(buttonList, PregameItemsSettingsGUI.class);
        drawHoverTooltip(mouseX, mouseY);
    }

    @Override
    public void actionPerformed(GuiButton button) {
        switch (button.id) {
            case 0:
                mc.displayGuiScreen(parent);
                break;
            case 1:
                ConfigManager.setBlitzPregamePlayerToggleEnabled(
                        !ConfigManager.isBlitzPregamePlayerToggleEnabled());
                BlitzPregamePlayerToggle.onModuleSettingChanged();
                playerVisibilityButton.displayString = getPlayerVisibilityText();
                break;
            case 2:
                ConfigManager.setBlitzPregameQueueStatusItemEnabled(
                        !ConfigManager.isBlitzPregameQueueStatusItemEnabled());
                BlitzPregamePlayerToggle.onModuleSettingChanged();
                queueStatusButton.displayString = getQueueStatusText();
                break;
            case 3:
                ConfigManager.setBlitzPregameRequeueItemEnabled(
                        !ConfigManager.isBlitzPregameRequeueItemEnabled());
                BlitzPregamePlayerToggle.onModuleSettingChanged();
                requeueButton.displayString = getRequeueText();
                break;
            case 4:
                ConfigManager.setBlitzPregameStatusItemEnabled(
                        !ConfigManager.isBlitzPregameStatusItemEnabled());
                BlitzPregamePlayerToggle.onModuleSettingChanged();
                statusButton.displayString = getStatusText();
                break;
        }
    }

    private void drawHoverTooltip(int mouseX, int mouseY) {
        if (isDraggingHotbarItem()) {
            return;
        }
        if (isMouseOver(playerVisibilityButton, mouseX, mouseY)) {
            drawHoveringText(Collections.singletonList(
                    EnumChatFormatting.GRAY + "Toggle players' visibility"
            ), mouseX, mouseY);
            return;
        }
        if (isMouseOver(queueStatusButton, mouseX, mouseY)) {
            drawHoveringText(Collections.singletonList(
                    EnumChatFormatting.GRAY + "Display queue status"
            ), mouseX, mouseY);
            return;
        }
        if (isMouseOver(requeueButton, mouseX, mouseY)) {
            drawHoveringText(Collections.singletonList(
                    EnumChatFormatting.GRAY + "Requeue a new blitz pre-game lobby"
            ), mouseX, mouseY);
            return;
        }
        if (isMouseOver(statusButton, mouseX, mouseY)) {
            drawHoveringText(Collections.singletonList(
                    EnumChatFormatting.GRAY + "Switch your Hypixel online status (/status)"
            ), mouseX, mouseY);
            return;
        }
        drawHotbarTooltip(mouseX, mouseY);
    }

    private boolean isMouseOver(GuiButton button, int mouseX, int mouseY) {
        return button != null && button.visible
                && mouseX >= button.xPosition && mouseX <= button.xPosition + button.width
                && mouseY >= button.yPosition && mouseY <= button.yPosition + button.height;
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }
}
