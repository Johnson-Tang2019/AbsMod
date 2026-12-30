package test.local.absfield;

import static test.local.absfield.OrchardJournalField.check;

import com.abyssredemption.absmod.block.HangingCherriesBlock;
import com.abyssredemption.absmod.cat.CatJournalMenu;
import com.abyssredemption.absmod.cat.OrchardJournal;
import com.abyssredemption.absmod.garden.OrchardSeason;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.ListTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;

/** Only the world and supplies are fixtures. The owner earns all six marks by using items. */
final class OrchardPlot {
    static final BlockPos SOURCE = new BlockPos(7, 101, 10);
    static final BlockPos TARGET = new BlockPos(9, 101, 10);
    static final String[] KEYS = {"gather", "pair", "pick", "cordial", "tart", "spring"};
    private static final InteractionHand MAIN = InteractionHand.MAIN_HAND;
    private static final InteractionHand OFF = InteractionHand.OFF_HAND;
    private ListTag inventory;
    private ItemStack held, cherries;

    enum Moment {
        EMPTY(0, false), FIRST(7, true), SIP(47, false), SECOND(47, true), FULL(63, false), NORMAL(63, false);
        final int mask;
        final boolean active;

        Moment(int mask, boolean active) {
            this.mask = mask;
            this.active = active;
        }
    }

    static Item item(String key) {
        return BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse("absmod:" + key)).orElseThrow();
    }

    private static void marks(ServerPlayer player, int mask) {
        for (int i = 0; i < KEYS.length; i++) {
            var id = ResourceLocation.parse("absmod:progression/orchard/" + KEYS[i]);
            var definition = player.server.getAdvancements().get(id);
            check(definition != null && player.getAdvancements().getOrStartProgress(definition).isDone()
                    == ((mask & 1 << i) != 0), "Unexpected advancement " + id);
        }
    }

    void setup(ServerPlayer p) {
        check(p.gameMode.getGameModeForPlayer() == GameType.SURVIVAL && !p.isShiftKeyDown(), "Wrong player mode");
        marks(p, 0);
        var level = p.serverLevel();
        for (int x = 4; x <= 12; ++x) for (int z = 4; z <= 12; ++z) {
            level.setBlockAndUpdate(new BlockPos(x, 100, z), Blocks.CHERRY_PLANKS.defaultBlockState());
        }
        var water = new BlockPos(8, 100, 8);
        var stone = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse("absmod:blossom_spring_stone")).orElseThrow();
        level.setBlockAndUpdate(water.below(), stone.defaultBlockState());
        level.setBlockAndUpdate(water, Blocks.WATER.defaultBlockState());
        var fruit = BuiltInRegistries.BLOCK.getOptional(ResourceLocation.parse("absmod:hanging_cherries")).orElseThrow();
        for (var pos : new BlockPos[]{SOURCE, TARGET}) {
            level.setBlockAndUpdate(pos.above(), Blocks.CHERRY_LEAVES.defaultBlockState().setValue(LeavesBlock.PERSISTENT, true));
            level.setBlockAndUpdate(pos, fruit.defaultBlockState());
        }
        p.teleportTo(8.5, 100, 8.5);
        p.getFoodData().setFoodLevel(12);
        var bag = p.getInventory();
        bag.clearContent();
        held = new ItemStack(item("field_guide"));
        cherries = new ItemStack(item("dew_cherries"));
        p.setItemInHand(MAIN, held);
        check(!OrchardJournal.matches(p, MAIN), "Empty offhand accepted");
        p.setItemInHand(OFF, cherries);
        check(OrchardJournal.matches(p, MAIN) && !OrchardJournal.matches(p, OFF), "Wrong trigger hand");
        p.setShiftKeyDown(true);
        check(!OrchardJournal.matches(p, MAIN), "Crouching accepted");
        p.setShiftKeyDown(false);
        bag.setItem(1, new ItemStack(Items.BRUSH));
        bag.setItem(2, new ItemStack(Items.BONE_MEAL, 4));
        bag.setItem(4, new ItemStack(item("dew_cherry_cordial")));
        bag.setItem(5, new ItemStack(item("cherry_tart")));
        p.inventoryMenu.broadcastChanges();
    }

    void garden(ServerPlayer p, int step, boolean repeat) {
        var state = p.serverLevel().getBlockState(TARGET);
        int stage = new int[] {0, 1, 2, 3, 0}[step];
        int mask = repeat ? 47 : step == 0 ? 1 : step == 4 ? 7 : 3;
        marks(p, mask);
        var brush = p.getInventory().getItem(1);
        int wear = (repeat ? 1 : 0) + (step == 0 ? 0 : 1);
        int meal = (repeat ? 2 : 4) - Math.max(0, Math.min(2, step - 1));
        check(p.getMainHandItem() != held && !OrchardJournal.matches(p, MAIN)
                && state.getValue(HangingCherriesBlock.AGE) == stage
                && state.getValue(HangingCherriesBlock.POLLINATED) == (step > 0 && step < 4)
                && brush.is(Items.BRUSH) && brush.getDamageValue() == wear
                && p.getInventory().countItem(Items.BONE_MEAL) == meal
                && (OrchardSeason.secondsLeft(p) > 0) == (step == 4), "Wrong garden result " + step);
        System.out.println("PLOT_STEP pass=" + (repeat ? 2 : 1) + " step=" + step + " mask=" + mask + " age=" + stage
                + " wear=" + wear + " meal=" + meal + " tick=" + p.level().getGameTime());
    }

    int sample(ServerPlayer p, Moment moment, boolean opening) {
        marks(p, moment.mask);
        check(p.getMainHandItem() == held && p.getOffhandItem() == cherries && cherries.is(item("dew_cherries"))
                && !cherries.isEmpty() && p.isInWater(), "Items or pool changed");
        var current = p.getInventory().save(new ListTag());
        if (opening) inventory = current;
        check(current.equals(inventory), "Journal modified inventory");
        if (moment.ordinal() >= Moment.SIP.ordinal()) {
            check(p.hasEffect(MobEffects.NIGHT_VISION) && p.hasEffect(MobEffects.DIG_SPEED)
                    && p.getInventory().getItem(4).is(Items.GLASS_BOTTLE), "No spring cordial");
        }
        if (moment.mask == 63)
            check(p.hasEffect(MobEffects.MOVEMENT_SPEED) && p.getInventory().getItem(5).isEmpty(), "No tart");
        int time = OrchardSeason.secondsLeft(p);
        check((time > 0) == moment.active && time <= 300, "Harvest opportunity mismatch");
        return time;
    }

    void moveCherries(ServerPlayer p, int menuId, boolean restore) {
        check(p.containerMenu instanceof CatJournalMenu menu && menu.containerId == menuId
                && !menu.clickMenuButton(p, 5) && !menu.clickMenuButton(p, 11), "Unexpected action");
        if (restore) {
            check(p.getOffhandItem().isEmpty(), "Unexpected replacement");
            p.setItemInHand(OFF, cherries);
        } else {
            check(p.getOffhandItem() == cherries, "Wrong test fruit");
            p.setItemInHand(OFF, ItemStack.EMPTY);
        }
    }
}
