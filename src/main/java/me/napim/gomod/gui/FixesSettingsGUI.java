package me.napim.gomod.gui;

import me.napim.gomod.features.ConfigManager;
import me.napim.gomod.features.GomodFixes;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.util.EnumChatFormatting;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.BooleanSupplier;
import java.util.function.Consumer;

/** Settings for individual gameplay and rendering fixes. */
public class FixesSettingsGUI extends GuiScreen {
    private static final int PANEL_WIDTH = 400;
    private static final int CONTROL_WIDTH = 120;
    private static final int BUTTON_HEIGHT = 20;
    private static final int ROW_SPACING = 25;
    private static final int BACK_WIDTH = 200;

    private final GuiScreen parent;
    private final List<FixRow> rows = new ArrayList<>();
    private final GuiSmoothScroll scroll = new GuiSmoothScroll();
    private GuiButton backButton;
    private int labelX;
    private int controlX;
    private int firstRowY;

    public FixesSettingsGUI(GuiScreen parent) {
        this.parent = parent;
    }

    @Override
    public void initGui() {
        int panelWidth = Math.min(PANEL_WIDTH, width - 24);
        labelX = (width - panelWidth) / 2;
        controlX = labelX + panelWidth - CONTROL_WIDTH;
        buttonList.clear();
        rows.clear();
        scroll.cancelInteraction();

        addFix(1, "Hide TAB duplicate names", GomodFixes::isHypixelTabDupeHideEnabled, GomodFixes::setHypixelTabDupeHideEnabled,
                "Hides the extra TAB row when Hypixel lists", "the same player twice.");
        addFix(2, "Force-clean dead players", GomodFixes::isHypixelTabQuitGhostHideEnabled, GomodFixes::setHypixelTabQuitGhostHideEnabled,
                "Removes dead players and spectators Hypixel", "leaves on TAB and in games while you are alive.",
                "TAB victims stay on TAB when enabled.");
        addFix(3, "Nametags through chests", GomodFixes::isNametagThroughChestsEnabled, GomodFixes::setNametagThroughChestsEnabled,
                "Draws player and mob nametags after tile entities", "so chests do not hide them.");
        addFix(4, "Fix thunder render", GomodFixes::isThunderRenderFixEnabled, GomodFixes::setThunderRenderFixEnabled,
                "Draws lightning after entities so players", "stay visible through thunder flashes.");
        addFix(8, "Unbothered taunt", ConfigManager::isUnbotheredTauntEnabled, ConfigManager::setUnbotheredTauntEnabled,
                "Fixes the bug where the taunt doesn't activate", "when facing other players.");
        if (GomodFixes.isWeaveRuntime()) {
            addFix(5, "Replay player health tags", GomodFixes::isForceReplayPlayerHealthTagsEnabled, GomodFixes::setForceReplayPlayerHealthTagsEnabled,
                    "Shows health tags that Lunar doesn't display in replays.");
        }
        addFix(9, "Blitz #rekt hitbox", GomodFixes::isBlitzRektHitboxOverlayEnabled, GomodFixes::setBlitzRektHitboxOverlayEnabled,
                "Outlines the aiming and fishing-hook collision area of nearby #rekt holograms.",
                "Visual only. Does not change combat behavior.");
        if (GomodFixes.isBlitzPregameViewAvailable()) {
            addFix(10, "Blitz pregame view", GomodFixes::isBlitzPregameViewEnabled, GomodFixes::setBlitzPregameViewEnabled,
                    "Visually lifts supported buried Blitz pregame lobbies", "into the live game map around you.",
                    "Use /pregameview to configure offsets, blocks, or replay testing.");
        }
        addFix(11, 13, "Hide gift messages", ConfigManager::isHideGiftMessagesEnabled, ConfigManager::setHideGiftMessagesEnabled,
                "Hides gift announcements for your own finds and other players' finds.");
        addFix(12, 14, "Hide gifts in chests", ConfigManager::isHideChestGiftsEnabled, ConfigManager::setHideChestGiftsEnabled,
                "Hides selected gift rarities in chests.",
                ConfigManager.isHideChestGiftsBeforeLimit()
                        ? "Also hides gifts that still give coins." : "Only after you reach the daily coin limit.");

        int top = GuiHeader.standardContentTopAfterTitle(fontRendererObj);
        int bottom = GuiHeader.contentBottomAboveBackBar(height, BUTTON_HEIGHT, 10);
        int contentHeight = (rows.size() - 1) * ROW_SPACING + BUTTON_HEIGHT;
        firstRowY = top + Math.max(0, (bottom - top - contentHeight) / 2);
        scroll.updateBounds(top, firstRowY + contentHeight, top, bottom);
        backButton = new GuiButton(0, (width - BACK_WIDTH) / 2, GuiHeader.backButtonY(height, BUTTON_HEIGHT),
                BACK_WIDTH, BUTTON_HEIGHT, EnumChatFormatting.GRAY + "Back");
        buttonList.add(backButton);
        scrollToSearchResult();
        layoutRows();
    }

    private void addFix(int id, String label, BooleanSupplier isEnabled, Consumer<Boolean> setEnabled, String... description) {
        addFix(id, -1, label, isEnabled, setEnabled, description);
    }

    private void addFix(int id, int settingsId, String label, BooleanSupplier isEnabled, Consumer<Boolean> setEnabled,
                        String... description) {
        int gap = GuiHeader.HUD_POSITION_BUTTON_PAIR_GAP_PX;
        int toggleWidth = settingsId < 0 ? CONTROL_WIDTH : (CONTROL_WIDTH - gap) / 2;
        GuiButton toggle = new GuiButton(id, controlX, 0, toggleWidth, BUTTON_HEIGHT, toggleText(isEnabled.getAsBoolean()));
        buttonList.add(toggle);
        GuiButton settings = null;
        if (settingsId >= 0) {
            settings = new GuiButton(settingsId, controlX + toggleWidth + gap, 0,
                    CONTROL_WIDTH - toggleWidth - gap, BUTTON_HEIGHT, "Settings");
            buttonList.add(settings);
        }
        FixRow row = new FixRow(label, toggle, settings, isEnabled, setEnabled, description);
        rows.add(row);
    }

    private void scrollToSearchResult() {
        if (!GomodSearchHighlight.matchesGui(FixesSettingsGUI.class)) return;
        int target = GomodSearchHighlight.getButtonId();
        int viewportCenter = (scroll.getVisibleTop() + scroll.getVisibleBottom()) / 2;
        for (int i = 0; i < rows.size(); i++) {
            FixRow row = rows.get(i);
            if (row.toggle.id == target || (row.settings != null && row.settings.id == target)) {
                scroll.setOffsetClamped(firstRowY + i * ROW_SPACING + BUTTON_HEIGHT / 2 - viewportCenter);
                return;
            }
        }
    }

    private void layoutRows() {
        int y = firstRowY - scroll.getOffset();
        int top = scroll.getVisibleTop();
        int bottom = scroll.getVisibleBottom();
        for (FixRow row : rows) {
            row.toggle.yPosition = y;
            row.toggle.visible = GuiScrollFade.intersectsVisible(y, BUTTON_HEIGHT, top, bottom);
            if (row.settings != null) {
                row.settings.yPosition = y;
                row.settings.visible = row.toggle.visible;
            }
            y += ROW_SPACING;
        }
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();
        GuiHeader.drawTopLeft(this);
        GuiHeader.drawTitleCenteredWithShadow(fontRendererObj, EnumChatFormatting.GRAY + "" + EnumChatFormatting.BOLD + "Fixes",
                width, GuiHeader.STANDARD_TITLE_Y, 0xFFFFFF);

        scroll.tick();
        layoutRows();
        int top = scroll.getVisibleTop();
        int bottom = scroll.getVisibleBottom();
        int offset = scroll.getOffset();
        int maxScroll = scroll.getMaxScroll();
        int labelWidth = controlX - labelX - 10;
        for (FixRow row : rows) {
            String label = row.label;
            if (fontRendererObj.getStringWidth(label) > labelWidth) {
                label = fontRendererObj.trimStringToWidth(label, labelWidth - fontRendererObj.getStringWidth("…")) + "…";
            }
            GuiScrollFade.drawLabel(fontRendererObj, label, labelX, row.toggle.yPosition, 6, BUTTON_HEIGHT,
                    top, bottom, offset, maxScroll);
        }
        scroll.drawFadedButtonsExcluding(mc, fontRendererObj, buttonList, mouseX, mouseY, backButton.id);
        scroll.drawScrollbarAt(controlX + CONTROL_WIDTH + 5, mouseY);
        backButton.drawButton(mc, mouseX, mouseY);
        GomodSearchHighlight.draw(buttonList, FixesSettingsGUI.class);
        drawRowTooltip(mouseX, mouseY);
    }

    @Override
    public void handleMouseInput() throws IOException {
        super.handleMouseInput();
        scroll.handleMouseWheel();
    }

    @Override
    public void mouseClicked(int mouseX, int mouseY, int button) throws IOException {
        if (scroll.mouseClicked(mouseX, mouseY, button)) return;
        if ((mouseY >= scroll.getVisibleTop() && mouseY < scroll.getVisibleBottom()) || mouseY >= backButton.yPosition) {
            super.mouseClicked(mouseX, mouseY, button);
        }
    }

    @Override
    public void mouseReleased(int mouseX, int mouseY, int button) {
        scroll.mouseReleased(button);
        super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public void actionPerformed(GuiButton button) {
        if (button == backButton) {
            if (parent instanceof MiscellaneousGUI) ((MiscellaneousGUI) parent).refreshFixesButtonLabel();
            mc.displayGuiScreen(parent);
            return;
        }
        for (FixRow row : rows) {
            if (button == row.toggle) {
                row.setEnabled.accept(!row.isEnabled.getAsBoolean());
                button.displayString = toggleText(row.isEnabled.getAsBoolean());
                return;
            }
            if (button == row.settings) {
                mc.displayGuiScreen(new GiftSettingsGUI(this, button.id == 13));
                return;
            }
        }
    }

    private void drawRowTooltip(int mouseX, int mouseY) {
        if (mouseX < labelX || mouseX >= controlX + CONTROL_WIDTH
                || mouseY < scroll.getVisibleTop() || mouseY >= scroll.getVisibleBottom()) return;
        for (FixRow row : rows) {
            int y = row.toggle.yPosition;
            if (row.toggle.visible && mouseY >= y && mouseY < y + BUTTON_HEIGHT) {
                drawHoveringText(row.tooltip, mouseX, mouseY);
                return;
            }
        }
    }

    private static String toggleText(boolean enabled) {
        return enabled ? EnumChatFormatting.GREEN + "Enabled" : EnumChatFormatting.RED + "Disabled";
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }

    private static final class FixRow {
        final String label;
        final GuiButton toggle;
        final GuiButton settings;
        final BooleanSupplier isEnabled;
        final Consumer<Boolean> setEnabled;
        final List<String> tooltip;

        FixRow(String label, GuiButton toggle, GuiButton settings, BooleanSupplier isEnabled,
               Consumer<Boolean> setEnabled, String[] description) {
            this.label = label;
            this.toggle = toggle;
            this.settings = settings;
            this.isEnabled = isEnabled;
            this.setEnabled = setEnabled;
            this.tooltip = new ArrayList<>(description.length + 1);
            tooltip.add(EnumChatFormatting.AQUA + label);
            for (String line : description) tooltip.add(EnumChatFormatting.GRAY + line);
        }
    }
}
