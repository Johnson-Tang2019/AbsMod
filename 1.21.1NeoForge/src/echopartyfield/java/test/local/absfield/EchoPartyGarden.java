package test.local.absfield;

import static test.local.absfield.EchoPartyTrial.*;

import com.abyssredemption.absmod.block.BlossomSpringBlock;
import java.util.List;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/** Observe a single planted crop from payment to maturity and through three brush inputs. */
final class EchoPartyGarden {
    private ServerPlayer a, b;
    private Step step;
    private int clicks, stage;
    private long planted;
    private Direction previous;
    private final ItemStack[] brushes = new ItemStack[2];

    static int notes(BlockState state) {
        Object value = state.getValue(state.getBlock().getStateDefinition().getProperty("notes"));
        return (Integer) value;
    }

    static boolean tinted(BlockState state) {
        Object value = state.getValue(state.getBlock().getStateDefinition().getProperty("tinted"));
        return (Boolean) value;
    }

    void prepare(Step next, ServerPlayer alpha, ServerPlayer beta) {
        step = next;
        a = alpha;
        b = beta;
        clicks = 0;
        var state = a.server.overworld().getBlockState(TRAY);
        if (step == Step.SOW) {
            check(state == block("spring_crystal_tray").defaultBlockState(), "Previous batch was replanted");
            for (var p : List.of(a, b)) {
                var bag = p.getInventory();
                check(bag.getItem(5).isEmpty() && bag.getItem(6).isEmpty() && bag.getItem(7).isEmpty(), "Occupied tools");
                var brush = new ItemStack(Items.BRUSH);
                brushes[p == a ? 0 : 1] = brush;
                bag.setItem(5, brush);
                bag.setItem(6, new ItemStack(p == a ? Items.AMETHYST_SHARD : item("fragrant_cherry_blossom")));
                p.inventoryMenu.broadcastFullState();
            }
        }
        check(state.getValue(BlockStateProperties.AGE_3) == stage, "Unexpected age at " + step);
    }

    void click(PlayerInteractEvent.RightClickBlock event) {
        if (step == null || !event.getPos().equals(TRAY)) return;
        var p = event.getEntity();
        var state = p.level().getBlockState(TRAY);
        var held = p.getMainHandItem();
        check(++clicks == 1 && p.getScoreboardName().equals(step.tender()) && event.getHand() == InteractionHand.MAIN_HAND
                && !p.isShiftKeyDown() && event.getFace() == Direction.UP && held.getCount() == 1, "Unexpected tender");
        var expected = step == Step.SOW ? Items.AMETHYST_SHARD
                : step == Step.TINT ? item("fragrant_cherry_blossom") : Items.BRUSH;
        check(held.is(expected) && p.getInventory().selected == (step.brush() ? 5 : 6), "Wrong material");
        if (step == Step.SOW) planted = p.level().getGameTime();
        previous = state.getValue(BlockStateProperties.HORIZONTAL_FACING);
        var center = TRAY.getCenter();
        var point = event.getHitVec().getLocation().subtract(center);
        var edge = step.brush() ? previous : Direction.UP;
        check(Math.hypot(point.x - .375 * edge.getStepX(), point.z - .375 * edge.getStepZ()) < .025,
                "Unexpected hit point");
        System.out.println("PAIR_TEND step=" + step + " player=" + p.getScoreboardName() + " tick=" + a.server.getTickCount()
                + " world=" + p.level().getGameTime() + " age=" + stage + " pink=" + tinted(state)
                + " notes=" + notes(state) + " edge=" + previous + " damage=" + held.getDamageValue());
    }

    void update() {
        var world = a.server.overworld();
        var water = TRAY.below().east();
        var state = world.getBlockState(TRAY);
        check(state.is(block("spring_crystal_tray")) && world.isEmptyBlock(TRAY.above())
                && water.equals(BlossomSpringBlock.springFor(world, water, water)), "Missing bank, crop or heat");
        int age = state.getValue(BlockStateProperties.AGE_3);
        if (age == stage) return;
        check(age == stage + 1 && (step == Step.SOW && age == 1 || step == Step.RIPE && age >= 2)
                && !tinted(state) && notes(state) == 0, "Interrupted growth");
        stage = age;
        long elapsed = world.getGameTime() - planted;
        check(elapsed >= (age - 1) * 900L && elapsed <= (age - 1) * 900L + 1, "Unexpected age deadline " + elapsed);
        System.out.println("PAIR_GROW age=" + age + " world=" + world.getGameTime() + " elapsed=" + elapsed);
    }

    void verify() {
        var world = a.server.overworld();
        var state = world.getBlockState(TRAY);
        int count = step.brush() ? step.ordinal() - Step.FIRST.ordinal() + 1 : 0;
        boolean pink = step == Step.TINT || step.brush();
        check(clicks == (step == Step.RIPE ? 0 : 1) && stage == (step == Step.SOW ? 1 : 3)
                && notes(state) == count && tinted(state) == pink && (!step.brush()
                || state.getValue(BlockStateProperties.HORIZONTAL_FACING) != previous), "Invalid handoff " + step);
        check(a.getInventory().getItem(6).isEmpty() && b.getInventory().getItem(6).isEmpty() == pink
                && a.getInventory().countItem(Items.AMETHYST_SHARD) + b.getInventory().countItem(Items.AMETHYST_SHARD) == 4
                && b.getInventory().countItem(item("fragrant_cherry_blossom")) == (pink ? 0 : 1)
                && world.getEntitiesOfClass(ItemEntity.class, new AABB(TRAY).inflate(6)).isEmpty(), "Payment or drops");
        for (var p : List.of(a, b)) {
            check(p.getMainHandItem().isEmpty() && p.getOffhandItem().isEmpty()
                    && p.getInventory().getItem(5) == brushes[p == a ? 0 : 1], "Wrong tool");
        }
        int wearA = brushes[0].getDamageValue(), wearB = brushes[1].getDamageValue();
        check(wearA == (count == 3 ? 1 : 0) && wearB == Math.min(2, count), "Wrong brush paid");
        System.out.println("PAIR_GARDEN step=" + step + " age=" + stage + " pink=" + pink + " notes=" + count
                + " edge=" + state.getValue(BlockStateProperties.HORIZONTAL_FACING) + " wearA=" + wearA
                + " wearB=" + wearB + " crystals=4 flowers=" + (pink ? 0 : 1) + " drops=0");
        step = null;
    }
}
