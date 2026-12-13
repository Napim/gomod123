package me.napim.gomod.features;

import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.util.BlockPos;
import net.minecraft.util.MovingObjectPosition;
import net.minecraft.util.Vec3;

/**
 * Drives chunk re-meshing for the barrier and glass "only visible within N blocks" features.
 *
 * <p>{@link me.napim.gomod.mixins.BlockBarrierMixin#shouldSideBeRendered} and
 * {@link me.napim.gomod.mixins.BlockBreakableGlassVisibilityMixin} run the actual
 * per-block distance check, but they only fire when a chunk re-meshes. The chunk mesh is
 * cached, so we tell Minecraft "re-mesh chunks around me" whenever range-mode settings
 * change or the player has moved enough to shift which blocks fall inside the radius.</p>
 */
public final class BarrierVisibilityRangeTicker {

    private static final double MOVE_THRESHOLD_SQ = 0.5 * 0.5;
    private static final int MIN_TICKS_BETWEEN_UPDATES = 3;
    private static final double MIN_CURSOR_RAY_DISTANCE = 512.0;
    private static final double MAX_CURSOR_RAY_DISTANCE = 2048.0;

    /**
     * Half-extent (Chebyshev) of the cursor "reveal" cube. Radius 1 → 3×3×3 box.
     */
    public static final int CURSOR_RADIUS = 1;

    private static final long CURSOR_HOLD_MS = 400L;

    private static final class RangeTrackState {
        double lastX = Double.NaN;
        double lastY = Double.NaN;
        double lastZ = Double.NaN;
        boolean lastRangeEnabled = false;
        int lastRange = -1;
        int ticksSinceUpdate = 0;

        void invalidate() {
            lastX = Double.NaN;
            lastY = Double.NaN;
            lastZ = Double.NaN;
            lastRange = -1;
        }

        void resetTo(double x, double y, double z, boolean rangeEnabled, int range) {
            lastX = x;
            lastY = y;
            lastZ = z;
            lastRangeEnabled = rangeEnabled;
            lastRange = rangeEnabled ? range : 0;
            ticksSinceUpdate = 0;
        }
    }

    private static final class CursorTrackState {
        volatile BlockPos targetPos = null;
        BlockPos lastTargetPos = null;
        long holdUntilMs = 0L;

        void invalidate() {
            targetPos = null;
            lastTargetPos = null;
            holdUntilMs = 0L;
        }

        void clear(WorldClient world) {
            if (lastTargetPos != null && world != null) {
                try {
                    markCubeAt(world, lastTargetPos, CURSOR_RADIUS + 1);
                } catch (Throwable ignored) {
                }
            }
            invalidate();
        }

        void update(WorldClient world, BlockPos next, long now) {
            BlockPos current = targetPos;
            int pad = CURSOR_RADIUS + 1;
            if (next != null) {
                holdUntilMs = 0L;
                if (!next.equals(current)) {
                    if (current != null) {
                        markCubeAt(world, current, pad);
                    }
                    markCubeAt(world, next, pad);
                    lastTargetPos = next;
                    targetPos = next;
                }
                return;
            }
            if (current == null) {
                holdUntilMs = 0L;
                return;
            }
            if (holdUntilMs == 0L) {
                holdUntilMs = now + CURSOR_HOLD_MS;
                return;
            }
            if (now < holdUntilMs) {
                return;
            }
            markCubeAt(world, current, pad);
            lastTargetPos = null;
            targetPos = null;
            holdUntilMs = 0L;
        }

        boolean isInsideCube(BlockPos pos) {
            BlockPos cursor = targetPos;
            if (cursor == null || pos == null) {
                return false;
            }
            int adx = Math.abs(pos.getX() - cursor.getX());
            int ady = Math.abs(pos.getY() - cursor.getY());
            int adz = Math.abs(pos.getZ() - cursor.getZ());
            return adx <= CURSOR_RADIUS && ady <= CURSOR_RADIUS && adz <= CURSOR_RADIUS;
        }
    }

    private static final RangeTrackState BARRIER_RANGE = new RangeTrackState();
    private static final RangeTrackState GLASS_RANGE = new RangeTrackState();
    private static final CursorTrackState BARRIER_CURSOR = new CursorTrackState();
    private static final CursorTrackState GLASS_CURSOR = new CursorTrackState();

    private static volatile boolean fullRemeshPending;
    private static boolean lastCageHide = false;

    private BarrierVisibilityRangeTicker() {}

    public static void requestFullBarrierRemesh() {
        fullRemeshPending = true;
    }

    public static void requestFullGlassRemesh() {
        fullRemeshPending = true;
    }

    /** Force a barrier refresh on the next tick. */
    public static void invalidate() {
        BARRIER_RANGE.invalidate();
        BARRIER_CURSOR.invalidate();
    }

    /** Force a glass refresh on the next tick. */
    public static void invalidateGlass() {
        GLASS_RANGE.invalidate();
        GLASS_CURSOR.invalidate();
    }

    public static BlockPos getCursorTargetPos() {
        return BARRIER_CURSOR.targetPos;
    }

    public static BlockPos getGlassCursorTargetPos() {
        return GLASS_CURSOR.targetPos;
    }

    public static boolean isInsideGlassCursorReveal(BlockPos pos) {
        if (!ConfigManager.isGlassVisibilityShowAtCursor()) {
            return false;
        }
        return GLASS_CURSOR.targetPos != null && GLASS_CURSOR.isInsideCube(pos);
    }

    public static boolean isInsideGlassCursorRevealCube(BlockPos pos) {
        return GLASS_CURSOR.isInsideCube(pos);
    }

    public static void clientTickEnd() {
        try {
            BarrierVisibilityAtlasHook.clientTickRetryApplyIfNeeded();
            Minecraft mc = Minecraft.getMinecraft();
            if (mc == null) {
                return;
            }
            WorldClient world = mc.theWorld;
            EntityPlayer player = mc.thePlayer;
            if (world != null && player != null && fullRemeshPending) {
                fullRemeshPending = false;
                int half = remeshHalfExtentBlocks(mc);
                markCube(world, player, half);
                BARRIER_RANGE.resetTo(player.posX, player.posY, player.posZ,
                        ConfigManager.isBarrierVisibilityRangeEnabled(),
                        ConfigManager.getBarrierVisibilityRange());
                GLASS_RANGE.resetTo(player.posX, player.posY, player.posZ,
                        ConfigManager.isGlassVisibilityRangeEnabled(),
                        ConfigManager.getGlassVisibilityRange());
                if (!BarrierVisibility.isEffectivelyEnabled()) {
                    BARRIER_CURSOR.clear(world);
                }
                if (!BarrierVisibility.isGlassEffectivelyEnabled()) {
                    GLASS_CURSOR.clear(world);
                }
                return;
            }
            if (world == null || player == null) {
                if (lastCageHide) {
                    lastCageHide = false;
                    BarrierVisibility.resetPreCageSuppress();
                }
                invalidate();
                invalidateGlass();
                return;
            }
            boolean cageHide = BarrierVisibility.isCageHideWindowActive(mc);
            if (cageHide != lastCageHide) {
                lastCageHide = cageHide;
                if (ConfigManager.isBarrierVisibilityEnabled()) {
                    requestFullBarrierRemesh();
                    invalidate();
                }
            }

            boolean barrierOn = BarrierVisibility.isEffectivelyEnabled();
            boolean glassOn = BarrierVisibility.isGlassEffectivelyEnabled();
            if (!barrierOn) {
                BARRIER_CURSOR.clear(world);
            }
            if (!glassOn) {
                GLASS_CURSOR.clear(world);
            }

            boolean trackBarrier = barrierOn && cursorTrackingEnabled();
            boolean trackGlass = glassOn && glassCursorTrackingEnabled();
            long now = System.currentTimeMillis();
            if (trackBarrier || trackGlass) {
                TargetHit hit = nearestTargetBlockUnderCrosshair(mc, world, trackBarrier, trackGlass);
                if (trackBarrier) {
                    BARRIER_CURSOR.update(world, hit != null && hit.block == Blocks.barrier ? hit.pos : null, now);
                } else if (barrierOn) {
                    BARRIER_CURSOR.clear(world);
                }
                if (trackGlass) {
                    GLASS_CURSOR.update(world, hit != null && hit.block == Blocks.glass ? hit.pos : null, now);
                } else if (glassOn) {
                    GLASS_CURSOR.clear(world);
                }
            } else {
                if (barrierOn) {
                    BARRIER_CURSOR.clear(world);
                }
                if (glassOn) {
                    GLASS_CURSOR.clear(world);
                }
            }

            if (barrierOn) {
                updateRangeRemesh(world, player, BARRIER_RANGE,
                        ConfigManager.isBarrierVisibilityRangeEnabled(),
                        ConfigManager.getBarrierVisibilityRange());
            }
            if (glassOn) {
                updateRangeRemesh(world, player, GLASS_RANGE,
                        ConfigManager.isGlassVisibilityRangeEnabled(),
                        ConfigManager.getGlassVisibilityRange());
            }
        } catch (Throwable ignored) {
        }
    }

    private static void updateRangeRemesh(WorldClient world, EntityPlayer player, RangeTrackState state,
                                          boolean rangeEnabled, int configuredRange) {
        int range = rangeEnabled ? configuredRange : 0;
        state.ticksSinceUpdate++;

        boolean firstRun = Double.isNaN(state.lastX);
        boolean settingsChanged = rangeEnabled != state.lastRangeEnabled || range != state.lastRange;
        boolean moved = false;
        if (!firstRun) {
            double dx = player.posX - state.lastX;
            double dy = player.posY - state.lastY;
            double dz = player.posZ - state.lastZ;
            moved = dx * dx + dy * dy + dz * dz > MOVE_THRESHOLD_SQ;
        }

        if (!rangeEnabled && !settingsChanged) {
            state.lastX = player.posX;
            state.lastY = player.posY;
            state.lastZ = player.posZ;
            state.lastRangeEnabled = false;
            state.lastRange = 0;
            return;
        }

        boolean trigger = settingsChanged
                || firstRun
                || (moved && state.ticksSinceUpdate >= MIN_TICKS_BETWEEN_UPDATES);
        if (!trigger) {
            return;
        }

        int prevRange = Math.max(0, state.lastRange);
        int frameRange = Math.max(prevRange, range);
        int effectiveRange = frameRange + 2;
        if (effectiveRange <= 0) {
            effectiveRange = 2;
        }

        if (rangeEnabled && moved && !firstRun && !settingsChanged) {
            markRangeBoundary(world, state.lastX, state.lastY, state.lastZ, range);
            markRangeBoundary(world, player.posX, player.posY, player.posZ, range);
        } else {
            markCube(world, player, effectiveRange);
        }

        state.lastX = player.posX;
        state.lastY = player.posY;
        state.lastZ = player.posZ;
        state.lastRangeEnabled = rangeEnabled;
        state.lastRange = range;
        state.ticksSinceUpdate = 0;
    }

    private static boolean cursorTrackingEnabled() {
        if (!BarrierVisibility.isEffectivelyEnabled()) {
            return false;
        }
        if (ConfigManager.isBarrierVisibilityAimedOnly()) {
            return true;
        }
        return ConfigManager.isBarrierVisibilityRangeEnabled()
                && ConfigManager.isBarrierVisibilityShowAtCursor();
    }

    private static boolean glassCursorTrackingEnabled() {
        if (!BarrierVisibility.isGlassEffectivelyEnabled()) {
            return false;
        }
        if (ConfigManager.isGlassVisibilityAimedOnly()) {
            return true;
        }
        return ConfigManager.isGlassVisibilityRangeEnabled()
                && ConfigManager.isGlassVisibilityShowAtCursor();
    }

    private static final class TargetHit {
        final BlockPos pos;
        final Block block;

        TargetHit(BlockPos pos, Block block) {
            this.pos = pos;
            this.block = block;
        }
    }

    private static TargetHit nearestTargetBlockUnderCrosshair(Minecraft mc, WorldClient world,
                                                              boolean matchBarrier, boolean matchGlass) {
        MovingObjectPosition mop = mc.objectMouseOver;
        if (mop != null && mop.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK) {
            BlockPos pos = mop.getBlockPos();
            if (pos != null) {
                try {
                    Block block = world.getBlockState(pos).getBlock();
                    if ((matchBarrier && block == Blocks.barrier) || (matchGlass && block == Blocks.glass)) {
                        return new TargetHit(pos, block);
                    }
                } catch (Throwable ignored) {
                }
            }
        }

        EntityPlayer player = mc.thePlayer;
        if (player == null) {
            return null;
        }
        try {
            Vec3 eye = player.getPositionEyes(1.0f);
            Vec3 look = player.getLook(1.0f);
            double rayDistance = cursorRayDistance(mc);
            Vec3 end = eye.addVector(
                    look.xCoord * rayDistance,
                    look.yCoord * rayDistance,
                    look.zCoord * rayDistance);
            MovingObjectPosition hit = world.rayTraceBlocks(eye, end, false, true, false);
            if (hit != null && hit.typeOfHit == MovingObjectPosition.MovingObjectType.BLOCK) {
                BlockPos pos = hit.getBlockPos();
                if (pos != null) {
                    Block block = world.getBlockState(pos).getBlock();
                    if ((matchBarrier && block == Blocks.barrier) || (matchGlass && block == Blocks.glass)) {
                        return new TargetHit(pos, block);
                    }
                }
            }
        } catch (Throwable ignored) {
        }
        return null;
    }

    private static double cursorRayDistance(Minecraft mc) {
        try {
            int chunks = mc.gameSettings == null ? 0 : mc.gameSettings.renderDistanceChunks;
            return Math.max(MIN_CURSOR_RAY_DISTANCE,
                    Math.min(MAX_CURSOR_RAY_DISTANCE, chunks * 16.0D + 64.0D));
        } catch (Throwable ignored) {
            return MIN_CURSOR_RAY_DISTANCE;
        }
    }

    private static void markCubeAt(WorldClient world, BlockPos center, int halfExtent) {
        int yLo = Math.max(0, center.getY() - halfExtent);
        int yHi = Math.min(255, center.getY() + halfExtent);
        world.markBlockRangeForRenderUpdate(
                center.getX() - halfExtent, yLo, center.getZ() - halfExtent,
                center.getX() + halfExtent, yHi, center.getZ() + halfExtent);
    }

    private static void markCube(WorldClient world, EntityPlayer player, int halfExtentBlocks) {
        int ix = (int) Math.floor(player.posX);
        int iy = (int) Math.floor(player.posY);
        int iz = (int) Math.floor(player.posZ);
        int yLo = Math.max(0, iy - halfExtentBlocks);
        int yHi = Math.min(255, iy + halfExtentBlocks);
        world.markBlockRangeForRenderUpdate(
                ix - halfExtentBlocks, yLo, iz - halfExtentBlocks,
                ix + halfExtentBlocks, yHi, iz + halfExtentBlocks);
    }

    /**
     * Mark only 16³ render sections intersecting the proximity sphere's boundary band.
     * A small band covers sub-block player movement and the padding used by face meshing.
     */
    private static void markRangeBoundary(WorldClient world, double px, double py, double pz, int range) {
        final double band = 3.0D;
        double inner = Math.max(0.0D, range - band);
        double outer = range + band;
        double innerSq = inner * inner;
        double outerSq = outer * outer;
        int minSectionX = floorDiv16((int) Math.floor(px - outer));
        int maxSectionX = floorDiv16((int) Math.floor(px + outer));
        int minSectionY = Math.max(0, floorDiv16((int) Math.floor(py - outer)));
        int maxSectionY = Math.min(15, floorDiv16((int) Math.floor(py + outer)));
        int minSectionZ = floorDiv16((int) Math.floor(pz - outer));
        int maxSectionZ = floorDiv16((int) Math.floor(pz + outer));

        for (int sx = minSectionX; sx <= maxSectionX; sx++) {
            double x0 = sx * 16.0D;
            double x1 = x0 + 16.0D;
            for (int sy = minSectionY; sy <= maxSectionY; sy++) {
                double y0 = sy * 16.0D;
                double y1 = y0 + 16.0D;
                for (int sz = minSectionZ; sz <= maxSectionZ; sz++) {
                    double z0 = sz * 16.0D;
                    double z1 = z0 + 16.0D;
                    double minSq = distanceToBoxSq(px, py, pz, x0, y0, z0, x1, y1, z1);
                    double maxSq = farthestCornerDistanceSq(px, py, pz, x0, y0, z0, x1, y1, z1);
                    if (minSq > outerSq || maxSq < innerSq) {
                        continue;
                    }
                    world.markBlockRangeForRenderUpdate(
                            sx << 4, sy << 4, sz << 4,
                            (sx << 4) + 15, (sy << 4) + 15, (sz << 4) + 15);
                }
            }
        }
    }

    private static int floorDiv16(int value) {
        return value >> 4;
    }

    private static double distanceToBoxSq(double x, double y, double z,
                                          double x0, double y0, double z0,
                                          double x1, double y1, double z1) {
        double dx = x < x0 ? x0 - x : (x > x1 ? x - x1 : 0.0D);
        double dy = y < y0 ? y0 - y : (y > y1 ? y - y1 : 0.0D);
        double dz = z < z0 ? z0 - z : (z > z1 ? z - z1 : 0.0D);
        return dx * dx + dy * dy + dz * dz;
    }

    private static double farthestCornerDistanceSq(double x, double y, double z,
                                                   double x0, double y0, double z0,
                                                   double x1, double y1, double z1) {
        double dx = Math.max(Math.abs(x - x0), Math.abs(x - x1));
        double dy = Math.max(Math.abs(y - y0), Math.abs(y - y1));
        double dz = Math.max(Math.abs(z - z0), Math.abs(z - z1));
        return dx * dx + dy * dy + dz * dz;
    }

    /**
     * Half-extent in blocks (Chebyshev around the player) so {@link #markCube} covers every
     * chunk the client is likely to have meshed for the current render distance, plus margin.
     */
    private static int remeshHalfExtentBlocks(Minecraft mc) {
        try {
            int chunks = mc.gameSettings.renderDistanceChunks;
            if (chunks < 2) {
                chunks = 2;
            }
            return chunks * 16 + 48;
        } catch (Throwable ignored) {
            return 16 * 12 + 48;
        }
    }
}
