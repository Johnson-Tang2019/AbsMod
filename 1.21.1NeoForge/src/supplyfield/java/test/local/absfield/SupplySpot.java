package test.local.absfield;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** An actual face in reach from a natural ledge, or the nearest piece of rock hiding that face. */
record SupplySpot(BlockPos feet, BlockPos goal, BlockHitResult hit) {
    static List<BlockPos> stone(ServerLevel level, BlockPos origin) {
        var positions = new ArrayList<BlockPos>();
        for (var pos : BlockPos.betweenClosed(origin.offset(-15, -44, -15), origin.offset(15, 10, 15))) {
            if (!level.getBlockState(pos).is(Blocks.STONE)) continue;
            for (var direction : Direction.values()) {
                if (!level.isEmptyBlock(pos.relative(direction))) continue;
                positions.add(pos.immutable());
                break;
            }
            if (positions.size() == 256) break;
        }
        if (positions.size() < 12)
            throw new IllegalStateException("Not enough exposed stone near the grove");
        return positions;
    }

    static boolean dry(ServerLevel level, BlockPos feet) {
        return clear(level, feet) && clear(level, feet.above())
                && level.getBlockState(feet.below()).isFaceSturdy(level, feet.below(), Direction.UP);
    }

    private static boolean clear(ServerLevel level, BlockPos pos) {
        var state = level.getBlockState(pos);
        return state.getFluidState().isEmpty() && state.getCollisionShape(level, pos).isEmpty();
    }

    static Vec3 focus(ServerLevel level, BlockPos goal, Block block) {
        // A small cluster may hang from any face. Aim inside the real outline.
        if (block == Blocks.AMETHYST_CLUSTER)
            return level.getBlockState(goal).getShape(level, goal).bounds().move(goal).getCenter();
        return focus(goal, block);
    }

    static Vec3 focus(BlockPos goal, Block block) {
        var center = Vec3.atCenterOf(goal);
        return block == Blocks.PINK_PETALS ? center.add(0, -.47, 0) : center;
    }

    static SupplySpot choose(ServerPlayer player, Block block, List<BlockPos> candidates, boolean allowRock) {
        var level = player.serverLevel();
        SupplySpot nearest = null;
        double score = Double.MAX_VALUE;
        for (var target : candidates) {
            if (!level.getBlockState(target).is(block)) continue;
            Vec3 end = focus(level, target, block);
            for (var cursor : BlockPos.betweenClosed(target.offset(-4, -5, -4), target.offset(4, 2, 4))) {
                Vec3 eye = Vec3.atBottomCenterOf(cursor).add(0, 1.62, 0);
                double distance = eye.distanceToSqr(end);
                if (distance > 19.5 || distance >= score || cursor.below().equals(target)
                        || !dry(level, cursor)) continue;
                var ray = level.clip(new ClipContext(eye, end, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player));
                if (ray.getType() != HitResult.Type.BLOCK || ray.getBlockPos().equals(cursor.below())) continue;
                if (!ray.getBlockPos().equals(target)) {
                    if (!allowRock || !tunnel(level, ray.getBlockPos())) continue;
                    distance += 30;
                }
                if (distance < score) {
                    nearest = new SupplySpot(cursor.immutable(), target, ray);
                    score = distance;
                }
            }
            if (score < 4.0) break;
        }
        return nearest;
    }

    private static boolean tunnel(ServerLevel level, BlockPos pos) {
        var state = level.getBlockState(pos);
        return state.is(Blocks.STONE) || state.is(Blocks.DEEPSLATE) || state.is(Blocks.TUFF)
                || state.is(Blocks.ANDESITE) || state.is(Blocks.DIORITE) || state.is(Blocks.GRANITE)
                || state.is(Blocks.DIRT) || state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.GRAVEL)
                || state.is(Blocks.CALCITE) || state.is(Blocks.SMOOTH_BASALT) || state.is(Blocks.AMETHYST_BLOCK);
    }
}
