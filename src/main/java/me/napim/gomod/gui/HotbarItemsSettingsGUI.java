package me.napim.gomod.gui;

import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.item.ItemStack;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.ResourceLocation;

import java.io.IOException;
import java.util.Arrays;
import java.util.Collections;

/** Shared hotbar preview and input for Blitz pre-game and spectator items. */
abstract class HotbarItemsSettingsGUI<T extends Enum<T>> extends GuiScreen {
    protected static final int HOTBAR_HEIGHT = 22;
    private static final int HOTBAR_WIDTH = 182;
    private static final int HOTBAR_SLOTS = 9;
    private static final int SLOT_STEP = 20;
    private static final ResourceLocation WIDGETS = new ResourceLocation("textures/gui/widgets.png");

    private int hotbarLeft;
    private int hotbarTop;
    private T selectedItem;
    private T draggingItem;
    private int dragStartX;
    private int dragStartY;
    private boolean dragMoved;

    protected abstract boolean isReservedSlot(int slot);
    protected abstract ItemStack reservedIcon(int slot);
    protected abstract String reservedLabel(int slot);
    protected abstract T itemAtSlot(int slot);
    protected abstract int getSlot(T item);
    protected abstract boolean isItemEnabled(T item);
    protected abstract ItemStack getItemIcon(T item);
    protected abstract String getItemLabel(T item);
    protected abstract void moveItem(T item, int slot);

    protected final void positionHotbar(int centerX, int top) {
        hotbarLeft = centerX - HOTBAR_WIDTH / 2;
        hotbarTop = top;
        clearSelection();
    }

    private int slotX(int slot) {
        return hotbarLeft + 1 + (slot - 1) * SLOT_STEP;
    }

    private int slotUnderMouse(int x, int y) {
        int offset = x - hotbarLeft - 1;
        if (offset < 0 || offset >= HOTBAR_SLOTS * SLOT_STEP || y < hotbarTop || y >= hotbarTop + HOTBAR_HEIGHT) {
            return -1;
        }
        return offset / SLOT_STEP + 1;
    }

    private T carriedItem() {
        return isDraggingHotbarItem() ? draggingItem : selectedItem;
    }

    protected final boolean isDraggingHotbarItem() {
        return draggingItem != null && dragMoved;
    }

    protected final void drawHotbarPicker(int mouseX, int mouseY) {
        T carried = carriedItem();
        String prompt = carried == null
                ? EnumChatFormatting.GRAY + "Drag or click an item to move it"
                : EnumChatFormatting.YELLOW + "Place " + EnumChatFormatting.WHITE + getItemLabel(carried);
        GuiHeader.drawTitleCenteredWithShadow(fontRendererObj, prompt, width, hotbarTop - 13, 0xFFFFFF);

        GlStateManager.color(1, 1, 1, 1);
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        mc.getTextureManager().bindTexture(WIDGETS);
        drawTexturedModalRect(hotbarLeft, hotbarTop, 0, 0, HOTBAR_WIDTH, HOTBAR_HEIGHT);
        int hovered = slotUnderMouse(mouseX, mouseY);
        int selector = hovered > 0 && !isReservedSlot(hovered) ? hovered : carried == null ? -1 : getSlot(carried);
        if (selector > 0) {
            drawTexturedModalRect(slotX(selector) - 2, hotbarTop - 1, 0, 22, 24, 22);
        }
        GlStateManager.disableBlend();

        for (int slot = 1; slot <= HOTBAR_SLOTS; slot++) {
            int x = slotX(slot);
            int y = hotbarTop + 1;
            if (isReservedSlot(slot)) {
                ItemStack icon = reservedIcon(slot);
                if (icon == null) {
                    drawCenteredString(fontRendererObj, Integer.toString(slot), x + 10, y + 6, 0xBBBBBB);
                } else {
                    renderIcon(icon, x + 2, y + 2);
                }
                drawRect(x + 1, y + 1, x + 19, y + 19, 0x66101014);
                continue;
            }
            T item = itemAtSlot(slot);
            if (item == null) continue;
            if (item == carried) {
                if (slot != selector) drawRect(x + 1, y + 1, x + 19, y + 19, 0x55FFB84D);
                continue;
            }
            renderIcon(getItemIcon(item), x + 2, y + 2);
            if (!isItemEnabled(item)) drawRect(x + 1, y + 1, x + 19, y + 19, 0x77141418);
        }
        if (carried != null) renderIcon(getItemIcon(carried), mouseX - 8, mouseY - 8);
    }

    private void renderIcon(ItemStack stack, int x, int y) {
        if (stack == null) return;
        float z = mc.getRenderItem().zLevel;
        GlStateManager.pushMatrix();
        try {
            GlStateManager.color(1, 1, 1, 1);
            GlStateManager.enableDepth();
            RenderHelper.enableGUIStandardItemLighting();
            mc.getRenderItem().zLevel = 200.0F;
            mc.getRenderItem().renderItemAndEffectIntoGUI(stack, x, y);
        } finally {
            mc.getRenderItem().zLevel = z;
            RenderHelper.disableStandardItemLighting();
            GlStateManager.disableDepth();
            GlStateManager.color(1, 1, 1, 1);
            GlStateManager.popMatrix();
        }
    }

    protected final void drawHotbarTooltip(int mouseX, int mouseY) {
        if (isDraggingHotbarItem()) return;
        int slot = slotUnderMouse(mouseX, mouseY);
        if (slot < 0) return;
        if (isReservedSlot(slot)) {
            drawHoveringText(Collections.singletonList(reservedLabel(slot)), mouseX, mouseY);
            return;
        }
        T occupant = itemAtSlot(slot);
        if (selectedItem != null) {
            String action = occupant != null && occupant != selectedItem
                    ? "Swap with " + getItemLabel(occupant)
                    : "Place " + getItemLabel(selectedItem) + " here";
            drawHoveringText(Collections.singletonList(EnumChatFormatting.YELLOW + "Slot " + slot + " \u00b7 "
                    + EnumChatFormatting.GRAY + action), mouseX, mouseY);
        } else if (occupant != null) {
            drawHoveringText(Arrays.asList(EnumChatFormatting.AQUA + getItemLabel(occupant)
                    + (isItemEnabled(occupant) ? "" : EnumChatFormatting.RED + " (OFF)"),
                    EnumChatFormatting.GRAY + "Drag or click to move to another slot"), mouseX, mouseY);
        } else {
            drawHoveringText(Collections.singletonList(EnumChatFormatting.GRAY + "Slot " + slot + " (Empty)"),
                    mouseX, mouseY);
        }
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int button) throws IOException {
        if (button == 1 && (selectedItem != null || draggingItem != null)) {
            clearSelection();
            return;
        }
        if (button == 0) {
            int slot = slotUnderMouse(mouseX, mouseY);
            if (slot > 0) {
                if (isReservedSlot(slot)) return;
                if (selectedItem != null) {
                    placeItem(selectedItem, slot);
                    clearSelection();
                    return;
                }
                T item = itemAtSlot(slot);
                if (item != null) {
                    draggingItem = item;
                    dragStartX = mouseX;
                    dragStartY = mouseY;
                    dragMoved = false;
                    return;
                }
            } else {
                clearSelection();
            }
        }
        super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    protected void mouseClickMove(int x, int y, int button, long timeSinceLastClick) {
        if (draggingItem != null && button == 0) {
            int dx = x - dragStartX;
            int dy = y - dragStartY;
            if (dx * dx + dy * dy >= 9) dragMoved = true;
        }
        super.mouseClickMove(x, y, button, timeSinceLastClick);
    }

    @Override
    protected void mouseReleased(int mouseX, int mouseY, int button) {
        if (draggingItem != null && button == 0) {
            if (dragMoved) {
                placeItem(draggingItem, slotUnderMouse(mouseX, mouseY));
            } else {
                selectedItem = draggingItem;
                playClick();
            }
            draggingItem = null;
            dragMoved = false;
            return;
        }
        super.mouseReleased(mouseX, mouseY, button);
    }

    private void placeItem(T item, int slot) {
        if (slot > 0 && !isReservedSlot(slot) && getSlot(item) != slot) {
            moveItem(item, slot);
            playClick();
        }
    }

    private void clearSelection() {
        selectedItem = null;
        draggingItem = null;
        dragMoved = false;
    }

    private void playClick() {
        if (mc != null && mc.getSoundHandler() != null) {
            mc.getSoundHandler().playSound(PositionedSoundRecord.create(new ResourceLocation("gui.button.press"), 1.0F));
        }
    }
}
