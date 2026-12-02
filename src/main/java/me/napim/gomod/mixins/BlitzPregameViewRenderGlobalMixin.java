package me.napim.gomod.mixins;

import me.napim.gomod.features.BlitzPregameView;
import me.napim.gomod.features.BlitzPregameView.MapPreset;
import me.napim.gomod.features.BlitzPregameViewRenderer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.WorldClient;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.client.renderer.RenderGlobal;
import net.minecraft.client.renderer.culling.ICamera;
import net.minecraft.entity.Entity;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.AxisAlignedBB;
import net.minecraft.util.EnumWorldBlockLayer;
import net.minecraft.util.MovingObjectPosition;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import java.util.ArrayList;
import java.util.List;

/**
 * Shifts entities inside the pregame box during {@code RenderGlobal#renderEntities}
 * (including bounding boxes for frustum culling and deferred nametag passes) and
 * aligns vanilla block selection wireframes with the lifted arena.
 */
@Mixin(value = RenderGlobal.class, priority = 1500)
public abstract class BlitzPregameViewRenderGlobalMixin {

    @Shadow private WorldClient theWorld;
    @Final @Shadow private Minecraft mc;

    @Unique private final List<ShiftedEntitySnapshot> gomod$pgvShiftedEntities = new ArrayList<ShiftedEntitySnapshot>();
    @Unique private boolean gomod$pgvSelectionMatrixPushed = false;

    @Inject(method = {"renderEntities", "func_180446_a"}, at = @At("HEAD"), require = 0)
    private void gomod$pgvShiftEntitiesHead(Entity renderViewEntity, ICamera camera, float partialTicks, CallbackInfo ci) {
        gomod$pgvRestoreEntities();
        if (!BlitzPregameView.isRenderShiftActive() || theWorld == null) {
            return;
        }
        MapPreset preset = BlitzPregameView.getActiveRenderPreset();
        Entity viewEntity = mc == null ? null : mc.getRenderViewEntity();
        if (preset == null) {
            return;
        }
        try {
            for (Entity entity : theWorld.loadedEntityList) {
                if (entity == null || entity == viewEntity) {
                    continue;
                }
                if (!preset.containsEntity(entity.posX, entity.posY, entity.posZ, 2.0)) {
                    continue;
                }
                AxisAlignedBB bb = entity.getEntityBoundingBox();
                gomod$pgvShiftedEntities.add(new ShiftedEntitySnapshot(entity, bb));
                entity.posX += preset.offsetX;
                entity.posY += preset.offsetY;
                entity.posZ += preset.offsetZ;
                entity.lastTickPosX += preset.offsetX;
                entity.lastTickPosY += preset.offsetY;
                entity.lastTickPosZ += preset.offsetZ;
                entity.prevPosX += preset.offsetX;
                entity.prevPosY += preset.offsetY;
                entity.prevPosZ += preset.offsetZ;
                if (bb != null) {
                    entity.setEntityBoundingBox(bb.offset(preset.offsetX, preset.offsetY, preset.offsetZ));
                }
            }
        } catch (Throwable ignored) {
            gomod$pgvRestoreEntities();
        }
    }

    @Inject(method = {"renderEntities", "func_180446_a"}, at = @At("TAIL"), require = 0)
    private void gomod$pgvRestoreEntitiesTail(Entity renderViewEntity, ICamera camera, float partialTicks, CallbackInfo ci) {
        gomod$pgvRestoreEntities();
    }

    @Inject(
        method = {"renderBlockLayer(Lnet/minecraft/util/EnumWorldBlockLayer;DILnet/minecraft/entity/Entity;)I", "func_174977_a", "func_174982_a"},
        at = @At("RETURN"),
        require = 0
    )
    private void gomod$pgvAfterRenderBlockLayer(
            EnumWorldBlockLayer blockLayerIn, double partialTicks, int pass, Entity entityIn,
            CallbackInfoReturnable<Integer> cir) {
        if (!BlitzPregameView.isRenderShiftActive()) {
            return;
        }
        try {
            if (blockLayerIn == EnumWorldBlockLayer.CUTOUT) {
                BlitzPregameViewRenderer.renderSolidAndCutoutPass(partialTicks);
            } else if (blockLayerIn == EnumWorldBlockLayer.TRANSLUCENT) {
                BlitzPregameViewRenderer.renderTranslucentAndEditPass(partialTicks);
            }
        } catch (Throwable t) {
            System.err.println("[gomod] BlitzPregameView renderBlockLayer hook: " + t.getMessage());
        }
    }

    @Inject(method = {"drawSelectionBox", "func_72731_b"}, at = @At("HEAD"), require = 0)
    private void gomod$pgvShiftSelectionBoxHead(
            EntityPlayer player, MovingObjectPosition movingObjectPositionIn, int execute, float partialTicks, CallbackInfo ci) {
        gomod$pgvSelectionMatrixPushed = false;
        if (!BlitzPregameView.isRenderShiftActive()
                || movingObjectPositionIn == null
                || movingObjectPositionIn.typeOfHit != MovingObjectPosition.MovingObjectType.BLOCK) {
            return;
        }
        MapPreset preset = BlitzPregameView.getActiveRenderPreset();
        if (preset != null && preset.contains(movingObjectPositionIn.getBlockPos())) {
            GlStateManager.pushMatrix();
            GlStateManager.translate(preset.offsetX, preset.offsetY, preset.offsetZ);
            gomod$pgvSelectionMatrixPushed = true;
        }
    }

    @Inject(method = {"drawSelectionBox", "func_72731_b"}, at = @At("RETURN"), require = 0)
    private void gomod$pgvRestoreSelectionBoxReturn(
            EntityPlayer player, MovingObjectPosition movingObjectPositionIn, int execute, float partialTicks, CallbackInfo ci) {
        if (gomod$pgvSelectionMatrixPushed) {
            gomod$pgvSelectionMatrixPushed = false;
            GlStateManager.popMatrix();
        }
    }

    @Unique
    private void gomod$pgvRestoreEntities() {
        for (int i = gomod$pgvShiftedEntities.size() - 1; i >= 0; i--) {
            gomod$pgvShiftedEntities.get(i).restore();
        }
        gomod$pgvShiftedEntities.clear();
    }

    @Unique
    private static final class ShiftedEntitySnapshot {
        final Entity entity;
        final double posX, posY, posZ;
        final double lastX, lastY, lastZ;
        final double prevX, prevY, prevZ;
        final AxisAlignedBB bb;

        ShiftedEntitySnapshot(Entity entity, AxisAlignedBB bb) {
            this.entity = entity;
            this.posX = entity.posX;
            this.posY = entity.posY;
            this.posZ = entity.posZ;
            this.lastX = entity.lastTickPosX;
            this.lastY = entity.lastTickPosY;
            this.lastZ = entity.lastTickPosZ;
            this.prevX = entity.prevPosX;
            this.prevY = entity.prevPosY;
            this.prevZ = entity.prevPosZ;
            this.bb = bb;
        }

        void restore() {
            entity.posX = posX;
            entity.posY = posY;
            entity.posZ = posZ;
            entity.lastTickPosX = lastX;
            entity.lastTickPosY = lastY;
            entity.lastTickPosZ = lastZ;
            entity.prevPosX = prevX;
            entity.prevPosY = prevY;
            entity.prevPosZ = prevZ;
            if (bb != null) {
                entity.setEntityBoundingBox(bb);
            }
        }
    }
}
