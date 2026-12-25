package com.abyssredemption.absmod.garden;

import com.abyssredemption.absmod.spirit.BladeAdvancements;
import com.mojang.serialization.MapCodec;
import java.util.*;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.*;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/** No BonemealableBlock or random tick path. */
public final class GiantCherrySapling extends BushBlock implements EntityBlock {
    public static final int GROWTH_TICKS = 1314 * 20;
    private static final MapCodec<GiantCherrySapling> CODEC = simpleCodec(GiantCherrySapling::new);

    public GiantCherrySapling(Properties properties) { super(properties); }
    @Override protected MapCodec<GiantCherrySapling> codec() { return CODEC; }
    @Override public BlockEntity newBlockEntity(BlockPos pos, BlockState state) { return new GardenTimer(pos, state); }

    @Override protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        if (level instanceof ServerLevel server && level.getBlockEntity(pos) instanceof GardenTimer timer) {
            int seconds = (timer.remaining(server) + 19) / 20;
            player.displayClientMessage(Component.translatable(seconds > 0 ? "garden.absmod.growing" : "garden.absmod.obstructed", seconds), true);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    @Override protected void tick(BlockState state, ServerLevel level, BlockPos pos, RandomSource random) {
        if (!(level.getBlockEntity(pos) instanceof GardenTimer timer)) return;
        if (timer.remaining(level) > 0) {
            level.scheduleTick(pos, this, timer.remaining(level));
            return;
        }
        var tree = plan(pos);
        // Check the complete footprint before touching the sapling or neighbouring builds.
        for (var target : tree.keySet()) {
            if (target.equals(pos)) continue;
            if (!level.isInWorldBounds(target) || !level.getWorldBorder().isWithinBounds(target)
                    || !level.hasChunkAt(target) || !level.isEmptyBlock(target)) {
                level.scheduleTick(pos, this, 200);
                return;
            }
        }
        for (var entry : tree.entrySet()) level.setBlock(entry.getKey(), entry.getValue(), Block.UPDATE_CLIENTS);
        level.sendParticles(ParticleTypes.CHERRY_LEAVES, pos.getX()+.5, pos.getY()+10, pos.getZ()+.5, 90, 4, 2, 4, .01);
        for (var player : level.players()) {
            if (player.distanceToSqr(pos.getCenter()) <= 32 * 32) BladeAdvancements.award(player, "giant_bloom");
        }
    }

    private static Map<BlockPos, BlockState> plan(BlockPos root) {
        var wood = new LinkedHashSet<BlockPos>();
        var leaves = new HashSet<BlockPos>();
        var random = RandomSource.create(root.asLong());
        double rotation = random.nextDouble() * Math.PI * 2;
        for (int y = 0; y <= 17; y++) {
            var trunk = root.above(y);
            wood.add(trunk);
            if (y <= 10) {
                wood.add(trunk.east());
                wood.add(trunk.south());
                if (y <= 6) wood.add(trunk.east().south());
            }
        }
        crown(root.above(17), 4, leaves, random);
        for (int i = 0; i < 9; i++) {
            double angle = rotation + i * 2.4;
            int span = 8 - i / 3;
            var tip = root.above(6 + i);
            for (int step = 1; step <= span; step++) {
                var next = root.offset((int)Math.round(Math.cos(angle)*step), 6+i+(step+1)/2,
                        (int)Math.round(Math.sin(angle)*step));
                wood.add(new BlockPos(next.getX(), tip.getY(), tip.getZ()));
                wood.add(new BlockPos(next.getX(), tip.getY(), next.getZ()));
                wood.add(next);
                tip = next;
                if (step == span - 3) crown(next.above(), 3, leaves, random);
            }
            crown(tip, 4, leaves, random);
        }
        // Compute natural leaf support from the actual branches, including the hanging clusters.
        var result = new LinkedHashMap<BlockPos, BlockState>();
        for (var log : wood) result.put(log, Blocks.CHERRY_LOG.defaultBlockState());
        var queue = new ArrayDeque<>(wood);
        for (int distance = 1; distance <= 6; distance++) {
            int layer = queue.size();
            var leaf = Blocks.CHERRY_LEAVES.defaultBlockState().setValue(LeavesBlock.DISTANCE, distance);
            for (int i = 0; i < layer; i++) {
                var origin = queue.removeFirst();
                for (var direction : Direction.values()) {
                    var p = origin.relative(direction);
                    if (leaves.remove(p) && result.putIfAbsent(p, leaf) == null) queue.addLast(p);
                }
            }
        }
        return result;
    }

    private static void crown(BlockPos tip, int radius, Set<BlockPos> leaves, RandomSource random) {
        for (int x = -radius; x <= radius; x++) for (int z = -radius; z <= radius; z++) {
            double d = Math.hypot(x, z) / radius;
            if (d > .91 + random.nextDouble() * .18) continue;
            int bottom = d > .7 && random.nextInt(5) == 0 ? -2 : 0;
            for (int y = bottom; y <= Math.round(2.8 - 2 * d * d); y++) leaves.add(tip.offset(x,y,z));
        }
    }
}
