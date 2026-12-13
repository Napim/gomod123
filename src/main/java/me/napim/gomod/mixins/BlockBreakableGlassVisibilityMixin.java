package me.napim.gomod.mixins;

import me.napim.gomod.features.BarrierVisibility;
import me.napim.gomod.features.BarrierVisibilityRangeTicker;
import me.napim.gomod.features.ConfigManager;
import net.minecraft.block.BlockBreakable;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.util.BlockPos;
import net.minecraft.util.EnumFacing;
import net.minecraft.world.IBlockAccess;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Controls side rendering for {@link Blocks#glass} ({@code minecraft:glass} only) according to
 * Glass visibility settings (OFF hides glass, ON shows all, Nearby only uses radius + optional
 * cursor reveal, Aimed only shows only the cursor reveal cube).
 */
@Mixin(BlockBreakable.class)
public abstract class BlockBreakableGlassVisibilityMixin {

    @Inject(method = {"shouldSideBeRendered", "func_176225_a"}, at = @At("HEAD"), cancellable = true, require = 0)
    private void gomod$glassVisibilityShouldSide(IBlockAccess worldIn, BlockPos pos, EnumFacing side,
                                                   CallbackInfoReturnable<Boolean> cir) {
        if ((Object) this != Blocks.glass) {
            return;
        }
        if (!BarrierVisibility.isGlassEffectivelyEnabled()) {
            cir.setReturnValue(false);
            return;
        }
        try {
            if (worldIn.getBlockState(pos).getBlock() == Blocks.glass) {
                cir.setReturnValue(false);
                return;
            }
            BlockPos myPos = pos.offset(side.getOpposite());
            if (ConfigManager.isGlassVisibilityAimedOnly()) {
                if (!BarrierVisibilityRangeTicker.isInsideGlassCursorRevealCube(myPos)) {
                    cir.setReturnValue(false);
                }
                return;
            }
            if (ConfigManager.isGlassVisibilityRangeEnabled()
                    && !BarrierVisibilityRangeTicker.isInsideGlassCursorReveal(myPos)
                    && isOutsideConfiguredRange(myPos)) {
                cir.setReturnValue(false);
            }
        } catch (Throwable ignored) {
        }
    }

    private static boolean isOutsideConfiguredRange(BlockPos pos) {
        EntityPlayer p = Minecraft.getMinecraft().thePlayer;
        if (p == null) {
            return false;
        }
        double dx = (pos.getX() + 0.5) - p.posX;
        double dy = (pos.getY() + 0.5) - p.posY;
        double dz = (pos.getZ() + 0.5) - p.posZ;
        int range = ConfigManager.getGlassVisibilityRange();
        return dx * dx + dy * dy + dz * dz > (double) range * range;
    }
}
