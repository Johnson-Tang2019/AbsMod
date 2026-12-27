package test.local.absfield;

import static test.local.absfield.PreflightField.check;

import com.abyssredemption.absmod.boss.GuardianEncounter;
import com.abyssredemption.absmod.boss.GuardianKind;
import com.abyssredemption.absmod.boss.GuardianRewards;
import com.abyssredemption.absmod.expedition.Expedition;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

/** Stage supplies and time, never advancements, rewards or victory records. */
final class PreflightScenario {
    private static final BlockPos HOME = new BlockPos(1000, 164, 1000);
    private static final BlockPos ALTAR = HOME.east(3).below();
    private static final InteractionHand MAIN = InteractionHand.MAIN_HAND, OFF = InteractionHand.OFF_HAND;
    static final String GUIDE = "absmod:field_guide", CRYSTAL = "absmod:cherry_crystal";
    static final String MAP = "twilightforest:filled_magic_map", MEAL = "twilightforest:meef_stroganoff";
    static final List<String> EYES = List.of("monstrous_eye", "flame_eye", "abyss_eye", "void_eye");
    static final String ASHES = "cataclysm:burning_ashes", SACRIFICE = "cataclysm:abyssal_sacrifice";
    static final List<String> NATIVE = List.of("twilightforest:progress_naga", "twilightforest:progress_lich",
            "twilightforest:progress_labyrinth", "twilightforest:progress_hydra", "cataclysm:kill_monstrosity",
            "cataclysm:kill_ignis", "cataclysm:kill_leviathan", "cataclysm:kill_ender_guardian");

    enum Scene {
        DAY(12999), SAME(12999), NIGHT(13000), READY(22999), FULL(22999), PEACE(23000),
        ADVENTURE(13000), TRIPS(6000), REOPEN(6000), KIT(6000), BACK(13000);

        final long time;
        Scene(long time) { this.time = time; }

        boolean expedition() { return this == TRIPS || this == REOPEN || this == KIT; }
        boolean repeated() { return this == SAME || this == REOPEN; }
        boolean stocked() { return this == READY || this == FULL || this == PEACE || this == ADVENTURE || this == BACK; }
        Difficulty difficulty() { return this == PEACE ? Difficulty.PEACEFUL : Difficulty.NORMAL; }
        GameType gameType() { return this == ADVENTURE ? GameType.ADVENTURE : GameType.SURVIVAL; }
        Item offhand() { return expedition() ? Items.MAP : item(CRYSTAL); }
    }

    enum Altar {
        DAY(12999, "night"), MISSING(13000, "blossom"), BLOCKED(22999, "space"),
        LATE(23000, "night"), PEACE(13000, "difficulty"), ADVENTURE(13000, "world");

        final long time;
        final String hint;
        Altar(long time, String hint) { this.time = time; this.hint = hint; }
    }

    private ItemStack guide;
    private final List<ItemStack> slots = new ArrayList<>();
    private int experience;
    private int checks;
    private List<String> lastPages;

    static Item item(String id) {
        return BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse(id)).orElseThrow();
    }

    void setup(ServerPlayer player) {
        var level = player.serverLevel();
        check(guide == null && level == player.server.overworld() && player.getInventory().selected == 0,
                "Unexpected player or hotbar");
        player.getInventory().clearContent();
        guide = item(GUIDE).getDefaultInstance();
        guide.set(DataComponents.CUSTOM_NAME, Component.literal("Field study 07"));
        player.setItemInHand(MAIN, guide);
        for (var pos : BlockPos.betweenClosed(HOME.offset(-3, -1, -3), HOME.offset(5, -1, 3))) {
            level.setBlockAndUpdate(pos.immutable(), Blocks.CHERRY_PLANKS.defaultBlockState());
        }
        level.setBlockAndUpdate(ALTAR, Blocks.CHERRY_LOG.defaultBlockState());
        level.setBlockAndUpdate(ALTAR.east().above(2), Blocks.STONE.defaultBlockState());
        player.teleportTo(level, HOME.getX() + .5, HOME.getY() + .125, HOME.getZ() + .5, 0, -20);
        player.setDeltaMovement(Vec3.ZERO);
        player.resetFallDistance();
        System.out.println("PREFLIGHT_OWNER " + player.getUUID());
    }

    private static void untouched(ServerPlayer player) {
        check(!player.getPersistentData().getCompound(net.minecraft.world.entity.player.Player.PERSISTED_NBT_TAG)
                .contains("absmod:guardian_reviews"), "Opening the journal wrote a battle record");
        check(player.isAlive() && player.serverLevel().getEntitiesOfClass(GuardianEncounter.class,
                new AABB(ALTAR).inflate(82)).isEmpty(), "Unexpected guardian");
        for (var kind : GuardianKind.values()) {
            check(GuardianRewards.pending(player, kind) == 0 && player.getInventory().countItem(item("absmod:" + kind.trophy())) == 0,
                    "Unexpected trophy " + kind);
            unearned(player, "absmod:progression/" + kind.advancement());
        }
        for (var id : List.of("absmod:progression/nine_guardians", "absmod:progression/moonveil_call")) unearned(player, id);
        for (var route : Expedition.values()) unearned(player, route.advancement().toString());
        for (var id : NATIVE) unearned(player, id);
    }

    private static void unearned(ServerPlayer player, String id) {
        var goal = player.server.getAdvancements().get(ResourceLocation.parse(id));
        check(goal != null && !player.getAdvancements().getOrStartProgress(goal).isDone(), "Unexpected goal " + id);
    }

    private static void conditions(ServerPlayer p, long time, Difficulty difficulty, GameType mode) {
        var level = p.serverLevel();
        level.setDayTime(time);
        if (level.getDifficulty() != difficulty) p.server.setDifficulty(difficulty, true);
        if (p.gameMode.getGameModeForPlayer() != mode) check(p.setGameMode(mode), "Cannot change fixture mode");
        check(level.getDayTime() == time && p.gameMode.getGameModeForPlayer() == mode && level.getDifficulty() == difficulty,
                "Fixture condition mismatch");
    }

    void prepare(ServerPlayer player, Scene scene) {
        untouched(player);
        check(player.getInventory().selected == 0 && guide == player.getMainHandItem(), "Book moved");
        if (scene.repeated()) return;
        conditions(player, scene.time, scene.difficulty(), scene.gameType());
        var inv = player.getInventory();
        for (int i = 1; i < inv.items.size(); ++i) inv.setItem(i, ItemStack.EMPTY);
        player.setItemInHand(OFF, scene.offhand().getDefaultInstance());
        int slot = 1;
        if (scene.stocked()) {
            for (var kind : GuardianKind.values()) inv.setItem(slot++, kind.offering().getDefaultInstance());
        }
        if (scene == Scene.FULL) {
            while (slot < inv.items.size()) inv.setItem(slot++, Items.COBBLESTONE.getDefaultInstance());
        }
        if (scene == Scene.KIT) {
            for (var id : List.of(MAP, MEAL, ASHES, SACRIFICE)) inv.setItem(slot++, item(id).getDefaultInstance());
            for (var eye : EYES) inv.setItem(slot++, item("cataclysm:" + eye).getDefaultInstance());
        }
        player.inventoryMenu.broadcastChanges();
    }

    private static ItemStack copy(ServerPlayer p, int index) {
        var copy = p.getInventory().getItem(index).copy();
        if (index == 0) copy.remove(DataComponents.WRITTEN_BOOK_CONTENT);
        return copy;
    }

    void before(ServerPlayer player, Scene scene) {
        untouched(player);
        check(player.onGround() && player.blockPosition().equals(HOME) && !player.isShiftKeyDown()
                && player.getMainHandItem() == guide && player.getOffhandItem().is(scene.offhand())
                && (player.getInventory().getFreeSlot() < 0) == (scene == Scene.FULL)
                && player.serverLevel().getDayTime() == scene.time && player.level().getDifficulty() == scene.difficulty()
                && player.gameMode.getGameModeForPlayer() == scene.gameType(), "Wrong setup " + scene);
        slots.clear();
        for (int i = 0; i < player.getInventory().getContainerSize(); ++i) slots.add(copy(player, i));
        experience = player.totalExperience;
    }

    void after(ServerPlayer player, Scene scene, List<String> visible) {
        untouched(player);
        check(player.totalExperience == experience && player.getInventory().selected == 0 && player.getMainHandItem() == guide,
                "Book replaced, moved or rewarded");
        for (int i = 0; i < slots.size(); ++i) check(ItemStack.matches(slots.get(i), copy(player, i)), "Slot changed " + i);
        var content = guide.get(DataComponents.WRITTEN_BOOK_CONTENT);
        check(content != null && content.pages().stream().map(page -> page.raw().getString()).toList().equals(visible),
                "Client/server page mismatch " + scene);
        if (scene.repeated()) check(visible.equals(lastPages), "Repeat changed the same book " + scene);
        lastPages = visible;
        ++checks;
        System.out.println("PREFLIGHT_READ " + scene + " pages=" + visible.size() + " server=true slot=0 paid=0");
    }

    void attempt(ServerPlayer player, Altar altar) {
        untouched(player);
        conditions(player, altar.time, altar == Altar.PEACE ? Difficulty.PEACEFUL : Difficulty.NORMAL,
                altar == Altar.ADVENTURE ? GameType.ADVENTURE : GameType.SURVIVAL);
        check(player.getInventory().selected == 0 && guide == player.getMainHandItem(), "Book moved before altar");
        var inv = player.getInventory();
        // Reserve a temporary slot for the ordinary crystal interaction, keeping the book in its original slot.
        var reserved = inv.getItem(8);
        var original = player.getOffhandItem();
        inv.selected = 8;
        player.setItemInHand(MAIN, item(CRYSTAL).getDefaultInstance());
        player.setItemInHand(OFF, altar == Altar.MISSING ? ItemStack.EMPTY : GuardianKind.MOONVEIL_HART.offering().getDefaultInstance());
        var crystal = player.getMainHandItem().copy();
        var blossom = player.getOffhandItem().copy();
        var hit = new BlockHitResult(Vec3.atBottomCenterOf(ALTAR.above()), Direction.UP, ALTAR, false);
        player.setShiftKeyDown(true);
        try {
            check(player.gameMode.useItemOn(player, player.serverLevel(), player.getMainHandItem(), MAIN, hit).consumesAction(),
                    "Missing altar dispatch " + altar);
            check(ItemStack.matches(crystal, player.getMainHandItem()) && ItemStack.matches(blossom, player.getOffhandItem()),
                    "Paid for rejected attempt " + altar);
        } finally {
            player.setShiftKeyDown(false);
            player.setItemInHand(MAIN, reserved);
            player.setItemInHand(OFF, original);
            inv.selected = 0;
        }
        untouched(player);
        System.out.println("PREFLIGHT_ALTAR " + altar + " time=" + altar.time + " expected=" + altar.hint + " paid=0");
    }

    void summon(ServerPlayer player) {
        untouched(player);
        conditions(player, 6000, Difficulty.NORMAL, GameType.SURVIVAL);
        var level = player.serverLevel();
        var inv = player.getInventory();
        check(inv.selected == 0 && guide == player.getMainHandItem() && inv.getItem(1).is(Items.CARROT)
                && player.getOffhandItem().is(item(CRYSTAL)) && inv.countItem(item(CRYSTAL)) == 1
                && inv.countItem(Items.CARROT) == 1, "Expected original checklist supplies");
        check(level.getBlockState(ALTAR).is(Blocks.CHERRY_LOG) && level.getBlockState(ALTAR.east().above(2)).is(Blocks.STONE),
                "Changed fixture altar");
        level.removeBlock(ALTAR.east().above(2), false);
        level.setBlockAndUpdate(ALTAR, Blocks.CHERRY_PLANKS.defaultBlockState());
        inv.selected = 1;
        var carrot = player.getMainHandItem();
        player.setItemInHand(MAIN, player.getOffhandItem());
        player.setItemInHand(OFF, carrot);
        var hit = new BlockHitResult(Vec3.atBottomCenterOf(ALTAR.above()), Direction.UP, ALTAR, false);
        player.setShiftKeyDown(true);
        try {
            check(player.gameMode.useItemOn(player, level, player.getMainHandItem(), MAIN, hit).consumesAction(),
                    "No rabbit dispatch");
        } finally {
            player.setShiftKeyDown(false);
            inv.selected = 0;
        }
        var nearby = level.getEntitiesOfClass(GuardianEncounter.class, new AABB(ALTAR).inflate(3));
        check(nearby.size() == 1 && nearby.getFirst().kind() == GuardianKind.BELL_HARE
                && nearby.getFirst().isAlive() && nearby.getFirst().tickCount == 0, "No fresh hare at test altar");
        check(inv.countItem(item(CRYSTAL)) == 0 && inv.countItem(Items.CARROT) == 0, "Incorrect ritual costs");
        // Only this freshly spawned fixture entity may be removed. Never kill it or call the loot path.
        nearby.getFirst().discard();
        check(nearby.getFirst().isRemoved(), "Hare still active");
        player.inventoryMenu.broadcastChanges();
        untouched(player);
        System.out.println("PREFLIGHT_SUMMON bell_hare crystal=1 carrot=1 discarded=true rewards=0");
    }

    void finish(ServerPlayer player) {
        untouched(player);
        check(checks == Scene.values().length && player.getMainHandItem() == guide, "Incomplete book run");
        player.server.saveEverything(true, true, true);
        System.out.println("PREFLIGHT_PASS books=" + checks + " rewards=0 bookSummons=0 ritualSummons=1");
    }
}
