package test.local.absfield.mixins;

import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.levelgen.placement.BiomeFilter;
import net.minecraft.world.level.levelgen.placement.PlacementContext;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import test.local.absfield.OreTrace;

/** Observe the final placement predicate, including attempts it rejected. */
@Mixin(value = BiomeFilter.class, remap = false)
abstract class PlacementObserver {
    @Inject(method = "shouldPlace", at = @At("RETURN"))
    private void afterPredicate(PlacementContext context, RandomSource random, BlockPos pos,
                                CallbackInfoReturnable<Boolean> result) {
        OreTrace.sample(context, pos, result.getReturnValueZ());
    }
}
