package test.local.absfield;

import java.lang.reflect.Method;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Assisted controlled ore specimens in fresh test terrain. No player profile is imported. */
final class LensChecks {
    static final String MODE = "absmod:vein_lens_mode", READY = "absmod:vein_lens_ready";
    static final BlockPos HOME = new BlockPos(-3, 132, 0);
    static final BlockPos REMOTE = new BlockPos(5, 178, -4);

    static void check(boolean condition, String note) {
        if (!condition) throw new AssertionError(note);
    }

    private static ResourceLocation id(String key) {
        return ResourceLocation.fromNamespaceAndPath("absmod", key);
    }

    static ItemStack item(String name) {
        return BuiltInRegistries.ITEM.getOptional(id(name)).orElseThrow().getDefaultInstance();
    }

    static CompoundTag state(ServerPlayer p) {
        return p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
    }

    static long deadline(ServerPlayer p) {
        return state(p).getLong(READY);
    }

    static boolean awarded(ServerPlayer p) {
        var advancement = p.server.getAdvancements().get(id("progression/survey/signal"));
        check(advancement != null, "signal advancement missing");
        return p.getAdvancements().getOrStartProgress(advancement).isDone();
    }

    static void filter(ServerPlayer p, String expected) {
        check(state(p).getString(MODE).equals(expected), "expected " + expected + " saw " + state(p).getString(MODE));
        check(ItemStack.matches(p.getMainHandItem(), item("vein_lens")), "mutated lens");
    }

    static BlockHitResult top(BlockPos block) {
        return new BlockHitResult(Vec3.atCenterOf(block).add(0, .49, 0), Direction.UP, block, false);
    }

    static BlockState ore(String name) {
        return BuiltInRegistries.BLOCK.getOptional(id(name)).orElseThrow().defaultBlockState();
    }

    static void natural(BlockState sample, boolean expected) {
        var key = sample.getBlock().getStateDefinition().getProperty("natural");
        check(key instanceof BooleanProperty flag && sample.getValue(flag) == expected, "bad origin " + sample);
    }

    private static void platform(ServerPlayer p, ServerLevel level, BlockPos center) {
        for (var pos : BlockPos.betweenClosed(center.offset(-4, -1, -4), center.offset(4, -1, 4)))
            level.setBlockAndUpdate(pos, Blocks.CHERRY_PLANKS.defaultBlockState());
        p.teleportTo(level, center.getX() + .5, center.getY(), center.getZ() + .5, Set.of(), 0, 1);
    }

    private static void set(ServerLevel level, BlockPos pos, String name) {
        var specimen = ore(name);
        if (!name.equals("cherry_ore") && !name.equals("rose_gold_ore")) natural(specimen, true);
        check(level.setBlockAndUpdate(pos, specimen), "place specimen " + name);
    }

    private static void placeByHand(ServerPlayer p, BlockPos base, String name) {
        var prior = p.getMainHandItem();
        p.setItemInHand(InteractionHand.MAIN_HAND, item(name));
        p.gameMode.useItemOn(p, p.serverLevel(), p.getMainHandItem(), InteractionHand.MAIN_HAND, top(base.below()));
        var placed = p.serverLevel().getBlockState(base);
        check(placed.is(ore(name).getBlock()) && p.getMainHandItem().isEmpty(), "normal placement " + name);
        natural(placed, false);
        p.setItemInHand(InteractionHand.MAIN_HAND, prior);
        p.inventoryMenu.broadcastFullState();
    }

    // Exercise the actual search helper against nine absent chunks, with no player movement or tickets.
    private static void checkNoLoad(ServerLevel level) {
        var far = new BlockPos(7_900_000, 80, -7_900_000);
        var cache = level.getChunkSource();
        int count = cache.getLoadedChunksCount();
        try {
            Class<?> scan = Class.forName("com.abyssredemption.absmod.survey.VeinSurvey");
            Class<?> type = Class.forName(scan.getName() + "$Target");
            Method find = scan.getDeclaredMethod("nearest", ServerLevel.class, BlockPos.class, type);
            find.setAccessible(true);
            check(find.invoke(null, level, far, type.getEnumConstants()[0]) == null, "absent chunk signaled");
        } catch (ReflectiveOperationException error) {
            throw new AssertionError(error);
        }
        for (int dx = -1; dx <= 1; ++dx) for (int dz = -1; dz <= 1; ++dz)
            check(cache.getChunkNow((far.getX() >> 4) + dx, (far.getZ() >> 4) + dz) == null, "loaded distant chunk");
        check(cache.getLoadedChunksCount() == count, "loaded chunks changed");
        System.out.println("LENS_NO_LOAD missing=9 changed=0");
    }

    static void setup(ServerPlayer p) {
        var level = p.serverLevel();
        checkNoLoad(level);
        platform(p, level, HOME);
        level.setDayTime(2000);
        level.setBlockAndUpdate(HOME.south(2), Blocks.CHEST.defaultBlockState());
        p.getInventory().clearContent();
        p.getInventory().selected = 0;
        p.setItemInHand(InteractionHand.OFF_HAND, item("vein_lens"));
        p.gameMode.useItem(p, level, p.getOffhandItem(), InteractionHand.OFF_HAND);
        check(deadline(p) == 0 && !awarded(p), "offhand use");
        p.setItemInHand(InteractionHand.OFF_HAND, ItemStack.EMPTY);
        p.getInventory().setItem(0, item("vein_lens"));
        p.getInventory().setItem(1, item("vein_lens"));
        p.inventoryMenu.broadcastFullState();
        placeByHand(p, HOME.east(), "dawn_opal_ore");
        placeByHand(p, HOME.west(), "deepslate_dawn_opal_ore");
        set(level, HOME.north(17), "dawn_opal_ore");
    }

    static void oldOres(ServerPlayer p) {
        var level = p.serverLevel();
        set(level, HOME.offset(-6, 4, 0), "cherry_ore");
        set(level, HOME.offset(3, -4, 0), "rose_gold_ore");
        p.setGameMode(GameType.CREATIVE);
    }

    static void prepareDeep(ServerPlayer p) {
        set(p.serverLevel(), HOME.offset(0, -3, -2), "deepslate_dawn_opal_ore");
    }

    static void surface(ServerPlayer p) {
        var level = p.serverLevel();
        natural(level.getBlockState(HOME.offset(0, -3, -2)), true);
        natural(level.getBlockState(HOME.east()), false);
        natural(level.getBlockState(HOME.west()), false);
        level.setBlockAndUpdate(HOME.offset(0, -3, -2), Blocks.AIR.defaultBlockState());
        set(level, HOME.offset(3, 0, -4), "dawn_opal_ore");
        set(level, HOME.offset(1, 0, 1), "cherry_ore");
    }

    static void travel(ServerPlayer p, boolean nether) {
        var dest = p.server.getLevel(nether ? Level.NETHER : Level.END);
        platform(p, dest, REMOTE);
        String ore = nether ? "ember_silver_ore" : "star_tide_ore";
        placeByHand(p, REMOTE.east(), ore);
        set(dest, nether ? REMOTE.offset(6, -6, -7) : REMOTE.offset(0, 4, 5), ore);
        set(dest, REMOTE.west(), "cherry_ore");
    }

    static void home(ServerPlayer p) {
        platform(p, p.server.overworld(), HOME);
    }

    static void use(ServerPlayer p, boolean shift) {
        check(!p.getCooldowns().isOnCooldown(p.getMainHandItem().getItem()), "vanilla cooldown");
        p.setShiftKeyDown(shift);
        try {
            p.gameMode.useItem(p, p.serverLevel(), p.getMainHandItem(), InteractionHand.MAIN_HAND);
        } finally {
            p.setShiftKeyDown(false);
        }
    }

    static void checkHome(ServerPlayer p) {
        filter(p, "");
        var world = p.serverLevel();
        check(world.dimension() == Level.OVERWORLD && awarded(p), "failed return");
        natural(world.getBlockState(HOME.offset(3, 0, -4)), true);
        check(world.getBlockState(HOME.offset(-6, 4, 0)).is(ore("cherry_ore").getBlock()), "changed legacy ore");
        check(p.getInventory().countItem(item("vein_lens").getItem()) == 2
                && p.getInventory().countItem(Items.PAPER) == 0, "extra items");
    }
}
