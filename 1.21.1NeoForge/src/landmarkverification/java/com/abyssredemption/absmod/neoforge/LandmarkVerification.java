package com.abyssredemption.absmod.neoforge;

import com.abyssredemption.absmod.boss.GuardianKind;
import com.abyssredemption.absmod.landmark.Landmark;
import com.abyssredemption.absmod.landmark.LandmarkPiece;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeMap;
import net.minecraft.core.BlockPos;
import com.abyssredemption.absmod.landmark.LandmarkSearch;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.storage.loot.LootParams;
import net.minecraft.world.level.storage.loot.parameters.LootContextParamSets;
import net.minecraft.world.level.storage.loot.parameters.LootContextParams;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Disposable, seeded, normal Overworld. No template commands, placed blocks or fabricated starts. */
@Mod("absmod")
public final class LandmarkVerification {
    private static final boolean REOPEN = Boolean.getBoolean("absmod.reopenLandmarks");
    private static final Path RESULTS = Path.of("landmarks.tsv");
    private static final int[] TIER = {4, 1, 2, 4, 1, 3};
    private final List<String> results = new ArrayList<>();
    private int next = -1;
    private LandmarkSearch search;
    private long elapsed;
    private int ticks;
    private int chunksBefore;

    public LandmarkVerification() {
        NeoForge.EVENT_BUS.addListener(this::start);
        NeoForge.EVENT_BUS.addListener(this::tick);
    }

    private static void check(boolean ok, Object message) {
        if (!ok) throw new IllegalStateException("Landmark check failed: " + message);
    }

    private void start(ServerStartedEvent event) {
        check(event.getServer().isDedicatedServer() && event.getServer().getPort() >= 0, "isolated dedicated run");
        next = 0;
    }

    private void tick(ServerTickEvent.Post event) {
        if (next < 0) return;
        var level = event.getServer().overworld();
        if (next < Landmark.values().length) {
            var site = Landmark.values()[next];
            if (search == null) {
                search = new LandmarkSearch(level, site, new BlockPos(0, 80, 0), java.util.Set.of());
                elapsed = 0;
                ticks = 0;
                chunksBefore = level.getChunkSource().getLoadedChunksCount();
            }
            long begin = System.nanoTime();
            for (int i = 0; i < 96 && !search.done() && !search.waiting(); ++i) {
                search.step();
                if (System.nanoTime() - begin >= 2_000_000L) break;
            }
            elapsed += System.nanoTime() - begin;
            check(++ticks <= 1200, "timeout " + site);
            if (!search.done()) return;
            System.out.println("LANDMARK_TRAIL " + site + " candidates=" + search.tested() + " ticks=" + ticks
                    + " computeUs=" + elapsed / 1000 + " initialChunks=" + chunksBefore
                    + " finalChunks=" + level.getChunkSource().getLoadedChunksCount());
            check(search.result() != null, "find " + site);
            survey(level, site);
            next++;
            search = null;
            return;
        }
        try {
            if (REOPEN) check(Files.readAllLines(RESULTS).equals(results), "start, rotation or loot changed");
            else Files.write(RESULTS, results);
        } catch (java.io.IOException error) {
            throw new IllegalStateException(error);
        }
        next = -1;
        System.out.println("LANDMARK_SERVER_PASS sites=" + results.size() + " seed=" + level.getSeed() + " reopen=" + REOPEN);
        event.getServer().halt(false);
    }

    private static ResourceLocation id(String name) {
        return ResourceLocation.fromNamespaceAndPath("absmod", name);
    }

    private void survey(ServerLevel level, Landmark site) {
        var key = id(site.getSerializedName());
        System.out.println("LANDMARK_SEARCH " + key);
        var entry = level.registryAccess().registryOrThrow(Registries.STRUCTURE)
                .getHolderOrThrow(ResourceKey.create(Registries.STRUCTURE, key));
        for (var dim : List.of(Level.NETHER, Level.END)) {
            var other = level.getServer().getLevel(dim);
            check(other != null && other.getChunkSource().getGenerator().getBiomeSource().possibleBiomes()
                    .stream().noneMatch(entry.value().biomes()::contains), dim);
        }
        var chunk = search.result().chunk();
        var start = level.getChunk(chunk.x, chunk.z).getStartForStructure(entry.value());
        check(start != null && start.isValid() && start.getPieces().size() == 1, "start " + key);
        var piece = (LandmarkPiece) start.getPieces().getFirst();
        check(piece.entrance(site).equals(search.result().entrance()), "rotated entrance " + site);
        var box = piece.getBoundingBox();
        var center = box.getCenter().atY(box.minY() + 2);
        var biome = level.getBiome(center);
        check(entry.value().biomes().contains(biome), "biome " + key + " " + biome);
        var expected = piece.template().filterBlocks(piece.templatePosition(), piece.placeSettings().copy()
                .setBoundingBox(box), net.minecraft.world.level.block.Blocks.CHEST);
        check(expected.size() == 1, "single template chest");
        var loot = expected.getFirst().pos();
        System.out.println("LANDMARK_EXPECT " + key + " center=" + center + " at=" + loot + " block="
                + level.getBlockState(loot) + " entity=" + level.getBlockEntity(loot));
        List<ChestBlockEntity> chests = new ArrayList<>();
        for (int cx = box.minX() >> 4; cx <= box.maxX() >> 4; cx++) {
            for (int cz = box.minZ() >> 4; cz <= box.maxZ() >> 4; cz++) {
                for (var be : level.getChunk(cx, cz).getBlockEntities().values()) {
                    if (be instanceof ChestBlockEntity chest && box.isInside(chest.getBlockPos())) chests.add(chest);
                }
            }
        }
        check(chests.size() == 1, "chests " + key + " " + chests.size());
        var chest = chests.getFirst();
        var pos = chest.getBlockPos();
        check(pos.equals(loot), "chest position " + loot + " actual " + pos);
        walkToChest(level, piece, site, pos);
        check(!level.getBlockState(pos.above()).isRedstoneConductor(level, pos.above()), "blocked chest " + key);
        var table = ResourceKey.create(Registries.LOOT_TABLE, id("chests/landmarks/" + site.getSerializedName()));
        if (REOPEN) check(chest.getLootTable() == null, "rearmed chest");
        else {
            check(table.equals(chest.getLootTable()) && chest.getLootTableSeed() != 0, "native loot " + key);
            rolls(level, site, table, pos);
            chest.unpackLootTable(null);
            chest.setChanged();
        }
        var items = new TreeMap<String, Integer>();
        for (int slot = 0; slot < chest.getContainerSize(); slot++) {
            var stack = chest.getItem(slot);
            if (!stack.isEmpty()) items.merge(itemKey(stack), stack.getCount(), Integer::sum);
        }
        var boss = GuardianKind.values()[TIER[site.ordinal()] - 1];
        check(items.getOrDefault("absmod:cherry_crystal", 0) == 1 && items.size() >= 5 && items.size() <= 7
                && items.containsKey(itemKey(boss.altar().asItem().getDefaultInstance()))
                && items.containsKey(itemKey(boss.offering().getDefaultInstance())), items);
        var line = site.getSerializedName() + "\t" + center.toShortString() + "\t" + piece.getRotation()
                + "\t" + pos.toShortString() + "\t" + biome.unwrapKey().orElseThrow().location() + "\t" + items;
        results.add(line);
        System.out.println("LANDMARK_CHEST " + line);
    }

    // Block-cell walkability, allowing a one-block step, stairs and hand-opened wooden doors.
    private static void walkToChest(ServerLevel level, LandmarkPiece piece, Landmark site, BlockPos chest) {
        var box = piece.getBoundingBox();
        var entry = piece.entrance(site);
        check(box.isInside(entry), "entrance inside bounds " + entry);
        var seen = new java.util.HashSet<BlockPos>();
        var frontier = new java.util.ArrayDeque<BlockPos>();
        check(walkable(level, entry), "closed entry " + entry + " " + level.getBlockState(entry));
        seen.add(entry);
        frontier.add(entry);
        while (!frontier.isEmpty()) {
            var cell = frontier.removeFirst();
            if (cell.distManhattan(chest) <= 2 && Math.abs(cell.getY() - chest.getY()) <= 1) {
                System.out.println("LANDMARK_WALK " + site + " entry=" + entry + " visited=" + seen.size());
                return;
            }
            for (var dir : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                for (int offset = -1; offset <= 1; offset++) {
                    var step = cell.relative(dir).above(offset);
                    if (box.isInside(step) && !seen.contains(step) && walkable(level, step)) {
                        seen.add(step);
                        frontier.addLast(step);
                    }
                }
            }
        }
        throw new AssertionError("Blocked path " + site + " entrance=" + entry + " visited=" + seen.size());
    }

    private static boolean walkable(ServerLevel level, BlockPos feet) {
        var below = feet.below();
        var base = level.getBlockState(below);
        var shape = base.getCollisionShape(level, below);
        if (shape.isEmpty() || shape.max(net.minecraft.core.Direction.Axis.Y) > 1.001) return false;
        for (var pos : List.of(feet, feet.above())) {
            var block = level.getBlockState(pos);
            if (!block.is(net.minecraft.tags.BlockTags.WOODEN_DOORS) && !block.getCollisionShape(level, pos).isEmpty()
                    && !block.is(net.minecraft.tags.BlockTags.WOOL_CARPETS)
                    && !block.is(net.minecraft.world.level.block.Blocks.SNOW)) return false;
        }
        return true;
    }

    private static String itemKey(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }

    private void rolls(ServerLevel level, Landmark site,
                       ResourceKey<net.minecraft.world.level.storage.loot.LootTable> key, BlockPos pos) {
        var table = level.getServer().reloadableRegistries().getLootTable(key);
        var params = new LootParams.Builder(level).withParameter(LootContextParams.ORIGIN, pos.getCenter())
                .create(LootContextParamSets.CHEST);
        int souvenirs = 0, fragrances = 0, both = 0;
        for (int seed = 1; seed <= 10000; seed++) {
            boolean found = false, scent = false;
            for (var item : table.getRandomItems(params, seed + 10000L * site.ordinal())) {
                var name = itemKey(item);
                found |= name.equals("absmod:" + site.keepsake());
                scent |= name.endsWith("_incense");
            }
            if (found) souvenirs++;
            if (scent) fragrances++;
            if (found && scent) both++;
        }
        var line = site + " n=10000 keepsakes=" + souvenirs + " incense=" + fragrances + " both=" + both;
        System.out.println("LANDMARK_ROLL " + line);
        check(Math.abs(souvenirs - 3500) < 260 && Math.abs(fragrances - 1000) < 180
                && Math.abs(both - 350) < 110, line);
    }
}
