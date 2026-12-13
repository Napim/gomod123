package me.napim.gomod.gui;

import me.napim.gomod.features.ConfigManager;
import me.napim.gomod.features.SpectatorHotbar;
import me.napim.gomod.features.SpectatorHotbar.Control;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumChatFormatting;

final class SpectatorHotbarSettingsGUI extends HotbarItemsSettingsGUI<Control> {
    private static final Control[] CONTROLS = Control.values();
    private static final int BUTTON_HEIGHT = 20;
    private static final int BUTTON_WIDTH = 220;
    private static final int TOGGLE_HOTBAR = 1;
    private static final int FIRST_ITEM_TOGGLE = 10;

    private final GuiScreen parent;
    private final GuiButton[] itemButtons = new GuiButton[CONTROLS.length];
    private GuiButton hotbarButton;
    private ItemStack[] reservedPreview;

    SpectatorHotbarSettingsGUI(GuiScreen parent) {
        this.parent = parent;
    }

    @Override
    public void initGui() {
        reservedPreview = SpectatorHotbar.copyReservedPreview(mc);
        int centerX = width / 2;
        int panelWidth = Math.min(BUTTON_WIDTH, width - 18);
        int buttonX = centerX - panelWidth / 2;
        int backY = GuiHeader.backButtonY(height, BUTTON_HEIGHT);
        int top = GuiHeader.standardContentTopAfterTitle(fontRendererObj);
        int hotbarSpacing = 21;
        int available = backY - 8 - top - BUTTON_HEIGHT - hotbarSpacing - HOTBAR_HEIGHT;
        int row = Math.max(BUTTON_HEIGHT, Math.min(27, available / CONTROLS.length));
        int y = top + Math.max(0, (available - row * CONTROLS.length) / 2);

        buttonList.clear();
        hotbarButton = new GuiButton(TOGGLE_HOTBAR, buttonX, y, panelWidth, BUTTON_HEIGHT, "");
        buttonList.add(hotbarButton);
        for (int i = 0; i < CONTROLS.length; i++) {
            y += row;
            itemButtons[i] = new GuiButton(FIRST_ITEM_TOGGLE + i, buttonX, y, panelWidth, BUTTON_HEIGHT, "");
            buttonList.add(itemButtons[i]);
        }
        positionHotbar(centerX, y + BUTTON_HEIGHT + hotbarSpacing);
        buttonList.add(new GuiButton(0, buttonX, backY, panelWidth, BUTTON_HEIGHT, EnumChatFormatting.GRAY + "Back"));
        refreshButtons();
    }

    private void refreshButtons() {
        hotbarButton.displayString = toggleText("Show gomod123 items", ConfigManager.isSpectatorHotbarEnabled());
        SpectatorHotbar.Layout layout = ConfigManager.getSpectatorHotbarLayout();
        for (int i = 0; i < CONTROLS.length; i++) {
            itemButtons[i].displayString = toggleText(CONTROLS[i].label, layout.isEnabled(CONTROLS[i]));
        }
    }

    private static String toggleText(String label, boolean enabled) {
        return EnumChatFormatting.WHITE + label + ": "
                + (enabled ? EnumChatFormatting.GREEN + "ON" : EnumChatFormatting.RED + "OFF");
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();
        GuiHeader.drawTopLeft(this);
        GuiHeader.drawTitleCenteredWithShadow(fontRendererObj, EnumChatFormatting.GOLD + "Spectator hotbar",
                width, GuiHeader.STANDARD_TITLE_Y, 0xFFFFFF);
        super.drawScreen(mouseX, mouseY, partialTicks);
        drawHotbarPicker(mouseX, mouseY);
        drawHotbarTooltip(mouseX, mouseY);
    }

    @Override
    protected boolean isReservedSlot(int slot) {
        return SpectatorHotbar.isReservedSlot(slot);
    }

    @Override
    protected ItemStack reservedIcon(int slot) {
        return reservedPreview[slot - 1];
    }

    @Override
    protected String reservedLabel(int slot) {
        ItemStack stack = reservedIcon(slot);
        if (stack != null) return stack.getDisplayName();
        return EnumChatFormatting.GRAY + "Slot " + slot + " \u00b7 Reserved by Hypixel";
    }

    @Override
    protected Control itemAtSlot(int slot) {
        return ConfigManager.getSpectatorHotbarLayout().itemAt(slot);
    }

    @Override
    protected int getSlot(Control item) {
        return ConfigManager.getSpectatorHotbarLayout().slotOf(item);
    }

    @Override
    protected boolean isItemEnabled(Control item) {
        return ConfigManager.getSpectatorHotbarLayout().isEnabled(item);
    }

    @Override
    protected ItemStack getItemIcon(Control item) {
        return item.icon();
    }

    @Override
    protected String getItemLabel(Control item) {
        return item.label;
    }

    @Override
    protected void moveItem(Control item, int slot) {
        ConfigManager.moveSpectatorHotbarControl(item, slot);
    }

    @Override
    public void actionPerformed(GuiButton button) {
        if (button.id == 0) {
            mc.displayGuiScreen(parent);
            return;
        }
        if (button.id == TOGGLE_HOTBAR) {
            ConfigManager.setSpectatorHotbarEnabled(!ConfigManager.isSpectatorHotbarEnabled());
        } else {
            ConfigManager.toggleSpectatorHotbarControl(CONTROLS[button.id - FIRST_ITEM_TOGGLE]);
        }
        refreshButtons();
    }

    @Override
    protected void keyTyped(char character, int key) {
        if (key == 1) mc.displayGuiScreen(parent);
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }
}
