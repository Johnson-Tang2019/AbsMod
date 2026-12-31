package com.abyssredemption.absmod.survey;

import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.SectionPos;
import net.minecraft.server.level.FullChunkStatus;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;

/** Palette filter for a single tap. Never acquire tickets or consult the world seed. */
final class GeodeSearch {
    static final int RADIUS = 32;
    static final int CHAMBER = 12;

    private GeodeSearch() {}

    @Nullable
    private static LevelChunk loaded(ServerLevel level, int x, int z) {
        var chunk = level.getChunkSource().getChunkNow(x, z);
        return chunk != null && chunk.getFullStatus().isOrAfter(FullChunkStatus.FULL) ? chunk : null;
    }

    @Nullable
    static BlockState read(ServerLevel level, BlockPos pos) {
        if (!level.isInWorldBounds(pos) || !level.getWorldBorder().isWithinBounds(pos)) return null;
        var chunk = loaded(level, pos.getX() >> 4, pos.getZ() >> 4);
        return chunk == null ? null : chunk.getBlockState(pos);
    }

    static boolean budding(ServerLevel level, BlockPos pos) {
        var state = read(level, pos);
        return state != null && state.is(Blocks.BUDDING_AMETHYST);
    }

    private static int gap(int value, int start) {
        int offset = value - start;
        int gap = offset < 0 ? offset : Math.max(0, offset - 15);
        return gap * gap;
    }

    /** Search around a player for a signal or around the first wall for a three-tone site. */
    @Nullable
    static BlockPos nearest(ServerLevel level, BlockPos origin, int radius) {
        if (radius < 1 || radius > RADIUS) return null;
        int x = origin.getX(), y = origin.getY(), z = origin.getZ();
        int bottom = Math.max(y - radius, level.getMinBuildHeight());
        int top = Math.min(y + radius, level.getMaxBuildHeight() - 1);
        int best = radius * radius + 1;
        BlockPos result = null;
        var border = level.getWorldBorder();
        var cursor = new BlockPos.MutableBlockPos();
        for (int sx = (x - radius) >> 4; sx <= (x + radius) >> 4; sx++) {
            int ox = sx << 4, dx = gap(x, ox);
            if (dx >= best) continue;
            for (int sz = (z - radius) >> 4; sz <= (z + radius) >> 4; sz++) {
                int oz = sz << 4, horizontal = dx + gap(z, oz);
                if (horizontal >= best) continue;
                var chunk = loaded(level, sx, sz);
                if (chunk == null) continue;
                for (int sy = SectionPos.blockToSectionCoord(bottom); sy <= SectionPos.blockToSectionCoord(top); sy++) {
                    int oy = sy << 4;
                    if (horizontal + gap(y, oy) >= best) continue;
                    var section = chunk.getSection(level.getSectionIndexFromSectionY(sy));
                    if (section.hasOnlyAir() || !section.maybeHas(state -> state.is(Blocks.BUDDING_AMETHYST))) continue;
                    for (int by = Math.max(bottom, oy); by <= Math.min(top, oy + 15); by++) {
                        int vertical = (by - y) * (by - y);
                        if (vertical + horizontal >= best) continue;
                        for (int bz = oz; bz < oz + 16; bz++) {
                            int row = vertical + (bz - z) * (bz - z);
                            if (row + dx >= best) continue;
                            for (int bx = ox; bx < ox + 16; bx++) {
                                int distance = row + (bx - x) * (bx - x);
                                if (distance >= best || !section.getBlockState(bx & 15, by & 15, bz & 15)
                                        .is(Blocks.BUDDING_AMETHYST)) continue;
                                if (!border.isWithinBounds(cursor.set(bx, by, bz))) continue;
                                result = cursor.immutable();
                                best = distance;
                            }
                        }
                    }
                }
            }
        }
        return result;
    }
}
