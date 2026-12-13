package me.napim.gomod.gui;

import me.napim.gomod.features.ConfigManager;
import me.napim.gomod.util.GameContext.BlitzEvent;
import me.napim.gomod.features.DeathmatchTimerBossBar;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import java.util.Arrays;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.util.EnumChatFormatting;

import java.io.IOException;

/**
 * Settings screen for {@link DeathmatchTimerBossBar}.
 */
public class DeathmatchTimerSettingsGUI extends GuiScreen {

    private static final int BUTTON_HEIGHT = 20;
    private static final int COLUMN_WIDTH = 148;
    private static final int GAP = 8;
    private static final int BOSS_BAR_W = 182;
    private static final int BOSS_BAR_H = 5;
    private static final long PREVIEW_CYCLE_MS = 6000L;
    private static final BlitzEvent[] EVENTS = BlitzEvent.values();

    private final GuiScreen parent;
    private GuiButton toggleButton;
    private GuiButton modeButton;
    private final GuiButton[] eventButtons = new GuiButton[EVENTS.length];
    private final DeathmatchTimerThresholdSlider[] sliders = new DeathmatchTimerThresholdSlider[EVENTS.length];
    private int previewBarY;
    private int selectedEvent;
    private final TrackingDevicePreview trackingPreview = new TrackingDevicePreview();

    public DeathmatchTimerSettingsGUI(GuiScreen parent) {
        this.parent = parent;
    }

    @Override
    public void initGui() {
        super.initGui();
        buttonList.clear();
        int cx = width / 2;
        int left = cx - COLUMN_WIDTH - GAP / 2;
        int right = cx + GAP / 2;
        int gap = Math.max(2, Math.min(GAP, (height - 216) / 7));
        int controlsHeight = 7 * BUTTON_HEIGHT + 6 * gap + 8;
        int y = Math.max(70, (height + 70 - controlsHeight) / 2);
        previewBarY = y - 25;
        toggleButton = new GuiButton(1, left, y, COLUMN_WIDTH, BUTTON_HEIGHT, getToggleText());
        modeButton = new GuiButton(2, right, y, COLUMN_WIDTH, BUTTON_HEIGHT, getModeText());
        buttonList.add(toggleButton);
        buttonList.add(modeButton);
        y += BUTTON_HEIGHT + gap + 4;
        for (int i = 0; i < EVENTS.length; i++) {
            eventButtons[i] = new GuiButton(3 + i, left, y, COLUMN_WIDTH, BUTTON_HEIGHT, "");
            sliders[i] = new DeathmatchTimerThresholdSlider(101 + i, right, y, COLUMN_WIDTH, EVENTS[i]);
            buttonList.add(eventButtons[i]);
            buttonList.add(sliders[i]);
            y += BUTTON_HEIGHT + gap;
        }
        refreshRows();
        buttonList.add(new GuiButton(99, cx - 74, y + 4, 148, BUTTON_HEIGHT, EnumChatFormatting.GRAY + "Back"));
    }

    private void refreshRows() {
        boolean enabled = ConfigManager.isDeathmatchTimerBossBarEnabled();
        for (int i = 0; i < EVENTS.length; i++) {
            boolean on = ConfigManager.getDeathmatchEventTiming(EVENTS[i]) > 0;
            eventButtons[i].enabled = enabled;
            eventButtons[i].displayString = EVENTS[i].label + ": "
                    + (enabled ? (on ? EnumChatFormatting.GREEN : EnumChatFormatting.RED) : EnumChatFormatting.GRAY)
                    + (on ? "ON" : "OFF");
            sliders[i].enabled = enabled && on;
        }
    }

    private String getModeText() {
        return EnumChatFormatting.WHITE + "Display: " + EnumChatFormatting.YELLOW
                + (ConfigManager.isDeathmatchTimerUseGameBar() ? "Game boss bar" : "Extra bar");
    }

    private String getToggleText() {
        return EnumChatFormatting.WHITE + "Blitz Event Timer: "
                + (ConfigManager.isDeathmatchTimerBossBarEnabled()
                ? EnumChatFormatting.GREEN + "ON"
                : EnumChatFormatting.RED + "OFF");
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();
        GuiHeader.drawTopLeft(this);
        int cx = width / 2;
        String title = EnumChatFormatting.GOLD + "" + EnumChatFormatting.BOLD + "Blitz Event Timer";
        GuiHeader.drawTitleCenteredAtWithShadow(fontRendererObj, title, cx, GuiHeader.STANDARD_TITLE_Y, 0xFFFFFF);
        for (int i = 0; i < EVENTS.length; i++) {
            int y = eventButtons[i].yPosition;
            if (sliders[i].dragging || (mouseY >= y && mouseY < y + BUTTON_HEIGHT
                    && mouseX >= eventButtons[i].xPosition && mouseX < sliders[i].xPosition + COLUMN_WIDTH)) {
                selectedEvent = i;
                if (sliders[i].dragging) break;
            }
        }
        drawBossBarPreview(cx);

        super.drawScreen(mouseX, mouseY, partialTicks);
        GomodSearchHighlight.draw(buttonList, DeathmatchTimerSettingsGUI.class);
        if (modeButton.isMouseOver()) {
            drawHoveringText(Arrays.asList(
                    EnumChatFormatting.AQUA + "Game boss bar",
                    "Uses your boss bar position.",
                    "Compass markers appear above",
                    "the timer.",
                    "",
                    EnumChatFormatting.AQUA + "Extra bar",
                    "Shows only the event countdown.",
                    "Move it in gomod's HUD Editor."),
                    Math.max(mouseX, 194), mouseY);
        }
    }

    private void drawBossBarPreview(int cx) {
        BlitzEvent event = EVENTS[selectedEvent];
        int thresholdSec = ConfigManager.getDeathmatchEventTiming(event);
        boolean enabled = thresholdSec > 0 && ConfigManager.isDeathmatchTimerBossBarEnabled();
        long now = System.currentTimeMillis();
        float progress = 1.0F - (float) (now % PREVIEW_CYCLE_MS) / (float) PREVIEW_CYCLE_MS;
        long previewRemainingMs = Math.round(progress * thresholdSec * 1000.0F);
        float healthScale = enabled ? DeathmatchTimerBossBar.computeHealthScale(previewRemainingMs, thresholdSec) : 0.0F;
        String barText = enabled
                ? DeathmatchTimerBossBar.formatBossBarText(event, previewRemainingMs)
                : EnumChatFormatting.GRAY + (thresholdSec == 0 ? event.label + " is off" : "Event timer disabled");

        GlStateManager.pushMatrix();
        GlStateManager.enableBlend();
        GlStateManager.color(1.0F, 1.0F, 1.0F, enabled ? 1.0F : 0.45F);
        mc.getTextureManager().bindTexture(Gui.icons);
        int barX = cx - BOSS_BAR_W / 2;
        int fillW = (int) (healthScale * (float) (BOSS_BAR_W + 1));
        drawTexturedModalRect(barX, previewBarY, 0, 74, BOSS_BAR_W, BOSS_BAR_H);
        drawTexturedModalRect(barX, previewBarY, 0, 74, BOSS_BAR_W, BOSS_BAR_H);
        if (fillW > 0) {
            drawTexturedModalRect(barX, previewBarY, 0, 79, fillW, BOSS_BAR_H);
        }
        int textX = cx - fontRendererObj.getStringWidth(barText) / 2;
        boolean gameBar = ConfigManager.isDeathmatchTimerUseGameBar();
        if (gameBar) {
            trackingPreview.update(Minecraft.getSystemTime());
            for (int i = 0; i < trackingPreview.size(); i++) {
                drawCenteredString(fontRendererObj, trackingPreview.symbol(i), cx + trackingPreview.offset(i),
                        previewBarY - 10, trackingPreview.color(i));
            }
        }
        fontRendererObj.drawStringWithShadow(barText, textX,
                DeathmatchTimerBossBar.textY(previewBarY, gameBar), 0xFFFFFF);
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        GlStateManager.popMatrix();
    }

    @Override
    public void actionPerformed(GuiButton button) {
        if (!button.enabled) return;
        if (button.id == 99) {
            closeToParent();
            return;
        }
        if (button.id == 1) {
            ConfigManager.setDeathmatchTimerBossBarEnabled(!ConfigManager.isDeathmatchTimerBossBarEnabled());
            toggleButton.displayString = getToggleText();
        } else if (button.id == 2) {
            ConfigManager.setDeathmatchTimerUseGameBar(!ConfigManager.isDeathmatchTimerUseGameBar());
            modeButton.displayString = getModeText();
        } else if (button.id >= 3 && button.id < 3 + EVENTS.length) {
            selectedEvent = button.id - 3;
            BlitzEvent event = EVENTS[selectedEvent];
            ConfigManager.setDeathmatchEventTiming(event, sliders[selectedEvent].enabled
                    ? 0 : ConfigManager.getDeathmatchSliderTiming(event));
        } else {
            return;
        }
        refreshRows();
        DeathmatchTimerBossBar.onSettingChanged();
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) throws IOException {
        if (keyCode == 1) {
            closeToParent();
            return;
        }
        super.keyTyped(typedChar, keyCode);
    }

    private void closeToParent() {
        if (parent instanceof MiscellaneousGUI) {
            ((MiscellaneousGUI) parent).refreshDeathmatchTimerButtonLabel();
        }
        mc.displayGuiScreen(parent);
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }
}

final class DeathmatchTimerThresholdSlider extends GuiButton {

    private static final int MIN = DeathmatchTimerBossBar.MIN_THRESHOLD_SECONDS;
    private static final int MAX = DeathmatchTimerBossBar.ALWAYS;

    private int currentValue;
    private float sliderValue;
    boolean dragging;

    private final BlitzEvent event;

    DeathmatchTimerThresholdSlider(int id, int x, int y, int width, BlitzEvent event) {
        super(id, x, y, width, 20, "");
        this.event = event;
        int current = ConfigManager.getDeathmatchSliderTiming(event);
        this.currentValue = Math.max(MIN, Math.min(MAX, current));
        this.sliderValue = (float) (this.currentValue - MIN) / (float) (MAX - MIN);
        updateLabel();
    }

    private void updateLabel() {
        this.displayString = EnumChatFormatting.WHITE + "Show at: " + EnumChatFormatting.YELLOW
                + (currentValue == MAX ? "Always" : currentValue + "s");
    }

    @Override
    public void drawButton(Minecraft mc, int mouseX, int mouseY) {
        if (!this.visible) {
            return;
        }
        mc.getTextureManager().bindTexture(buttonTextures);
        GlStateManager.color(1.0F, 1.0F, 1.0F, this.enabled ? 1.0F : 0.5F);
        int v = 46;
        int half = this.width / 2;
        this.drawTexturedModalRect(this.xPosition, this.yPosition, 0, v, half, 20);
        this.drawTexturedModalRect(this.xPosition + half, this.yPosition, 200 - half, v, half, 20);

        if (dragging && enabled) applyMouseX(mouseX);
        int knobX = this.xPosition + (int) (this.sliderValue * (this.width - 8));
        this.drawTexturedModalRect(knobX, this.yPosition, 0, 66, 4, 20);
        this.drawTexturedModalRect(knobX + 4, this.yPosition, 196, 66, 4, 20);

        boolean hovered = this.enabled && mouseX >= this.xPosition && mouseY >= this.yPosition
                && mouseX < this.xPosition + this.width && mouseY < this.yPosition + this.height;
        int textColor = !this.enabled ? 0xA0A0A0 : (hovered ? 0xFFFFA0 : 0xE0E0E0);
        String label = enabled ? displayString : EnumChatFormatting.getTextWithoutFormattingCodes(displayString);
        int textWidth = mc.fontRendererObj.getStringWidth(label);
        int textX = this.xPosition + (this.width - textWidth) / 2;
        int textY = this.yPosition + (this.height - 8) / 2;
        mc.fontRendererObj.drawString(label, textX, textY, textColor);
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
    }

    @Override
    public boolean mousePressed(Minecraft mc, int mouseX, int mouseY) {
        if (this.enabled && this.visible && mouseX >= this.xPosition && mouseX <= this.xPosition + this.width
                && mouseY >= this.yPosition && mouseY <= this.yPosition + this.height) {
            this.dragging = true;
            applyMouseX(mouseX);
            return true;
        }
        return false;
    }

    @Override
    public void mouseReleased(int mouseX, int mouseY) {
        this.dragging = false;
    }

    @Override
    public void mouseDragged(Minecraft mc, int mouseX, int mouseY) {
        if (this.enabled && this.visible && this.dragging) {
            applyMouseX(mouseX);
        }
    }

    private void applyMouseX(int mouseX) {
        int innerLeft = this.xPosition + 4;
        int innerRight = this.xPosition + this.width - 4;
        int clamped = Math.max(innerLeft, Math.min(innerRight, mouseX));
        float normalizedPos = (float) (clamped - innerLeft) / (float) (this.width - 8);
        int next = MIN + Math.round(normalizedPos * (MAX - MIN));
        if (next == currentValue) return;
        currentValue = next;
        ConfigManager.setDeathmatchEventTiming(event, currentValue);
        DeathmatchTimerBossBar.onSettingChanged();
        this.sliderValue = (float) (this.currentValue - MIN) / (float) (MAX - MIN);
        updateLabel();
    }
}
