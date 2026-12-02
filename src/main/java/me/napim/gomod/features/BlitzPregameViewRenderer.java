package me.napim.gomod.features;

import me.napim.gomod.features.BlitzPregameView.BlockCoord;
import me.napim.gomod.features.BlitzPregameView.MapPreset;
import net.minecraft.block.Block;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.BlockRendererDispatcher;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderHelper;
import net.minecraft.client.renderer.Tessellator;
import net.minecraft.client.renderer.WorldRenderer;
import net.minecraft.client.renderer.texture.TextureMap;
import net.minecraft.client.renderer.tileentity.TileEntityRendererDispatcher;
import net.minecraft.client.renderer.vertex.DefaultVertexFormats;
import net.minecraft.entity.Entity;
import net.minecraft.init.Blocks;
import net.minecraft.tileentity.TileEntity;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.BlockPos;
import net.minecraft.util.EnumFacing;
import net.minecraft.util.EnumWorldBlockLayer;
import net.minecraft.world.IBlockAccess;
import net.minecraft.world.World;
import net.minecraft.world.WorldType;
import net.minecraft.world.biome.BiomeGenBase;
import org.lwjgl.opengl.GL11;

import java.util.ArrayList;
import java.util.List;

/**
 * Renders the lifted pregame block mesh (via compiled OpenGL display lists),
 * pregame tile entities, and edit-mode debug wireframes.
 */
public final class BlitzPregameViewRenderer {

    private static int displayListBase = 0;
    private static boolean meshDirty = true;
    private static String builtPresetKey = "";
    private static int builtBoundsHash = 0;
    private static int builtEditHash = 0;
    private static int lastSampledNonAirCount = -1;
    private static long lastMeshCheckMs = 0L;
    private static final List<TileEntity> CACHED_TILE_ENTITIES = new ArrayList<TileEntity>();

    private BlitzPregameViewRenderer() {
    }

    public static void markMeshDirty() {
        meshDirty = true;
    }

    public static void invalidateDisplayLists() {
        meshDirty = true;
        CACHED_TILE_ENTITIES.clear();
        lastSampledNonAirCount = -1;
        builtPresetKey = "";
        if (displayListBase != 0) {
            try {
                GL11.glDeleteLists(displayListBase, 2);
            } catch (Throwable ignored) {
            }
            displayListBase = 0;
        }
    }

    public static void tickMeshStability(Minecraft mc) {
        if (mc == null || mc.theWorld == null) return;
        long now = System.currentTimeMillis();
        if (now - lastMeshCheckMs < 500L) return;
        lastMeshCheckMs = now;

        MapPreset preset = BlitzPregameView.resolveActivePreset(mc);
        if (preset == null) return;

        int nonAir = countNonAirSample(mc.theWorld, preset);
        if (nonAir != lastSampledNonAirCount && nonAir > 0) {
            lastSampledNonAirCount = nonAir;
            meshDirty = true;
        }
    }

    private static int countNonAirSample(World world, MapPreset preset) {
        int count = 0;
        for (int x = preset.minX; x <= preset.maxX; x += 2) {
            for (int y = preset.minY; y <= preset.maxY; y += 2) {
                for (int z = preset.minZ; z <= preset.maxZ; z += 2) {
                    Block block = world.getBlockState(new BlockPos(x, y, z)).getBlock();
                    if (block != Blocks.air) {
                        count++;
                    }
                }
            }
        }
        return count;
    }

    public static void renderSolidAndCutoutPass(double partialTicks) {
        if (!BlitzPregameView.isRenderShiftActive()) return;
        MapPreset preset = BlitzPregameView.getActiveRenderPreset();
        Minecraft mc = Minecraft.getMinecraft();
        if (preset == null || mc == null || mc.theWorld == null) return;

        Entity viewEntity = mc.getRenderViewEntity();
        if (viewEntity == null) return;

        ensureMeshBuilt(mc, preset);
        if (displayListBase == 0) return;

        double camX = viewEntity.lastTickPosX + (viewEntity.posX - viewEntity.lastTickPosX) * partialTicks;
        double camY = viewEntity.lastTickPosY + (viewEntity.posY - viewEntity.lastTickPosY) * partialTicks;
        double camZ = viewEntity.lastTickPosZ + (viewEntity.posZ - viewEntity.lastTickPosZ) * partialTicks;

        GlStateManager.pushMatrix();
        try {
            GlStateManager.translate(
                    preset.minX + preset.offsetX - camX,
                    preset.minY + preset.offsetY - camY,
                    preset.minZ + preset.offsetZ - camZ);
            mc.getTextureManager().bindTexture(TextureMap.locationBlocksTexture);
            RenderHelper.disableStandardItemLighting();
            GlStateManager.enableTexture2D();
            GlStateManager.enableAlpha();
            GlStateManager.alphaFunc(GL11.GL_GREATER, 0.1f);
            GlStateManager.disableBlend();
            GlStateManager.enableDepth();
            GlStateManager.depthMask(true);
            GlStateManager.color(1.0f, 1.0f, 1.0f, 1.0f);

            GL11.glCallList(displayListBase);
        } finally {
            GlStateManager.color(1.0f, 1.0f, 1.0f, 1.0f);
            GlStateManager.popMatrix();
        }

        renderTileEntitiesInBox(mc, preset, camX, camY, camZ, (float) partialTicks);
    }

    public static void renderTranslucentAndEditPass(double partialTicks) {
        if (!BlitzPregameView.isRenderShiftActive()) return;
        MapPreset preset = BlitzPregameView.getActiveRenderPreset();
        Minecraft mc = Minecraft.getMinecraft();
        if (preset == null || mc == null || mc.theWorld == null) return;

        Entity viewEntity = mc.getRenderViewEntity();
        if (viewEntity == null) return;

        ensureMeshBuilt(mc, preset);
        double camX = viewEntity.lastTickPosX + (viewEntity.posX - viewEntity.lastTickPosX) * partialTicks;
        double camY = viewEntity.lastTickPosY + (viewEntity.posY - viewEntity.lastTickPosY) * partialTicks;
        double camZ = viewEntity.lastTickPosZ + (viewEntity.posZ - viewEntity.lastTickPosZ) * partialTicks;

        if (displayListBase != 0) {
            GlStateManager.pushMatrix();
            try {
                GlStateManager.translate(
                        preset.minX + preset.offsetX - camX,
                        preset.minY + preset.offsetY - camY,
                        preset.minZ + preset.offsetZ - camZ);
                mc.getTextureManager().bindTexture(TextureMap.locationBlocksTexture);
                RenderHelper.disableStandardItemLighting();
                GlStateManager.enableTexture2D();
                GlStateManager.enableBlend();
                GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, 1, 0);
                GlStateManager.enableAlpha();
                GlStateManager.alphaFunc(GL11.GL_GREATER, 0.1f);
                GlStateManager.enableDepth();
                GlStateManager.depthMask(false);
                GlStateManager.color(1.0f, 1.0f, 1.0f, 1.0f);

                GL11.glCallList(displayListBase + 1);
            } finally {
                GlStateManager.depthMask(true);
                GlStateManager.disableBlend();
                GlStateManager.color(1.0f, 1.0f, 1.0f, 1.0f);
                GlStateManager.popMatrix();
            }
        }

        if (BlitzPregameView.isEditModeActive()) {
            renderEditOverlays(mc, preset, camX, camY, camZ);
        }
    }

    private static void renderTileEntitiesInBox(
            Minecraft mc, MapPreset preset,
            double camX, double camY, double camZ, float partialTicks) {
        if (CACHED_TILE_ENTITIES.isEmpty()) return;
        TileEntityRendererDispatcher teDispatcher = TileEntityRendererDispatcher.instance;
        if (teDispatcher == null) return;

        RenderHelper.enableStandardItemLighting();
        for (TileEntity te : CACHED_TILE_ENTITIES) {
            if (te == null || te.isInvalid()) continue;
            BlockPos pos = te.getPos();
            if (preset.isBlockEdited(pos)) {
                continue;
            }
            try {
                teDispatcher.renderTileEntityAt(
                        te,
                        pos.getX() + preset.offsetX - camX,
                        pos.getY() + preset.offsetY - camY,
                        pos.getZ() + preset.offsetZ - camZ,
                        partialTicks);
            } catch (Throwable ignored) {
            }
        }
        RenderHelper.disableStandardItemLighting();
        GlStateManager.color(1.0f, 1.0f, 1.0f, 1.0f);
    }

    private static void ensureMeshBuilt(Minecraft mc, MapPreset preset) {
        String key = BlitzPregameView.normalizeKey(preset.mapName);
        int boundsHash = computeBoundsHash(preset);
        int editHash = preset.hiddenBlocks.hashCode() * 31 + preset.barrierBlocks.hashCode();

        if (!meshDirty
                && displayListBase != 0
                && key.equals(builtPresetKey)
                && boundsHash == builtBoundsHash
                && editHash == builtEditHash) {
            return;
        }

        if (displayListBase == 0) {
            displayListBase = GL11.glGenLists(2);
            if (displayListBase == 0) return;
        }

        builtPresetKey = key;
        builtBoundsHash = boundsHash;
        builtEditHash = editHash;
        meshDirty = false;

        PregameBlockAccess blockAccess = new PregameBlockAccess(mc.theWorld, preset);
        BlockRendererDispatcher dispatcher = mc.getBlockRendererDispatcher();
        Tessellator tess = Tessellator.getInstance();
        WorldRenderer wr = tess.getWorldRenderer();

        CACHED_TILE_ENTITIES.clear();

        // Pass 0: SOLID + CUTOUT_MIPPED + CUTOUT
        GL11.glNewList(displayListBase, GL11.GL_COMPILE);
        try {
            wr.setTranslation(-preset.minX, -preset.minY, -preset.minZ);
            wr.begin(GL11.GL_QUADS, DefaultVertexFormats.BLOCK);
            try {
                for (int x = preset.minX; x <= preset.maxX; x++) {
                    for (int y = preset.minY; y <= preset.maxY; y++) {
                        for (int z = preset.minZ; z <= preset.maxZ; z++) {
                            BlockPos pos = new BlockPos(x, y, z);
                            IBlockState state = blockAccess.getBlockState(pos);
                            Block block = state.getBlock();
                            if (block == Blocks.air) continue;

                            TileEntity te = mc.theWorld.getTileEntity(pos);
                            if (te != null) {
                                CACHED_TILE_ENTITIES.add(te);
                            }

                            if (block.getBlockLayer() != EnumWorldBlockLayer.TRANSLUCENT) {
                                try {
                                    dispatcher.renderBlock(state, pos, blockAccess, wr);
                                } catch (Throwable ignored) {
                                }
                            }
                        }
                    }
                }
            } finally {
                wr.setTranslation(0.0, 0.0, 0.0);
                finishTessellator(wr, tess);
            }
        } finally {
            GL11.glEndList();
        }

        // Pass 1: TRANSLUCENT
        GL11.glNewList(displayListBase + 1, GL11.GL_COMPILE);
        try {
            wr.setTranslation(-preset.minX, -preset.minY, -preset.minZ);
            wr.begin(GL11.GL_QUADS, DefaultVertexFormats.BLOCK);
            try {
                for (int x = preset.minX; x <= preset.maxX; x++) {
                    for (int y = preset.minY; y <= preset.maxY; y++) {
                        for (int z = preset.minZ; z <= preset.maxZ; z++) {
                            BlockPos pos = new BlockPos(x, y, z);
                            IBlockState state = blockAccess.getBlockState(pos);
                            Block block = state.getBlock();
                            if (block == Blocks.air) continue;

                            if (block.getBlockLayer() == EnumWorldBlockLayer.TRANSLUCENT) {
                                try {
                                    dispatcher.renderBlock(state, pos, blockAccess, wr);
                                } catch (Throwable ignored) {
                                }
                            }
                        }
                    }
                }
            } finally {
                wr.setTranslation(0.0, 0.0, 0.0);
                finishTessellator(wr, tess);
            }
        } finally {
            GL11.glEndList();
        }
    }

    private static void finishTessellator(WorldRenderer wr, Tessellator tess) {
        try {
            tess.draw();
        } catch (Throwable ignored) {
            try {
                wr.reset();
            } catch (Throwable ignored2) {
            }
        }
    }

    private static int computeBoundsHash(MapPreset preset) {
        int h = preset.minX;
        h = 31 * h + preset.minY;
        h = 31 * h + preset.minZ;
        h = 31 * h + preset.maxX;
        h = 31 * h + preset.maxY;
        h = 31 * h + preset.maxZ;
        return h;
    }

    private static void renderEditOverlays(
            Minecraft mc, MapPreset preset,
            double camX, double camY, double camZ) {
        Tessellator tess = Tessellator.getInstance();
        WorldRenderer wr = tess.getWorldRenderer();

        GlStateManager.pushMatrix();
        try {
            GlStateManager.disableTexture2D();
            GlStateManager.enableBlend();
            GlStateManager.tryBlendFuncSeparate(GL11.GL_SRC_ALPHA, GL11.GL_ONE_MINUS_SRC_ALPHA, 1, 0);
            GlStateManager.disableLighting();
            GlStateManager.depthMask(false);

            // Cyan bounds box
            GL11.glLineWidth(1.5f);
            wr.begin(GL11.GL_LINES, DefaultVertexFormats.POSITION_COLOR);
            drawBoxWireframe(
                    wr,
                    preset.minX + preset.offsetX - camX,
                    preset.minY + preset.offsetY - camY,
                    preset.minZ + preset.offsetZ - camZ,
                    preset.maxX + 1.0 + preset.offsetX - camX,
                    preset.maxY + 1.0 + preset.offsetY - camY,
                    preset.maxZ + 1.0 + preset.offsetZ - camZ,
                    0.2f, 0.85f, 1.0f, 0.65f);

            // Red wireframes for blocks marked as BARRIER
            for (BlockCoord pos : preset.barrierBlocks) {
                drawBoxWireframe(
                        wr,
                        pos.x + preset.offsetX - camX + 0.01,
                        pos.y + preset.offsetY - camY + 0.01,
                        pos.z + preset.offsetZ - camZ + 0.01,
                        pos.x + 0.99 + preset.offsetX - camX,
                        pos.y + 0.99 + preset.offsetY - camY,
                        pos.z + 0.99 + preset.offsetZ - camZ,
                        1.0f, 0.25f, 0.25f, 0.75f);
            }

            // Highlight aimed editable block (white/yellow) or restorable edited block (green)
            BlockPos aimedEdit = BlitzPregameView.raytraceEditableSolid(mc, preset);
            if (aimedEdit != null) {
                boolean inside = preset.contains(aimedEdit);
                float r = inside ? 1.0f : 1.0f;
                float g = inside ? 0.95f : 0.4f;
                float b = inside ? 0.2f : 0.1f;
                drawBoxWireframe(
                        wr,
                        aimedEdit.getX() + preset.offsetX - camX - 0.005,
                        aimedEdit.getY() + preset.offsetY - camY - 0.005,
                        aimedEdit.getZ() + preset.offsetZ - camZ - 0.005,
                        aimedEdit.getX() + 1.005 + preset.offsetX - camX,
                        aimedEdit.getY() + 1.005 + preset.offsetY - camY,
                        aimedEdit.getZ() + 1.005 + preset.offsetZ - camZ,
                        r, g, b, 0.95f);
            }

            finishTessellator(wr, tess);
        } finally {
            GlStateManager.depthMask(true);
            GlStateManager.disableBlend();
            GlStateManager.enableTexture2D();
            GlStateManager.color(1.0f, 1.0f, 1.0f, 1.0f);
            GlStateManager.popMatrix();
        }
    }

    private static void drawBoxWireframe(
            WorldRenderer wr,
            double minX, double minY, double minZ,
            double maxX, double maxY, double maxZ,
            float r, float g, float b, float a) {
        AxisAlignedBB bb = new AxisAlignedBB(minX, minY, minZ, maxX, maxY, maxZ);
        int ri = (int) (r * 255.0f);
        int gi = (int) (g * 255.0f);
        int bi = (int) (b * 255.0f);
        int ai = (int) (a * 255.0f);

        line(wr, bb.minX, bb.minY, bb.minZ, bb.maxX, bb.minY, bb.minZ, ri, gi, bi, ai);
        line(wr, bb.maxX, bb.minY, bb.minZ, bb.maxX, bb.minY, bb.maxZ, ri, gi, bi, ai);
        line(wr, bb.maxX, bb.minY, bb.maxZ, bb.minX, bb.minY, bb.maxZ, ri, gi, bi, ai);
        line(wr, bb.minX, bb.minY, bb.maxZ, bb.minX, bb.minY, bb.minZ, ri, gi, bi, ai);

        line(wr, bb.minX, bb.maxY, bb.minZ, bb.maxX, bb.maxY, bb.minZ, ri, gi, bi, ai);
        line(wr, bb.maxX, bb.maxY, bb.minZ, bb.maxX, bb.maxY, bb.maxZ, ri, gi, bi, ai);
        line(wr, bb.maxX, bb.maxY, bb.maxZ, bb.minX, bb.maxY, bb.maxZ, ri, gi, bi, ai);
        line(wr, bb.minX, bb.maxY, bb.maxZ, bb.minX, bb.maxY, bb.minZ, ri, gi, bi, ai);

        line(wr, bb.minX, bb.minY, bb.minZ, bb.minX, bb.maxY, bb.minZ, ri, gi, bi, ai);
        line(wr, bb.maxX, bb.minY, bb.minZ, bb.maxX, bb.maxY, bb.minZ, ri, gi, bi, ai);
        line(wr, bb.maxX, bb.minY, bb.maxZ, bb.maxX, bb.maxY, bb.maxZ, ri, gi, bi, ai);
        line(wr, bb.minX, bb.minY, bb.maxZ, bb.minX, bb.maxY, bb.maxZ, ri, gi, bi, ai);
    }

    private static void line(
            WorldRenderer wr,
            double x1, double y1, double z1,
            double x2, double y2, double z2,
            int r, int g, int b, int a) {
        wr.pos(x1, y1, z1).color(r, g, b, a).endVertex();
        wr.pos(x2, y2, z2).color(r, g, b, a).endVertex();
    }

    /**
     * Bounded {@link IBlockAccess} wrapper that masks out blocks outside the preset box,
     * hidden/barrier-edited blocks, and vanilla barriers, while supplying full outdoor skylight.
     */
    private static final class PregameBlockAccess implements IBlockAccess {
        private final World delegate;
        private final MapPreset preset;

        PregameBlockAccess(World delegate, MapPreset preset) {
            this.delegate = delegate;
            this.preset = preset;
        }

        @Override
        public TileEntity getTileEntity(BlockPos pos) {
            if (!preset.contains(pos) || preset.isBlockEdited(pos)) {
                return null;
            }
            return delegate.getTileEntity(pos);
        }

        @Override
        public int getCombinedLight(BlockPos pos, int lightValue) {
            int orig = delegate.getCombinedLight(pos, lightValue);
            return (15 << 20) | (orig & 0xFFFF);
        }

        @Override
        public IBlockState getBlockState(BlockPos pos) {
            if (!preset.contains(pos) || preset.isBlockEdited(pos)) {
                return Blocks.air.getDefaultState();
            }
            IBlockState state = delegate.getBlockState(pos);
            if (state == null || state.getBlock() == Blocks.barrier) {
                return Blocks.air.getDefaultState();
            }
            return state;
        }

        @Override
        public boolean isAirBlock(BlockPos pos) {
            return getBlockState(pos).getBlock() == Blocks.air;
        }

        @Override
        public BiomeGenBase getBiomeGenForCoords(BlockPos pos) {
            return delegate.getBiomeGenForCoords(pos);
        }

        @Override
        public boolean extendedLevelsInChunkCache() {
            return delegate.extendedLevelsInChunkCache();
        }

        @Override
        public int getStrongPower(BlockPos pos, EnumFacing direction) {
            return delegate.getStrongPower(pos, direction);
        }

        @Override
        public WorldType getWorldType() {
            return delegate.getWorldType();
        }

        // Satisfies Forge's IBlockAccess#isSideSolid without failing Weave's vanilla 1.8.9 compile.
        public boolean isSideSolid(BlockPos pos, EnumFacing side, boolean _default) {
            IBlockState state = getBlockState(pos);
            return state.getBlock() != Blocks.air && state.getBlock().isFullCube();
        }
    }
}
