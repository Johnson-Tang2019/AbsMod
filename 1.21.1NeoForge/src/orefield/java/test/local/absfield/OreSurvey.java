package test.local.absfield;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import static test.local.absfield.OreTrace.check;

/** A dedicated server with no players. Request ordinary FULL chunks only, then reopen the same save. */
@Mod(value = "absfield", dist = Dist.DEDICATED_SERVER)
public final class OreSurvey {
    private static final Path PLAN = Path.of("ore-plan.tsv");
    private static final Set<String> BLOCKS = Set.of("cherry_ore", "rose_gold_ore", "dawn_opal_ore",
            "deepslate_dawn_opal_ore", "ember_silver_ore", "star_tide_ore");
    private final String phase = System.getProperty("absfield.matrix");
    private final Map<String, ServerLevel> levels = new HashMap<>();
    private final Map<Block, String> blocks = new HashMap<>();
    private final Map<Key, String> plan = new LinkedHashMap<>();
    private final ArrayDeque<Key> queue = new ArrayDeque<>();
    private final StringBuilder results = new StringBuilder("dimension\tx\ty\tz\tblock\tbiome\tnatural\n");
    private boolean stopped;

    private record Key(String dimension, int x, int z) {
        static Key of(String dimension, BlockPos pos) {
            return new Key(dimension, pos.getX() >> 4, pos.getZ() >> 4);
        }
    }

    public OreSurvey() {
        if ("ores".equals(System.getProperty("absfield.profile"))) NeoForge.EVENT_BUS.addListener(this::tick);
    }

    private void select(ServerLevel level, ResourceKey<Biome> biome, int x, int y, int z) {
        var origin = new BlockPos(x, y, z);
        var hit = level.findClosestBiome3d(b -> b.is(biome), origin, 6400, 32, level.getHeight());
        check(hit != null, "No biome candidate for " + biome + " near " + origin);
        var center = new ChunkPos(hit.getFirst());
        String dimension = level.dimension().location().getPath();
        String name = biome.location().getPath();
        int radius = Integer.getInteger("absfield.radius", 2);
        check(radius >= 1 && radius <= 5, "Radius");
        int previous = plan.size();
        for (int dx = -radius; dx <= radius; dx++) {
            for (int dz = -radius; dz <= radius; dz++) {
                plan.putIfAbsent(new Key(dimension, center.x + dx, center.z + dz), name);
            }
        }
        System.out.println("ORE_COHORT " + dimension + " " + name + " noise=" + hit.getFirst().toShortString()
                + " uniqueChunks=" + (plan.size() - previous));
    }

    private void prepare(MinecraftServer server) throws IOException {
        var nether = server.getLevel(Level.NETHER);
        var end = server.getLevel(Level.END);
        var world = server.overworld();
        check(nether != null && end != null, "Missing vanilla dimensions");
        check(world.getSeed() == Long.getLong("absfield.seed"), "Unexpected world seed");
        for (var level : new ServerLevel[]{world, nether, end}) levels.put(level.dimension().location().getPath(), level);
        for (var name : BLOCKS) {
            var id = net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("absmod", name);
            blocks.put(BuiltInRegistries.BLOCK.getOptional(id).orElseThrow(), name);
        }
        check(blocks.size() == BLOCKS.size(), "Missing ore blocks");
        if ("generate".equals(phase)) {
            check(Files.notExists(PLAN), "Existing sample plan");
            select(world, Biomes.CHERRY_GROVE, 0, 56, 0);
            select(world, Biomes.MEADOW, 2600, 48, 0);
            select(world, Biomes.LUSH_CAVES, -2600, 0, 0);
            select(world, Biomes.PLAINS, 0, 32, 2600);
            select(nether, Biomes.NETHER_WASTES, 0, 48, 0);
            select(nether, Biomes.BASALT_DELTAS, 1200, 48, 0);
            select(end, Biomes.THE_END, 0, 56, 0);
            select(end, Biomes.END_HIGHLANDS, 2200, 50, 0);
            select(end, Biomes.END_MIDLANDS, -2200, 50, 0);
            var lines = new StringBuilder("dimension\tchunk_x\tchunk_z\tcohort\n");
            plan.forEach((key, group) -> lines.append(key.dimension()).append('\t').append(key.x()).append('\t')
                    .append(key.z()).append('\t').append(group).append('\n'));
            Files.writeString(PLAN, lines);
        } else {
            check("reload".equals(phase) && Files.isRegularFile(PLAN), "Missing prior survey");
            var rows = Files.readAllLines(PLAN);
            for (var row : rows.subList(1, rows.size())) {
                var values = row.split("\t");
                var key = new Key(values[0], Integer.parseInt(values[1]), Integer.parseInt(values[2]));
                check(levels.containsKey(key.dimension()) && plan.putIfAbsent(key, values[3]) == null, "Bad plan row " + row);
            }
        }
        check(!plan.isEmpty(), "Empty survey");
        queue.addAll(plan.keySet());
        System.out.println("ORE_SCAN phase=" + phase + " seed=" + world.getSeed() + " chunks=" + plan.size());
    }

    private static void coordinates(StringBuilder out, BlockPos pos) {
        out.append(pos.getX()).append('\t').append(pos.getY()).append('\t').append(pos.getZ());
    }

    private void scan(Key key) {
        var level = levels.get(key.dimension());
        var raw = level.getChunk(key.x(), key.z(), ChunkStatus.FULL, true);
        check(raw instanceof LevelChunk && raw.getPersistedStatus() == ChunkStatus.FULL, "Incomplete chunk " + key);
        var pos = new BlockPos.MutableBlockPos();
        for (int i = 0; i < raw.getSectionsCount(); i++) {
            var section = raw.getSection(i);
            if (section.hasOnlyAir() || !section.maybeHas(state -> blocks.containsKey(state.getBlock()))) continue;
            for (int y = 0; y < 16; y++) for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) {
                var state = section.getBlockState(x, y, z);
                var block = blocks.get(state.getBlock());
                if (block == null) continue;
                pos.set((key.x() << 4) + x, (raw.getSectionYFromSectionIndex(i) << 4) + y, (key.z() << 4) + z);
                var natural = state.getBlock().getStateDefinition().getProperty("natural");
                boolean legacy = block.equals("cherry_ore") || block.equals("rose_gold_ore");
                check(legacy ? natural == null : natural != null && Boolean.TRUE.equals(state.getValues().get(natural)),
                        "Unexpected natural flag " + state + " at " + pos);
                results.append(key.dimension()).append('\t');
                coordinates(results, pos);
                results.append('\t').append(block).append('\t')
                        .append(level.getBiome(pos).unwrapKey().orElseThrow().location())
                        .append('\t').append(legacy ? "-" : "true").append('\n');
            }
        }
    }

    private void report() throws IOException {
        var anchors = new StringBuilder("index\tdimension\tfeature\tx\ty\tz\tbiome\toverworld\tnether\taccepted\n");
        var placed = new StringBuilder("index\tx\ty\tz\tbefore\tafter\tstone\tdeep\n");
        int serial = 0;
        for (var shot : OreTrace.FINISHED) {
            boolean home = plan.containsKey(Key.of(shot.dimension(), shot.pos()));
            if (!home && shot.changes().stream().noneMatch(c -> plan.containsKey(Key.of(shot.dimension(), c.pos())))) continue;
            anchors.append(++serial).append('\t').append(shot.dimension()).append('\t').append(shot.feature()).append('\t');
            coordinates(anchors, shot.pos());
            anchors.append('\t').append(shot.biome()).append('\t').append(shot.overworldBiome())
                    .append('\t').append(shot.netherBiome()).append('\t').append(shot.allowed()).append('\n');
            for (var change : shot.changes()) {
                placed.append(serial).append('\t');
                coordinates(placed, change.pos());
                placed.append('\t').append(change.before()).append('\t').append(change.after()).append('\t')
                        .append(change.stone()).append('\t').append(change.deep()).append('\n');
            }
        }
        Files.writeString(Path.of(phase + "-anchors.tsv"), anchors);
        Files.writeString(Path.of(phase + "-targets.tsv"), placed);
        Files.writeString(Path.of(phase + "-blocks.tsv"), results);
        System.out.println("ORE_SURVEY phase=" + phase + " chunks=" + plan.size() + " relevantAttempts=" + serial);
    }

    private void tick(ServerTickEvent.Post event) {
        if (stopped) return;
        var server = event.getServer();
        try {
            var root = server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
            check(server.isDedicatedServer() && server.getPort() == Integer.getInteger("absfield.port", -1)
                    && server.getPlayerCount() == 0 && root.getFileName().toString().equals(
                    "absmod-ores-" + System.getProperty("absfield.session"))
                    && root.getParent().equals(Path.of("").toAbsolutePath().normalize()), "Isolated empty server only");
            if (plan.isEmpty()) prepare(server);
            if (!queue.isEmpty()) {
                scan(queue.removeFirst());
                return;
            }
            report();
        } catch (Throwable ex) {
            System.out.println("ORE_FAIL " + ex);
            ex.printStackTrace();
        }
        stopped = true;
        server.halt(false);
    }
}
