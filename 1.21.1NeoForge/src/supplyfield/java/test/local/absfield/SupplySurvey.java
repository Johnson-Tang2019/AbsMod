package test.local.absfield;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.Heightmap;

/** Read untouched terrain in a fresh field world. Call from a server tick, never from a chunk-load callback. */
final class SupplySurvey {
    private SupplySurvey() {}

    private static void serverThread(ServerLevel level) {
        if (!level.getServer().isSameThread()) throw new IllegalStateException("Supply survey requires the server thread");
    }

    /** The vanilla spiral visits the center once, then each complete square ring from the inside out. */
    private static Iterable<BlockPos.MutableBlockPos> rings(BlockPos center, int radius) {
        var chunk = new ChunkPos(center);
        return BlockPos.spiralAround(new BlockPos(chunk.x, 0, chunk.z), radius, Direction.EAST, Direction.SOUTH);
    }

    private static LevelChunk full(ServerLevel level, BlockPos index) {
        var pos = new ChunkPos(index.getX(), index.getZ());
        if (!level.getWorldBorder().isWithinBounds(pos)) return null;
        // FULL includes ores, vegetation, lighting and decoration from neighboring chunks.
        var chunk = level.getChunk(pos.x, pos.z, ChunkStatus.FULL, true);
        if (!(chunk instanceof LevelChunk ready) || ready.getPersistedStatus() != ChunkStatus.FULL)
            throw new IllegalStateException("Incomplete survey chunk " + pos);
        return ready;
    }

    /** Return feet on grass, checking the actual biome and the two blocks above the ground. */
    static BlockPos grove(ServerLevel level, BlockPos origin) {
        serverThread(level);
        // Use one above-ground noise sample per column. Only load terrain near the resulting candidate.
        var sample = origin.atY(Math.clamp(96, level.getMinBuildHeight() + 1, level.getMaxBuildHeight() - 1));
        var candidate = level.findClosestBiome3d(b -> b.is(Biomes.CHERRY_GROVE), sample, 6400, 32, level.getHeight());
        if (candidate != null) {
            for (var index : rings(candidate.getFirst(), 2)) {
                var chunk = full(level, index);
                if (chunk == null) continue;
                var pos = chunk.getPos();
                for (int z = pos.getMinBlockZ(); z <= pos.getMaxBlockZ(); z++) {
                    for (int x = pos.getMinBlockX(); x <= pos.getMaxBlockX(); x++) {
                        int y = chunk.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
                        if (y < level.getMinBuildHeight() || y + 2 >= level.getMaxBuildHeight()) continue;
                        var ground = new BlockPos(x, y, z);
                        if (!chunk.getBlockState(ground).is(Blocks.GRASS_BLOCK)) continue;
                        var feet = ground.above();
                        var state = chunk.getBlockState(feet);
                        if (!state.getFluidState().isEmpty() || !state.getCollisionShape(chunk, feet).isEmpty()
                                || !chunk.getBlockState(feet.above()).isAir()
                                || !level.getBiome(feet).is(Biomes.CHERRY_GROVE)) continue;
                        System.out.println("SUPPLY_SURVEY grove seed=" + level.getSeed() + " origin=" + origin
                                + " sample=" + candidate.getFirst() + " feet=" + feet);
                        return feet;
                    }
                }
            }
        }
        throw new IllegalStateException("No safe cherry grove surface near " + origin + " seed=" + level.getSeed());
    }

    /** Inclusive Y bounds and chunk radius. Never generate another chunk after reaching the requested count. */
    static List<BlockPos> find(ServerLevel level, BlockPos center, Block block, int minY, int maxY,
                               int wanted, int maxChunkRadius) {
        serverThread(level);
        int low = Math.max(minY, level.getMinBuildHeight());
        int high = Math.min(maxY, level.getMaxBuildHeight() - 1);
        if (wanted <= 0 || low > high || maxChunkRadius < 0) return List.of();
        var found = new ArrayList<BlockPos>();
        Predicate<BlockState> matches = state -> state.is(block);
        int scanned = 0;
        search:
        for (var index : rings(center, maxChunkRadius)) {
            var chunk = full(level, index);
            if (chunk == null) continue;
            scanned++;
            int x0 = chunk.getPos().getMinBlockX();
            int z0 = chunk.getPos().getMinBlockZ();
            for (int i = chunk.getSectionIndex(low); i <= chunk.getSectionIndex(high); i++) {
                var section = chunk.getSection(i);
                if (section.hasOnlyAir() || !section.maybeHas(matches)) continue;
                int y0 = chunk.getSectionYFromSectionIndex(i) << 4;
                int top = Math.min(high, y0 + 15);
                for (int y = Math.max(low, y0); y <= top; y++) {
                    for (int z = 0; z < 16; z++) {
                        for (int x = 0; x < 16; x++) {
                            if (!section.getBlockState(x, y & 15, z).is(block)) continue;
                            found.add(new BlockPos(x0 + x, y, z0 + z));
                            if (found.size() == wanted) break search;
                        }
                    }
                }
            }
        }
        System.out.println("SUPPLY_SURVEY block=" + BuiltInRegistries.BLOCK.getKey(block) + " seed=" + level.getSeed()
                + " center=" + center + " y=" + low + ".." + high + " radius=" + maxChunkRadius
                + " chunks=" + scanned + " wanted=" + wanted + " found=" + found);
        return List.copyOf(found);
    }
}
