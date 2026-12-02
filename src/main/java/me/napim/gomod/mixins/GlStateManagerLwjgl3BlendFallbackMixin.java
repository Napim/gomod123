package me.napim.gomod.mixins;

import me.napim.gomod.features.EntityOpacityGlintBlendTracker;
import me.napim.gomod.features.RenderProfiler;
import me.napim.gomod.features.SelfOpacity;
import net.minecraft.client.renderer.GlStateManager;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Fallback blend tracking on {@link GlStateManager} when running under LWJGL 3 (e.g. OneClient/Pylon),
 * where raw {@code GL11}/{@code GL14} methods are native and cannot be transformed by Mixin.
 */
@Mixin(GlStateManager.class)
public class GlStateManagerLwjgl3BlendFallbackMixin {

    @Inject(method = "blendFunc", at = @At("HEAD"), cancellable = true, require = 0)
    private static void gomod$trackGlStateManagerBlendFunc(int sfactor, int dfactor, CallbackInfo ci) {
        SelfOpacity.noteGuiInventoryBlendFuncCall();
        if (SelfOpacity.shouldGuardGuiInventoryStandardBlend(sfactor, dfactor)) {
            SelfOpacity.forceGuiInventoryBlendState();
            ci.cancel();
            return;
        }
        if (!EntityOpacityGlintBlendTracker.hasAnyOpacityGlInterceptionState()) return;
        if (RenderProfiler.shouldBypassPlayerHooks()) return;
        EntityOpacityGlintBlendTracker.onRawGlBlendFunc(sfactor, dfactor);
    }

    @Inject(method = "tryBlendFuncSeparate", at = @At("HEAD"), cancellable = true, require = 0)
    private static void gomod$trackGlStateManagerBlendFuncSeparate(
            int srcRGB, int dstRGB, int srcAlpha, int dstAlpha, CallbackInfo ci) {
        if (SelfOpacity.shouldGuardGuiInventoryStandardBlend(srcRGB, dstRGB)) {
            SelfOpacity.forceGuiInventoryBlendState();
            ci.cancel();
            return;
        }
        if (!EntityOpacityGlintBlendTracker.hasAnyOpacityGlInterceptionState()) return;
        if (RenderProfiler.shouldBypassPlayerHooks()) return;
        EntityOpacityGlintBlendTracker.onRawGlBlendFuncSeparate(srcRGB, dstRGB, srcAlpha, dstAlpha);
    }
}
