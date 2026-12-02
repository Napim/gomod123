package me.napim.gomod.gui;

import me.napim.gomod.GomodInternalFeatures;
import me.napim.gomod.features.BlitzChallengeBadgeEquip;
import me.napim.gomod.features.BlitzChallenges;
import me.napim.gomod.features.BlitzChallenges.ChallengeId;
import me.napim.gomod.features.BlitzChallenges.SidebarRow;
import me.napim.gomod.util.HudGuiItemIcon;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumChatFormatting;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * Browse, start, and track Blitz SG tiered self-challenges.
 * Styled to match the dark rounded-card aesthetic of the Player Info profile screen.
 */
public class BlitzChallengesGUI extends GuiScreen implements GomodMenuKeyboardCaptureGuard {

    private static final int PANEL_BG = 0xF012181F;
    private static final int PANEL_BORDER = 0xFF2B3640;
    private static final int CARD_BG = 0xFF1B242D;
    private static final int CARD_ROW_BG = 0xB01B242D;
    private static final int CARD_HOVER_BG = 0xFF23303C;
    private static final int CARD_SELECTED_BG = 0xFF222E3A;
    private static final int ACTIVE_BANNER_BG = 0xFF192B24;
    private static final int ACTIVE_BANNER_BORDER = 0xFF2D6A4F;
    private static final int DIVIDER = 0xFF26323C;
    private static final int PILL_BG = 0xFF172028;

    private static final int TEXT = 0xFFEAF2FA;
    private static final int MUTED = 0xFF91A1AF;
    private static final int GOLD = 0xFFFFC857;
    private static final int GREEN = 0xFF65D68A;
    private static final int RED = 0xFFFF6B78;
    private static final int AQUA = 0xFF7DD3FC;

    private static final int PAD = 12;
    private static final int PANEL_GAP = 10;
    private static final int BTN_H = 20;
    private static final int LIST_ROW_H = 28;
    private static final int LIST_ROW_GAP = 4;
    private static final int LIST_ROW_PITCH = LIST_ROW_H + LIST_ROW_GAP;
    private static final int LIST_ICON_SIZE = 16;
    private static final int SUMMARY_H = 42;
    private static final int SUMMARY_GAP = 6;
    private static final int TIER_ROW_H = 22;
    private static final int TIER_ROW_GAP = 3;
    private static final int TIER_ROW_PITCH = TIER_ROW_H + TIER_ROW_GAP;

    private static final int ID_BACK = 0;
    private static final int ID_HUD = 1;
    private static final int ID_HUD_SETTINGS = 5;
    private static final int ID_BADGES = 4;
    private static final int ID_CANCEL = 2;
    private static final int ID_START = 3;

    private final GuiScreen parent;
    private ChallengeId selected = ChallengeId.BLOOD_HOUR;

    private final GuiSmoothScroll listScroll = new GuiSmoothScroll().setWheelTuning(14, 56, 2);
    private final GuiSmoothScroll tierScroll = new GuiSmoothScroll().setWheelTuning(12, 48, 2);

    private Layout layout = new Layout();

    public BlitzChallengesGUI(GuiScreen parent) {
        this.parent = parent;
    }

    public BlitzChallengesGUI(GuiScreen parent, ChallengeId initialSelection) {
        this.parent = parent;
        if (initialSelection != null) {
            this.selected = initialSelection;
        }
    }

    @Override
    public void initGui() {
        if (!GomodInternalFeatures.isBlitzChallengesEnabled()) {
            GomodMenuTransitions.returnToParentOrMainMenu(mc, parent);
            return;
        }
        buttonList.clear();
        layout = computeLayout();

        int footerY = layout.footerY;
        int btnGap = 8;
        int availableW = Math.min(620, width - 24);
        int btnCount = 5;
        int btnW = Math.min(116, Math.max(76, (availableW - (btnCount - 1) * btnGap) / btnCount));
        int totalW = btnCount * btnW + (btnCount - 1) * btnGap;
        int startX = width / 2 - totalW / 2;

        buttonList.add(new GuiButton(ID_BACK, startX, footerY, btnW, BTN_H,
                EnumChatFormatting.GRAY + "Back"));
        buttonList.add(new GuiButton(ID_HUD, startX + (btnW + btnGap), footerY, btnW, BTN_H,
                hudButtonLabel()));
        buttonList.add(new GuiButton(ID_HUD_SETTINGS, startX + (btnW + btnGap) * 2, footerY, btnW, BTN_H,
                EnumChatFormatting.AQUA + "HUD Settings"));
        buttonList.add(new GuiButton(ID_BADGES, startX + (btnW + btnGap) * 3, footerY, btnW, BTN_H,
                badgesButtonLabel()));
        GuiButton cancelBtn = new GuiButton(ID_CANCEL, startX + (btnW + btnGap) * 4, footerY, btnW, BTN_H,
                EnumChatFormatting.RED + "Cancel");
        cancelBtn.enabled = BlitzChallenges.hasActiveChallenge();
        buttonList.add(cancelBtn);

        int startBtnW = Math.min(220, layout.detailRight - layout.detailLeft - PAD * 2);
        int startBtnX = layout.detailLeft + (layout.detailRight - layout.detailLeft - startBtnW) / 2;
        int startAccent = BlitzChallenges.isFullyCompleted(selected) ? GREEN : GOLD;
        ChallengeActionButton start = new ChallengeActionButton(ID_START, startBtnX, layout.startButtonY,
                startBtnW, startButtonLabel(), startAccent);
        start.enabled = canStartSelected();
        buttonList.add(start);

        refreshScrollBounds();
    }

    private void refreshScrollBounds() {
        layout = computeLayout();
        ChallengeId[] all = ChallengeId.values();
        int listContentBottom = layout.listContentTop + all.length * LIST_ROW_PITCH - LIST_ROW_GAP;
        listScroll.updateBounds(layout.listContentTop, listContentBottom,
                layout.listContentTop, layout.listContentBottom);

        int tierCount = selected != null ? selected.getTierCount() : 0;
        int tierContentBottom = layout.tierListTop + Math.max(0, tierCount * TIER_ROW_PITCH - TIER_ROW_GAP);
        tierScroll.updateBounds(layout.tierListTop, tierContentBottom,
                layout.tierListTop, layout.tierListBottom);
    }

    private Layout computeLayout() {
        Layout l = new Layout();
        int outerW = Math.min(720, Math.max(320, width - 24));
        int outerLeft = (width - outerW) / 2;
        int outerRight = outerLeft + outerW;

        int top = GuiHeader.standardContentTopAfterSubtitle(fontRendererObj) + 6;
        int footerY = GuiHeader.backButtonY(height, BTN_H);
        int bottom = footerY - 10;
        l.footerY = footerY;

        int listW = Math.max(165, Math.min(245, outerW * 36 / 100));
        l.listLeft = outerLeft;
        l.listRight = outerLeft + listW;
        l.listTop = top;
        l.listBottom = bottom;
        l.listContentTop = l.listTop + 34;
        l.listContentBottom = l.listBottom - 10;

        l.detailLeft = l.listRight + PANEL_GAP;
        l.detailRight = outerRight;
        l.detailTop = top;
        l.detailBottom = bottom;

        int cursorY = l.detailTop + 36;
        if (BlitzChallenges.hasActiveChallenge()) {
            l.activeBannerTop = cursorY;
            l.activeBannerBottom = cursorY + 28;
            cursorY = l.activeBannerBottom + 8;
        } else {
            l.activeBannerTop = 0;
            l.activeBannerBottom = 0;
        }

        l.summaryTop = cursorY;
        cursorY += SUMMARY_H + 8;

        int descInnerW = Math.max(80, l.detailRight - l.detailLeft - PAD * 2 - 18);
        String descText = getSelectedDescription();
        List<String> descLines = wrapPlainLines(descText, descInnerW);
        l.descCardTop = cursorY;
        l.descLines = descLines;
        int descCardH = Math.max(24, descLines.size() * (fontRendererObj.FONT_HEIGHT + 2) + 12);
        l.descCardBottom = cursorY + descCardH;
        cursorY = l.descCardBottom + 8;

        l.tiersHeadingY = cursorY;
        cursorY += 12;

        l.tierListTop = cursorY;
        l.startButtonY = l.detailBottom - BTN_H - 10;
        l.tierListBottom = Math.max(l.tierListTop + TIER_ROW_H, l.startButtonY - 8);
        return l;
    }

    private String getSelectedDescription() {
        if (selected == null) {
            return "";
        }
        if (BlitzChallenges.isFullyCompleted(selected)) {
            return "All tiers completed! You unlocked the " + selected.getDisplayName()
                    + " badge — open Badges below to equip it on your skin.";
        }
        int next = BlitzChallenges.getNextAvailableTierIndex(selected);
        return selected.formatDescription(next);
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        drawDefaultBackground();
        GuiHeader.drawTopLeft(this);
        GuiHeader.drawTitleCenteredWithShadow(fontRendererObj,
                EnumChatFormatting.GOLD + "" + EnumChatFormatting.BOLD + "Blitz Challenges",
                width, GuiHeader.STANDARD_TITLE_Y, 0xFFFFFF);
        GuiHeader.drawTitleCenteredWithShadow(fontRendererObj,
                EnumChatFormatting.GRAY + "Tiered goals  \u00b7  "
                        + EnumChatFormatting.GOLD + BlitzChallengeBadgeEquip.getUnlockedBadgeCount()
                        + EnumChatFormatting.GRAY + "/7 badges",
                width, GuiHeader.STANDARD_SUBTITLE_Y, 0xFFFFFF);

        layout = computeLayout();
        listScroll.tick();
        tierScroll.tick();

        drawPanel(layout.listLeft, layout.listTop, layout.listRight, layout.listBottom);
        drawPanel(layout.detailLeft, layout.detailTop, layout.detailRight, layout.detailBottom);

        drawListPanelHeader();
        drawChallengeList(mouseX, mouseY);
        drawDetailPanel(mouseX, mouseY);

        drawSleekScrollbar(listScroll, layout.listRight - 6, layout.listContentTop, layout.listContentBottom);
        if (tierScroll.hasScroll()) {
            drawSleekScrollbar(tierScroll, layout.detailRight - 6, layout.tierListTop, layout.tierListBottom);
        }

        for (GuiButton b : buttonList) {
            b.drawButton(mc, mouseX, mouseY);
        }
    }

    private void drawListPanelHeader() {
        int left = layout.listLeft + 12;
        int right = layout.listRight - 12;
        drawFitted("Challenges", left, layout.listTop + 12, (right - left) / 2, 1.0F, TEXT, 0);
        String badgeCount = BlitzChallengeBadgeEquip.getUnlockedBadgeCount() + "/7 badges";
        drawFitted(badgeCount, right, layout.listTop + 13, (right - left) / 2, 0.88F, GOLD, 2);
        Gui.drawRect(layout.listLeft + 10, layout.listTop + 26, layout.listRight - 10, layout.listTop + 27, DIVIDER);
    }

    private void drawChallengeList(int mouseX, int mouseY) {
        ChallengeId[] all = ChallengeId.values();
        int rowX = layout.listLeft + 10;
        int rowW = layout.listRight - layout.listLeft - 22;

        SocialDraw.enableScissor(layout.listLeft + 8, layout.listContentTop,
                layout.listRight - 8, layout.listContentBottom);
        try {
            // Pass 1: draw rounded cards, accent bars, and text (SocialDraw modifies depth/lighting/blend).
            int y = layout.listContentTop - listScroll.getOffset();
            for (ChallengeId id : all) {
                if (y + LIST_ROW_H >= layout.listContentTop && y <= layout.listContentBottom) {
                    boolean hover = mouseX >= rowX && mouseX <= rowX + rowW
                            && mouseY >= y && mouseY < y + LIST_ROW_H
                            && mouseY >= layout.listContentTop && mouseY <= layout.listContentBottom;
                    boolean sel = id == selected;
                    boolean complete = BlitzChallenges.isFullyCompleted(id);
                    boolean active = BlitzChallenges.hasActiveChallenge() && id == BlitzChallenges.getActiveChallenge();

                    int bg = sel ? CARD_SELECTED_BG : (hover ? CARD_HOVER_BG : CARD_ROW_BG);
                    int border = sel ? GOLD : (active ? AQUA : (hover ? 0xFF3A4B5C : 0));
                    SocialDraw.roundedBorder(rowX, y, rowX + rowW, y + LIST_ROW_H, 4, bg, border);

                    int accent = complete ? GREEN : (active ? AQUA : (sel ? GOLD : PANEL_BORDER));
                    SocialDraw.roundedRect(rowX + 5, y + 5, rowX + 7.5F, y + LIST_ROW_H - 5, 1.2F, accent);

                    int iconX = rowX + 12;
                    int done = BlitzChallenges.getCompletedTierCount(id);
                    String prog = complete ? "\u2713 " + done + "/" + id.getTierCount() : done + "/" + id.getTierCount();
                    int progColor = complete ? GREEN : (active ? AQUA : MUTED);
                    int progW = Math.max(24, fontRendererObj.getStringWidth(prog) + 4);

                    int nameX = iconX + LIST_ICON_SIZE + 6;
                    int nameMaxW = Math.max(30, rowX + rowW - progW - 10 - nameX);
                    int nameColor = sel ? GOLD : (complete ? GREEN : TEXT);
                    drawFitted(id.getDisplayName(), nameX, y + 10, nameMaxW, 0.96F, nameColor, 0);
                    drawFitted(prog, rowX + rowW - 8, y + 10, progW, 0.88F, progColor, 2);
                }
                y += LIST_ROW_PITCH;
            }

            // Pass 2: draw item icons in an uninterrupted batch so depth/lighting/glint state stays intact.
            GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
            HudGuiItemIcon.beginGuiScreenItemBatch(mc);
            try {
                y = layout.listContentTop - listScroll.getOffset();
                for (ChallengeId id : all) {
                    if (y + LIST_ROW_H >= layout.listContentTop && y <= layout.listContentBottom) {
                        int iconX = rowX + 12;
                        int iconY = y + (LIST_ROW_H - LIST_ICON_SIZE) / 2;
                        ItemStack icon = id.createIconStack();
                        HudGuiItemIcon.drawGuiScreenSlotInBatch(mc, icon, iconX, iconY);
                    }
                    y += LIST_ROW_PITCH;
                }
            } finally {
                HudGuiItemIcon.endGuiScreenItemBatch(mc);
            }
        } finally {
            SocialDraw.disableScissor();
        }
    }

    private void drawDetailPanel(int mouseX, int mouseY) {
        if (selected == null) {
            return;
        }

        int left = layout.detailLeft + PAD;
        int right = layout.detailRight - PAD;
        int maxW = right - left;

        // Header: icon + title + metadata pills
        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        HudGuiItemIcon.beginGuiScreenItemBatch(mc);
        try {
            HudGuiItemIcon.drawGuiScreenSlotInBatch(mc, selected.createIconStack(), left, layout.detailTop + 8);
        } finally {
            HudGuiItemIcon.endGuiScreenItemBatch(mc);
        }

        List<String> pills = new ArrayList<>();
        List<Integer> pillColors = new ArrayList<>();
        pills.add("Solo & Teams");
        pillColors.add(MUTED);
        String timeLimit = selected.formatTimeLimitLabel();
        if (timeLimit != null) {
            pills.add(timeLimit);
            pillColors.add(AQUA);
        }
        if (selected.isDodgeSensitive()) {
            pills.add("No Dodge");
            pillColors.add(RED);
        }

        int pillCursorX = right;
        for (int i = pills.size() - 1; i >= 0; i--) {
            String label = pills.get(i);
            int pw = Math.round(fontRendererObj.getStringWidth(label) * 0.82F) + 10;
            int pl = pillCursorX - pw;
            if (pl < left + 120) {
                break;
            }
            SocialDraw.roundedRect(pl, layout.detailTop + 9, pillCursorX, layout.detailTop + 23, 3, PILL_BG);
            drawFitted(label, pl + pw / 2.0F, layout.detailTop + 13, pw - 6, 0.82F, pillColors.get(i), 1);
            pillCursorX = pl - 4;
        }

        int titleX = left + LIST_ICON_SIZE + 6;
        int titleMaxW = Math.max(40, pillCursorX - titleX - 8);
        drawFitted(selected.getDisplayName(), titleX, layout.detailTop + 12, titleMaxW, 1.05F, GOLD, 0);
        Gui.drawRect(layout.detailLeft + 10, layout.detailTop + 28, layout.detailRight - 10, layout.detailTop + 29, DIVIDER);

        if (BlitzChallenges.hasActiveChallenge()) {
            drawActiveBanner(left, maxW);
        }

        drawSummaryCards(left, maxW);
        drawDescriptionCard(left, maxW);

        drawFitted("TIERS", left + 2, layout.tiersHeadingY, maxW, 0.85F, MUTED, 0);
        drawTierRows(left, maxW, mouseX, mouseY);
    }

    private void drawActiveBanner(int left, int width) {
        int top = layout.activeBannerTop;
        int bottom = layout.activeBannerBottom;
        SocialDraw.roundedBorder(left, top, left + width, bottom, 5, ACTIVE_BANNER_BG, ACTIVE_BANNER_BORDER);
        SocialDraw.roundedRect(left + 6, top + 5, left + 9, bottom - 5, 1.5F, GREEN);

        ChallengeId active = BlitzChallenges.getActiveChallenge();
        String title = "ACTIVE  \u00b7  " + active.getDisplayName() + " "
                + BlitzChallenges.formatTierRoman(BlitzChallenges.getActiveTierIndex());

        List<SidebarRow> rows = BlitzChallenges.buildSidebarRows();
        StringBuilder summary = new StringBuilder();
        for (int i = 1; i < rows.size(); i++) {
            SidebarRow r = rows.get(i);
            if (summary.length() > 0) {
                summary.append("  \u00b7  ");
            }
            summary.append(r.label).append(": ").append(r.value);
        }
        String rightText = summary.toString();
        int rightMaxW = Math.min(width / 2, fontRendererObj.getStringWidth(rightText) + 8);
        int leftMaxW = Math.max(60, width - rightMaxW - 22);
        drawFitted(title, left + 15, top + 10, leftMaxW, 0.92F, GREEN, 0);
        if (!rightText.isEmpty()) {
            drawFitted(rightText, left + width - 10, top + 10, rightMaxW, 0.88F, AQUA, 2);
        }
    }

    private void drawSummaryCards(int left, int totalW) {
        int cardW = (totalW - SUMMARY_GAP * 2) / 3;
        int y = layout.summaryTop;

        int completed = BlitzChallenges.getCompletedTierCount(selected);
        int total = selected.getTierCount();
        boolean full = BlitzChallenges.isFullyCompleted(selected);
        int next = BlitzChallenges.getNextAvailableTierIndex(selected);

        String[] labels = {"Progress", "Next Goal", "Badge"};
        String[] values = {
                completed + "/" + total + " tiers",
                full ? "Complete" : selected.formatTierTargetLabel(next),
                full ? "Unlocked" : "Locked"
        };
        int[] accents = {
                full ? GREEN : GOLD,
                full ? GREEN : (selected == ChallengeId.HOT_STREAK ? GOLD : RED),
                full ? GREEN : MUTED
        };

        for (int i = 0; i < 3; i++) {
            int cx = left + i * (cardW + SUMMARY_GAP);
            int w = (i == 2) ? (left + totalW - cx) : cardW;
            SocialDraw.roundedRect(cx, y, cx + w, y + SUMMARY_H, 5, CARD_BG);
            SocialDraw.roundedRect(cx + 7, y + 7, cx + 10, y + SUMMARY_H - 7, 1.5F, accents[i]);
            drawFitted(labels[i], cx + 15, y + 7, w - 20, 0.86F, MUTED, 0);
            drawFitted(values[i], cx + 15, y + 22, w - 20, 1.18F, accents[i], 0);
        }
    }

    private void drawDescriptionCard(int left, int width) {
        int top = layout.descCardTop;
        int bottom = layout.descCardBottom;
        SocialDraw.roundedRect(left, top, left + width, bottom, 4, CARD_ROW_BG);
        boolean complete = BlitzChallenges.isFullyCompleted(selected);
        int color = complete ? GREEN : TEXT;
        int dy = top + 6;
        for (String line : layout.descLines) {
            fontRendererObj.drawStringWithShadow(line, left + 9, dy, color);
            dy += fontRendererObj.FONT_HEIGHT + 2;
        }
    }

    private void drawTierRows(int left, int maxW, int mouseX, int mouseY) {
        int right = left + maxW;
        int next = BlitzChallenges.getNextAvailableTierIndex(selected);
        int y = layout.tierListTop - tierScroll.getOffset();

        SocialDraw.enableScissor(left - 2, layout.tierListTop, right + 2, layout.tierListBottom);
        try {
            for (int i = 0; i < selected.getTierCount(); i++) {
                if (y + TIER_ROW_H >= layout.tierListTop && y <= layout.tierListBottom) {
                    boolean hover = mouseX >= left && mouseX <= right
                            && mouseY >= y && mouseY < y + TIER_ROW_H
                            && mouseY >= layout.tierListTop && mouseY <= layout.tierListBottom;
                    boolean done = BlitzChallenges.isTierCompleted(selected, i);
                    boolean isNext = i == next;

                    int bg = done ? 0xFF192B24 : (isNext ? 0xFF282319 : (hover ? CARD_HOVER_BG : CARD_ROW_BG));
                    int border = isNext ? GOLD : (done ? ACTIVE_BANNER_BORDER : 0);
                    SocialDraw.roundedBorder(left, y, right, y + TIER_ROW_H, 4, bg, border);

                    int accent = done ? GREEN : (isNext ? GOLD : PANEL_BORDER);
                    SocialDraw.roundedRect(left + 5, y + 4, left + 7.5F, y + TIER_ROW_H - 4, 1.2F, accent);

                    String tierName = "Tier " + BlitzChallenges.formatTierRoman(i);
                    String goal = selected.formatTierTargetLabel(i);
                    int goalColor = selected == ChallengeId.HOT_STREAK ? GOLD : RED;

                    drawFitted(tierName, left + 13, y + 7, 56, 0.95F, TEXT, 0);
                    int goalX = left + 13 + Math.min(56, fontRendererObj.getStringWidth(tierName)) + 8;
                    drawFitted(goal, goalX, y + 7, Math.max(40, maxW - 140), 0.95F, goalColor, 0);

                    String status = done ? "\u2713 DONE" : (isNext ? "\u2605 NEXT" : "\u2022 LOCKED");
                    int statusColor = done ? GREEN : (isNext ? GOLD : MUTED);
                    drawFitted(status, right - 9, y + 7, 68, 0.86F, statusColor, 2);
                }
                y += TIER_ROW_PITCH;
            }
        } finally {
            SocialDraw.disableScissor();
        }
    }

    private void drawSleekScrollbar(GuiSmoothScroll scroll, int trackX, int top, int bottom) {
        if (!scroll.hasScroll() || bottom <= top + 8) {
            return;
        }
        int trackH = bottom - top;
        int max = Math.max(1, scroll.getMaxScroll());
        int thumbH = Math.max(18, Math.min(trackH, trackH * trackH / (trackH + max)));
        int thumbY = top + Math.round((trackH - thumbH) * (scroll.getOffset() / (float) max));
        SocialDraw.roundedRect(trackX, top, trackX + 3, bottom, 1.5F, 0x501B242D);
        SocialDraw.roundedRect(trackX, thumbY, trackX + 3, thumbY + thumbH, 1.5F, 0xFF647787);
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) throws IOException {
        if (mouseButton == 0 && trySelectChallengeAt(mouseX, mouseY)) {
            return;
        }
        if (listScroll.mouseClicked(mouseX, mouseY, mouseButton)) {
            return;
        }
        if (tierScroll.mouseClicked(mouseX, mouseY, mouseButton)) {
            return;
        }
        super.mouseClicked(mouseX, mouseY, mouseButton);
    }

    @Override
    protected void mouseReleased(int mouseX, int mouseY, int state) {
        listScroll.mouseReleased(state);
        tierScroll.mouseReleased(state);
        super.mouseReleased(mouseX, mouseY, state);
    }

    private boolean trySelectChallengeAt(int mouseX, int mouseY) {
        int rowX = layout.listLeft + 10;
        int rowW = layout.listRight - layout.listLeft - 22;
        if (mouseX < rowX || mouseX > rowX + rowW
                || mouseY < layout.listContentTop || mouseY > layout.listContentBottom) {
            return false;
        }
        ChallengeId[] all = ChallengeId.values();
        int y = layout.listContentTop - listScroll.getOffset();
        for (ChallengeId id : all) {
            if (mouseY >= y && mouseY < y + LIST_ROW_H) {
                if (id != selected) {
                    selected = id;
                    tierScroll.reset();
                    initGui();
                }
                return true;
            }
            y += LIST_ROW_PITCH;
        }
        return false;
    }

    @Override
    public void handleMouseInput() throws IOException {
        super.handleMouseInput();
        int mx = org.lwjgl.input.Mouse.getEventX() * width / mc.displayWidth;
        int my = height - org.lwjgl.input.Mouse.getEventY() * height / mc.displayHeight - 1;
        if (mx >= layout.listLeft && mx <= layout.listRight
                && my >= layout.listTop && my <= layout.listBottom) {
            listScroll.handleMouseWheel();
        } else if (mx >= layout.detailLeft && mx <= layout.detailRight
                && my >= layout.tierListTop && my <= layout.tierListBottom) {
            tierScroll.handleMouseWheel();
        }
    }

    @Override
    protected void actionPerformed(GuiButton button) throws IOException {
        switch (button.id) {
            case ID_BACK:
                GomodMenuTransitions.returnToParentOrMainMenu(mc, parent);
                break;
            case ID_HUD:
                BlitzChallenges.setHudEnabled(!BlitzChallenges.isHudEnabled());
                initGui();
                break;
            case ID_HUD_SETTINGS:
                mc.displayGuiScreen(new BlitzChallengesHUDGUI(this));
                break;
            case ID_CANCEL:
                BlitzChallenges.stopChallenge();
                initGui();
                break;
            case ID_START:
                if (selected != null && canStartSelected()) {
                    int tier = BlitzChallenges.getNextAvailableTierIndex(selected);
                    if (BlitzChallenges.startChallenge(selected, tier)) {
                        initGui();
                    }
                }
                break;
            case ID_BADGES:
                mc.displayGuiScreen(new BlitzChallengeBadgeGUI(this,
                        selected != null && BlitzChallenges.isFullyCompleted(selected) ? selected : null));
                break;
            default:
                break;
        }
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) throws IOException {
        if (keyCode == 1) {
            GomodMenuTransitions.returnToParentOrMainMenu(mc, parent);
            return;
        }
        super.keyTyped(typedChar, keyCode);
    }

    @Override
    public boolean shouldBlockGomodMenuMovementAndDragLook() {
        return false;
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }

    private boolean canStartSelected() {
        return selected != null
                && !BlitzChallenges.isFullyCompleted(selected)
                && !BlitzChallenges.hasActiveChallenge();
    }

    private String startButtonLabel() {
        if (selected == null) {
            return "Select a challenge";
        }
        if (BlitzChallenges.isFullyCompleted(selected)) {
            return "All tiers complete!";
        }
        if (BlitzChallenges.hasActiveChallenge()) {
            return "Finish active challenge first";
        }
        int tierIndex = BlitzChallenges.getNextAvailableTierIndex(selected);
        return "Start Tier " + BlitzChallenges.formatTierRoman(tierIndex)
                + " (" + selected.formatTierTargetLabel(tierIndex) + ")";
    }

    private String hudButtonLabel() {
        return EnumChatFormatting.YELLOW + "Sidebar: "
                + (BlitzChallenges.isHudEnabled()
                ? EnumChatFormatting.GREEN + "ON"
                : EnumChatFormatting.RED + "OFF");
    }

    private String badgesButtonLabel() {
        return EnumChatFormatting.GOLD + "Badges "
                + EnumChatFormatting.AQUA + BlitzChallengeBadgeEquip.getUnlockedBadgeCount() + "/7";
    }

    private void drawPanel(int left, int top, int right, int bottom) {
        SocialDraw.roundedRect(left, top + 3, right, bottom + 3, 7, 0x30000000);
        SocialDraw.roundedBorder(left, top, right, bottom, 7, PANEL_BG, PANEL_BORDER);
    }

    private void drawFitted(String text, float anchorX, float y, int maxWidth,
                            float requestedScale, int color, int alignment) {
        if (text == null || maxWidth <= 0) {
            return;
        }
        int textWidth = Math.max(1, fontRendererObj.getStringWidth(text));
        float scale = Math.min(requestedScale, maxWidth / (float) (textWidth + 1));
        float minimumScale = Math.min(0.72F, requestedScale);
        if (scale < minimumScale) {
            scale = minimumScale;
            text = trim(text, Math.max(1, (int) (maxWidth / scale) - 1));
            textWidth = fontRendererObj.getStringWidth(text);
        }
        float x = alignment == 1 ? anchorX - textWidth * scale / 2.0F
                : alignment == 2 ? anchorX - textWidth * scale : anchorX;
        GlStateManager.pushMatrix();
        try {
            GlStateManager.translate(x, y, 0);
            GlStateManager.scale(scale, scale, 1.0F);
            fontRendererObj.drawStringWithShadow(text, 0, 0, color);
        } finally {
            GlStateManager.popMatrix();
            GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        }
    }

    private String trim(String text, int maxWidth) {
        if (text == null || maxWidth <= 0) {
            return "";
        }
        if (fontRendererObj.getStringWidth(text) <= maxWidth) {
            return text;
        }
        int suffixWidth = fontRendererObj.getStringWidth("...");
        if (suffixWidth >= maxWidth) {
            return fontRendererObj.trimStringToWidth(text, maxWidth);
        }
        return fontRendererObj.trimStringToWidth(text, maxWidth - suffixWidth) + "...";
    }

    private List<String> wrapPlainLines(String text, int maxWidth) {
        List<String> out = new ArrayList<>();
        if (text == null || text.isEmpty()) {
            return out;
        }
        String plain = text.replaceAll("\u00A7.", "");
        String[] words = plain.split(" ");
        StringBuilder line = new StringBuilder();
        for (String word : words) {
            String trial = line.length() == 0 ? word : line + " " + word;
            if (fontRendererObj.getStringWidth(trial) > maxWidth && line.length() > 0) {
                out.add(line.toString());
                line = new StringBuilder(word);
            } else {
                line = new StringBuilder(trial);
            }
        }
        if (line.length() > 0) {
            out.add(line.toString());
        }
        if (out.isEmpty()) {
            out.add(plain);
        }
        return out;
    }

    private final class ChallengeActionButton extends GuiButton {
        private final int accent;

        ChallengeActionButton(int id, int x, int y, int width, String text, int accent) {
            super(id, x, y, width, BTN_H, text);
            this.accent = accent;
        }

        @Override
        public void drawButton(Minecraft client, int mouseX, int mouseY) {
            if (!visible) {
                return;
            }
            boolean over = enabled && mouseX >= xPosition && mouseX < xPosition + width
                    && mouseY >= yPosition && mouseY < yPosition + height;
            int textColor = !enabled ? MUTED : (over ? accent : TEXT);
            int bg = !enabled ? 0x9012181F : (over ? 0xFF1F2B35 : PANEL_BG);
            int border = !enabled ? DIVIDER : (over ? accent : PANEL_BORDER);
            float textY = yPosition + (height - 8.0F) / 2.0F;
            SocialDraw.roundedBorder(xPosition, yPosition, xPosition + width, yPosition + height,
                    5, bg, border);
            drawFitted(displayString, xPosition + width / 2.0F, textY, width - 10, 1.0F, textColor, 1);
        }
    }

    private static final class Layout {
        int listLeft, listTop, listRight, listBottom, listContentTop, listContentBottom;
        int detailLeft, detailTop, detailRight, detailBottom;
        int activeBannerTop, activeBannerBottom;
        int summaryTop, descCardTop, descCardBottom;
        List<String> descLines = new ArrayList<>();
        int tiersHeadingY, tierListTop, tierListBottom;
        int startButtonY, footerY;
    }
}
