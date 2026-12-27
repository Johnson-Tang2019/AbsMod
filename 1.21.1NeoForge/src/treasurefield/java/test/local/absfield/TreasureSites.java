package test.local.absfield;

import static test.local.absfield.TreasureField.check;

import com.abyssredemption.absmod.landmark.Landmark;
import com.abyssredemption.absmod.landmark.LandmarkPiece;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.levelgen.structure.BoundingBox;
import net.minecraft.world.phys.Vec3;

/** Independent -8719 landmarks from docs/LANDMARKS.md. No structures, references or loot tables are placed. */
final class TreasureSites {
    private record Expected(Landmark site, Rotation rotation, BlockPos center, BlockPos chest) {}
    private static final List<Expected> SITES = List.of(
            new Expected(Landmark.BROOK_WHEEL, Rotation.CLOCKWISE_90,
                    new BlockPos(104, 67, -632), new BlockPos(109, 72, -630)),
            new Expected(Landmark.SUN_DIAL_RUINS, Rotation.COUNTERCLOCKWISE_90,
                    new BlockPos(5768, 67, -536), new BlockPos(5759, 68, -540)),
            new Expected(Landmark.DEW_OBSERVATORY, Rotation.NONE,
                    new BlockPos(-824, 66, -1512), new BlockPos(-825, 71, -1516)),
            new Expected(Landmark.TIDE_ARCH, Rotation.NONE,
                    new BlockPos(376, 67, 280), new BlockPos(385, 67, 272)),
            new Expected(Landmark.BLOOM_TEA_HOUSE, Rotation.NONE,
                    new BlockPos(3064, 102, -1976), new BlockPos(3069, 102, -1981)),
            new Expected(Landmark.SNOW_BELL_LODGE, Rotation.CLOCKWISE_180,
                    new BlockPos(632, 89, 1544), new BlockPos(631, 89, 1549)));
    private final int index;
    private final Expected expected;
    private BoundingBox box;
    private BlockPos near, far;
    private long seed;

    TreasureSites(int index) {
        this.index = index;
        expected = SITES.get(index);
    }

    static Landmark site(int index) { return SITES.get(index).site(); }
    static int kit(int index) { return 9 + index * 3; }
    static Item item(String id) {
        return BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("absmod", id)).orElseThrow();
    }

    private String state() { return index == 0 ? "empty" : index == 1 ? "removed" : "sealed"; }

    void inspect(ServerPlayer player, boolean legacy, boolean migrated) {
        var level = player.serverLevel();
        check(level.dimension() == Level.OVERWORLD && level.getSeed() == -8719L, "Unknown world");
        var center = expected.center();
        var id = expected.site().getSerializedName();
        var structure = level.registryAccess().registryOrThrow(Registries.STRUCTURE)
                .get(ResourceLocation.fromNamespaceAndPath("absmod", id));
        var start = level.getChunkAt(center).getStartForStructure(structure);
        check(start != null && start.isValid() && start.getPieces().size() == 1, "No generated " + id);
        var piece = (LandmarkPiece) start.getPieces().getFirst();
        box = piece.getBoundingBox();
        var biome = level.getBiome(center);
        check(box.getCenter().atY(box.minY() + 2).equals(center) && piece.getRotation() == expected.rotation()
                && structure.biomes().contains(biome), "Structure or biome drift " + id);
        var templates = piece.template().filterBlocks(piece.templatePosition(),
                piece.placeSettings().copy().setBoundingBox(box), Blocks.CHEST);
        check(templates.size() == 1 && templates.getFirst().pos().equals(expected.chest()), "Wrong original box " + id);
        var found = new ArrayList<BlockPos>();
        for (int x = box.minX() >> 4; x <= box.maxX() >> 4; x++)
            for (int z = box.minZ() >> 4; z <= box.maxZ() >> 4; z++)
                for (var be : level.getChunk(x, z).getBlockEntities().values())
                    if (be instanceof ChestBlockEntity && box.isInside(be.getBlockPos())) found.add(be.getBlockPos());
        if (migrated && index == 1) check(found.isEmpty(), "Respawned chest");
        else check(found.equals(List.of(expected.chest())), "Wrong physical chest " + found);
        if (!migrated || index > 1) {
            var chest = chest(player);
            seed = chest.getLootTableSeed();
            check(sealed(chest), "Missing natural loot " + id);
            if (index < 2) {
                collect(player);
                if (index == 1) check(level.removeBlock(expected.chest(), false), "Could not dismantle original");
            }
        }
        unchanged(player);
        System.out.println("TREASURE_SITE index=" + index + " id=" + id + " center=" + xyz(center) + " chest="
                + xyz(expected.chest()) + " facing=" + piece.getRotation() + " biome="
                + biome.unwrapKey().orElseThrow().location() + " state=" + state() + " legacy=" + legacy
                + " imported=" + migrated + " seed=" + seed);
    }

    private static String xyz(BlockPos pos) {
        return pos.getX() + "," + pos.getY() + "," + pos.getZ();
    }

    private ChestBlockEntity chest(ServerPlayer p) {
        var be = p.serverLevel().getBlockEntity(expected.chest());
        check(be instanceof ChestBlockEntity, "Missing chest " + index);
        return (ChestBlockEntity) be;
    }

    private boolean sealed(ChestBlockEntity chest) {
        return seed != 0 && seed == chest.getLootTableSeed() && chest.getLootTable() != null
                && chest.getLootTable().location().toString().equals("absmod:chests/landmarks/" + expected.site().getSerializedName());
    }

    void unchanged(ServerPlayer p) {
        if (index == 0) check(chest(p).getLootTable() == null && chest(p).isEmpty(), "Refilled empty chest");
        else if (index == 1) check(p.level().isEmptyBlock(expected.chest()), "Recreated chest");
        else check(sealed(chest(p)), "Read or replaced sealed loot");
    }

    private static ItemStack take(ChestBlockEntity chest, Item item) {
        for (int i = 0; i < chest.getContainerSize(); ++i)
            if (chest.getItem(i).is(item)) return chest.removeItem(i, 1);
        throw new AssertionError("Missing guaranteed kit item " + item);
    }

    // Simulate looting in this disposable world. Only the three guaranteed ritual materials are retained.
    void collect(ServerPlayer player) {
        var chest = chest(player);
        var boss = expected.site().guardian();
        check(sealed(chest), "Chest was not sealed");
        chest.unpackLootTable(player);
        Item[] items = {item("cherry_crystal"), boss.altar().asItem(), boss.offering()};
        for (int i = 0; i < items.length; ++i) {
            int slot = kit(index) + i;
            check(player.getInventory().getItem(slot).isEmpty(), "Occupied kit slot " + slot);
            player.getInventory().setItem(slot, take(chest, items[i]));
        }
        chest.clearContent();
        chest.setChanged();
        check(chest.getLootTable() == null && chest.isEmpty(), "Loot did not settle");
        System.out.println("TREASURE_KIT index=" + index + " altar=" + BuiltInRegistries.ITEM.getKey(items[1])
                + " offering=" + BuiltInRegistries.ITEM.getKey(items[2]));
    }

    private boolean safe(ServerPlayer p, BlockPos pos) {
        var level = p.serverLevel();
        return box.isInside(pos) && level.getBlockState(pos.below()).isCollisionShapeFullBlock(level, pos.below())
                && level.getBlockState(pos).isAir() && level.getBlockState(pos.above()).isAir();
    }

    void locate(ServerPlayer p) {
        var chest = expected.chest();
        var places = BlockPos.betweenClosedStream(chest.offset(-6, -2, -6), chest.offset(6, 2, 6))
                .filter(pos -> !pos.equals(chest) && safe(p, pos)).map(BlockPos::immutable).toList();
        near = places.stream().filter(pos -> pos.distSqr(chest) <= 9)
                .max(Comparator.comparingDouble(pos -> pos.distSqr(chest))).orElseThrow();
        far = places.stream().filter(pos -> pos.distSqr(chest) > 9)
                .min(Comparator.<BlockPos>comparingDouble(pos -> pos.distSqr(chest))
                        .thenComparingInt(pos -> pos.getY() == chest.getY() ? 1 : 0)).orElseThrow();
        check(near.distSqr(chest) == 9 && far.distSqr(chest) == 10,
                "Missing exact distance boundary " + near + " / " + far);
        if (index == 0) check(far.getY() != chest.getY(), "Expected height rejection above bookshelf");
        place(p, far);
    }

    void approach(ServerPlayer p) { place(p, near); }

    private void place(ServerPlayer p, BlockPos position) {
        var pos = Vec3.atBottomCenterOf(position).add(0, .125, 0);
        var delta = Vec3.atCenterOf(expected.chest()).subtract(pos.add(0, 1.62, 0));
        p.teleportTo(p.serverLevel(), pos.x, pos.y, pos.z, Set.of(),
                (float) Math.toDegrees(Math.atan2(-delta.x, delta.z)),
                (float) -Math.toDegrees(Math.atan2(delta.y, delta.horizontalDistance())));
        p.setDeltaMovement(Vec3.ZERO);
        p.fallDistance = 0;
    }

    boolean standing(ServerPlayer player, boolean close) {
        var feet = close ? near : far;
        if (!player.onGround() || !feet.equals(player.blockPosition())) return false;
        var level = player.serverLevel();
        var type = level.registryAccess().registryOrThrow(Registries.STRUCTURE)
                .get(ResourceLocation.fromNamespaceAndPath("absmod", expected.site().getSerializedName()));
        var origin = expected.center();
        check(box.isInside(feet) && level.getChunkAt(feet).getReferencesForStructure(type).contains(
                net.minecraft.world.level.ChunkPos.asLong(origin.getX() >> 4, origin.getZ() >> 4)), "Outside site");
        unchanged(player);
        System.out.println("TREASURE_FEET index=" + index + " near=" + close + " xyz=" + xyz(feet)
                + " squared=" + (int) feet.distSqr(expected.chest()));
        return true;
    }
}
