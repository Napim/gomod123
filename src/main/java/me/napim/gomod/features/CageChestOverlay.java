package me.napim.gomod.features;

import net.minecraft.block.Block;
import net.minecraft.block.BlockChest;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.inventory.GuiChest;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.init.Items;
import net.minecraft.inventory.ContainerChest;
import net.minecraft.inventory.IInventory;
import net.minecraft.item.ItemStack;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.tileentity.TileEntityChest;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.BlockPos;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.world.World;
import me.napim.gomod.util.GameContext;
import org.lwjgl.opengl.GL11;

import java.util.HashSet;
import java.util.Set;

/**
 * Chest overlay helper:
 * - after cages open, chests opened by anyone in that 15s window: red overlay
 * - at deathmatch start, chests opened after deathmatch starts in that 15s window: red overlay
 * - after the Blitz Star hidden message, chests opened after the event starts in that 15s window: red overlay
 *   (chests already left buggy/open beforehand stay unhighlighted unless newly opened)
 * - if our opened chest contains the Blitz Star item, that chest is green
 */
public final class CageChestOverlay {
    static final String BLITZ_STAR_HIDDEN_MESSAGE = "The Blitz Star has been hidden in a random chest!";
    private static boolean lastCageSidebar = false;
    private static boolean lastBlitzActive = false;
    private static boolean lastDeathmatchPhase = false;
    private static boolean cagesSeenThisRound = false;
    private static long lastCageSeenMs = 0L;
    private static long lastStateResetWorldTime = 0L;
    private static BlockPos lastInteractedChestPos = null;
    private static long lastInteractedChestPosMs = 0L;
    static final long WINDOW_MS = 15_000L;
    private static final long CAGE_RECENT_FALLBACK_MS = 8_000L;
    private static final long CAGE_SEEN_ARMED_MS = 60_000L;
    private static final long CHEST_INTERACTION_TTL_MS = 4_000L;
    private static final ChestOpenState openState = new ChestOpenState();

    private CageChestOverlay() {}

    /**
     * Pure window & chest-open state tracker (exposed package-private for unit tests).
     * Separates the initial cages-open window from mid-match windows (Blitz Star / Deathmatch)
     * so chests already left buggy/open before the event do not automatically turn red.
     */
    static final class ChestOpenState {
        private long cageActiveUntilMs = 0L;
        private long deathmatchActiveUntilMs = 0L;
        private long blitzStarActiveUntilMs = 0L;
        private final Set<String> openedChestKeys = new HashSet<String>();
        private final Set<String> blitzStarChestKeys = new HashSet<String>();
        private final Set<String> seenClosedInWindowKeys = new HashSet<String>();

        void startCageWindow(long now, long durationMs) {
            cageActiveUntilMs = now + durationMs;
            clearMarkedChests();
        }

        void startDeathmatchWindow(long now, long durationMs) {
            cageActiveUntilMs = 0L;
            deathmatchActiveUntilMs = now + durationMs;
            clearMarkedChests();
        }

        void startBlitzStarWindow(long now, long durationMs) {
            cageActiveUntilMs = 0L;
            blitzStarActiveUntilMs = now + durationMs;
            clearMarkedChests();
        }

        void clearMarkedChests() {
            openedChestKeys.clear();
            blitzStarChestKeys.clear();
            seenClosedInWindowKeys.clear();
        }

        void resetAll() {
            cageActiveUntilMs = 0L;
            deathmatchActiveUntilMs = 0L;
            blitzStarActiveUntilMs = 0L;
            clearMarkedChests();
        }

        boolean isCageWindowActive(long now) {
            return now <= cageActiveUntilMs;
        }

        boolean isDeathmatchWindowActive(long now) {
            return now <= deathmatchActiveUntilMs;
        }

        boolean isBlitzStarWindowActive(long now) {
            return now <= blitzStarActiveUntilMs;
        }

        boolean isAnyWindowActive(long now) {
            return isCageWindowActive(now) || isDeathmatchWindowActive(now) || isBlitzStarWindowActive(now);
        }

        boolean shouldIgnorePreOpenedChests(long now) {
            return !isCageWindowActive(now) && (isBlitzStarWindowActive(now) || isDeathmatchWindowActive(now));
        }

        void markOpenedExplicitly(long now, String chestKey) {
            if (chestKey != null && isAnyWindowActive(now)) {
                openedChestKeys.add(chestKey);
            }
        }

        void markBlitzStarChest(long now, String chestKey) {
            if (chestKey != null && isBlitzStarWindowActive(now)) {
                openedChestKeys.add(chestKey);
                blitzStarChestKeys.add(chestKey);
            }
        }

        boolean observeChestLidState(long now, String chestKey, boolean currentlyOpen) {
            if (chestKey == null || !isAnyWindowActive(now)) {
                return false;
            }
            if (shouldIgnorePreOpenedChests(now)) {
                if (!currentlyOpen) {
                    seenClosedInWindowKeys.add(chestKey);
                } else if (seenClosedInWindowKeys.contains(chestKey)) {
                    openedChestKeys.add(chestKey);
                }
            } else if (currentlyOpen) {
                openedChestKeys.add(chestKey);
            }
            return openedChestKeys.contains(chestKey);
        }

        boolean isMarkedOpened(String chestKey) {
            return chestKey != null && openedChestKeys.contains(chestKey);
        }

        boolean isMarkedBlitzStar(String chestKey) {
            return chestKey != null && blitzStarChestKeys.contains(chestKey);
        }
    }

    public static void onRightClickBlock(World world, BlockPos pos) {
        if (world == null || pos == null) {
            return;
        }
        try {
            Block b = world.getBlockState(pos).getBlock();
            if (b instanceof BlockChest) {
                long now = System.currentTimeMillis();
                lastInteractedChestPos = new BlockPos(pos);
                lastInteractedChestPosMs = now;
                if (isOverlayActive(now)) {
                    markOpenedChestAt(world, pos, b, now);
                }
            }
        } catch (Throwable ignored) {
        }
    }

    /**
     * Called on the Minecraft thread when a fresh server {@code S24PacketBlockAction} reports
     * a chest being opened ({@code data1 == 1 && data2 > 0}). Detects genuine post-event opens
     * even for chests that were already visually stuck open before the Blitz Star spawned.
     */
    public static void onChestBlockActionOpen(World world, BlockPos pos, Block block, int viewerCount) {
        if (!ConfigManager.isCageChestOverlayEnabled() || world == null || pos == null
                || viewerCount <= 0 || !(block instanceof BlockChest)) {
            return;
        }
        long now = System.currentTimeMillis();
        if (!isOverlayActive(now)) {
            return;
        }
        markOpenedChestAt(world, pos, block, now);
    }

    public static void onChatMessage(String raw) {
        if (!ConfigManager.isCageChestOverlayEnabled() || raw == null) {
            return;
        }
        if (!isBlitzStarHiddenMessage(raw)) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null) {
            return;
        }
        Runnable startWindow = () -> startBlitzStarWindowIfInBlitz(mc);
        try {
            if (mc.isCallingFromMinecraftThread()) {
                startWindow.run();
            } else {
                mc.addScheduledTask(startWindow);
            }
        } catch (Throwable ignored) {
        }
    }

    static boolean isBlitzStarHiddenMessage(String raw) {
        if (raw == null) {
            return false;
        }
        String plain = EnumChatFormatting.getTextWithoutFormattingCodes(raw);
        if (plain == null) {
            return false;
        }
        String message = plain.replaceAll("\\s+", " ").trim();
        return BLITZ_STAR_HIDDEN_MESSAGE.equals(message);
    }

    private static void startBlitzStarWindowIfInBlitz(Minecraft mc) {
        if (!ConfigManager.isCageChestOverlayEnabled() || mc == null
                || !GameContext.isOnHypixel(mc) || !GameContext.isBlitzGameActive(mc)) {
            return;
        }
        openState.startBlitzStarWindow(System.currentTimeMillis(), WINDOW_MS);
    }

    public static void render(float partialTicks) {
        if (!ConfigManager.isCageChestOverlayEnabled()) {
            return;
        }
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.theWorld == null || mc.thePlayer == null) {
            return;
        }
        tickWindowState(mc);
        long now = System.currentTimeMillis();
        markBlitzStarChestFromOpenContainer(mc, now);
        if (!isOverlayActive(now)) {
            return;
        }
        net.minecraft.entity.Entity cam = mc.getRenderViewEntity();
        if (cam == null) {
            return;
        }
        double camX = cam.lastTickPosX + (cam.posX - cam.lastTickPosX) * partialTicks;
        double camY = cam.lastTickPosY + (cam.posY - cam.lastTickPosY) * partialTicks;
        double camZ = cam.lastTickPosZ + (cam.posZ - cam.lastTickPosZ) * partialTicks;

        GlStateManager.pushMatrix();
        boolean attribPushed = false;
        try {
            GL11.glPushAttrib(GL11.GL_ALL_ATTRIB_BITS);
            attribPushed = true;
            GlStateManager.disableTexture2D();
            GlStateManager.disableLighting();
            GlStateManager.enableBlend();
            GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);
            GlStateManager.enableDepth();
            GlStateManager.depthMask(false);

            Tessellator tess = Tessellator.getInstance();
            WorldRenderer wr = tess.getWorldRenderer();
            for (Object obj : mc.theWorld.loadedTileEntityList) {
                if (!(obj instanceof TileEntityChest)) {
                    continue;
                }
                TileEntity te = (TileEntity) obj;
                BlockPos pos = te.getPos();
                if (pos == null) {
                    continue;
                }
                AxisAlignedBB worldBox = getChestSelectionBox(mc, pos);
                if (worldBox == null) {
                    continue;
                }
                // During mid-match windows (Blitz Star / Deathmatch), only lid transitions from
                // closed -> open or explicit post-event opens (S24 packet / right-click) turn red.
                String chestKey = key(pos);
                if (!openState.observeChestLidState(now, chestKey, isChestCurrentlyOpened((TileEntityChest) te))) {
                    continue;
                }
                if (openState.isMarkedBlitzStar(chestKey)) {
                    drawBox(wr, tess, worldBox, camX, camY, camZ, 0.15f, 1.0f, 0.15f, 1.0f);
                } else {
                    drawBox(wr, tess, worldBox, camX, camY, camZ, 1.0f, 0.15f, 0.15f, 1.0f);
                }
            }
        } finally {
            // Hard reset (in addition to attrib pop) to avoid black-screen GL state leaks
            // when other overlay mods or perspective mods touch the same state.
            GlStateManager.enableTexture2D();
            GlStateManager.enableDepth();
            GlStateManager.depthMask(true);
            GlStateManager.disableBlend();
            GL11.glLineWidth(1.0f);
            if (attribPushed) {
                GL11.glPopAttrib();
            }
            GlStateManager.popMatrix();
        }
    }

    private static void tickWindowState(Minecraft mc) {
        if (mc == null || mc.theWorld == null || !GameContext.isOnHypixel(mc)) {
            lastCageSidebar = false;
            lastBlitzActive = false;
            lastDeathmatchPhase = false;
            cagesSeenThisRound = false;
            lastCageSeenMs = 0L;
            lastInteractedChestPos = null;
            lastInteractedChestPosMs = 0L;
            openState.resetAll();
            return;
        }
        long worldTime = mc.theWorld.getTotalWorldTime();
        if (worldTime < lastStateResetWorldTime) {
            openState.clearMarkedChests();
            lastInteractedChestPos = null;
            lastInteractedChestPosMs = 0L;
        }
        lastStateResetWorldTime = worldTime;

        boolean cageNow = GameContext.isBlitzCagePhaseSidebar(mc);
        boolean blitzActiveNow = GameContext.isBlitzGameActive(mc);
        boolean deathmatchNow = GameContext.isBlitzDeathmatchPhase(mc);
        long now = System.currentTimeMillis();
        if (cageNow) {
            lastCageSeenMs = now;
            cagesSeenThisRound = true;
        }
        // Main transition: cages row disappears -> start 15s tracking window.
        if (lastCageSidebar && !cageNow) {
            openState.startCageWindow(now, WINDOW_MS);
        } else if (!cageNow && !openState.isCageWindowActive(now) && (now - lastCageSeenMs) <= CAGE_RECENT_FALLBACK_MS) {
            // Fallback: if the client missed the exact transition tick (scoreboard flicker),
            // still start the window shortly after the last confirmed cages frame.
            openState.startCageWindow(now, WINDOW_MS);
        } else if (!lastBlitzActive && blitzActiveNow && cagesSeenThisRound
                && (now - lastCageSeenMs) <= CAGE_SEEN_ARMED_MS) {
            // Extra fallback: if scoreboard layout change skips direct cages-row disappearance,
            // start the 15s window when match active starts after a recent cages phase.
            openState.startCageWindow(now, WINDOW_MS);
            cagesSeenThisRound = false;
        } else if (!lastDeathmatchPhase && deathmatchNow) {
            // Deathmatch start: run the same post-event chest overlay window for middle chests.
            openState.startDeathmatchWindow(now, WINDOW_MS);
        }
        lastCageSidebar = cageNow;
        lastBlitzActive = blitzActiveNow;
        lastDeathmatchPhase = deathmatchNow;
    }

    private static boolean isOverlayActive(long now) {
        return ConfigManager.isCageChestOverlayEnabled() && openState.isAnyWindowActive(now);
    }

    private static boolean isBlitzStarOverlayActive(long now) {
        return ConfigManager.isCageChestOverlayEnabled() && openState.isBlitzStarWindowActive(now);
    }

    private static void markOpenedChestAt(World world, BlockPos pos, Block chestBlock, long now) {
        openState.markOpenedExplicitly(now, key(pos));
        BlockPos partner = findDoubleChestPartner(world, pos, chestBlock);
        if (partner != null) {
            openState.markOpenedExplicitly(now, key(partner));
        }
    }

    private static void markBlitzStarChestFromOpenContainer(Minecraft mc, long now) {
        if (mc == null || !isBlitzStarOverlayActive(now)
                || !(mc.currentScreen instanceof GuiChest)
                || mc.thePlayer == null
                || !(mc.thePlayer.openContainer instanceof ContainerChest)) {
            return;
        }
        IInventory lower = ((ContainerChest) mc.thePlayer.openContainer).getLowerChestInventory();
        if (lower == null || !containsBlitzStar(lower)) {
            return;
        }
        BlockPos pos = recentInteractedChestPos(now);
        if (pos == null) {
            return;
        }
        markBlitzStarChestAt(mc, pos, lower.getSizeInventory() > 27, now);
    }

    private static boolean containsBlitzStar(IInventory inventory) {
        try {
            for (int i = 0; i < inventory.getSizeInventory(); i++) {
                ItemStack stack = inventory.getStackInSlot(i);
                if (stack != null && stack.getItem() == Items.nether_star) {
                    return true;
                }
            }
        } catch (Throwable ignored) {
        }
        return false;
    }

    private static BlockPos recentInteractedChestPos(long now) {
        if (lastInteractedChestPos == null
                || now - lastInteractedChestPosMs > CHEST_INTERACTION_TTL_MS) {
            return null;
        }
        return new BlockPos(lastInteractedChestPos);
    }

    private static void markBlitzStarChestAt(Minecraft mc, BlockPos pos, boolean includeDoublePartner, long now) {
        openState.markBlitzStarChest(now, key(pos));
        if (!includeDoublePartner || mc == null || mc.theWorld == null) {
            return;
        }
        try {
            Block baseBlock = mc.theWorld.getBlockState(pos).getBlock();
            BlockPos partner = findDoubleChestPartner(mc.theWorld, pos, baseBlock);
            if (partner != null) {
                openState.markBlitzStarChest(now, key(partner));
            }
        } catch (Throwable ignored) {
        }
    }

    private static BlockPos findDoubleChestPartner(World world, BlockPos pos, Block chestBlock) {
        if (world == null || pos == null || !(chestBlock instanceof BlockChest)) {
            return null;
        }
        BlockPos[] neighbors = {
                pos.add(1, 0, 0),
                pos.add(-1, 0, 0),
                pos.add(0, 0, 1),
                pos.add(0, 0, -1)
        };
        for (BlockPos neighbor : neighbors) {
            try {
                if (world.getBlockState(neighbor).getBlock() == chestBlock) {
                    return neighbor;
                }
            } catch (Throwable ignored) {
            }
        }
        return null;
    }

    private static AxisAlignedBB getChestSelectionBox(Minecraft mc, BlockPos pos) {
        try {
            Block block = mc.theWorld.getBlockState(pos).getBlock();
            if (!(block instanceof BlockChest)) {
                return null;
            }
            return block.getSelectedBoundingBox(mc.theWorld, pos);
        } catch (Throwable ignored) {
            return null;
        }
    }

    private static void drawBox(WorldRenderer wr, Tessellator tess, AxisAlignedBB worldBox,
                                double camX, double camY, double camZ, float r, float g, float b, float fade) {
        final double eps = 0.002;
        double x1 = worldBox.minX - camX - eps;
        double y1 = worldBox.minY - camY - eps;
        double z1 = worldBox.minZ - camZ - eps;
        double x2 = worldBox.maxX - camX + eps;
        double y2 = worldBox.maxY - camY + eps;
        double z2 = worldBox.maxZ - camZ + eps;

        wr.begin(GL11.GL_QUADS, DefaultVertexFormats.POSITION_COLOR);
        // Fill-only red overlay (no dark/black-looking outline pass).
        addCubeQuads(wr, x1, y1, z1, x2, y2, z2, r, g, b, 0.28f * fade);
        tess.draw();
    }

    private static boolean isChestCurrentlyOpened(TileEntityChest chest) {
        if (chest == null) {
            return false;
        }
        try {
            return chest.numPlayersUsing > 0 || chest.lidAngle > 0.02f || chest.prevLidAngle > 0.02f;
        } catch (Throwable ignored) {
            return false;
        }
    }

    private static void addCubeQuads(WorldRenderer wr,
                                     double x1, double y1, double z1,
                                     double x2, double y2, double z2,
                                     float r, float g, float b, float a) {
        wr.pos(x1, y1, z1).color(r, g, b, a).endVertex(); wr.pos(x2, y1, z1).color(r, g, b, a).endVertex();
        wr.pos(x2, y1, z2).color(r, g, b, a).endVertex(); wr.pos(x1, y1, z2).color(r, g, b, a).endVertex();
        wr.pos(x1, y2, z1).color(r, g, b, a).endVertex(); wr.pos(x1, y2, z2).color(r, g, b, a).endVertex();
        wr.pos(x2, y2, z2).color(r, g, b, a).endVertex(); wr.pos(x2, y2, z1).color(r, g, b, a).endVertex();
        wr.pos(x1, y1, z1).color(r, g, b, a).endVertex(); wr.pos(x1, y2, z1).color(r, g, b, a).endVertex();
        wr.pos(x2, y2, z1).color(r, g, b, a).endVertex(); wr.pos(x2, y1, z1).color(r, g, b, a).endVertex();
        wr.pos(x1, y1, z2).color(r, g, b, a).endVertex(); wr.pos(x2, y1, z2).color(r, g, b, a).endVertex();
        wr.pos(x2, y2, z2).color(r, g, b, a).endVertex(); wr.pos(x1, y2, z2).color(r, g, b, a).endVertex();
        wr.pos(x1, y1, z1).color(r, g, b, a).endVertex(); wr.pos(x1, y1, z2).color(r, g, b, a).endVertex();
        wr.pos(x1, y2, z2).color(r, g, b, a).endVertex(); wr.pos(x1, y2, z1).color(r, g, b, a).endVertex();
        wr.pos(x2, y1, z1).color(r, g, b, a).endVertex(); wr.pos(x2, y2, z1).color(r, g, b, a).endVertex();
        wr.pos(x2, y2, z2).color(r, g, b, a).endVertex(); wr.pos(x2, y1, z2).color(r, g, b, a).endVertex();
    }

    private static String key(BlockPos pos) {
        return pos.getX() + "," + pos.getY() + "," + pos.getZ();
    }
}
