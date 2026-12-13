package me.napim.gomod.gui;

import me.napim.gomod.features.HypixelNickSkinsCatalog;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import net.minecraft.util.EnumChatFormatting;
import org.lwjgl.input.Keyboard;
import org.lwjgl.input.Mouse;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Random;

/**
 * Chest-style paged skin picker for Hypixel MVP++ {@code /nick} skins (7x3 grid, 21 skins/page).
 */
public class HypixelNickSkinPickerGUI extends GuiScreen implements GomodMenuKeyboardCaptureGuard {

    public interface SelectionCallback {
        void onSkinSelected(HypixelNickSkinsCatalog.Entry entry);
    }

    private static final int COLS = 7;
    private static final int ROWS = 3;
    private static final int PAGE_SIZE = COLS * ROWS;

    private static final int BTN_PREV = 1;
    private static final int BTN_NEXT = 2;
    private static final int BTN_RANDOM = 3;
    private static final int BTN_BACK = 4;

    private static final int TILE_W = 58;
    private static final int TILE_H = 44;
    private static final int TILE_GAP_X = 6;
    private static final int TILE_GAP_Y = 6;
    private static final int HEAD_SIZE = 24;

    private final GuiScreen parent;
    private final SelectionCallback callback;
    private final String initialSkinName;
    private final Random random = new Random();

    private GuiTextField searchField;
    private GuiButton prevButton;
    private GuiButton nextButton;
    private GuiButton randomButton;
    private GuiButton backButton;

    private final List<HypixelNickSkinsCatalog.Entry> filtered = new ArrayList<HypixelNickSkinsCatalog.Entry>();
    private String lastQuery = "";
    private int page = 0;

    private int gridLeft;
    private int gridTop;
    private int bottomBarY;

    public HypixelNickSkinPickerGUI(GuiScreen parent, String currentSkinName, SelectionCallback callback) {
        this.parent = parent;
        this.initialSkinName = currentSkinName == null ? "" : currentSkinName.trim();
        this.callback = callback;
    }

    @Override
    public void initGui() {
        Keyboard.enableRepeatEvents(true);
        this.buttonList.clear();

        int gridW = COLS * TILE_W + (COLS - 1) * TILE_GAP_X;
        int topControlsY = GuiHeader.STANDARD_SUBTITLE_Y + 18;
        int searchW = Math.max(120, gridW - 64 - 56 - 10);

        this.gridLeft = (this.width - gridW) / 2;
        this.gridTop = topControlsY + 26;
        int gridH = ROWS * TILE_H + (ROWS - 1) * TILE_GAP_Y;
        this.bottomBarY = this.gridTop + gridH + 10;

        this.searchField = new GuiTextField(0, this.fontRendererObj, this.gridLeft, topControlsY, searchW, 20);
        this.searchField.setMaxStringLength(48);
        this.searchField.setText(this.lastQuery);
        this.searchField.setFocused(true);

        int randomX = this.gridLeft + searchW + 5;
        int backX = randomX + 64 + 5;
        this.randomButton = new GuiButton(BTN_RANDOM, randomX, topControlsY, 64, 20, EnumChatFormatting.GOLD + "Random");
        this.backButton = new GuiButton(BTN_BACK, backX, topControlsY, 56, 20, "Back");

        this.prevButton = new GuiButton(BTN_PREV, this.gridLeft, this.bottomBarY, 70, 20, "< Prev");
        this.nextButton = new GuiButton(BTN_NEXT, this.gridLeft + gridW - 70, this.bottomBarY, 70, 20, "Next >");

        this.buttonList.add(this.randomButton);
        this.buttonList.add(this.backButton);
        this.buttonList.add(this.prevButton);
        this.buttonList.add(this.nextButton);

        rebuildFiltered(false);
        if (this.lastQuery.isEmpty() && !this.initialSkinName.isEmpty()) {
            jumpToEntryPage(this.initialSkinName);
        }
        updatePaginationButtons();
    }

    @Override
    public void onGuiClosed() {
        Keyboard.enableRepeatEvents(false);
    }

    private void jumpToEntryPage(String skinName) {
        for (int i = 0; i < this.filtered.size(); i++) {
            if (this.filtered.get(i).name.equalsIgnoreCase(skinName)) {
                this.page = i / PAGE_SIZE;
                return;
            }
        }
    }

    private void rebuildFiltered(boolean resetPage) {
        String q = this.searchField == null ? "" : this.searchField.getText().trim().toLowerCase(Locale.ROOT);
        this.lastQuery = this.searchField == null ? "" : this.searchField.getText();
        this.filtered.clear();
        for (HypixelNickSkinsCatalog.Entry entry : HypixelNickSkinsCatalog.getEntries()) {
            if (q.isEmpty() || entry.name.toLowerCase(Locale.ROOT).contains(q)) {
                this.filtered.add(entry);
            }
        }
        if (resetPage) {
            this.page = 0;
        } else {
            clampPage();
        }
        updatePaginationButtons();
    }

    private int totalPages() {
        return Math.max(1, (this.filtered.size() + PAGE_SIZE - 1) / PAGE_SIZE);
    }

    private void clampPage() {
        int maxPage = totalPages() - 1;
        if (this.page < 0) {
            this.page = 0;
        } else if (this.page > maxPage) {
            this.page = maxPage;
        }
    }

    private void updatePaginationButtons() {
        clampPage();
        int pages = totalPages();
        if (this.prevButton != null) {
            this.prevButton.enabled = this.page > 0;
        }
        if (this.nextButton != null) {
            this.nextButton.enabled = this.page + 1 < pages;
        }
        if (this.randomButton != null) {
            this.randomButton.enabled = !HypixelNickSkinsCatalog.getEntries().isEmpty();
        }
    }

    @Override
    protected void actionPerformed(GuiButton button) throws IOException {
        if (button == null) {
            return;
        }
        switch (button.id) {
            case BTN_PREV:
                if (this.page > 0) {
                    this.page--;
                    updatePaginationButtons();
                }
                break;
            case BTN_NEXT:
                if (this.page + 1 < totalPages()) {
                    this.page++;
                    updatePaginationButtons();
                }
                break;
            case BTN_RANDOM:
                List<HypixelNickSkinsCatalog.Entry> pool = this.filtered.isEmpty()
                        ? HypixelNickSkinsCatalog.getEntries()
                        : this.filtered;
                if (!pool.isEmpty()) {
                    selectAndClose(pool.get(this.random.nextInt(pool.size())));
                }
                break;
            case BTN_BACK:
                goBack();
                break;
            default:
                break;
        }
    }

    private void selectAndClose(HypixelNickSkinsCatalog.Entry entry) {
        if (entry != null && this.callback != null) {
            this.callback.onSkinSelected(entry);
        }
        goBack();
    }

    private void goBack() {
        if (this.mc != null) {
            this.mc.displayGuiScreen(this.parent);
        }
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) throws IOException {
        if (keyCode == 1) {
            goBack();
            return;
        }
        if (this.searchField != null && this.searchField.textboxKeyTyped(typedChar, keyCode)) {
            rebuildFiltered(true);
            return;
        }
        if (keyCode == 203 && this.page > 0) {
            this.page--;
            updatePaginationButtons();
            return;
        }
        if (keyCode == 205 && this.page + 1 < totalPages()) {
            this.page++;
            updatePaginationButtons();
            return;
        }
        super.keyTyped(typedChar, keyCode);
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) throws IOException {
        super.mouseClicked(mouseX, mouseY, mouseButton);
        if (this.searchField != null) {
            this.searchField.mouseClicked(mouseX, mouseY, mouseButton);
        }
        if (mouseButton == 0) {
            HypixelNickSkinsCatalog.Entry hovered = entryAt(mouseX, mouseY);
            if (hovered != null) {
                selectAndClose(hovered);
            }
        }
    }

    @Override
    public void handleMouseInput() throws IOException {
        super.handleMouseInput();
        int wheel = Mouse.getEventDWheel();
        if (wheel > 0 && this.page > 0) {
            this.page--;
            updatePaginationButtons();
        } else if (wheel < 0 && this.page + 1 < totalPages()) {
            this.page++;
            updatePaginationButtons();
        }
    }

    @Override
    public void updateScreen() {
        if (this.searchField != null) {
            this.searchField.updateCursorCounter();
        }
    }

    private HypixelNickSkinsCatalog.Entry entryAt(int mouseX, int mouseY) {
        int start = this.page * PAGE_SIZE;
        int end = Math.min(this.filtered.size(), start + PAGE_SIZE);
        for (int idx = start; idx < end; idx++) {
            int local = idx - start;
            int col = local % COLS;
            int row = local / COLS;
            int tx = this.gridLeft + col * (TILE_W + TILE_GAP_X);
            int ty = this.gridTop + row * (TILE_H + TILE_GAP_Y);
            if (mouseX >= tx && mouseX < tx + TILE_W && mouseY >= ty && mouseY < ty + TILE_H) {
                return this.filtered.get(idx);
            }
        }
        return null;
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        this.drawDefaultBackground();

        GuiHeader.drawTitleCenteredAtWithShadow(this.fontRendererObj,
                EnumChatFormatting.LIGHT_PURPLE.toString() + EnumChatFormatting.BOLD + "Hypixel Nick Skins",
                this.width / 2, GuiHeader.STANDARD_TITLE_Y, 0xFFFFFF);

        String selText = this.initialSkinName.isEmpty()
                ? EnumChatFormatting.DARK_GRAY + "None"
                : EnumChatFormatting.GREEN + this.initialSkinName;
        String subtitle = EnumChatFormatting.GRAY + "" + this.filtered.size() + " skins"
                + EnumChatFormatting.DARK_GRAY + " | "
                + EnumChatFormatting.GRAY + "Selected: " + selText;
        this.drawCenteredString(this.fontRendererObj, subtitle, this.width / 2, GuiHeader.STANDARD_SUBTITLE_Y, 0xFFFFFF);

        if (this.searchField != null) {
            this.searchField.drawTextBox();
            if (this.searchField.getText().isEmpty() && !this.searchField.isFocused()) {
                this.fontRendererObj.drawStringWithShadow(
                        EnumChatFormatting.DARK_GRAY + "Search skin name...",
                        this.searchField.xPosition + 5,
                        this.searchField.yPosition + 6,
                        0x777777);
            }
        }

        HypixelNickSkinsCatalog.Entry hoveredEntry = null;
        int start = this.page * PAGE_SIZE;
        int end = Math.min(this.filtered.size(), start + PAGE_SIZE);
        for (int idx = start; idx < end; idx++) {
            HypixelNickSkinsCatalog.Entry entry = this.filtered.get(idx);
            int local = idx - start;
            int col = local % COLS;
            int row = local / COLS;
            int tx = this.gridLeft + col * (TILE_W + TILE_GAP_X);
            int ty = this.gridTop + row * (TILE_H + TILE_GAP_Y);
            boolean hovered = mouseX >= tx && mouseX < tx + TILE_W && mouseY >= ty && mouseY < ty + TILE_H;
            boolean selected = !this.initialSkinName.isEmpty() && entry.name.equalsIgnoreCase(this.initialSkinName);
            if (hovered) {
                hoveredEntry = entry;
            }

            int bg = selected ? 0x99264B2E : (hovered ? 0x99353B48 : 0x88161920);
            int border = selected ? 0xFF55FF55 : (hovered ? 0xFFFFD54F : 0xFF3E4452);
            Gui.drawRect(tx, ty, tx + TILE_W, ty + TILE_H, bg);
            drawTileBorder(tx, ty, TILE_W, TILE_H, border);

            int headX = tx + (TILE_W - HEAD_SIZE) / 2;
            int headY = ty + 5;
            PlayerHeadTextureUtil.drawSkinUrlHeadPreview(entry.hash, headX, headY, HEAD_SIZE);

            String label = ellipsize(entry.name, TILE_W - 6);
            int labelColor = selected ? 0x55FF55 : (hovered ? 0xFFFFAA : 0xE0E0E0);
            int labelW = this.fontRendererObj.getStringWidth(label);
            this.fontRendererObj.drawStringWithShadow(label, tx + (TILE_W - labelW) / 2, ty + HEAD_SIZE + 8, labelColor);
        }

        if (this.filtered.isEmpty()) {
            this.drawCenteredString(this.fontRendererObj,
                    EnumChatFormatting.RED + "No Hypixel skins match your search.",
                    this.width / 2, this.gridTop + 50, 0xFFFFFF);
        }

        String pageLabel = EnumChatFormatting.GRAY + "Page " + (this.page + 1) + " / " + totalPages();
        this.drawCenteredString(this.fontRendererObj, pageLabel, this.width / 2, this.bottomBarY + 6, 0xFFFFFF);

        super.drawScreen(mouseX, mouseY, partialTicks);

        if (hoveredEntry != null) {
            String modelTag = hoveredEntry.isSlim()
                    ? EnumChatFormatting.AQUA + "Model: Slim (Alex)"
                    : EnumChatFormatting.GRAY + "Model: Classic (Steve)";
            this.drawHoveringText(Arrays.asList(
                    EnumChatFormatting.GREEN + hoveredEntry.name,
                    modelTag,
                    EnumChatFormatting.DARK_GRAY + "Click to select"
            ), mouseX, mouseY);
        }
    }

    private void drawTileBorder(int x, int y, int w, int h, int color) {
        Gui.drawRect(x, y, x + w, y + 1, color);
        Gui.drawRect(x, y + h - 1, x + w, y + h, color);
        Gui.drawRect(x, y, x + 1, y + h, color);
        Gui.drawRect(x + w - 1, y, x + w, y + h, color);
    }

    private String ellipsize(String text, int maxWidth) {
        if (text == null) {
            return "";
        }
        if (this.fontRendererObj.getStringWidth(text) <= maxWidth) {
            return text;
        }
        String trimmed = this.fontRendererObj.trimStringToWidth(text, Math.max(4, maxWidth - this.fontRendererObj.getStringWidth("...")));
        return trimmed + "...";
    }

    @Override
    public boolean shouldBlockGomodMenuMovementAndDragLook() {
        return GomodMenuKeyboardCaptureGuards.anyTextFieldFocused(this.searchField);
    }

    @Override
    public boolean doesGuiPauseGame() {
        return false;
    }
}
