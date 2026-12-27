package com.abyssredemption.absmod.enchantment;

import com.abyssredemption.absmod.survey.GeologyNotes.Family;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

/** A small sphere about the harvested ore. Neither the scan nor its sight lines may load a chunk. */
final class OreEcho {
    private static final Direction[] FACES = Direction.values();

    private OreEcho() {}

    @Nullable
    static BlockState loaded(ServerLevel level, BlockPos pos) {
        if (level.isOutsideBuildHeight(pos)) return null;
        var chunk = level.getChunkSource().getChunkNow(pos.getX() >> 4, pos.getZ() >> 4);
        return chunk == null ? null : chunk.getBlockState(pos);
    }

    private static boolean air(ServerLevel level, BlockPos pos) {
        var state = loaded(level, pos);
        return state != null && state.isAir();
    }

    /** Aim at the center of an exposed near face. Even glass, leaves, liquids and unloaded space block a hint. */
    @Nullable
    private static Vec3 visible(ServerLevel level, Vec3 eyes, BlockPos pos) {
        var center = Vec3.atCenterOf(pos);
        for (var side : FACES) {
            int x = side.getStepX(), y = side.getStepY(), z = side.getStepZ();
            double toward = (eyes.x - center.x) * x + (eyes.y - center.y) * y + (eyes.z - center.z) * z;
            if (toward <= .55 || !air(level, pos.relative(side))) continue;
            var face = center.add(.5001 * x, .5001 * y, .5001 * z);
            boolean clear = BlockGetter.traverseBlocks(eyes, face, level,
                    (world, cell) -> air(world, cell) ? null : Boolean.FALSE, world -> Boolean.TRUE);
            if (clear) return center.add(.55 * x, .55 * y, .55 * z);
        }
        return null;
    }

    static boolean reveal(ServerPlayer player, BlockPos source, Family family, int radius) {
        if (radius <= 0) return false;
        var level = player.serverLevel();
        var eyes = player.getEyePosition();
        int nearest = radius * radius + 1;
        Vec3 marker = null;
        BlockState next = null;
        // betweenClosed reuses a mutable cursor. Only immutable vectors and block states escape the iteration.
        for (var pos : BlockPos.betweenClosed(source.offset(-radius, -radius, -radius),
                source.offset(radius, radius, radius))) {
            int distance = (int) source.distSqr(pos);
            if (distance == 0 || distance >= nearest) continue;
            var state = loaded(level, pos);
            if (state == null || OreCharms.family(state) != family) continue;
            var face = visible(level, eyes, pos);
            if (face == null) continue;
            marker = face;
            nearest = distance;
            next = state;
        }
        if (marker == null) return false;
        // The client receives only a short sparkle on the visible side, never a persistent through-wall marker.
        if (!level.sendParticles(player, ParticleTypes.GLOW, false, marker.x, marker.y, marker.z,
                6, .045, .045, .045, .006)) return false;
        player.displayClientMessage(Component.translatable(nearest == 1
                ? "ore_charms.absmod.trace_one" : "ore_charms.absmod.trace",
                next.getBlock().getName(), (int) Math.ceil(Math.sqrt(nearest))), true);
        return true;
    }
}
