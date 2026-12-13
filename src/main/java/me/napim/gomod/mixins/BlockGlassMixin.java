package me.napim.gomod.mixins;

import me.napim.gomod.features.BarrierVisibility;
import me.napim.gomod.features.ConfigManager;
import net.minecraft.block.BlockGlass;
import net.minecraft.init.Blocks;
import net.minecraft.util.EnumWorldBlockLayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Switches {@link Blocks#glass} ({@code minecraft:glass}) to {@link EnumWorldBlockLayer#TRANSLUCENT}
 * when Glass visibility opacity is below 100% so atlas alpha blends instead of alpha-testing solid.
 */
@Mixin(BlockGlass.class)
public abstract class BlockGlassMixin {

    @Inject(method = {"getBlockLayer", "func_180664_k"}, at = @At("HEAD"), cancellable = true, require = 0)
    private void gomod$glassVisibilityBlockLayer(CallbackInfoReturnable<EnumWorldBlockLayer> cir) {
        if ((Object) this != Blocks.glass) {
            return;
        }
        if (BarrierVisibility.isGlassEffectivelyEnabled()
                && ConfigManager.getGlassVisibilityOpacityPercent() < 100) {
            cir.setReturnValue(EnumWorldBlockLayer.TRANSLUCENT);
        }
    }
}
