package test.local.absfield;

import java.util.ArrayList;
import java.util.Set;
import java.util.concurrent.ConcurrentLinkedQueue;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.WorldGenRegion;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.feature.FeaturePlaceContext;
import net.minecraft.world.level.levelgen.feature.configurations.OreConfiguration;
import net.minecraft.world.level.levelgen.placement.PlacementContext;

/** World generation runs on worker threads. Retain only immutable samples and completed attempts. */
public final class OreTrace {
    static final Set<String> FEATURES = Set.of("cherry_ore", "rose_gold_ore", "dawn_opal_ore",
            "dawn_opal_rich", "ember_silver_ore", "star_tide_ore");
    private static final ThreadLocal<Attempt> CURRENT = new ThreadLocal<>();
    static final ConcurrentLinkedQueue<Attempt> FINISHED = new ConcurrentLinkedQueue<>();

    private OreTrace() {}

    record Change(BlockPos pos, String before, String after, boolean stone, boolean deep) {}
    record Attempt(String dimension, String feature, BlockPos pos, String biome,
                   boolean overworldBiome, boolean netherBiome, boolean allowed, ArrayList<Change> changes) {}

    public static void sample(PlacementContext context, BlockPos pos, boolean allowed) {
        if (!(context.getLevel() instanceof WorldGenRegion region)) return;
        var level = region.getLevel();
        if (level.dimension() != Level.OVERWORLD && level.dimension() != Level.NETHER && level.dimension() != Level.END) return;
        var feature = context.topFeature().orElseThrow();
        var id = level.registryAccess().registryOrThrow(Registries.PLACED_FEATURE).getKey(feature);
        if (id == null || !"absmod".equals(id.getNamespace()) || !FEATURES.contains(id.getPath())) return;
        var biome = region.getBiome(pos);
        var shot = new Attempt(level.dimension().location().getPath(), id.getPath(), pos.immutable(),
                biome.unwrapKey().orElseThrow().location().toString(), biome.is(BiomeTags.IS_OVERWORLD),
                biome.is(BiomeTags.IS_NETHER), allowed, new ArrayList<>());
        check(CURRENT.get() == null && region.getCenter().equals(new net.minecraft.world.level.ChunkPos(pos)),
                "Unexpected origin " + shot);
        if (allowed) CURRENT.set(shot);
        else FINISHED.add(shot);
    }

    public static void start(FeaturePlaceContext<OreConfiguration> context) {
        var shot = CURRENT.get();
        if (shot == null) return;
        String kind = shot.feature().equals("dawn_opal_rich") ? "dawn_opal_ore" : shot.feature();
        var result = BuiltInRegistries.BLOCK.getKey(context.config().targetStates.getFirst().state.getBlock());
        check(context.level() instanceof WorldGenRegion && context.origin().equals(shot.pos())
                && result.toString().equals("absmod:" + kind), "Mismatched natural origin " + shot);
    }

    public static void replacement(BlockState before, BlockState after, BlockPos pos) {
        var shot = CURRENT.get();
        if (shot == null) return;
        shot.changes().add(new Change(pos.immutable(), BuiltInRegistries.BLOCK.getKey(before.getBlock()).toString(),
                BuiltInRegistries.BLOCK.getKey(after.getBlock()).toString(),
                before.is(BlockTags.STONE_ORE_REPLACEABLES), before.is(BlockTags.DEEPSLATE_ORE_REPLACEABLES)));
    }

    public static void finish(boolean placed) {
        var shot = CURRENT.get();
        if (shot == null) return;
        CURRENT.remove();
        check(placed == !shot.changes().isEmpty(), "Inconsistent ore return " + shot);
        FINISHED.add(shot);
    }

    static void check(boolean ok, String why) {
        if (!ok) throw new AssertionError(why);
    }
}
