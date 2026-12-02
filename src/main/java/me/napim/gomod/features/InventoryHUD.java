/*
 * Decompiled with CFR 0.152.
 * 
 * Could not load the following classes:
 *  net.minecraft.client.Minecraft
 *  net.minecraft.client.gui.Gui
 *  net.minecraft.client.gui.ScaledResolution
 *  net.minecraft.client.renderer.GlStateManager
 *  net.minecraft.client.renderer.RenderHelper
 *  net.minecraft.item.ItemArmor
 *  net.minecraft.item.ItemStack
 *  net.minecraft.util.EnumChatFormatting
 *  net.minecraft.util.ResourceLocation
 */
package me.napim.gomod.features;

import me.napim.gomod.Main;
import me.napim.gomod.features.ConfigManager;
import me.napim.gomod.features.UselessItemOverlay;
import me.napim.gomod.gui.InventoryHUDGUI;
import me.napim.gomod.gui.FriendInventoryHUDGUI;
import me.napim.gomod.gui.HudModuleTextDraw;
import me.napim.gomod.gui.HudEditorBackgroundMask;
import me.napim.gomod.shareinv.ShareInvManager;
import me.napim.gomod.util.HudGlState;
import me.napim.gomod.util.HudGuiItemIcon;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.renderer.entity.RenderItem;
import net.minecraft.client.network.NetworkPlayerInfo;
import net.minecraft.client.resources.DefaultPlayerSkin;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Item;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.ResourceLocation;
import net.minecraft.client.renderer.ThreadDownloadImageData;
import net.minecraft.client.renderer.texture.ITextureObject;
import net.minecraft.client.renderer.texture.TextureManager;

import org.lwjgl.input.Mouse;

import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

public class InventoryHUD {
    /**
     * Friend ShareInv hotbar: extra downward offset for items (× {@code tScale}). Increase to move items down.
     */
    private static final float FRIEND_HOTBAR_ITEM_DY = 1.5f;
    /**
     * Friend held-slot frame: added to item top Y (× {@code tScale}). More negative = frame moves up relative to items.
     */
    private static final float FRIEND_HOTBAR_HELD_FRAME_DY = +1.0f;

    private static final Map<String, ResourceLocation> SHAREINV_MINOTAR_SKINS = new ConcurrentHashMap<>();

    /** Deferred so the tooltip draws after item quads (depth / z) and after other HUD layers in the same frame. */
    private static ItemStack shareInvTooltipStack;
    private static int shareInvTooltipMouseX;
    private static int shareInvTooltipMouseY;
    /** Tooltip content is stable for a remote ShareInv snapshot; don't rebuild it on every hovered frame. */
    private static ItemStack cachedShareInvTooltipStack;
    private static Item cachedShareInvTooltipItem;
    private static EntityPlayer cachedShareInvTooltipPlayer;
    private static int cachedShareInvTooltipStackSize;
    private static int cachedShareInvTooltipDamage;
    private static boolean cachedShareInvTooltipAdvanced;
    private static List<String> cachedShareInvTooltipLines;

    /** Per-world-tick peer lookup cache for {@link #renderTeammateShareInvHud}. */
    private static String cachedPeerRawName;
    private static int cachedPeerWorldId = Integer.MIN_VALUE;
    private static long cachedPeerWorldTime = Long.MIN_VALUE;
    private static Object cachedPeerNetHandler;
    private static String cachedPeerDisplayName = "";
    private static EntityPlayer cachedPeerEntity;
    private static ResourceLocation cachedPeerSkin;

    /** Cached HUD stat strings/widths to avoid per-frame {@code String.format} and width measurement. */
    private static int cachedHpBits = Integer.MIN_VALUE;
    private static int cachedHpMaxBits = Integer.MIN_VALUE;
    private static FontRenderer cachedHpFr;
    private static String cachedHpText = "";
    private static int cachedHpWidth;

    private static int cachedXpLevel = Integer.MIN_VALUE;
    private static int cachedXpPct = -1;
    private static FontRenderer cachedXpFr;
    private static String cachedXpLevelStr = "";
    private static String cachedXpSuffixStr = "";
    private static int cachedXpTotalWidth;

    private static long cachedDistTenths = Long.MIN_VALUE;
    private static long cachedDistVertTenths = Long.MIN_VALUE;
    private static int cachedDistArrowKind = -1;
    private static boolean cachedDistVertical;
    private static FontRenderer cachedDistFr;
    private static String cachedDistText = "";
    private static int cachedDistWidth;

    /** Friend HUD preview: fixed UUID so the label/head stay correct if the player renames. */
    private static final UUID FRIEND_HUD_PREVIEW_UUID = UUID.fromString("88e6c095-dc99-4b8a-aa49-c5ace4e18784");
    private static final String FRIEND_HUD_PREVIEW_NAME = "SaturnAndJupiter";

    /** Same preview label/head as friend ShareInv HUD editor. */
    public static String getFriendHudPreviewDisplayName() {
        return FRIEND_HUD_PREVIEW_NAME;
    }

    public static void drawFriendHudPreviewHead(Minecraft mc, int x, int y, int size) {
        if (mc == null || size < 1) {
            return;
        }
        drawTeammatePlayerHead(mc, FRIEND_HUD_PREVIEW_NAME, null, x, y, size, true);
    }

    /** Tab list / Minotar face for incoming screenshot toast (sender may not be in the world). */
    public static void drawIncomingScreenshotSenderHead(Minecraft mc, String playerName, int x, int y, int size) {
        if (mc == null || playerName == null || playerName.isEmpty() || size < 1) {
            return;
        }
        EntityPlayer peer = null;
        try {
            if (mc.theWorld != null && mc.thePlayer != null) {
                for (EntityPlayer p : mc.theWorld.playerEntities) {
                    if (p != mc.thePlayer && p.getName().equalsIgnoreCase(playerName)) {
                        peer = p;
                        break;
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        drawTeammatePlayerHead(mc, playerName, peer, x, y, size, false);
    }

    private static ResourceLocation inventoryTexture = null;
    private static boolean textureLoaded = false;
    /** When true, {@link #render()} is being called from a settings GUI so it draws above the menu. */
    private static boolean drawingOnSettingsGui = false;
    private static boolean enabled = false;
    private static boolean showEmpty = false;
    private static boolean force = false;
    private static int customX = 362;
    private static int customY = 331;
    private static float scale = 0.8125f;
    private static int backgroundOpacity = 110;
    private static int backgroundColor = 0;

    private static ResourceLocation getInventoryTexture() {
        if (inventoryTexture == null) {
            inventoryTexture = new ResourceLocation("textures/gui/container/inventory.png");
        }
        return inventoryTexture;
    }

    public static void loadSettings() {
        enabled = ConfigManager.isInventoryHUDEnabled();
        showEmpty = ConfigManager.isInventoryHUDShowEmpty();
        force = ConfigManager.isInventoryHUDForce();
        customX = ConfigManager.getInventoryHUDCustomX();
        customY = ConfigManager.getInventoryHUDCustomY();
        scale = ConfigManager.getInventoryHUDScale();
        backgroundOpacity = ConfigManager.getInventoryHUDBackgroundOpacity();
        backgroundColor = ConfigManager.getInventoryHUDBackgroundColor();
    }

    public static void saveSettings() {
        ConfigManager.setInventoryHUDEnabled(enabled);
        ConfigManager.setInventoryHUDShowEmpty(showEmpty);
        ConfigManager.setInventoryHUDForce(force);
        ConfigManager.setInventoryHUDCustomX(customX);
        ConfigManager.setInventoryHUDCustomY(customY);
        ConfigManager.setInventoryHUDScale(scale);
        ConfigManager.setInventoryHUDBackgroundOpacity(backgroundOpacity);
        ConfigManager.setInventoryHUDBackgroundColor(backgroundColor);
    }

    public static void toggle() {
        enabled = !enabled;
        InventoryHUD.saveSettings();
    }

    public static void toggleShowEmpty() {
        showEmpty = !showEmpty;
        InventoryHUD.saveSettings();
    }

    public static void toggleForce() {
        force = !force;
        InventoryHUD.saveSettings();
    }

    public static void setCustomPosition(int x, int y) {
        customX = x;
        customY = y;
        InventoryHUD.saveSettings();
    }

    public static void resetPosition() {
        customX = 362;
        customY = 331;
        InventoryHUD.saveSettings();
    }

    public static void setScale(float newScale) {
        if (newScale >= 0.5f && newScale <= 4.0f) {
            float previousScale = scale;
            if (previousScale <= 0.0f) {
                previousScale = 1.0f;
            }
            int previousBgWidth = (int)(162.0f * previousScale);
            int previousBgHeight = (int)(54.0f * previousScale);
            int newBgWidth = (int)(162.0f * newScale);
            int newBgHeight = (int)(54.0f * newScale);
            int deltaW = newBgWidth - previousBgWidth;
            int deltaH = newBgHeight - previousBgHeight;
            customX -= deltaW / 2;
            customY -= deltaH / 2;
            scale = newScale;
            InventoryHUD.saveSettings();
        } else {
            Main.sendMessage(Main.CHAT_PREFIX + EnumChatFormatting.RED + "Invalid scale! Use 0.5-4.0 (supports 1.5)");
        }
    }

    public static void setBackgroundOpacity(int newOpacity) {
        if (newOpacity >= 0 && newOpacity <= 255) {
            backgroundOpacity = newOpacity;
            InventoryHUD.saveSettings();
        } else {
            Main.sendMessage(Main.CHAT_PREFIX + EnumChatFormatting.RED + "Invalid opacity! Use 0-255 (0=transparent, 255=opaque)");
        }
    }

    private static String getPositionName(int pos) {
        switch (pos) {
            case 0: {
                return "top-left";
            }
            case 1: {
                return "top-right";
            }
            case 2: {
                return "bottom-left";
            }
            case 3: {
                return "bottom-right";
            }
        }
        return "unknown";
    }

    public static boolean isEnabled() {
        return enabled;
    }

    public static int getCustomX() {
        return customX;
    }

    public static int getCustomY() {
        return customY;
    }

    public static float getScale() {
        return scale;
    }

    /** Screen bounds matching {@link #render()} (main 9×3 inventory strip). */
    public static void getHudScreenBounds(int[] out) {
        if (out == null || out.length < 4) {
            return;
        }
        float textureSlotSize = 18.0f * scale;
        out[0] = customX;
        out[1] = customY;
        out[2] = (int) (9.0f * textureSlotSize);
        out[3] = (int) (3.0f * textureSlotSize);
    }

    /** Padding around {@link #getHudScreenBounds} for HUD editor selection (outside the drawn panel). */
    public static int getHudEditorBoundsPadding() {
        return 1;
    }

    public static int getBackgroundOpacity() {
        return backgroundOpacity;
    }

    public static void setBackgroundColor(int r, int g, int b) {
        backgroundColor = r << 16 | g << 8 | b;
        InventoryHUD.saveSettings();
        Main.sendMessage(Main.CHAT_PREFIX + EnumChatFormatting.YELLOW + "Inventory HUD background color set to RGB(" + r + ", " + g + ", " + b + ")");
    }

    public static void resetBackgroundColor() {
        backgroundColor = 0;
        InventoryHUD.saveSettings();
        Main.sendMessage(Main.CHAT_PREFIX + EnumChatFormatting.YELLOW + "Inventory HUD background color reset to default (black)");
    }

    public static int getBackgroundColor() {
        return backgroundColor;
    }

    public static boolean isShowEmpty() {
        return showEmpty;
    }

    public static boolean isForce() {
        return force;
    }

    public static String getCurrentPosition() {
        return "(" + customX + ", " + customY + ")";
    }

    private static boolean hasInventoryItems() {
        if (Minecraft.getMinecraft().thePlayer == null || Minecraft.getMinecraft().thePlayer.inventory == null) {
            return false;
        }
        for (int i = 9; i < 36; ++i) {
            ItemStack itemStack = Minecraft.getMinecraft().thePlayer.inventory.getStackInSlot(i);
            if (itemStack == null) continue;
            return true;
        }
        return false;
    }

    /** Draw inventory HUD on top of {@link InventoryHUDGUI} (not behind the dark menu background). */
    public static void renderOnInventorySettingsGui() {
        drawingOnSettingsGui = true;
        try {
            render();
        } finally {
            drawingOnSettingsGui = false;
        }
    }

    /** Draw friend inventory HUD on top of {@link FriendInventoryHUDGUI}. */
    public static void renderOnFriendInventorySettingsGui() {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null) {
            return;
        }
        drawingOnSettingsGui = true;
        try {
            renderTeammateShareInvHud(mc);
        } finally {
            drawingOnSettingsGui = false;
            shareInvTooltipStack = null;
        }
    }

    public static void render() {
        shareInvTooltipStack = null;
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null) {
            return;
        }
        boolean onInventorySettingsGui = mc.currentScreen instanceof InventoryHUDGUI;
        boolean onFriendSettingsGui = mc.currentScreen instanceof FriendInventoryHUDGUI;
        if (onInventorySettingsGui && !drawingOnSettingsGui) {
            return;
        }
        if (onFriendSettingsGui && !drawingOnSettingsGui) {
            return;
        }
        boolean configuring = onInventorySettingsGui;
        boolean configuringHudEditor = mc.currentScreen instanceof me.napim.gomod.gui.GomodHudEditorGUI;
        boolean hasPlayerInventory = mc.thePlayer != null && mc.thePlayer.inventory != null;
        boolean shareActive = ShareInvManager.isSessionActive();
        boolean drawLocal = configuring || configuringHudEditor
                || (enabled && hasPlayerInventory
                        && (force || (mc.currentScreen == null
                                && !me.napim.gomod.gui.GomodMenuCloseAnim.isActive()))
                        && (showEmpty || InventoryHUD.hasInventoryItems()));
        boolean mayDrawTeammate = (!onFriendSettingsGui || drawingOnSettingsGui)
                && (configuringHudEditor || (shareActive && hasPlayerInventory && FriendInventoryHUD.isEnabled()));
        if (!drawLocal && !mayDrawTeammate) {
            return;
        }
        ScaledResolution scaledResolution = new ScaledResolution(mc);
        if (drawLocal) {
            int x = customX;
            int y = customY;
            float textureSlotSize = 18.0f * scale;
            int inventoryWidth = (int) (9.0f * textureSlotSize);
            int inventoryHeight = (int) (3.0f * textureSlotSize);
            if (configuringHudEditor && backgroundOpacity > 0) {
                HudEditorBackgroundMask.reserveRect(x, y, x + inventoryWidth, y + inventoryHeight);
            }
            GlStateManager.enableBlend();
            GlStateManager.color(1.0f, 1.0f, 1.0f, (float) backgroundOpacity / 255.0f);
            try {
                mc.getTextureManager().bindTexture(InventoryHUD.getInventoryTexture());
                Gui.drawScaledCustomSizeModalRect(x, y, 7.0f, 83.0f, 162, 54,
                        inventoryWidth, inventoryHeight, 256.0f, 256.0f);
                textureLoaded = true;
            } catch (Exception e) {
                try {
                    int backgroundColorWithOpacity = backgroundOpacity << 24 | backgroundColor;
                    Gui.drawRect(x, y, x + inventoryWidth, y + inventoryHeight, backgroundColorWithOpacity);
                    textureLoaded = false;
                } catch (Exception ignored) {
                    textureLoaded = false;
                }
            }
            GlStateManager.color(1.0f, 1.0f, 1.0f, 1.0f);
            GlStateManager.enableBlend();
            GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
            if (hasPlayerInventory) {
                boolean drawUnderlays = BestArmorDisplay.isOverlayActiveInContext(mc)
                        || UselessItemOverlay.isOverlayActiveInContext(mc);
                if (drawUnderlays) {
                    for (int row = 0; row < 3; ++row) {
                        for (int col = 0; col < 9; ++col) {
                            int inventorySlot = row * 9 + col + 9;
                            ItemStack itemStack = mc.thePlayer.inventory.getStackInSlot(inventorySlot);
                            if (itemStack == null) continue;
                            float slotTopLeftX = (float) x + (float) col * textureSlotSize + 1.0f;
                            float slotTopLeftY = (float) y + (float) row * textureSlotSize + 0.5f;
                            GlStateManager.pushMatrix();
                            try {
                                GlStateManager.translate(slotTopLeftX, slotTopLeftY, 0.0f);
                                GlStateManager.scale(scale, scale, 1.0f);
                                InventoryQolHudUnderlay.renderSlot(inventorySlot, 0, 0, mc.thePlayer,
                                        InventoryQolHudUnderlay.SOURCE_INVENTORY_HUD);
                            } finally {
                                GlStateManager.popMatrix();
                            }
                        }
                    }
                }
                HudGuiItemIcon.beginInventoryHudItemBatch(mc);
                try {
                    for (int row = 0; row < 3; ++row) {
                        for (int col = 0; col < 9; ++col) {
                            int inventorySlot = row * 9 + col + 9;
                            ItemStack itemStack = mc.thePlayer.inventory.getStackInSlot(inventorySlot);
                            if (itemStack == null) continue;
                            float slotTopLeftX = (float) x + (float) col * textureSlotSize + 1.0f;
                            float slotTopLeftY = (float) y + (float) row * textureSlotSize + 0.5f;
                            HudGuiItemIcon.drawInventoryHudSlotInBatch(mc, itemStack, slotTopLeftX, slotTopLeftY,
                                    scale, scaledResolution);
                        }
                    }
                } finally {
                    HudGuiItemIcon.endInventoryHudItemBatch(mc);
                }
                RenderItem renderItem = mc.getRenderItem();
                FontRenderer fr = mc.fontRendererObj;
                for (int row = 0; row < 3; ++row) {
                    for (int col = 0; col < 9; ++col) {
                        int inventorySlot = row * 9 + col + 9;
                        ItemStack itemStack = mc.thePlayer.inventory.getStackInSlot(inventorySlot);
                        if (itemStack == null || (itemStack.stackSize == 1 && !itemStack.isItemDamaged())) {
                            continue;
                        }
                        float slotTopLeftX = (float) x + (float) col * textureSlotSize + 1.0f;
                        float slotTopLeftY = (float) y + (float) row * textureSlotSize + 0.5f;
                        GlStateManager.pushMatrix();
                        GlStateManager.translate(slotTopLeftX, slotTopLeftY, 0.0f);
                        GlStateManager.scale(scale, scale, 1.0f);
                        try {
                            renderItem.renderItemOverlayIntoGUI(fr, itemStack, 0, 0, null);
                        } catch (Throwable ignored) {
                        } finally {
                            GlStateManager.popMatrix();
                        }
                    }
                }
            }
        }

        if (mayDrawTeammate) {
            renderTeammateShareInvHud(mc, scaledResolution);
        }
    }

    /**
     * Draw ShareInv item tooltip queued by {@link #renderTeammateShareInvHud}. Call once per frame after all other
     * overlay HUDs (see {@link me.napim.gomod.mixins.GuiIngameMixin}).
     */
    public static void renderShareInvTooltipLast(Minecraft mc) {
        if (mc == null) {
            return;
        }
        ItemStack stack = shareInvTooltipStack;
        if (stack == null) {
            return;
        }
        if (mc.currentScreen == null || mc.thePlayer == null) {
            shareInvTooltipStack = null;
            return;
        }
        int mx = shareInvTooltipMouseX;
        int my = shareInvTooltipMouseY;
        shareInvTooltipStack = null;
        drawTeammateShareInvItemTooltip(mc, stack, mx, my);
    }

    private static ItemStack remoteStackAt(ItemStack[] remote, int slot) {
        return remote != null && slot >= 0 && slot < remote.length ? remote[slot] : null;
    }

    private static void renderTeammateShareInvHud(Minecraft mc) {
        renderTeammateShareInvHud(mc, null);
    }

    private static void renderTeammateShareInvHud(Minecraft mc, ScaledResolution scaledResolution) {
        boolean preview = mc.currentScreen instanceof FriendInventoryHUDGUI
                || mc.currentScreen instanceof me.napim.gomod.gui.GomodHudEditorGUI;
        boolean live = ShareInvManager.isSessionActive() && ShareInvManager.getPeerName() != null;
        if (!preview && !live) {
            return;
        }
        // Do not show stale remote inventory from the last session while in the main menu / not in a world.
        if (!preview && (mc.theWorld == null || mc.thePlayer == null)) {
            return;
        }
        if (!FriendInventoryHUD.isEnabled() && !preview) {
            return;
        }
        if (!preview) {
            if (!FriendInventoryHUD.isForce() && mc.currentScreen != null && !ShareInvManager.isSessionActive()) {
                return;
            }
        }
        if (scaledResolution == null) {
            scaledResolution = new ScaledResolution(mc);
        }
        HudGlState.restoreForOverlayText();
        float tScale = FriendInventoryHUD.getScale();
        int peerX = FriendInventoryHUD.getCustomX();
        int peerY = FriendInventoryHUD.getCustomY();
        int bgOpacity = FriendInventoryHUD.getBackgroundOpacity();
        int bgRgb = FriendInventoryHUD.getBackgroundColor();
        float textureSlotSize = 18.0f * tScale;
        int gap = Math.max(2, (int) (2.0f * tScale));
        int mainGridW = (int) (9.0f * textureSlotSize);

        String peerNamePlain;
        EntityPlayer peerEntity;
        ResourceLocation peerSkin;
        if (preview) {
            peerNamePlain = FRIEND_HUD_PREVIEW_NAME;
            peerEntity = null;
            peerSkin = resolvePeerSkinMinotarByUuid(mc, FRIEND_HUD_PREVIEW_UUID);
        } else {
            resolveTeammatePeerCached(mc, ShareInvManager.getPeerName());
            peerNamePlain = cachedPeerDisplayName;
            peerEntity = cachedPeerEntity;
            peerSkin = cachedPeerSkin;
        }
        int headSize = (int) Math.max(8.0f, Math.min(24.0f, 8.0f * tScale));
        drawTeammatePlayerHeadSkin(mc, peerSkin, peerX, peerY, headSize);
        int nameY = peerY + (headSize - 8) / 2;
        if (!preview && ShareInvManager.shouldAnnotatePeerMcMenu()) {
            drawFriendHudText(mc, EnumChatFormatting.AQUA + peerNamePlain + EnumChatFormatting.GRAY
                    + " (MC menu)", peerX + headSize + 4, nameY, 0xFFFFFF);
        } else {
            drawFriendHudText(mc, EnumChatFormatting.AQUA + peerNamePlain, peerX + headSize + 4, nameY, 0xFFFFFF);
        }

        int rowY = peerY + Math.max(headSize, 10) + gap;
        rowY = drawTeammateHudStatsAndDirection(mc, peerX, rowY, tScale, preview, peerEntity, mainGridW,
                scaledResolution);

        ItemStack[] remote = ShareInvManager.getRemoteSlots();
        // HUD editor / preview on main menu: don't fill slots from the last in-world ShareInv snapshot.
        if (preview && (mc.theWorld == null || mc.thePlayer == null)) {
            remote = null;
        }
        int armorTotalW = (int) (4.0f * textureSlotSize);
        int armorX = peerX + (mainGridW - armorTotalW) / 2;
        int armorY = rowY;
        int armorSlotDim = (int) textureSlotSize;
        int invY = armorY + armorSlotDim + gap;
        int invBgW = mainGridW;
        int invBgH = (int) (3.0f * textureSlotSize);
        int hotbarTop = invY + invBgH + gap;
        int hotbarDrawH = (int) Math.ceil(22.0f * tScale);
        float slotYOffset = (float) hotbarTop + 1.0f + FRIEND_HOTBAR_ITEM_DY * tScale;

        // Pass 1: all slot/panel backgrounds with a single inventory.png texture bind.
        if (HudEditorBackgroundMask.isActive() && bgOpacity > 0) {
            for (int i = 0; i < 4; i++) {
                int sx = (int) (armorX + (float) i * textureSlotSize);
                HudEditorBackgroundMask.reserveRect(sx, armorY, sx + armorSlotDim, armorY + armorSlotDim);
            }
            HudEditorBackgroundMask.reserveRect(peerX, invY, peerX + invBgW, invY + invBgH);
            HudEditorBackgroundMask.reserveRect(peerX, hotbarTop, peerX + invBgW, hotbarTop + hotbarDrawH);
        }
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        GlStateManager.color(1.0f, 1.0f, 1.0f, (float) bgOpacity / 255.0f);
        try {
            mc.getTextureManager().bindTexture(InventoryHUD.getInventoryTexture());
            for (int i = 0; i < 4; i++) {
                int sx = (int) (armorX + (float) i * textureSlotSize);
                Gui.drawScaledCustomSizeModalRect(sx, armorY, 7.0f, 83.0f, 18, 18,
                        armorSlotDim, armorSlotDim, 256.0f, 256.0f);
            }
            Gui.drawScaledCustomSizeModalRect(peerX, invY, 7.0f, 83.0f, 162, 54,
                    invBgW, invBgH, 256.0f, 256.0f);
            // Full vanilla hotbar strip is 22px tall in inventory.png (v=140); drawing at 18px cropped the frame.
            Gui.drawScaledCustomSizeModalRect(peerX, hotbarTop, 7.0f, 140.0f, 162, 22,
                    invBgW, hotbarDrawH, 256.0f, 256.0f);
        } catch (Exception e) {
            try {
                int c = bgOpacity << 24 | (bgRgb & 0xFFFFFF);
                for (int i = 0; i < 4; i++) {
                    int sx = (int) (armorX + (float) i * textureSlotSize);
                    Gui.drawRect(sx, armorY, sx + armorSlotDim, armorY + armorSlotDim, c);
                }
                Gui.drawRect(peerX, invY, peerX + invBgW, invY + invBgH, c);
                Gui.drawRect(peerX, hotbarTop, peerX + invBgW, hotbarTop + hotbarDrawH, c);
            } catch (Exception ignored) {}
        }
        GlStateManager.color(1.0f, 1.0f, 1.0f, 1.0f);

        if (remote != null) {
            // Pass 2: cached remote UselessItemOverlay underlays in a single GL underlay scope.
            int[] uselessLevels = UselessItemOverlay.isEnabled()
                    ? UselessItemOverlay.getCachedRemoteSlotLevels(remote, mc) : null;
            if (uselessLevels != null) {
                HudGlState.restoreForInventoryUnderlay();
                try {
                    for (int i = 0; i < 4; i++) {
                        int slot = 39 - i;
                        ItemStack st = remoteStackAt(remote, slot);
                        int lvl = slot < uselessLevels.length ? uselessLevels[slot] : 0;
                        if (st == null || lvl == 0) continue;
                        drawRemoteSlotUnderlay(armorX + (float) i * textureSlotSize + 1.0f,
                                (float) armorY + 1.0f, tScale, lvl);
                    }
                    for (int row = 0; row < 3; row++) {
                        for (int col = 0; col < 9; col++) {
                            int slot = row * 9 + col + 9;
                            ItemStack st = remoteStackAt(remote, slot);
                            int lvl = slot < uselessLevels.length ? uselessLevels[slot] : 0;
                            if (st == null || lvl == 0) continue;
                            drawRemoteSlotUnderlay((float) peerX + (float) col * textureSlotSize + 1.0f,
                                    (float) invY + (float) row * textureSlotSize + 1.0f, tScale, lvl);
                        }
                    }
                    for (int col = 0; col < 9; col++) {
                        ItemStack st = remoteStackAt(remote, col);
                        int lvl = col < uselessLevels.length ? uselessLevels[col] : 0;
                        if (st == null || lvl == 0) continue;
                        drawRemoteSlotUnderlay((float) peerX + (float) col * textureSlotSize + 1.0f,
                                slotYOffset, tScale, lvl);
                    }
                } finally {
                    HudGlState.restoreAfterInventoryUnderlay();
                }
            }

            // Pass 3: all remote item icons in a single lighting batch.
            HudGuiItemIcon.beginInventoryHudItemBatch(mc);
            try {
                for (int i = 0; i < 4; i++) {
                    ItemStack st = remoteStackAt(remote, 39 - i);
                    if (st == null) continue;
                    HudGuiItemIcon.drawInventoryHudSlotInBatch(mc, st,
                            armorX + (float) i * textureSlotSize + 1.0f,
                            (float) armorY + 1.0f, tScale, scaledResolution);
                }
                for (int row = 0; row < 3; row++) {
                    for (int col = 0; col < 9; col++) {
                        ItemStack st = remoteStackAt(remote, row * 9 + col + 9);
                        if (st == null) continue;
                        HudGuiItemIcon.drawInventoryHudSlotInBatch(mc, st,
                                (float) peerX + (float) col * textureSlotSize + 1.0f,
                                (float) invY + (float) row * textureSlotSize + 1.0f, tScale, scaledResolution);
                    }
                }
                for (int col = 0; col < 9; col++) {
                    ItemStack st = remoteStackAt(remote, col);
                    if (st == null) continue;
                    HudGuiItemIcon.drawInventoryHudSlotInBatch(mc, st,
                            (float) peerX + (float) col * textureSlotSize + 1.0f,
                            slotYOffset, tScale, scaledResolution);
                }
            } finally {
                HudGuiItemIcon.endInventoryHudItemBatch(mc);
            }

            // Pass 4: stack counts / durability bars only for items that need them.
            RenderItem renderItem = mc.getRenderItem();
            FontRenderer fr = mc.fontRendererObj;
            for (int i = 0; i < 4; i++) {
                ItemStack st = remoteStackAt(remote, 39 - i);
                if (st == null || (st.stackSize == 1 && !st.isItemDamaged())) continue;
                drawRemoteSlotOverlayText(renderItem, fr, st,
                        armorX + (float) i * textureSlotSize + 1.0f, (float) armorY + 1.0f, tScale);
            }
            for (int row = 0; row < 3; row++) {
                for (int col = 0; col < 9; col++) {
                    ItemStack st = remoteStackAt(remote, row * 9 + col + 9);
                    if (st == null || (st.stackSize == 1 && !st.isItemDamaged())) continue;
                    drawRemoteSlotOverlayText(renderItem, fr, st,
                            (float) peerX + (float) col * textureSlotSize + 1.0f,
                            (float) invY + (float) row * textureSlotSize + 1.0f, tScale);
                }
            }
            for (int col = 0; col < 9; col++) {
                ItemStack st = remoteStackAt(remote, col);
                if (st == null || (st.stackSize == 1 && !st.isItemDamaged())) continue;
                drawRemoteSlotOverlayText(renderItem, fr, st,
                        (float) peerX + (float) col * textureSlotSize + 1.0f, slotYOffset, tScale);
            }
        }

        int sel = preview ? 0 : ShareInvManager.getRemoteSelectedHotbarSlot();
        if (sel < 0 || sel > 8) {
            sel = 0;
        }
        if (FriendInventoryHUD.isShowHeldHighlight()) {
            float hx = (float) peerX + (float) sel * textureSlotSize;
            float hy = slotYOffset + FRIEND_HOTBAR_HELD_FRAME_DY * tScale;
            int innerW = (int) (16.0f * tScale);
            int edgePad = 1;
            int ox = (int) (hx + 1.0f) - edgePad;
            int oy = (int) hy - edgePad;
            int ox2 = (int) (hx + 1.0f) + innerW + edgePad;
            int oy2 = (int) hy + innerW + edgePad;
            int br = 0x78000000;
            int t = Math.max(1, (int) tScale);
            GlStateManager.enableBlend();
            GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
            Gui.drawRect(ox, oy, ox2, oy + t, br);
            Gui.drawRect(ox, oy2 - t, ox2, oy2, br);
            Gui.drawRect(ox, oy + t, ox + t, oy2 - t, br);
            Gui.drawRect(ox2 - t, oy + t, ox2, oy2 - t, br);
        }
        HudGlState.restoreForOverlayText();

        // Same rule as {@link PlayerTarget}: item tooltips only with a GUI open so gameplay is unaffected.
        if (mc.currentScreen != null && mc.thePlayer != null) {
            int dw = Math.max(1, mc.displayWidth);
            int dh = Math.max(1, mc.displayHeight);
            int mx = Mouse.getX() * scaledResolution.getScaledWidth() / dw;
            int my = scaledResolution.getScaledHeight() - Mouse.getY() * scaledResolution.getScaledHeight() / dh - 1;
            ItemStack hovered = locateTeammateShareInvHoveredStack(mc, mx, my, peerX, peerY, tScale, preview, peerEntity,
                    remote);
            if (hovered != null) {
                shareInvTooltipStack = hovered;
                shareInvTooltipMouseX = mx;
                shareInvTooltipMouseY = my;
            }
        }
    }

    private static void drawRemoteSlotUnderlay(float x, float y, float tScale, int level) {
        GlStateManager.pushMatrix();
        GlStateManager.translate(x, y, 0.0f);
        GlStateManager.scale(tScale, tScale, 1.0f);
        try {
            UselessItemOverlay.drawSlotOverlayInCurrentContext(0, 0, level);
        } finally {
            GlStateManager.popMatrix();
        }
    }

    private static void drawRemoteSlotOverlayText(RenderItem renderItem, FontRenderer fr, ItemStack st,
            float x, float y, float tScale) {
        GlStateManager.pushMatrix();
        GlStateManager.translate(x, y, 0.0f);
        GlStateManager.scale(tScale, tScale, 1.0f);
        try {
            renderItem.renderItemOverlayIntoGUI(fr, st, 0, 0, null);
        } catch (Throwable ignored) {
        } finally {
            GlStateManager.popMatrix();
        }
    }

    private static void resolveTeammatePeerCached(Minecraft mc, String rawPeerName) {
        int worldId = mc.theWorld == null ? 0 : System.identityHashCode(mc.theWorld);
        long worldTime = mc.theWorld == null ? Long.MIN_VALUE : mc.theWorld.getTotalWorldTime();
        Object netHandler = mc.getNetHandler();
        boolean nameSame = rawPeerName == null ? cachedPeerRawName == null : rawPeerName.equals(cachedPeerRawName);
        if (nameSame && worldId == cachedPeerWorldId && worldTime == cachedPeerWorldTime
                && netHandler == cachedPeerNetHandler
                && (cachedPeerEntity == null || !cachedPeerEntity.isDead)) {
            return;
        }
        String displayName = rawPeerName != null ? rawPeerName : "";
        EntityPlayer foundEntity = null;
        ResourceLocation foundSkin = null;
        try {
            if (rawPeerName != null && !rawPeerName.isEmpty()) {
                if (mc.theWorld != null && mc.thePlayer != null) {
                    for (EntityPlayer p : mc.theWorld.playerEntities) {
                        if (p != mc.thePlayer && p != null && rawPeerName.equalsIgnoreCase(p.getName())) {
                            foundEntity = p;
                            displayName = p.getName();
                            break;
                        }
                    }
                }
                if (mc.getNetHandler() != null) {
                    if (foundEntity != null) {
                        NetworkPlayerInfo byUuid = mc.getNetHandler().getPlayerInfo(foundEntity.getUniqueID());
                        if (byUuid != null && byUuid.getLocationSkin() != null) {
                            foundSkin = byUuid.getLocationSkin();
                        }
                    }
                    if (foundSkin == null || foundEntity == null) {
                        for (NetworkPlayerInfo info : mc.getNetHandler().getPlayerInfoMap()) {
                            if (info != null && info.getGameProfile() != null
                                    && rawPeerName.equalsIgnoreCase(info.getGameProfile().getName())) {
                                if (foundEntity == null) {
                                    displayName = info.getGameProfile().getName();
                                }
                                if (foundSkin == null && info.getLocationSkin() != null) {
                                    foundSkin = info.getLocationSkin();
                                }
                                break;
                            }
                        }
                    }
                }
                if (foundSkin == null) {
                    foundSkin = resolvePeerSkinMinotar(mc, displayName);
                }
            } else {
                foundSkin = DefaultPlayerSkin.getDefaultSkinLegacy();
            }
        } catch (Throwable ignored) {
            if (foundSkin == null) {
                foundSkin = DefaultPlayerSkin.getDefaultSkinLegacy();
            }
        }
        cachedPeerRawName = rawPeerName;
        cachedPeerWorldId = worldId;
        cachedPeerWorldTime = worldTime;
        cachedPeerNetHandler = netHandler;
        cachedPeerDisplayName = displayName;
        cachedPeerEntity = foundEntity;
        cachedPeerSkin = foundSkin;
    }

    /**
     * Hit-test remote ShareInv slots (armor, main inv, hotbar) in screen space — geometry matches drawing above.
     */
    private static ItemStack locateTeammateShareInvHoveredStack(Minecraft mc, int mx, int my, int peerX, int peerY,
            float tScale, boolean preview, EntityPlayer peerEntity, ItemStack[] remote) {
        float textureSlotSize = 18.0f * tScale;
        int gap = Math.max(2, (int) (2.0f * tScale));
        int mainGridW = (int) (9.0f * textureSlotSize);
        int headSize = (int) Math.max(8.0f, Math.min(24.0f, 8.0f * tScale));
        int rowY = peerY + Math.max(headSize, 10) + gap;
        rowY = computeTeammateHudStatsBlockBottomY(rowY, tScale,
                FriendInventoryHUD.isShowRemoteHealth(), FriendInventoryHUD.isShowRemoteXp(),
                FriendInventoryHUD.isShowDirection());

        int ts = (int) Math.ceil(textureSlotSize);
        int armorTotalW = (int) (4.0f * textureSlotSize);
        int armorX = peerX + (mainGridW - armorTotalW) / 2;
        for (int i = 0; i < 4; i++) {
            int slot = 39 - i;
            int sx = armorX + (int) ((float) i * textureSlotSize);
            if (mx >= sx && mx < sx + ts && my >= rowY && my < rowY + ts) {
                return remoteStackAt(remote, slot);
            }
        }
        rowY += (int) textureSlotSize + gap;

        int invBgH = (int) (3.0f * textureSlotSize);
        int invTop = rowY;
        for (int row = 0; row < 3; row++) {
            for (int col = 0; col < 9; col++) {
                int cellLeft = peerX + (int) ((float) col * textureSlotSize);
                int cellTop = invTop + (int) ((float) row * textureSlotSize);
                if (mx >= cellLeft && mx < cellLeft + ts && my >= cellTop && my < cellTop + ts) {
                    return remoteStackAt(remote, row * 9 + col + 9);
                }
            }
        }
        rowY += invBgH + gap;

        int hotbarTop = rowY;
        int hotbarDrawH = (int) Math.ceil(22.0f * tScale);
        int hotbarHitH = Math.max(ts, hotbarDrawH);
        for (int col = 0; col < 9; col++) {
            int cellLeft = peerX + (int) ((float) col * textureSlotSize);
            if (mx >= cellLeft && mx < cellLeft + ts && my >= hotbarTop && my < hotbarTop + hotbarHitH) {
                return remoteStackAt(remote, col);
            }
        }
        return null;
    }

    /** Vanilla-style tooltip (name, enchants, NBT lore) via {@link GuiScreen#drawHoveringText}. */
    private static void drawTeammateShareInvItemTooltip(Minecraft mc, ItemStack stack, int mouseX, int mouseY) {
        GlStateManager.pushMatrix();
        try {
            try {
                mc.getRenderItem().zLevel = 0.0f;
            } catch (Throwable ignored) {}
            GlStateManager.disableLighting();
            RenderHelper.disableStandardItemLighting();
            GlStateManager.disableDepth();
            GlStateManager.depthMask(false);
            GlStateManager.enableBlend();
            GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
            GlStateManager.enableTexture2D();
            GlStateManager.colorMask(true, true, true, true);
            GlStateManager.color(1.0f, 1.0f, 1.0f, 1.0f);
            // Item quads wrote depth at GUI z; bring tooltip forward so nothing clips it if depth is re-enabled.
            GlStateManager.translate(0.0f, 0.0f, 400.0f);

            List<String> tooltip = getCachedTeammateShareInvTooltip(mc, stack);
            if (tooltip == null || tooltip.isEmpty()) {
                return;
            }
            boolean fontSup = DisguiseRenamedItemMasker.beginRenamedMaskFontSuppression(stack);
            try {
                ShareInvTooltipBridge.draw(mc, tooltip, mouseX, mouseY);
            } finally {
                DisguiseRenamedItemMasker.endRenamedMaskFontSuppression(fontSup);
            }
        } catch (Throwable ignored) {
        } finally {
            GlStateManager.popMatrix();
            GlStateManager.depthMask(true);
            GlStateManager.enableDepth();
            try {
                mc.getRenderItem().zLevel = 0.0f;
            } catch (Throwable ignored2) {}
            GlStateManager.color(1.0f, 1.0f, 1.0f, 1.0f);
        }
    }

    private static List<String> getCachedTeammateShareInvTooltip(Minecraft mc, ItemStack stack) {
        boolean advanced = mc.gameSettings.advancedItemTooltips;
        Item item = stack.getItem();
        int stackSize = stack.stackSize;
        int damage = stack.getItemDamage();
        if (cachedShareInvTooltipStack == stack
                && cachedShareInvTooltipItem == item
                && cachedShareInvTooltipPlayer == mc.thePlayer
                && cachedShareInvTooltipStackSize == stackSize
                && cachedShareInvTooltipDamage == damage
                && cachedShareInvTooltipAdvanced == advanced
                && cachedShareInvTooltipLines != null) {
            return cachedShareInvTooltipLines;
        }

        @SuppressWarnings("unchecked")
        List<String> tooltip = stack.getTooltip(mc.thePlayer, advanced);
        cachedShareInvTooltipStack = stack;
        cachedShareInvTooltipItem = item;
        cachedShareInvTooltipPlayer = mc.thePlayer;
        cachedShareInvTooltipStackSize = stackSize;
        cachedShareInvTooltipDamage = damage;
        cachedShareInvTooltipAdvanced = advanced;
        cachedShareInvTooltipLines = tooltip == null ? new ArrayList<String>() : new ArrayList<String>(tooltip);
        return cachedShareInvTooltipLines;
    }

    private static final class ShareInvTooltipBridge extends GuiScreen {
        private ShareInvTooltipBridge() {}

        static void draw(Minecraft mc, List<String> lines, int mouseX, int mouseY) {
            ShareInvTooltipBridge g = new ShareInvTooltipBridge();
            g.mc = mc;
            g.fontRendererObj = mc.fontRendererObj;
            ScaledResolution sr = new ScaledResolution(mc);
            g.width = sr.getScaledWidth();
            g.height = sr.getScaledHeight();
            g.drawHoveringText(lines, mouseX, mouseY);
        }
    }

    private static EntityPlayer findTeammatePeerInWorld(Minecraft mc, String name) {
        if (name == null || mc.theWorld == null || mc.thePlayer == null) {
            return null;
        }
        for (EntityPlayer p : mc.theWorld.playerEntities) {
            if (p != mc.thePlayer && p.getName().equalsIgnoreCase(name)) {
                return p;
            }
        }
        return null;
    }

    private static ResourceLocation resolveTeammateSkin(Minecraft mc, String name, EntityPlayer peer) {
        ResourceLocation skin = DefaultPlayerSkin.getDefaultSkinLegacy();
        try {
            if (peer != null && mc.getNetHandler() != null) {
                NetworkPlayerInfo byUuid = mc.getNetHandler().getPlayerInfo(peer.getUniqueID());
                if (byUuid != null && byUuid.getLocationSkin() != null) {
                    return byUuid.getLocationSkin();
                }
            }
            if (name != null && mc.getNetHandler() != null) {
                for (NetworkPlayerInfo info : mc.getNetHandler().getPlayerInfoMap()) {
                    if (info.getGameProfile().getName().equalsIgnoreCase(name)) {
                        if (info.getLocationSkin() != null) {
                            return info.getLocationSkin();
                        }
                        break;
                    }
                }
            }
        } catch (Throwable ignored) {}
        if (name != null && !name.isEmpty()) {
            return resolvePeerSkinMinotar(mc, name);
        }
        return skin;
    }

    private static ResourceLocation resolvePeerSkinMinotar(Minecraft mc, String name) {
        String key = name.toLowerCase(Locale.ROOT);
        ResourceLocation existing = SHAREINV_MINOTAR_SKINS.get(key);
        if (existing != null) {
            return existing;
        }
        ResourceLocation rl = new ResourceLocation("gomod123", "shareinv_skin/" + Integer.toHexString(key.hashCode()));
        try {
            String enc = URLEncoder.encode(name, "UTF-8");
            String url = "https://minotar.net/avatar/" + enc + "/16";
            TextureManager tm = mc.getTextureManager();
            ITextureObject cur = tm.getTexture(rl);
            if (cur == null) {
                tm.loadTexture(rl, new ThreadDownloadImageData(null, url, null, null));
            }
        } catch (Throwable ignored) {
            return DefaultPlayerSkin.getDefaultSkinLegacy();
        }
        SHAREINV_MINOTAR_SKINS.put(key, rl);
        return rl;
    }

    private static ResourceLocation resolvePeerSkinMinotarByUuid(Minecraft mc, UUID uuid) {
        String key = "u:" + uuid.toString().toLowerCase(Locale.ROOT);
        ResourceLocation existing = SHAREINV_MINOTAR_SKINS.get(key);
        if (existing != null) {
            return existing;
        }
        ResourceLocation rl = new ResourceLocation("gomod123", "shareinv_skin/" + key.replace(':', '_'));
        try {
            String undashed = uuid.toString().replace("-", "");
            String url = "https://minotar.net/avatar/" + undashed + "/16";
            TextureManager tm = mc.getTextureManager();
            ITextureObject cur = tm.getTexture(rl);
            if (cur == null) {
                tm.loadTexture(rl, new ThreadDownloadImageData(null, url, null, null));
            }
        } catch (Throwable ignored) {
            return DefaultPlayerSkin.getDefaultSkinLegacy();
        }
        SHAREINV_MINOTAR_SKINS.put(key, rl);
        return rl;
    }

    private static boolean isShareInvMinotarSkinRl(ResourceLocation skin) {
        return skin != null && "gomod123".equals(skin.getResourceDomain())
                && skin.getResourcePath() != null && skin.getResourcePath().startsWith("shareinv_skin/");
    }

    private static void drawTeammatePlayerHead(Minecraft mc, String playerName, EntityPlayer peer, int x, int y, int size,
            boolean preview) {
        ResourceLocation skin = preview ? resolvePeerSkinMinotarByUuid(mc, FRIEND_HUD_PREVIEW_UUID)
                : resolveTeammateSkin(mc, playerName, peer);
        drawTeammatePlayerHeadSkin(mc, skin, x, y, size);
    }

    private static void drawTeammatePlayerHeadSkin(Minecraft mc, ResourceLocation skin, int x, int y, int size) {
        if (skin == null) {
            skin = DefaultPlayerSkin.getDefaultSkinLegacy();
        }
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        GlStateManager.color(1.0f, 1.0f, 1.0f, 1.0f);
        mc.getTextureManager().bindTexture(skin);
        if (isShareInvMinotarSkinRl(skin)) {
            // Minotar serves a 16×16 face; 64×64 skin UVs would sample wrong and look like a flat color.
            Gui.drawScaledCustomSizeModalRect(x, y, 0.0f, 0.0f, 16, 16, size, size, 16.0f, 16.0f);
        } else {
            Gui.drawScaledCustomSizeModalRect(x, y, 8.0f, 8.0f, 8, 8, size, size, 64.0f, 64.0f);
            Gui.drawScaledCustomSizeModalRect(x, y, 40.0f, 8.0f, 8, 8, size, size, 64.0f, 64.0f);
        }
    }

    /** XP level like vanilla hotbar: green digit(s) with black outline; gray percent suffix with drop shadow. */
    private static int drawTeammateXpLevelLineCached(FontRenderer fr, int x, int y, int level, int pct) {
        if (cachedXpFr != fr || cachedXpLevel != level || cachedXpPct != pct) {
            cachedXpFr = fr;
            cachedXpLevel = level;
            cachedXpPct = pct;
            cachedXpLevelStr = Integer.toString(level);
            cachedXpSuffixStr = EnumChatFormatting.GRAY + " [" + pct + "%]";
            cachedXpTotalWidth = fr.getStringWidth(cachedXpLevelStr) + fr.getStringWidth(cachedXpSuffixStr);
        }
        drawStringBlackOutline(fr, cachedXpLevelStr, x, y, 0x80FF20);
        HudModuleTextDraw.draw(fr, cachedXpSuffixStr, x + fr.getStringWidth(cachedXpLevelStr), y, 0xFFFFFF,
                FriendInventoryHUD.isTextShadow());
        return cachedXpTotalWidth;
    }

    private static void drawStringBlackOutline(net.minecraft.client.gui.FontRenderer fr, String text, int x, int y, int rgb) {
        int outline = 0xFF000000;
        for (int ox = -1; ox <= 1; ox++) {
            for (int oy = -1; oy <= 1; oy++) {
                if (ox == 0 && oy == 0) {
                    continue;
                }
                fr.drawString(text, (float) (x + ox), (float) (y + oy), outline, false);
            }
        }
        fr.drawString(text, (float) x, (float) y, 0xFF000000 | (rgb & 0xFFFFFF), false);
    }

    /**
     * Health + XP stacked on the left; direction cursor and distance sit on their right, vertically between the two
     * stat lines when both are shown.
     */
    private static int drawTeammateHudStatsAndDirection(Minecraft mc, int peerX, int startY, float tScale,
            boolean preview, EntityPlayer peer, int hudBlockWidth, ScaledResolution scaledResolution) {
        int rowGap = Math.max(2, (int) (2.0f * tScale));
        FontRenderer fr = mc.fontRendererObj;
        int fh = fr.FONT_HEIGHT;
        int y = startY;
        int statColW = 0;
        int healthY = -1;
        int xpY = -1;
        boolean showHp = FriendInventoryHUD.isShowRemoteHealth();
        boolean showXp = FriendInventoryHUD.isShowRemoteXp();
        float h = preview ? 14.5f : ShareInvManager.getRemoteHealth();
        float hMax = preview ? 20.0f : ShareInvManager.getRemoteHealthMax();
        float xpBar = preview ? 0.42f : ShareInvManager.getRemoteXpBar();

        if (showHp) {
            healthY = y;
            int hBits = Float.floatToIntBits(h);
            int hMaxBits = Float.floatToIntBits(hMax);
            if (cachedHpFr != fr || cachedHpBits != hBits || cachedHpMaxBits != hMaxBits) {
                cachedHpFr = fr;
                cachedHpBits = hBits;
                cachedHpMaxBits = hMaxBits;
                cachedHpText = PlayerTarget.formatHealthForTeammateHud(h, hMax);
                cachedHpWidth = fr.getStringWidth(cachedHpText);
            }
            HudModuleTextDraw.draw(fr, cachedHpText, peerX, healthY, 0xFFFFFF, FriendInventoryHUD.isTextShadow());
            statColW = Math.max(statColW, cachedHpWidth);
            y += fh + rowGap;
        }
        if (showXp) {
            xpY = y;
            int pct = (int) Math.floor((double) xpBar * 100.0 + 0.5);
            if (pct < 0) {
                pct = 0;
            }
            if (pct > 100) {
                pct = 100;
            }
            int xpLvl = preview ? 3 : ShareInvManager.getRemoteXpLevel();
            int xpWidth = drawTeammateXpLevelLineCached(fr, peerX, xpY, xpLvl, pct);
            statColW = Math.max(statColW, xpWidth);
            y += fh + rowGap;
        }

        int blockBottom = y;
        if (!FriendInventoryHUD.isShowDirection()) {
            return blockBottom;
        }
        if (!preview && peer == null && (showHp || showXp)) {
            return blockBottom;
        }

        double distance;
        float angleDeg;
        double verticalDist;
        boolean sneaking;
        if (preview) {
            distance = 42.7;
            verticalDist = 3.2;
            angleDeg = (System.currentTimeMillis() % 3600) / 10.0f;
            sneaking = false;
        } else {
            if (peer == null || mc.thePlayer == null) {
                return blockBottom;
            }
            distance = mc.thePlayer.getDistanceToEntity(peer);
            double dx = peer.posX - mc.thePlayer.posX;
            double dz = peer.posZ - mc.thePlayer.posZ;
            double angleToTargetDeg = Math.toDegrees(Math.atan2(dz, dx)) - 90.0D;
            angleDeg = (float) (angleToTargetDeg - (double) mc.thePlayer.rotationYaw);
            verticalDist = peer.posY - mc.thePlayer.posY;
            sneaking = peer.isSneaking();
        }

        int iconSize = Math.max(12, Math.min(20, (int) (16.0f * Math.sqrt(tScale))));
        int dirGap = Math.max(4, (int) (6.0f * tScale));
        int dirLeft = peerX + statColW + (statColW > 0 ? dirGap : 0);
        int dirCenterY;
        if (healthY >= 0 && xpY >= 0) {
            dirCenterY = (healthY + fh / 2 + xpY + fh / 2) / 2;
        } else if (healthY >= 0) {
            dirCenterY = healthY + fh / 2;
        } else if (xpY >= 0) {
            dirCenterY = xpY + fh / 2;
        } else {
            dirCenterY = startY + iconSize / 2;
        }

        int cursorX = dirLeft + iconSize / 2;
        int cursorTopY = dirCenterY - iconSize / 2;
        PlayerTarget.renderShareInvDirectionCursor(mc, cursorX, cursorTopY, iconSize, angleDeg, sneaking);
        // Cursor helper disables blend at exit; restore blend + color before drawing distance text.
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
        GlStateManager.color(1.0f, 1.0f, 1.0f, 1.0f);

        boolean vertical = FriendInventoryHUD.isDirectionVertical();
        long distTenths = roundedTenths(distance);
        long vertTenths = roundedTenths(Math.abs(verticalDist));
        int arrowKind = directionArrowKind(verticalDist, vertical);
        if (cachedDistFr != fr || cachedDistVertical != vertical || cachedDistTenths != distTenths
                || cachedDistVertTenths != vertTenths || cachedDistArrowKind != arrowKind) {
            cachedDistFr = fr;
            cachedDistVertical = vertical;
            cachedDistTenths = distTenths;
            cachedDistVertTenths = vertTenths;
            cachedDistArrowKind = arrowKind;
            cachedDistText = formatTeammateDirectionDistText(distance, verticalDist, vertical);
            cachedDistWidth = fr.getStringWidth(cachedDistText);
        }
        int textX = dirLeft + iconSize + Math.max(3, (int) (4.0f * tScale));
        int textY = dirCenterY - fh / 2;
        float textScale = resolveTeammateDirectionTextScale(scaledResolution, cachedDistWidth, textX, peerX + hudBlockWidth);
        drawScaledStringWithShadow(mc, cachedDistText, textX, textY, 0xAAAAFF, textScale);

        int dirBlockBottom = Math.max(cursorTopY + iconSize, (int) (textY + fh * textScale) + 2);
        return Math.max(blockBottom, dirBlockBottom + 2);
    }

    private static long roundedTenths(double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            return 0L;
        }
        return Math.round(value * 10.0D);
    }

    private static int directionArrowKind(double verticalDist, boolean vertical) {
        if (!vertical) {
            return 0;
        }
        double absVerticalDist = Math.abs(verticalDist);
        if (absVerticalDist < 0.5) {
            return 1;
        }
        if (absVerticalDist >= 2.0) {
            return verticalDist > 0 ? 2 : 3;
        }
        return verticalDist > 0 ? 4 : 5;
    }

    /** Formats teammate distance/vertical indicator identically to {@code %.1fm...} without {@code String.format}. */
    public static String formatTeammateDirectionDistText(double distance, double verticalDist, boolean vertical) {
        StringBuilder sb = new StringBuilder(24);
        appendOneDecimal(sb, distance);
        sb.append('m');
        if (vertical) {
            double absVerticalDist = Math.abs(verticalDist);
            String arrowColor;
            if (absVerticalDist >= 2.0) {
                arrowColor = verticalDist > 0 ? EnumChatFormatting.GREEN.toString() : EnumChatFormatting.RED.toString();
            } else {
                arrowColor = EnumChatFormatting.WHITE.toString();
            }
            String arrow;
            if (absVerticalDist < 0.5) {
                arrow = "\u25CF";
            } else {
                arrow = verticalDist > 0 ? "\u25B2" : "\u25BC";
            }
            sb.append(" (").append(arrowColor).append(arrow).append(EnumChatFormatting.RESET).append(' ');
            appendOneDecimal(sb, absVerticalDist);
            sb.append(')');
        }
        return sb.toString();
    }

    private static void appendOneDecimal(StringBuilder sb, double value) {
        if (Double.isNaN(value) || Double.isInfinite(value)) {
            sb.append("0.0");
            return;
        }
        if (value < 0.0) {
            sb.append('-');
            value = -value;
        }
        long tenths = Math.round(value * 10.0D);
        sb.append(tenths / 10L).append('.').append(tenths % 10L);
    }

    /** Shrink distance/coords text when it would extend past the HUD block or screen edge. */
    private static float resolveTeammateDirectionTextScale(ScaledResolution sr, int textW, int textX, int hudRightX) {
        int maxRight = Math.min(sr.getScaledWidth() - 2, hudRightX);
        int availTextW = maxRight - textX;
        if (textW <= availTextW || availTextW <= 0) {
            return 1.0f;
        }
        return Math.max(0.55f, (float) availTextW / (float) textW);
    }

    /** Layout-only bottom Y for hit-testing (matches {@link #drawTeammateHudStatsAndDirection}). */
    private static int computeTeammateHudStatsBlockBottomY(int startY, float tScale, boolean showHp, boolean showXp,
            boolean showDir) {
        int rowGap = Math.max(2, (int) (2.0f * tScale));
        int fh = 9;
        int y = startY;
        int healthY = -1;
        int xpY = -1;
        if (showHp) {
            healthY = y;
            y += fh + rowGap;
        }
        if (showXp) {
            xpY = y;
            y += fh + rowGap;
        }
        int blockBottom = y;
        if (!showDir) {
            return blockBottom;
        }
        int iconSize = Math.max(12, Math.min(20, (int) (16.0f * Math.sqrt(tScale))));
        int dirCenterY;
        if (healthY >= 0 && xpY >= 0) {
            dirCenterY = (healthY + fh / 2 + xpY + fh / 2) / 2;
        } else if (healthY >= 0) {
            dirCenterY = healthY + fh / 2;
        } else if (xpY >= 0) {
            dirCenterY = xpY + fh / 2;
        } else {
            dirCenterY = startY + iconSize / 2;
        }
        int cursorTopY = dirCenterY - iconSize / 2;
        return Math.max(blockBottom, cursorTopY + iconSize + 2);
    }

    private static void drawFriendHudText(Minecraft mc, String text, int x, int y, int color) {
        HudModuleTextDraw.draw(mc.fontRendererObj, text, x, y, color, FriendInventoryHUD.isTextShadow());
    }

    private static void drawScaledStringWithShadow(Minecraft mc, String text, int x, int y, int color, float scale) {
        boolean shadow = FriendInventoryHUD.isTextShadow();
        if (scale >= 0.999f) {
            HudModuleTextDraw.draw(mc.fontRendererObj, text, x, y, color, shadow);
            return;
        }
        GlStateManager.pushMatrix();
        GlStateManager.translate(x, y, 0.0f);
        GlStateManager.scale(scale, scale, 1.0f);
        try {
            HudModuleTextDraw.draw(mc.fontRendererObj, text, 0, 0, color, shadow);
        } finally {
            GlStateManager.popMatrix();
        }
    }
}
