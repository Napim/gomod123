package me.napim.gomod.gui;

import java.io.IOException;
import java.util.Arrays;
import me.napim.gomod.features.ChestGifts.Rarity;
import me.napim.gomod.features.ChestGifts;
import me.napim.gomod.features.ConfigManager;
import me.napim.gomod.features.HypixelPlayerDataCache;
import me.napim.gomod.features.HypixelTabStatsRankCache;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.item.ItemStack;
import net.minecraft.init.Items;
import net.minecraft.util.ResourceLocation;

public final class GiftSettingsGUI extends GuiScreen {
    private static final ResourceLocation CHEST = new ResourceLocation("textures/gui/container/generic_54.png");
    private static final Rarity[] GIFTS = Rarity.values();
    private final GuiScreen parent;
    private final boolean messages;
    private int top;
    private String player;
    private final ItemStack[] heads = new ItemStack[GIFTS.length];
    private final GuiButton[] messageButtons = new GuiButton[GIFTS.length];
    private GuiButton master;
    private GuiButton beforeLimit;
    private ItemStack hiddenDye;
    private ItemStack shownDye;

    public GiftSettingsGUI(GuiScreen parent, boolean messages) {
        this.parent = parent;
        this.messages = messages;
    }

    @Override
    public void initGui() {
        buttonList.clear();
        int center = width / 2;
        top = Math.max(54, (height - (messages ? 135 : 168)) / 2);
        master = new GuiButton(1, center - 110, top, 220, 20, masterText());
        buttonList.add(master);
        if (messages) {
            String ign = mc.getSession().getUsername();
            if (HypixelTabStatsRankCache.getSnapshotForProfile(ign) == null) {
                HypixelTabStatsRankCache.ingest(ign, HypixelPlayerDataCache.getAny(ign));
            }
            player = HypixelTabStatsRankCache.formatNametagRankLine(ign, ign);
            if (player.isEmpty()) player = "\u00a77" + ign;
            for (int i = 0; i < GIFTS.length; i++) {
                messageButtons[i] = new GuiButton(10 + i, center + rowWidth() / 2 - 60,
                        top + 28 + i * 24, 60, 20, "");
                buttonList.add(messageButtons[i]);
            }
            refreshMessageButtons();
        } else {
            for (int i = 0; i < GIFTS.length; i++) heads[i] = ChestGifts.previewHead(GIFTS[i]);
            hiddenDye = new ItemStack(Items.dye, 1, 1);
            shownDye = new ItemStack(Items.dye, 1, 10);
            beforeLimit = new GuiButton(2, center - 110, top + 124, 220, 20, "");
            buttonList.add(beforeLimit);
            refreshBeforeLimit();
        }
        buttonList.add(new GuiButton(0, center - 110, top + (messages ? 132 : 148), 220, 20, "\u00a77Back"));
    }

    private void refreshBeforeLimit() {
        beforeLimit.enabled = ConfigManager.isHideChestGiftsEnabled();
        boolean on = ConfigManager.isHideChestGiftsBeforeLimit();
        beforeLimit.displayString = "Hide before daily coin limit: "
                + (beforeLimit.enabled ? (on ? "\u00a7a" : "\u00a7c") : "") + (on ? "ON" : "OFF");
    }

    private void refreshMessageButtons() {
        boolean enabled = ConfigManager.isHideGiftMessagesEnabled();
        for (int i = 0; i < GIFTS.length; i++) {
            GuiButton button = messageButtons[i];
            button.enabled = enabled;
            String label = state(GIFTS[i]);
            button.displayString = enabled ? label : net.minecraft.util.EnumChatFormatting.getTextWithoutFormattingCodes(label);
        }
    }

    private int rowWidth() {
        return Math.min(410, width - 18);
    }

    private String masterText() {
        boolean enabled = messages ? ConfigManager.isHideGiftMessagesEnabled() : ConfigManager.isHideChestGiftsEnabled();
        return (messages ? "Hide gift messages" : "Hide gifts in chests") + (enabled ? ": \u00a7aON" : ": \u00a7cOFF");
    }

    private String state(Rarity gift) {
        return ConfigManager.isGiftSelected(messages, gift) ? "\u00a7cHidden" : "\u00a7aShown";
    }

    private String chestGiftVisibility(Rarity gift) {
        if (!ConfigManager.isHideChestGiftsEnabled() || !ConfigManager.isGiftSelected(false, gift)) {
            return "\u00a7aShown\u00a77 even after the coin limit";
        }
        return ConfigManager.isHideChestGiftsBeforeLimit()
                ? "\u00a7cHidden\u00a77 before and after the coin limit"
                : "\u00a7cHidden\u00a77 only after the coin limit";
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();
        GuiHeader.drawTopLeft(this);
        drawCenteredString(fontRendererObj, messages ? "\u00a76\u00a7lGift messages" : "\u00a76\u00a7lGifts in chests",
                width / 2, GuiHeader.STANDARD_TITLE_Y, 0xFFFFFF);
        drawCenteredString(fontRendererObj, messages ? "Choose which gift announcements to hide."
                : ConfigManager.isHideChestGiftsBeforeLimit() ? "Selected gifts are hidden even while they give coins."
                : "Gifts stay visible until you reach the daily coin limit.", width / 2, 38, 0xAAAAAA);
        super.drawScreen(mouseX, mouseY, partialTicks);
        if (messages) drawMessages(mouseX, mouseY);
        else drawChest(mouseX, mouseY);
    }

    private void drawMessages(int mouseX, int mouseY) {
        int left = width / 2 - rowWidth() / 2;
        boolean hovered = master.isMouseOver();
        for (int i = 0; i < GIFTS.length; i++) {
            Rarity gift = GIFTS[i];
            String example = player + "\u00a7e found " + (gift == Rarity.EPIC ? "an " : "a ")
                    + gift.color + "\u00a7l" + gift.name() + " Gift\u00a7e in a chest!";
            int y = top + 28 + i * 24;
            hovered |= mouseX >= left && mouseX < left + rowWidth() && mouseY >= y && mouseY < y + 20;
            drawRect(left, y, left + rowWidth() - 64, y + 20, 0x88000000);
            float scale = Math.min(1F, (rowWidth() - 74F) / fontRendererObj.getStringWidth(example));
            GlStateManager.pushMatrix();
            GlStateManager.translate(left + 5, y + 10 - 4 * scale, 0);
            GlStateManager.scale(scale, scale, 1F);
            fontRendererObj.drawStringWithShadow(example, 0, 0, 0xFFFFFF);
            GlStateManager.popMatrix();
        }
        if (hovered) {
            drawHoveringText(Arrays.asList("Hides selected gift announcements for",
                    "your own finds and other players' finds."), Math.min(mouseX, width - 18), mouseY);
        }
    }

    private int slotX(int index) {
        return width / 2 - 88 + 8 + (1 + index * 2) * 18;
    }

    private int hoveredGift(int x, int y) {
        if (y < top + 47 || y >= top + 81) return -1;
        for (int i = 0; i < GIFTS.length; i++) {
            if (x >= slotX(i) && x < slotX(i) + 16) return i;
        }
        return -1;
    }

    private void drawChest(int mouseX, int mouseY) {
        int left = width / 2 - 88;
        int y = top + 29;
        int hovered = hoveredGift(mouseX, mouseY);
        GlStateManager.color(1, 1, 1, 1);
        mc.getTextureManager().bindTexture(CHEST);
        drawTexturedModalRect(left, y, 0, 0, 176, 53);
        drawTexturedModalRect(left, y + 53, 0, 215, 176, 7);
        fontRendererObj.drawString("Chest", left + 8, y + 6, 0x404040);
        GlStateManager.enableDepth();
        RenderHelper.enableGUIStandardItemLighting();
        try {
            for (int i = 0; i < GIFTS.length; i++) {
                int x = slotX(i);
                boolean hidden = ConfigManager.isGiftSelected(false, GIFTS[i]);
                mc.getRenderItem().renderItemAndEffectIntoGUI(heads[i], x, y + 18);
                mc.getRenderItem().renderItemAndEffectIntoGUI(hidden ? hiddenDye : shownDye, x, y + 36);
            }
        } finally {
            RenderHelper.disableStandardItemLighting();
            GlStateManager.disableDepth();
            GlStateManager.color(1, 1, 1, 1);
        }
        drawCenteredString(fontRendererObj, "Click a gift or dye to toggle it.", width / 2, y + 68, 0xFFFFFF);
        drawCenteredString(fontRendererObj, "\u00a7aGreen dye: shown     \u00a7cRed dye: hidden", width / 2, y + 81, 0xFFFFFF);
        if (hovered >= 0) {
            int x = slotX(hovered);
            boolean head = mouseY < y + 35;
            int slotY = y + (head ? 18 : 36);
            drawRect(x, slotY, x + 16, slotY + 16, 0x70FFFFFF);
            if (head) renderToolTip(heads[hovered], mouseX, mouseY);
            else drawHoveringText(Arrays.asList(heads[hovered].getDisplayName(),
                    chestGiftVisibility(GIFTS[hovered])), mouseX, mouseY);
        } else if (beforeLimit.isMouseOver()) {
            drawHoveringText(Arrays.asList("ON hides selected gifts all day.",
                    "OFF waits for an XP-only gift,",
                    "then hides them until daily reset."), mouseX, mouseY);
        }
    }

    @Override
    protected void mouseClicked(int x, int y, int button) throws IOException {
        int index = messages ? -1 : hoveredGift(x, y);
        if (button == 0 && index >= 0) {
            ConfigManager.toggleGiftRarity(false, GIFTS[index]);
            return;
        }
        super.mouseClicked(x, y, button);
    }

    @Override
    public void actionPerformed(GuiButton button) {
        if (button.id == 0) {
            mc.displayGuiScreen(parent);
        } else if (button.id == 1) {
            if (messages) ConfigManager.setHideGiftMessagesEnabled(!ConfigManager.isHideGiftMessagesEnabled());
            else ConfigManager.setHideChestGiftsEnabled(!ConfigManager.isHideChestGiftsEnabled());
            button.displayString = masterText();
            if (messages) refreshMessageButtons();
            else refreshBeforeLimit();
        } else if (!messages && button.id == 2 && button.enabled) {
            ConfigManager.setHideChestGiftsBeforeLimit(!ConfigManager.isHideChestGiftsBeforeLimit());
            refreshBeforeLimit();
        } else if (messages && button.enabled && ConfigManager.isHideGiftMessagesEnabled()) {
            Rarity gift = GIFTS[button.id - 10];
            ConfigManager.toggleGiftRarity(true, gift);
            button.displayString = state(gift);
        }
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
