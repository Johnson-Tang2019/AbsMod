package com.abyssredemption.absmod.landmark;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Arrays;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.util.StringRepresentable;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.ServerLevelAccessor;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureType;

/** Uses native structure starts and references, so locating a site never decorates an old chunk. */
public final class LandmarkStructure extends Structure {
    private static final MapCodec<LandmarkStructure> CODEC = RecordCodecBuilder.mapCodec(instance ->
            instance.group(settingsCodec(instance), StringRepresentable.fromEnum(Landmark::values)
                    .fieldOf("site").forGetter(s -> s.site)).apply(instance, LandmarkStructure::new));
    public static final StructureType<LandmarkStructure> TYPE = () -> CODEC;
    private final Landmark site;

    private LandmarkStructure(StructureSettings settings, Landmark site) {
        super(settings);
        this.site = site;
    }

    Landmark site() {
        return site;
    }

    @Override
    public StructureType<?> type() {
        return TYPE;
    }

    private static int height(GenerationContext context, int x, int z, Heightmap.Types map) {
        return context.chunkGenerator().getBaseHeight(x, z, map, context.heightAccessor(), context.randomState());
    }

    @Override
    protected Optional<GenerationStub> findGenerationPoint(GenerationContext context) {
        if (context.heightAccessor() instanceof ServerLevelAccessor level
                && !level.getLevel().dimension().equals(Level.OVERWORLD)) return Optional.empty();
        int x = context.chunkPos().getMiddleBlockX();
        int z = context.chunkPos().getMiddleBlockZ();
        int center = height(context, x, z, Heightmap.Types.WORLD_SURFACE_WG);
        if (center <= context.heightAccessor().getMinBuildHeight() + 10
                || !context.validBiome().test(context.chunkGenerator().getBiomeSource().getNoiseBiome(
                        x >> 2, center >> 2, z >> 2, context.randomState().sampler()))) return Optional.empty();
        boolean coastal = site == Landmark.TIDE_ARCH;
        if (center - height(context, x, z, Heightmap.Types.OCEAN_FLOOR_WG) > (coastal ? 1 : 0))
            return Optional.empty();

        var manager = context.structureTemplateManager();
        var model = manager.get(site.template()).orElseThrow(() ->
                new IllegalStateException("Missing landmark template " + site.template()));
        Rotation rotation = Rotation.getRandom(context.random());
        var size = model.getSize(rotation);
        int radiusX = size.getX() / 2 - 1;
        int radiusZ = size.getZ() / 2 - 1;
        int[] surface = new int[9];
        int index = 0;
        for (int dx : new int[]{-radiusX, 0, radiusX}) {
            for (int dz : new int[]{-radiusZ, 0, radiusZ}) {
                int y = dx == 0 && dz == 0 ? center : height(context, x + dx, z + dz, Heightmap.Types.WORLD_SURFACE_WG);
                if (Math.abs(y - center) > 5) return Optional.empty();
                surface[index++] = y;
            }
        }
        Arrays.sort(surface);
        if (surface[8] - surface[0] > 6) return Optional.empty();
        // Lift the floor slightly on slopes while preserving a walkable entrance.
        int floor = Math.max(surface[4], surface[8] - 2);
        if (coastal) floor = Math.max(floor, context.chunkGenerator().getSeaLevel());
        if (floor + size.getY() >= context.heightAccessor().getMaxBuildHeight()) return Optional.empty();
        // The local south entrance must open onto walkable terrain, not a sheer retaining wall.
        var front = rotation.rotate(net.minecraft.core.Direction.SOUTH);
        var path = site.entrance(new BlockPos(x, floor + 1, z), model.getSize().getZ() / 2, rotation);
        var approach = path.relative(front);
        int outside = height(context, approach.getX(), approach.getZ(), Heightmap.Types.WORLD_SURFACE_WG);
        if (Math.abs(floor + 1 - outside) > 1) return Optional.empty();
        var origin = new BlockPos(x - model.getSize().getX() / 2, floor - 1, z - model.getSize().getZ() / 2);
        return Optional.of(new GenerationStub(new BlockPos(x, center, z),
                pieces -> pieces.addPiece(new LandmarkPiece(manager, site.template(), rotation, origin))));
    }
}
