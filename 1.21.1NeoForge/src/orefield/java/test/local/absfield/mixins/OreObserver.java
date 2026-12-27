package test.local.absfield.mixins;

import java.util.function.Function;
import net.minecraft.core.BlockPos;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.OreFeature;
import net.minecraft.world.level.levelgen.feature.configurations.OreConfiguration;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;
import test.local.absfield.OreTrace;

/** Never cancel a callback or consume random numbers. The final terrain scan is authoritative. */
@Mixin(value = OreFeature.class, remap = false)
abstract class OreObserver {
    @Inject(method = "place", at = @At("HEAD"))
    private void start(FeaturePlaceContext<OreConfiguration> context, CallbackInfoReturnable<Boolean> result) {
        OreTrace.start(context);
    }

    @Inject(method = "canPlaceOre", at = @At("RETURN"))
    private static void afterTarget(BlockState original, Function<BlockPos, BlockState> lookup, RandomSource random,
                                    OreConfiguration config, OreConfiguration.TargetBlockState target,
                                    BlockPos.MutableBlockPos pos, CallbackInfoReturnable<Boolean> result) {
        if (result.getReturnValueZ()) OreTrace.replacement(original, target.state, pos);
    }

    @Inject(method = "place", at = @At("RETURN"))
    private void finish(FeaturePlaceContext<OreConfiguration> context, CallbackInfoReturnable<Boolean> result) {
        OreTrace.finish(result.getReturnValueZ());
    }
}
