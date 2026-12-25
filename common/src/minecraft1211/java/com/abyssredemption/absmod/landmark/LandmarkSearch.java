package com.abyssredemption.absmod.landmark;

import java.util.Set;
import java.util.concurrent.CompletableFuture;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.visitors.CollectFields;
import net.minecraft.nbt.visitors.FieldSelector;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;

/** Incremental server-thread prediction. Never request chunks or wait for region IO in a player command. */
public final class LandmarkSearch {
    private static final int RADIUS = 12288;

    public record Target(ChunkPos chunk, BlockPos entrance) {}

    private final ServerLevel level;
    private final Landmark site;
    private final ChunkPos origin;
    private final Set<Long> skip;
    private final Holder<Structure> structure;
    private final RandomSpreadStructurePlacement grid;
    private final int limit;
    private int tested;
    private Target result;
    private Target candidate;
    private CollectFields fields;
    private CompletableFuture<Void> scan;

    public LandmarkSearch(ServerLevel level, Landmark site, BlockPos from, Set<Long> skip) {
        this.level = level;
        this.site = site;
        this.origin = new ChunkPos(from);
        this.skip = Set.copyOf(skip);
        this.structure = level.registryAccess().registryOrThrow(Registries.STRUCTURE).getHolder(key(site)).orElse(null);
        var state = level.getChunkSource().getGeneratorState();
        this.grid = structure == null || !(structure.value() instanceof LandmarkStructure) ? null
                : state.getPlacementsForStructure(structure).stream()
                .filter(RandomSpreadStructurePlacement.class::isInstance)
                .map(RandomSpreadStructurePlacement.class::cast).findFirst().orElse(null);
        int width = grid == null ? 0 : 2 * Math.min(100, (RADIUS / 16) / grid.spacing()) + 1;
        this.limit = width * width;
    }

    public static ResourceKey<Structure> key(Landmark site) {
        return ResourceKey.create(Registries.STRUCTURE,
                ResourceLocation.fromNamespaceAndPath("absmod", site.getSerializedName()));
    }

    public boolean done() {
        return result != null || (scan == null && tested >= limit);
    }

    public Target result() {
        return result;
    }

    public boolean waiting() {
        return scan != null && !scan.isDone();
    }

    public int tested() {
        return tested;
    }

    // Walk the square rings of the native random-spread grid, including across negative coordinates.
    private ChunkPos nextCell(long seed) {
        int index = tested++;
        int ring = (int) ((Math.sqrt(index) + 1) / 2);
        int edge = ring * 2;
        int offset = index - (edge - 1) * (edge - 1);
        int x = 0;
        int z = 0;
        if (ring > 0) {
            switch (offset / edge) {
                case 0 -> { x = -ring + offset; z = -ring; }
                case 1 -> { x = ring; z = -ring + offset % edge; }
                case 2 -> { x = ring - offset % edge; z = ring; }
                case 3 -> { x = -ring; z = ring - offset % edge; }
                default -> throw new IllegalStateException("Invalid spread grid");
            }
        }
        return grid.getPotentialStructureChunk(seed, origin.x + x * grid.spacing(), origin.z + z * grid.spacing());
    }

    private boolean eligible(Target target) {
        return !skip.contains(target.entrance().asLong()) && level.getWorldBorder().isWithinBounds(target.entrance());
    }

    /** Process at most one candidate or consume one completed asynchronous scan. */
    public void step() {
        if (done() || waiting()) return;
        if (scan != null) {
            // A missing region is new terrain. An old chunk without a saved start must never become a waypoint.
            if (!scan.isCompletedExceptionally()) {
                var root = fields.getResult();
                String id = key(site).location().toString();
                if (root == null || root instanceof CompoundTag tag && id.equals(tag.getCompound("structures")
                        .getCompound("starts").getCompound(id).getString("id"))) result = candidate;
            }
            candidate = null;
            fields = null;
            scan = null;
            return;
        }
        var cache = level.getChunkSource();
        var state = cache.getGeneratorState();
        var pos = nextCell(state.getLevelSeed());
        if (!level.getWorldBorder().isWithinBounds(pos)) return;
        var loaded = cache.getChunkNow(pos.x, pos.z);
        if (loaded != null) {
            var start = loaded.getStartForStructure(structure.value());
            if (start != null && start.isValid() && start.getPieces().getFirst() instanceof LandmarkPiece piece) {
                var target = new Target(pos, piece.entrance(site));
                if (eligible(target)) result = target;
            }
            return;
        }
        var generator = cache.getGenerator();
        var source = generator.getBiomeSource();
        int x = pos.getMiddleBlockX() >> 2;
        int z = pos.getMiddleBlockZ() >> 2;
        var valid = structure.value().biomes();
        var sampler = state.randomState().sampler();
        if (!valid.contains(source.getNoiseBiome(x, 20, z, sampler))
                && !valid.contains(source.getNoiseBiome(x, 32, z, sampler))) return;
        if (!grid.isStructureChunk(state, pos.x, pos.z)) return;
        var context = new Structure.GenerationContext(level.registryAccess(), generator, source, state.randomState(),
                level.getStructureManager(), state.getLevelSeed(), pos, level, valid::contains);
        var point = structure.value().findValidGenerationPoint(context);
        if (point.isEmpty()) return;
        var pieces = point.get().getPiecesBuilder().build().pieces();
        if (pieces.isEmpty() || !(pieces.getFirst() instanceof LandmarkPiece piece)) return;
        var target = new Target(pos, piece.entrance(site));
        if (!eligible(target)) return;
        candidate = target;
        fields = new CollectFields(new FieldSelector("structures", CompoundTag.TYPE, "starts"));
        scan = cache.chunkScanner().scanChunk(pos, fields);
    }
}
