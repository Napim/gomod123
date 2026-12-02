package me.napim.gomod.mixins;

import me.napim.gomod.features.BlitzPregameView;
import me.napim.gomod.features.BlitzPregameView.MapPreset;
import me.napim.gomod.features.RoleplayMode;
import me.napim.gomod.features.Selfie;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.EntityRenderer;
import net.minecraft.entity.Entity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Temporarily shifts the render view entity during {@code EntityRenderer#renderWorldPass}
 * so the live Blitz map around the target offset renders as the surrounding world.
 */
@Mixin(value = EntityRenderer.class, priority = 500)
public abstract class BlitzPregameViewEntityRendererMixin {

    @Unique private boolean gomod$pgvShiftActive = false;
    @Unique private Entity gomod$pgvViewEntity = null;
    @Unique private double gomod$pgvPosX, gomod$pgvPosY, gomod$pgvPosZ;
    @Unique private double gomod$pgvLastX, gomod$pgvLastY, gomod$pgvLastZ;
    @Unique private double gomod$pgvPrevX, gomod$pgvPrevY, gomod$pgvPrevZ;

    @Inject(method = {"renderWorldPass", "func_175068_a"}, at = @At("HEAD"), require = 0)
    private void gomod$pgvShiftCameraHead(int pass, float partialTicks, long finishTimeNano, CallbackInfo ci) {
        gomod$pgvRestoreIfNeeded();
        try {
            if (Selfie.isEnabled() || RoleplayMode.isEnabled()) {
                return;
            }
            Minecraft mc = Minecraft.getMinecraft();
            if (!BlitzPregameView.isActiveForRender(mc)) {
                return;
            }
            MapPreset preset = BlitzPregameView.resolveActivePreset(mc);
            Entity viewEntity = mc == null ? null : mc.getRenderViewEntity();
            if (preset == null || viewEntity == null) {
                return;
            }

            gomod$pgvViewEntity = viewEntity;
            gomod$pgvPosX = viewEntity.posX;
            gomod$pgvPosY = viewEntity.posY;
            gomod$pgvPosZ = viewEntity.posZ;
            gomod$pgvLastX = viewEntity.lastTickPosX;
            gomod$pgvLastY = viewEntity.lastTickPosY;
            gomod$pgvLastZ = viewEntity.lastTickPosZ;
            gomod$pgvPrevX = viewEntity.prevPosX;
            gomod$pgvPrevY = viewEntity.prevPosY;
            gomod$pgvPrevZ = viewEntity.prevPosZ;

            viewEntity.posX += preset.offsetX;
            viewEntity.posY += preset.offsetY;
            viewEntity.posZ += preset.offsetZ;
            viewEntity.lastTickPosX += preset.offsetX;
            viewEntity.lastTickPosY += preset.offsetY;
            viewEntity.lastTickPosZ += preset.offsetZ;
            viewEntity.prevPosX += preset.offsetX;
            viewEntity.prevPosY += preset.offsetY;
            viewEntity.prevPosZ += preset.offsetZ;

            gomod$pgvShiftActive = true;
            BlitzPregameView.beginRenderShift(preset);
        } catch (Throwable ignored) {
            gomod$pgvRestoreIfNeeded();
        }
    }

    @Inject(method = {"renderWorldPass", "func_175068_a"}, at = @At("RETURN"), require = 0)
    private void gomod$pgvRestoreCameraReturn(int pass, float partialTicks, long finishTimeNano, CallbackInfo ci) {
        gomod$pgvRestoreIfNeeded();
    }

    @Unique
    private void gomod$pgvRestoreIfNeeded() {
        if (gomod$pgvShiftActive && gomod$pgvViewEntity != null) {
            gomod$pgvViewEntity.posX = gomod$pgvPosX;
            gomod$pgvViewEntity.posY = gomod$pgvPosY;
            gomod$pgvViewEntity.posZ = gomod$pgvPosZ;
            gomod$pgvViewEntity.lastTickPosX = gomod$pgvLastX;
            gomod$pgvViewEntity.lastTickPosY = gomod$pgvLastY;
            gomod$pgvViewEntity.lastTickPosZ = gomod$pgvLastZ;
            gomod$pgvViewEntity.prevPosX = gomod$pgvPrevX;
            gomod$pgvViewEntity.prevPosY = gomod$pgvPrevY;
            gomod$pgvViewEntity.prevPosZ = gomod$pgvPrevZ;
        }
        gomod$pgvShiftActive = false;
        gomod$pgvViewEntity = null;
        BlitzPregameView.endRenderShift();
    }
}
