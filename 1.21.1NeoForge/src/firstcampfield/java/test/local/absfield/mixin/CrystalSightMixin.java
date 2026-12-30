package test.local.absfield.mixin;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Aim the survival probe inside the crystal's outline. The center of the full block can be empty. */
@Mixin(targets = "test.local.absfield.SupplySpot", remap = false)
abstract class CrystalSightMixin {
    @Inject(method = "focus", at = @At("HEAD"), cancellable = true)
    private static void pointAtCluster(BlockPos goal, Block block, CallbackInfoReturnable<Vec3> target) {
        if (block != Blocks.AMETHYST_CLUSTER) return;
        var server = ServerLifecycleHooks.getCurrentServer();
        if (server == null || !server.isSameThread()) throw new IllegalStateException("Expected the survival server");
        var level = server.overworld();
        var state = level.getBlockState(goal);
        if (!state.is(block)) return;
        var bounds = state.getShape(level, goal).bounds();
        target.setReturnValue(bounds.move(goal).getCenter());
    }
}
