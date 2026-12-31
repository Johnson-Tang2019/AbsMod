package test.local.absfield;

import static test.local.absfield.SpringTrayField.check;

import com.abyssredemption.absmod.block.BlossomSpringBlock;
import com.abyssredemption.absmod.garden.GardenTimer;
import com.abyssredemption.absmod.garden.SpringCrystalTray;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ComparatorBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.ticks.LevelChunkTicks;

/** Only setup and explicit edge cases use fixtures. Watch transitions from the ordinary world tick. */
final class TrayShore {
    static final BlockPos A = new BlockPos(7, 100, 8);
    static final BlockPos B = new BlockPos(9, 100, 8);
    static final BlockPos TABLE = new BlockPos(8, 100, 12);
    static final String TRAY = "spring_crystal_tray";
    static final String FLOWER = "fragrant_cherry_blossom";
    static final String CRYSTAL = "cherry_crystal";
    private static final List<String> GOALS = List.of("seed", "chime", "harvest", "tint", "blossom", "harmony");
    private final int[] age = {-1, -1};
    private final long[] due = {-1, -1};
    private boolean watching;
    final TrayUnload unload = new TrayUnload();

    static Item item(String key) {
        return BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse("absmod:" + key)).orElseThrow();
    }

    static String id(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).toString();
    }

    static void heat(ServerPlayer player, BlockPos pos, boolean hot) {
        var source = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse("absmod:blossom_spring_stone")).orElseThrow();
        var level = player.serverLevel();
        var water = pos.north().below();
        level.setBlockAndUpdate(water.below(), (hot ? source : Blocks.CALCITE).defaultBlockState());
        level.setBlockAndUpdate(water, Blocks.WATER.defaultBlockState());
        check((BlossomSpringBlock.springFor(level, water, water) != null) == hot, "Water heat mismatch");
        System.out.println("TRAY_HEAT x=" + pos.getX() + " hot=" + hot + " tick=" + level.getGameTime());
    }

    static ItemStack named(Item item, int size) {
        var stack = new ItemStack(item, size);
        stack.set(DataComponents.CUSTOM_NAME, Component.literal("Protected"));
        return stack;
    }

    static int marks(ServerPlayer p) {
        var team = ServerQuestFile.INSTANCE.getTeamData(p).orElseThrow();
        check(team.getTeamId().equals(p.getUUID()), "Expected independent progress");
        int mask = 0;
        for (int i = 0; i < GOALS.size(); i++) {
            var key = ResourceLocation.parse("absmod:progression/spring_tray/" + GOALS.get(i));
            var goal = p.server.getAdvancements().get(key);
            check(goal != null, "Missing " + key);
            boolean earned = p.getAdvancements().getOrStartProgress(goal).isDone();
            check(team.getCompletedTime(0x56D0715C110000DFL + i).isPresent() == earned
                    && team.getProgress(0x56D0715C220000DFL + i) == (earned ? 1 : 0), "Wrong FTB state " + key);
            if (earned) mask |= 1 << i;
        }
        return mask;
    }

    void setup(ServerPlayer p, String mode) {
        check(p.gameMode.getGameModeForPlayer() == GameType.SURVIVAL && p.serverLevel() == p.server.overworld(),
                "Expected overworld survival");
        watching = !mode.equals("edges");
        if (mode.equals("resume")) {
            check(marks(p) == 9 && p.getInventory().getItem(4).getDamageValue() == 2, "Wrong resumed progress");
            inspect(p, "loaded-a", A, 3, true, 2, 9);
            inspect(p, "loaded-b", B, 2, false, 0, 9);
            var level = p.serverLevel();
            if (level.getChunkAt(B).getBlockTicks() instanceof LevelChunkTicks<Block> ticks) {
                var scheduled = ticks.getAll().filter(t -> t.type() instanceof SpringCrystalTray && t.pos().equals(B))
                        .mapToLong(t -> t.triggerTick()).sorted().toArray();
                System.out.println("TRAY_TICKET x=9 count=" + scheduled.length
                        + " due=" + (scheduled.length == 0 ? -1 : scheduled[0])
                        + " deadline=" + (level.getGameTime() + remaining(level, B)));
            }
            return;
        }
        check(marks(p) == 0, "Need fresh progress");
        var level = p.serverLevel();
        for (int x = 0; x < 16; x++) for (int z = 0; z < 16; z++) {
            level.setBlockAndUpdate(new BlockPos(x, 99, z),
                    ((x + z) % 4 == 0 ? Blocks.STRIPPED_CHERRY_LOG : Blocks.CHERRY_PLANKS).defaultBlockState());
        }
        for (var pos : List.of(A, B)) {
            heat(p, pos, true);
            var toward = pos.equals(A) ? Direction.EAST : Direction.WEST;
            level.setBlockAndUpdate(pos.relative(toward.getOpposite()), Blocks.COMPARATOR.defaultBlockState()
                    .setValue(BlockStateProperties.HORIZONTAL_FACING, toward));
        }
        level.setBlockAndUpdate(TABLE, Blocks.CRAFTING_TABLE.defaultBlockState());
        for (int x : new int[]{5, 11}) {
            level.setBlockAndUpdate(new BlockPos(x, 100, 6), Blocks.CALCITE.defaultBlockState());
            level.setBlockAndUpdate(new BlockPos(x, 101, 6), Blocks.LANTERN.defaultBlockState());
            level.setBlockAndUpdate(new BlockPos(x, 99, 8), Blocks.MOSS_BLOCK.defaultBlockState());
            level.setBlockAndUpdate(new BlockPos(x, 100, 8), Blocks.FLOWERING_AZALEA.defaultBlockState());
        }
        p.teleportTo(8.5, 100, 10.5);
        p.fallDistance = 0;
        var bag = p.getInventory();
        if (mode.equals("heart")) {
            ClusterRoute.prepare(p);
            return;
        }
        bag.clearContent();
        bag.setItem(2, new ItemStack(Items.AMETHYST_SHARD, 12));
        bag.setItem(3, new ItemStack(item(FLOWER), 8));
        bag.setItem(4, new ItemStack(Items.BRUSH));
        bag.setItem(5, named(Items.AMETHYST_SHARD, 2));
        bag.setItem(6, named(item(FLOWER), 2));
        bag.setItem(7, new ItemStack(Items.STICK));
        bag.setItem(8, new ItemStack(Items.IRON_PICKAXE));
        bag.setItem(9, new ItemStack(Items.COPPER_INGOT, 4));
        bag.setItem(10, new ItemStack(Items.CALCITE, 2));
        bag.setItem(11, new ItemStack(Items.CHERRY_PLANKS, 6));
        if (mode.equals("grow") && Boolean.getBoolean("absmod.trayFullHint")) {
            bag.setItem(12, new ItemStack(item("field_guide")));
            bag.setItem(13, new ItemStack(Items.PAPER));
        }
        p.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.AMETHYST_SHARD, 1));
        p.inventoryMenu.broadcastChanges();
        System.out.println("TRAY_SETUP mode=" + mode + " tick=" + level.getGameTime());
    }

    static int stage(ServerLevel level, BlockPos at) {
        var state = level.getBlockState(at);
        return state.getBlock() instanceof SpringCrystalTray ? state.getValue(SpringCrystalTray.AGE) : -1;
    }

    static int remaining(ServerLevel level, BlockPos pos) {
        check(level.getBlockEntity(pos) instanceof GardenTimer, "Missing garden timer " + pos);
        return ((GardenTimer) level.getBlockEntity(pos)).remaining(level);
    }

    void monitor(MinecraftServer game) {
        if (!watching) return;
        var level = game.overworld();
        if (!unload.readable(level)) return;
        long now = level.getGameTime();
        for (int i = 0; i < 2; i++) {
            var pos = i == 0 ? A : B;
            int current = stage(level, pos);
            if (current < 0) continue;
            int left = current == 1 || current == 2 ? remaining(level, pos) : 0;
            long deadline = left > 0 ? now + left : -1;
            if (age[i] == current && due[i] == deadline) continue;
            var water = pos.north().below();
            boolean hot = BlossomSpringBlock.springFor(level, water, water) != null;
            System.out.println("TRAY_CLOCK x=" + pos.getX() + " tick=" + now + " age=" + current
                    + " due=" + deadline + " hot=" + hot + " at=" + System.nanoTime());
            age[i] = current;
            due[i] = deadline;
        }
    }

    static int plain(ServerPlayer p, Item item) {
        int count = 0;
        for (var stack : p.getInventory().items)
            if (stack.is(item) && stack.getComponentsPatch().isEmpty()) count += stack.getCount();
        return count;
    }

    static void signal(ServerLevel level, BlockPos pos, String point) {
        var state = level.getBlockState(pos);
        int age = stage(level, pos);
        var reader = pos.equals(A) ? pos.west() : pos.east();
        var sensor = level.getBlockEntity(reader);
        check(sensor instanceof ComparatorBlockEntity, "Missing comparator at " + reader);
        int expected = age < 0 ? 0 : age * 4 + state.getValue(SpringCrystalTray.NOTES);
        int direct = state.hasAnalogOutputSignal() ? state.getAnalogOutputSignal(level, pos) : -1;
        int actual = ((ComparatorBlockEntity) sensor).getOutputSignal();
        System.out.println("TRAY_SIGNAL point=" + point + " tick=" + level.getGameTime() + " x=" + pos.getX()
                + " direct=" + direct + " comparator=" + actual);
        check((age < 0 ? direct == -1 : direct == expected) && actual == expected, "Unexpected signal " + point);
    }

    static void inspect(ServerPlayer p, String name, BlockPos pos, int age, boolean tinted, int notes, int credits) {
        inspect(p, name, pos, age, tinted, notes, credits, 1);
    }

    static void inspect(ServerPlayer p, String name, BlockPos pos, int age, boolean tinted,
                        int notes, int credits, int offhand) {
        var level = p.serverLevel();
        var state = level.getBlockState(pos);
        check(stage(level, pos) == age && state.getValue(SpringCrystalTray.TINTED) == tinted
                && state.getValue(SpringCrystalTray.NOTES) == notes, "Wrong tray " + name + " " + state);
        signal(level, pos, name);
        var bag = p.getInventory();
        int earned = marks(p);
        check(earned == credits && bag.getItem(4).is(Items.BRUSH), "Unexpected progress " + earned);
        if (bag.selected == 0) check(p.getMainHandItem().isEmpty(), "Active hand was filled " + name);
        check(ItemStack.matches(p.getOffhandItem(), new ItemStack(Items.AMETHYST_SHARD, offhand))
                && ItemStack.matches(bag.getItem(5), named(Items.AMETHYST_SHARD, 2))
                && ItemStack.matches(bag.getItem(6), named(item(FLOWER), 2)), "Protected supplies changed");
        for (var entity : level.getAllEntities())
            check(!(entity instanceof ItemEntity drop)
                    || !drop.getItem().is(item(CRYSTAL)) && !drop.getItem().is(Items.AMETHYST_SHARD), "Dropped crop");
        System.out.println("TRAY_STATE name=" + name + " tick=" + level.getGameTime() + " x=" + pos.getX()
                + " age=" + age + " tint=" + tinted + " notes=" + notes + " facing=" + state.getValue(SpringCrystalTray.FACING)
                + " remaining=" + remaining(level, pos) + " credits=" + earned + " slot=" + bag.selected
                + " emptyHand=" + p.getMainHandItem().isEmpty() + " wear=" + bag.getItem(4).getDamageValue()
                + " gems=" + plain(p, Items.AMETHYST_SHARD)
                + " flowers=" + plain(p, item(FLOWER)) + " crystals=" + plain(p, item(CRYSTAL)));
    }

    static void fill(ServerPlayer p, boolean enabled) {
        var bag = p.getInventory();
        check(bag.selected == 0 && p.getMainHandItem().isEmpty(), "Reserve the active slot");
        for (int i = 1; i < 36; i++) {
            var stack = bag.getItem(i);
            if (enabled && stack.isEmpty()) bag.setItem(i, new ItemStack(Items.DIRT, 64));
            if (!enabled && stack.is(Items.DIRT)) bag.setItem(i, ItemStack.EMPTY);
        }
        int available = (int)bag.items.stream().filter(ItemStack::isEmpty).count();
        check(enabled ? available == 1 && plain(p, item(CRYSTAL)) == 0 : available > 1, "Wrong empty-slot count");
        System.out.println("TRAY_CAPACITY full=" + enabled + " empty=" + available + " selected=" + bag.selected);
        p.inventoryMenu.broadcastChanges();
    }

    static void ripe(ServerPlayer p, BlockPos pos, Direction side) {
        var current = p.serverLevel().getBlockState(pos);
        check(current.getBlock() instanceof SpringCrystalTray, "Need an existing tray");
        BlockState fixture = current.getBlock().defaultBlockState().setValue(SpringCrystalTray.AGE, 3)
                .setValue(SpringCrystalTray.FACING, side);
        p.serverLevel().setBlockAndUpdate(pos, fixture);
        System.out.println("TRAY_FIXTURE x=" + pos.getX() + " facing=" + side);
    }

    static long ticket(ServerPlayer p, String point, BlockPos pos) {
        var level = p.serverLevel();
        if (!(level.getChunkAt(pos).getBlockTicks() instanceof LevelChunkTicks<Block> ticks))
            throw new AssertionError("Unreadable tick queue");
        long[] queue = ticks.getAll().filter(t -> t.type() instanceof SpringCrystalTray && t.pos().equals(pos))
                .mapToLong(t -> t.triggerTick()).sorted().toArray();
        check(queue.length == 1, "Wrong scheduled tick count " + point + " " + queue.length);
        long now = level.getGameTime();
        long deadline = now + remaining(level, pos);
        System.out.println("TRAY_PLAN point=" + point + " x=" + pos.getX() + " tick=" + now + " due=" + queue[0]
                + " deadline=" + deadline + " covered=" + !level.isEmptyBlock(pos.above()));
        return deadline;
    }
}
