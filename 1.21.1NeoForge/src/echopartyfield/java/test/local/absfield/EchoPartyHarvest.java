package test.local.absfield;

import static test.local.absfield.EchoPartyTrial.*;

import com.abyssredemption.absmod.block.BlossomSpringBlock;
import java.util.Set;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/** Stage a mature tray on a valid warm bank. Only watch real use events and the resulting inventory changes. */
final class EchoPartyHarvest {
    private final int[] first = new int[2], clicks = new int[2], before = new int[2];
    private ServerPlayer a, b;
    private Step step;
    private int ready;

    private static BlockState value(BlockState state, String property, String value) {
        var key = state.getBlock().getStateDefinition().getProperty(property);
        check(key != null, "Missing tray property " + property);
        return set(state, key, value);
    }

    private static <T extends Comparable<T>> BlockState set(BlockState s,
            net.minecraft.world.level.block.state.properties.Property<T> key, String value) {
        return s.setValue(key, key.getValue(value).orElseThrow());
    }

    private int amount(ServerPlayer p) {
        return p.getInventory().countItem(step == Step.PLAIN ? Items.AMETHYST_SHARD : item("cherry_crystal"));
    }

    void prepare(Step stage, ServerPlayer alpha, ServerPlayer beta) {
        a = alpha;
        b = beta;
        step = stage;
        ready = 0;
        var world = a.server.overworld();
        var water = TRAY.below().east();
        var empty = block("spring_crystal_tray").defaultBlockState();
        if (step == Step.PINK && MODE.equals("relay")) {
            var crop = world.getBlockState(TRAY);
            check(crop.is(empty.getBlock()) && crop.getValue(BlockStateProperties.AGE_3) == 3
                    && EchoPartyGarden.tinted(crop) && EchoPartyGarden.notes(crop) == 3, "Missing tended crop");
        } else {
            world.setBlockAndUpdate(water.below(), block("blossom_spring_stone").defaultBlockState());
            world.setBlockAndUpdate(water, Blocks.WATER.defaultBlockState());
            if (step == Step.PINK) check(world.getBlockState(TRAY) == empty, "Previous tray was replanted");
            var mature = empty.setValue(BlockStateProperties.AGE_3, 3);
            if (step == Step.PINK) mature = value(value(mature, "tinted", "true"), "notes", "3");
            world.setBlockAndUpdate(TRAY, mature);
        }
        check(world.getBlockEntity(TRAY) != null && world.isEmptyBlock(TRAY.above())
                && water.equals(BlossomSpringBlock.springFor(world, water, water)), "Not a warm bank");
        for (int i = 0; i < 2; i++) {
            var p = i == 0 ? a : b;
            first[i] = -1;
            clicks[i] = 0;
            before[i] = amount(p);
            check(before[i] == 0 && p.getMainHandItem().isEmpty() && p.getOffhandItem().isEmpty(), "Busy hands");
            p.teleportTo(world, .5, 90.125, i == 0 ? 2.9 : -1.9, Set.of(), i == 0 ? 180 : 0, 30);
            p.inventoryMenu.broadcastFullState();
        }
    }

    void click(PlayerInteractEvent.RightClickBlock event) {
        if (step == null || event.getHand() != InteractionHand.MAIN_HAND || !event.getPos().equals(TRAY)) return;
        var p = event.getEntity();
        check((p == a || p == b) && p.getMainHandItem().isEmpty() && !p.isShiftKeyDown(), "Replanted with a reward");
        int index = p == a ? 0 : 1;
        int tick = a.server.getTickCount();
        if (clicks[index]++ == 0) first[index] = tick;
        int age = p.level().getBlockState(TRAY).getValue(BlockStateProperties.AGE_3);
        if (age == 3) ready++;
        System.out.println("PAIR_USE step=" + step + " player=" + p.getScoreboardName() + " tick=" + tick
                + " age=" + age + " empty=true");
    }

    int verify() {
        var world = a.server.overworld();
        int alpha = amount(a) - before[0], beta = amount(b) - before[1], gap = Math.abs(first[0] - first[1]);
        int crop = step == Step.PLAIN ? 4 : 2;
        check(ready == 1 && gap <= 3 && clicks[0] >= 4 && clicks[1] >= 4 && a.getMainHandItem().isEmpty()
                && b.getMainHandItem().isEmpty() && (alpha == crop && beta == 0 || alpha == 0 && beta == crop)
                && world.getBlockState(TRAY) == block("spring_crystal_tray").defaultBlockState()
                && world.getEntitiesOfClass(ItemEntity.class, new AABB(TRAY).inflate(6)).isEmpty(),
                "Harvest result " + alpha + "/" + beta + " taps=" + clicks[0] + "/" + clicks[1] + " gap=" + gap);
        System.out.println("PAIR_CROP step=" + step + " alpha=" + alpha + " beta=" + beta + " gap=" + gap
                + " usesA=" + clicks[0] + " usesB=" + clicks[1] + " replanted=false drops=0");
        step = null;
        return alpha == crop ? 0 : 1;
    }
}
