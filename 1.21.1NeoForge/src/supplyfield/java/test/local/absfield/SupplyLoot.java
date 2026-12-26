package test.local.absfield;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.ChunkPos;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.chunk.ImposterProtoChunk;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.level.chunk.status.ChunkStatus;
import net.minecraft.world.level.levelgen.structure.BuiltinStructures;
import net.minecraft.world.level.levelgen.structure.PoolElementStructurePiece;
import net.minecraft.world.level.levelgen.structure.Structure;
import net.minecraft.world.level.levelgen.structure.StructureCheckResult;
import net.minecraft.world.level.levelgen.structure.StructureStart;
import net.minecraft.world.level.levelgen.structure.pieces.StructurePieceSerializationContext;
import net.minecraft.world.level.levelgen.structure.placement.RandomSpreadStructurePlacement;
import net.minecraft.world.level.levelgen.structure.structures.ShipwreckPieces;
import net.minecraft.world.level.levelgen.structure.templatesystem.StructurePlaceSettings;
import net.minecraft.world.level.storage.loot.BuiltInLootTables;

/** Locate sealed vanilla loot containers on the integrated server without resolving loot. */
final class SupplyLoot {
    private record Candidate(ChunkPos chunk, Structure type, RandomSpreadStructurePlacement placement) {}

    static List<BlockPos> chests(ServerLevel level, BlockPos origin, boolean city, int radius) {
        return chests(level, origin, city, radius, 0);
    }

    /** Skip complete structure starts, including shipwrecks whose treasure section is missing. */
    static List<BlockPos> chests(ServerLevel level, BlockPos origin, boolean city, int radius, int skip) {
        if (!level.getServer().isSameThread() || radius < 0 || skip < 0) throw new IllegalArgumentException("Supply search");
        var structures = level.registryAccess().registryOrThrow(Registries.STRUCTURE);
        var state = level.getChunkSource().getGeneratorState();
        var here = new ChunkPos(origin);
        var candidates = new ArrayList<Candidate>();
        var keys = city ? List.of(BuiltinStructures.ANCIENT_CITY)
                : List.of(BuiltinStructures.SHIPWRECK, BuiltinStructures.SHIPWRECK_BEACHED);
        // Vanilla locate counts placement regions. Bound the start chunks instead and sort by horizontal distance.
        for (ResourceKey<Structure> key : keys) {
            var holder = structures.getHolderOrThrow(key);
            for (var placement : state.getPlacementsForStructure(holder)) {
                if (!(placement instanceof RandomSpreadStructurePlacement spread)) continue;
                int step = spread.spacing();
                for (int x = Math.floorDiv(here.x - radius, step); x <= Math.floorDiv(here.x + radius, step); x++) {
                    for (int z = Math.floorDiv(here.z - radius, step); z <= Math.floorDiv(here.z + radius, step); z++) {
                        var chunk = spread.getPotentialStructureChunk(state.getLevelSeed(), x * step, z * step);
                        if (here.getChessboardDistance(chunk) <= radius) candidates.add(new Candidate(chunk, holder.value(), spread));
                    }
                }
            }
        }
        candidates.sort(Comparator.comparingDouble(c -> origin.distSqr(c.placement.getLocatePos(c.chunk))));
        int index = 0;
        for (var c : candidates) {
            if (level.structureManager().checkStructurePresence(c.chunk, c.type, c.placement, false)
                    == StructureCheckResult.START_NOT_PRESENT) continue;
            var chunk = level.getChunk(c.chunk.x, c.chunk.z, ChunkStatus.STRUCTURE_STARTS);
            var start = chunk.getStartForStructure(c.type);
            if (start == null || !start.isValid() || index++ < skip) continue;
            var expected = markers(level, start);
            var found = new ArrayList<BlockPos>();
            var loot = city ? BuiltInLootTables.ANCIENT_CITY : BuiltInLootTables.SHIPWRECK_TREASURE;
            var chunks = expected.stream().map(ChunkPos::new).distinct().toList();
            for (var at : chunks) {
                var generated = level.getChunk(at.x, at.z, ChunkStatus.FEATURES);
                var blocks = generated instanceof ImposterProtoChunk wrapper ? wrapper.getWrapped() : generated;
                for (var pos : blocks.getBlockEntitiesPos()) {
                    if (!expected.contains(city ? pos : pos.atY(0)) || !blocks.getBlockState(pos).is(Blocks.CHEST)) continue;
                    // Generated protochunks can retain a DUMMY tag beside a live entity. Never promote packed NBT.
                    var live = blocks instanceof LevelChunk full ? full.getBlockEntities().get(pos) : blocks.getBlockEntity(pos);
                    if (live instanceof ChestBlockEntity chest) {
                        if (loot.equals(chest.getLootTable())) found.add(pos.immutable());
                    } else if (live == null) {
                        var packed = blocks.getBlockEntityNbt(pos);
                        if (packed != null && loot.location().toString().equals(packed.getString("LootTable"))) found.add(pos.immutable());
                    }
                }
            }
            found.sort(Comparator.<BlockPos>comparingDouble(origin::distSqr).thenComparing(BlockPos::compareTo));
            System.out.println("SUPPLY_LOCATE id=" + structures.getKey(c.type) + " origin=" + origin.toShortString()
                    + " start=" + c.chunk + " center=" + start.getBoundingBox().getCenter().toShortString()
                    + " skip=" + skip + " markers=" + expected.size() + " chunks=" + chunks.size()
                    + " table=" + loot.location() + " sealed=" + found.size());
            return found;
        }
        System.out.println("SUPPLY_LOCATE missing=true city=" + city + " origin=" + origin.toShortString()
                + " radius=" + radius + " skip=" + skip + " starts=" + index);
        return List.of();
    }

    private static Set<BlockPos> markers(ServerLevel level, StructureStart start) {
        var positions = new HashSet<BlockPos>();
        var context = StructurePieceSerializationContext.fromLevel(level);
        for (var piece : start.getPieces()) {
            if (piece instanceof PoolElementStructurePiece room) {
                var element = room.createTag(context).getCompound("pool_element");
                cityMarkers(level, room, element, positions);
            } else if (piece instanceof ShipwreckPieces.ShipwreckPiece hull) {
                // The ocean floor or beach sets the final Y during generation. The marker fixes the column.
                var source = hull.placeSettings();
                var settings = new StructurePlaceSettings().setMirror(source.getMirror())
                        .setRotation(source.getRotation()).setRotationPivot(source.getRotationPivot());
                for (var marker : hull.template().filterBlocks(hull.templatePosition(), settings, Blocks.STRUCTURE_BLOCK)) {
                    if (marker.nbt() != null && "treasure_chest".equals(marker.nbt().getString("metadata"))) {
                        positions.add(marker.pos().atY(0));
                    }
                }
            }
        }
        return positions;
    }

    private static void cityMarkers(ServerLevel level, PoolElementStructurePiece room, CompoundTag element,
                                    Set<BlockPos> positions) {
        var children = element.getList("elements", Tag.TAG_COMPOUND);
        for (int i = 0; i < children.size(); i++) cityMarkers(level, room, children.getCompound(i), positions);
        if (!element.contains("location", Tag.TAG_STRING)) return;
        var id = ResourceLocation.parse(element.getString("location"));
        var template = level.getStructureManager().get(id).orElseThrow();
        var settings = new StructurePlaceSettings().setRotation(room.getRotation());
        for (var chest : template.filterBlocks(room.getPosition(), settings, Blocks.CHEST)) {
            if (chest.nbt() != null && BuiltInLootTables.ANCIENT_CITY.location().toString().equals(chest.nbt().getString("LootTable"))) {
                positions.add(chest.pos());
            }
        }
    }
}
