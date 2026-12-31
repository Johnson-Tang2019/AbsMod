package test.local.absfield;

import static test.local.absfield.WildField.check;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.NbtIo;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.AmethystClusterBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.storage.ChunkSerializer;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;

/** Revisit a known seed in a new overworld. Never place or alter a cluster or give out a shard. */
final class GeodeSurvey {
    static final Item FLOWER = item("fragrant_cherry_blossom");
    static final Item HEATER = item("blossom_spring_stone");
    static final Item TRAY = item("spring_crystal_tray");
    static BlockPos cluster, support, standing, pool;
    static Vec3 target;
    static int drops, age = -1;
    static long start;

    static Item item(String path) {
        return BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse("absmod:" + path)).orElseThrow();
    }

    static String pos(BlockPos at) { return at.getX() + "," + at.getY() + "," + at.getZ(); }

    static void observe() {
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.tick.ServerTickEvent.Post event) -> {
            if (pool == null) return;
            var level = event.getServer().overworld();
            var at = pool.north().above();
            var chunk = level.getChunkSource().getChunkNow(at.getX() >> 4, at.getZ() >> 4);
            if (chunk == null) return;
            var state = chunk.getBlockState(at);
            if (!state.is(net.minecraft.world.level.block.Block.byItem(TRAY))) return;
            int next = state.getValue(com.abyssredemption.absmod.garden.SpringCrystalTray.AGE);
            if (next == age) return;
            age = next;
            var timer = (com.abyssredemption.absmod.garden.GardenTimer) level.getBlockEntity(at);
            System.out.println("WILD_CLOCK tick=" + level.getGameTime() + " age=" + age
                    + " remaining=" + timer.remaining(level));
        });
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent e) -> {
            if (cluster != null && e.getLevel() instanceof ServerLevel level && e.getEntity() instanceof ItemEntity drop
                    && drop.getItem().is(Items.AMETHYST_SHARD) && drop.position().distanceTo(Vec3.atCenterOf(cluster)) < 2) {
                drops += drop.getItem().getCount();
                System.out.println("WILD_DROP tick=" + level.getGameTime() + " count=" + drops
                        + " at=" + pos(drop.blockPosition()) + " id=" + drop.getUUID());
            }
        });
    }

    static void travel(ServerPlayer player, BlockPos feet) {
        player.teleportTo(feet.getX()+.5, feet.getY(), feet.getZ()+.5);
        player.fallDistance = 0;
        System.out.println("WILD_MOVE tick=" + player.serverLevel().getGameTime() + " feet=" + pos(feet));
    }

    static void survey(ServerPlayer player, Path root) {
        var level = player.serverLevel();
        check(level == player.server.overworld() && level.getSeed() == 18744L
                && player.gameMode.getGameModeForPlayer() == GameType.SURVIVAL
                && player.getInventory().isEmpty() && player.totalExperience == 0, "Unexpected character");
        start = level.getGameTime();
        System.out.println("WILD_START tick=" + start + " seed=18744 spawn=" + pos(player.blockPosition())
                + " empty=true mode=survival");
        for (BlockPos point : List.of(new BlockPos(-295,6,1526), new BlockPos(-338,19,1496),
                new BlockPos(-336,22,1494), new BlockPos(-410,-25,1478), new BlockPos(-414,-24,1476))) {
            var state = level.getBlockState(point);
            if (!state.is(Blocks.AMETHYST_CLUSTER) || !state.getFluidState().isEmpty()) continue;
            var face = state.getValue(AmethystClusterBlock.FACING);
            var base = point.relative(face.getOpposite());
            if (!level.getBlockState(base).is(Blocks.BUDDING_AMETHYST)) continue;
            var center = state.getShape(level, point).bounds().move(point).getCenter();
            for (var feet : BlockPos.withinManhattan(point.below(), 2, 1, 2)) {
                if (!level.isEmptyBlock(feet) || !level.isEmptyBlock(feet.above())
                        || !level.getBlockState(feet.below()).isFaceSturdy(level, feet.below(), Direction.UP)
                        || point.distSqr(feet.atY(point.getY())) > 1.01) continue;
                var sight = new ClipContext(Vec3.atBottomCenterOf(feet).add(0,1.62,0), center,
                        ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, player);
                var hit = level.clip(sight);
                if (hit.getType() != HitResult.Type.BLOCK || !point.equals(hit.getBlockPos())) continue;
                cluster = point;
                support = base;
                standing = feet.immutable();
                target = center;
                try {
                    NbtIo.writeCompressed(ChunkSerializer.write(level, level.getChunkAt(point)), root.resolve("geode.nbt"));
                } catch (IOException ex) {
                    throw new IllegalStateException(ex);
                }
                System.out.println("WILD_NATURAL tick=" + level.getGameTime() + " cluster=" + pos(cluster)
                        + " facing=" + face + " support=" + pos(base) + " feet=" + pos(standing));
                break;
            }
            if (cluster != null) break;
        }
        check(cluster != null, "No accessible natural cluster");
        pool = shore(level);
        System.out.println("WILD_CAMP pool=" + pos(pool) + " biome="
                + level.getBiome(pool).unwrapKey().orElseThrow().location());
        var bag = player.getInventory();
        bag.setItem(8, new ItemStack(Items.IRON_PICKAXE));
        bag.setItem(7, new ItemStack(Items.WATER_BUCKET));
        bag.setItem(6, new ItemStack(Items.CHERRY_PLANKS, 11));
        bag.setItem(9, new ItemStack(Items.COPPER_INGOT, 2));
        bag.setItem(10, new ItemStack(Items.CALCITE, 4));
        bag.setItem(11, new ItemStack(FLOWER));
        bag.setItem(12, new ItemStack(Items.CHERRY_LOG, 3));
        bag.setItem(13, new ItemStack(Items.STICK, 3));
        bag.setItem(14, new ItemStack(Items.COAL));
        if (WildField.SOUNDING) {
            bag.setItem(5, new ItemStack(Items.COPPER_INGOT));
            bag.setItem(15, new ItemStack(Items.BRUSH));
            bag.setItem(40, new ItemStack(Items.STICK));
        }
        player.inventoryMenu.broadcastChanges();
        travel(player, standing);
    }

    private static BlockPos shore(ServerLevel level) {
        for (var site : List.of(new BlockPos(-326,83,1511), new BlockPos(-323,80,1499),
                new BlockPos(-327,83,1510), new BlockPos(-365,79,1509), new BlockPos(-360,79,1506))) {
            if (!level.getBlockState(site.below(2)).isFaceSturdy(level, site.below(2), Direction.UP)) continue;
            boolean safe = true;
            for (var p : List.of(site, site.north(), site.east(), site.south(), site.west(),
                    site.south(2), site.south().east(2), site.south().east())) {
                if (!level.getBlockState(p.below()).is(Blocks.GRASS_BLOCK)
                        || !level.isEmptyBlock(p) || !level.isEmptyBlock(p.above()) || !level.isEmptyBlock(p.above(2))) {
                    safe = false;
                    break;
                }
            }
            if (safe) return site;
        }
        throw new AssertionError("No flat campsite");
    }
}
