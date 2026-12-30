package test.local.absfield.mixin;

import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/** Replan the site if an animal walks into the station. Vanilla placement and cost checks still run. */
@Mixin(targets = "test.local.absfield.SupplyJourney", remap = false)
abstract class ClearWorkbenchMixin {
    @Shadow @Final private ServerPlayer p;
    @Shadow @Final private ServerLevel level;
    @Shadow private BlockPos home;
    @Shadow private BlockPos table;
    @Shadow private BlockPos furnace;

    @ModifyVariable(method = "place", at = @At("HEAD"), argsOnly = true)
    private BlockPos clearSite(BlockPos plan, Item item, BlockPos requested) {
        if (level.getEntities(null, new AABB(plan)).isEmpty()) return plan;
        for (var next : BlockPos.betweenClosed(home.offset(-2, 0, -2), home.offset(2, 0, 2))) {
            if (next.equals(table) || next.equals(furnace) || next.equals(home) || !level.isEmptyBlock(next)
                    || !level.getEntities(null, new AABB(next)).isEmpty() || !p.canInteractWithBlock(next.below(), 0)
                    || !level.getBlockState(next.below()).isFaceSturdy(level, next.below(), Direction.UP)) continue;
            var center = Vec3.atBottomCenterOf(next);
            var ray = level.clip(new ClipContext(p.getEyePosition(), center.add(0, -.01, 0),
                    ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, p));
            if (ray.getType() != HitResult.Type.BLOCK || !ray.getBlockPos().equals(next.below())
                    || ray.getDirection() != Direction.UP) continue;
            if (item == Items.FURNACE) furnace = next.immutable();
            else if (item == Items.CRAFTING_TABLE) table = next.immutable();
            else throw new IllegalStateException("Unexpected work station");
            p.lookAt(EntityAnchorArgument.Anchor.EYES, center);
            System.out.println("CAMP_MOVE station=" + item + " from=" + plan + " to=" + next);
            return next.immutable();
        }
        throw new IllegalStateException("No free station site");
    }
}
