package test.local.absfield;

import static test.local.absfield.Journey.POOL;
import static test.local.absfield.SupplyGather.check;

import com.abyssredemption.absmod.block.BlossomSpringBlock;
import com.abyssredemption.absmod.garden.SpringCrystalTray;
import java.util.List;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.stats.Stats;
import net.minecraft.world.Difficulty;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Extend the old spring from its east side using the retained bucket and planks. */
final class ThirdShore {
    private static final UUID ORIGINAL = UUID.fromString("5a3d361f-ec26-4c61-bc99-74fe3a622687");
    private static final BlockPos SEA = new BlockPos(-389, 62, 1463);
    private static final BlockPos SAND = SEA.east().above();
    private static final BlockPos SOUTH = POOL.south().above();
    private static final BlockPos EAST = POOL.east();
    private static final BlockPos POST = POOL.east(2);
    private static final List<BlockPos> SIDES = List.of(EAST.north(), POST, EAST.south());
    private static final Item WOOD = Items.CHERRY_PLANKS;
    private static final Item SHARD = Items.AMETHYST_SHARD;

    private record Input(String step, BlockPos target, Vec3 aim, Item hand, boolean mine) {}

    private static volatile Input pending;
    private static boolean held;
    private final Journey j;
    private final Company keeper;
    private final int wood, shards, mined, xp;
    private final long revision;
    private long deadline;

    ThirdShore(Journey journey) {
        j = journey;
        keeper = new Company(j);
        wood = j.hands.count(WOOD);
        shards = j.hands.count(SHARD);
        mined = breaks();
        xp = j.p.totalExperience;
        revision = keeper.soul().revision();
        check(j.level == j.p.server.overworld() && j.level.getDifficulty() == Difficulty.PEACEFUL
                && j.p.gameMode.getGameModeForPlayer() == GameType.SURVIVAL && j.level.getSeed() == 18744L
                && j.level.getDayTime() == j.now, "Use the isolated second-stage journey");
        check(wood >= 3 && shards == 0 && bucket(false) && j.p.getOffhandItem().isEmpty()
                && j.p.getInventory().items.stream().filter(s -> s.isEmpty()).count() >= 2,
                "Expected three spare cherry planks, the empty bucket, an empty offhand and room for shards");
        check(keeper.soul().soulId().equals(ORIGINAL) && j.hands.count(Journey.item("meow_blade_stage_2")) == 1,
                "Missing the original second-stage blade");
        keeper.identity(false, 2, 10);
    }

    /** Track a fresh ray and the actual crosshair. Release attack as soon as the client predicts the break. */
    static void control(Minecraft mc) {
        var input = pending;
        if (input == null && !held) return;
        var p = mc.player;
        if (held && (input == null || mc.level == null || !mc.level.getBlockState(EAST).is(Blocks.CHERRY_PLANKS))) {
            mc.options.keyAttack.setDown(false);
            held = false;
            pending = null;
            return;
        }
        check(p != null && mc.level != null && mc.screen == null, "Lost shore client");
        boolean empty = input.hand() == Items.AIR;
        boolean ready = (empty ? p.getMainHandItem().isEmpty() : p.getMainHandItem().is(input.hand()))
                && p.getOffhandItem().isEmpty() && !p.isShiftKeyDown();
        var delta = input.aim().subtract(p.getEyePosition());
        p.setYRot((float) Math.toDegrees(Math.atan2(-delta.x, delta.z)));
        p.setXRot((float) -Math.toDegrees(Math.atan2(delta.y, delta.horizontalDistance())));
        boolean scoop = input.hand() == Items.BUCKET;
        boolean aimed = hit(p.pick(p.blockInteractionRange(), 1, scoop), input.target())
                && (scoop ? mc.hitResult != null && mc.hitResult.getType() != HitResult.Type.ENTITY
                        : hit(mc.hitResult, input.target()));
        if (!ready || !aimed) {
            if (held) {
                mc.options.keyAttack.setDown(false);
                held = false;
                throw new IllegalStateException("Lost the dividing plank while mining");
            }
            return;
        }
        if (held) return;
        if (input.mine()) {
            check(input.target().equals(EAST) && empty && mc.level.getBlockState(EAST).is(Blocks.CHERRY_PLANKS),
                    "Refusing to dig outside the divider");
            if (!mc.mouseHandler.isMouseGrabbed()) {
                mc.mouseHandler.grabMouse();
                return;
            }
            KeyMapping.click(mc.options.keyAttack.getKey());
            mc.options.keyAttack.setDown(true);
            held = true;
        } else {
            KeyMapping.click(mc.options.keyUse.getKey());
            pending = null;
        }
        System.out.println("SHORE_KEY step=" + input.step() + " key=" + (input.mine() ? "attack" : "use")
                + " block=" + input.target().toShortString() + " face=up item=" + input.hand());
    }

    private static boolean hit(HitResult ray, BlockPos target) {
        return ray instanceof BlockHitResult block && ray.getType() == HitResult.Type.BLOCK
                && block.getBlockPos().equals(target) && block.getDirection() == Direction.UP;
    }

    private boolean bucket(boolean full) {
        return j.hands.count(Items.BUCKET) == (full ? 0 : 1) && j.hands.count(Items.WATER_BUCKET) == (full ? 1 : 0);
    }

    private boolean source(BlockPos pos) {
        return j.level.getBlockState(pos).is(Blocks.WATER) && j.level.getFluidState(pos).isSource();
    }

    private int breaks() {
        return j.p.getStats().getValue(Stats.BLOCK_MINED.get(Blocks.CHERRY_PLANKS));
    }

    private void log(String step) {
        check(source(POOL) && j.level.getBlockState(POOL.below()).getBlock() instanceof BlossomSpringBlock
                && j.level.getBlockState(POOL.north()).is(Blocks.CHERRY_PLANKS)
                && j.level.getBlockState(POOL.west()).is(Blocks.CHERRY_PLANKS)
                && j.level.getBlockState(POOL.south()).is(Blocks.CHERRY_PLANKS)
                && j.level.getBlockState(EAST.below()).is(Blocks.DIRT), "Spring foundation changed at " + step);
        System.out.println("THIRD_SHORE step=" + step + " tick=" + j.now + " day=" + j.level.getDayTime()
                + " wood=" + j.hands.count(WOOD) + " mined=" + (breaks() - mined)
                + " bucket=" + j.hands.count(Items.BUCKET) + " filled=" + j.hands.count(Items.WATER_BUCKET)
                + " center=" + source(POOL) + " east=" + source(EAST)
                + " northTray=" + j.age(j.lowTray) + " westTray=" + j.age(j.highTray)
                + " shards=" + j.hands.count(SHARD) + " feet=" + j.p.blockPosition().toShortString());
        j.mark("shore-" + step);
    }

    private void waitFor(String step, BooleanSupplier accepted) {
        j.action(() -> deadline = j.now + 170);
        j.steps.add(() -> {
            check(j.now < deadline, "Shore timeout at " + step + " pending=" + pending
                    + " block=" + j.level.getBlockState(EAST) + " inventory=" + j.p.getInventory().items);
            if (pending != null || !accepted.getAsBoolean()) return false;
            log(step);
            j.until = j.now + 6;
            return true;
        });
    }

    private void click(String name, BlockPos target, double height, Item hand, boolean mine, BooleanSupplier accepted) {
        j.action(() -> {
            check(pending == null && j.p.canInteractWithBlock(target, 0), "Unreachable " + name);
            j.hands.select(hand);
            j.until = j.now + 5;
        });
        j.action(() -> pending = new Input(name, target, Vec3.atBottomCenterOf(target).add(0, height, 0), hand, mine));
        waitFor(name, accepted);
    }

    private void visit(BlockPos feet, Vec3 aim) {
        j.action(() -> {
            check(SupplySpot.dry(j.level, feet), "Obstructed bank " + feet);
            j.hands.travel(feet, aim);
            j.until = j.now + 12;
        });
    }

    private void inspectedTrays() {
        for (var pos : List.of(j.lowTray, j.highTray)) {
            var state = j.level.getBlockState(pos);
            check(j.age(pos) == 3 && !state.getValue(SpringCrystalTray.TINTED)
                    && state.getValue(SpringCrystalTray.NOTES) == 0 && SpringCrystalTray.yieldCount(state) == 4
                    && j.level.isEmptyBlock(pos.above()), "Expected the untouched mature tray at " + pos);
        }
    }

    private void verifyPool() {
        for (var side : SIDES) check(j.level.getBlockState(side).is(Blocks.CHERRY_PLANKS), "Lost bank " + side);
        check(source(EAST) && source(POOL) && POOL.equals(BlossomSpringBlock.springFor(j.level, POOL, EAST))
                && SupplySpot.dry(j.level, POST.above()) && j.level.isEmptyBlock(EAST.above())
                && j.level.isEmptyBlock(EAST.above(2)) && j.level.isEmptyBlock(POOL.above())
                && j.level.isEmptyBlock(POOL.above(2)), "Second spring seat unavailable");
        check(j.hands.count(WOOD) == wood - 2 && breaks() == mined + 1 && bucket(false), "Wrong pool cost");
    }

    void schedule() {
        visit(SOUTH, Vec3.atCenterOf(POOL));
        j.action(() -> {
            inspectedTrays();
            check(j.level.getBlockState(EAST).is(Blocks.CHERRY_PLANKS), "Divider missing");
            for (var side : SIDES) {
                check(j.level.isEmptyBlock(side) && j.level.isEmptyBlock(side.above())
                        && j.level.isEmptyBlock(side.above(2)) && j.level.getBlockState(side.below()).is(Blocks.GRASS_BLOCK),
                        "Unexpected soil or obstacle at " + side);
            }
            log("before");
        });
        j.photo("shore-before");
        visit(SAND, Vec3.atCenterOf(SEA));
        j.action(() -> check(source(SEA) && j.level.getBlockState(SAND.below()).is(Blocks.SAND)
                && j.level.isEmptyBlock(SEA.above()), "Lost the natural coastal source"));
        click("scoop", SEA, .80, Items.BUCKET, false, () -> bucket(true));
        j.photo("shore-bucket");
        visit(EAST.above(), Vec3.atCenterOf(POST));
        for (int i = 0; i < SIDES.size(); i++) {
            var side = SIDES.get(i);
            int remaining = wood - i - 1;
            click("bank-" + (i + 1), side.below(), .995, WOOD, false,
                    () -> j.level.getBlockState(side).is(Blocks.CHERRY_PLANKS) && j.hands.count(WOOD) == remaining);
        }
        visit(SOUTH, Vec3.atCenterOf(EAST));
        j.photo("shore-enclosed");
        j.action(() -> {
            for (var pos : SIDES) check(j.level.getBlockState(pos).is(Blocks.CHERRY_PLANKS), "Incomplete enclosure");
            check(j.level.getBlockState(EAST).is(Blocks.CHERRY_PLANKS) && bucket(true), "Missing plank or water");
        });
        click("divider", EAST, .995, Items.AIR, true, () -> breaks() == mined + 1
                && j.level.getBlockState(EAST).is(Blocks.WATER) && !source(EAST));
        j.action(() -> {
            if (j.hands.count(WOOD) == wood - 3) j.hands.travel(EAST, Vec3.atCenterOf(POOL));
        });
        waitFor("recover", () -> j.hands.count(WOOD) == wood - 2);
        visit(EAST.south().above(), Vec3.atCenterOf(EAST));
        click("fill", EAST.below(), .995, Items.WATER_BUCKET, false, () -> bucket(false) && source(EAST));
        visit(SOUTH, Vec3.atCenterOf(POOL).add(.5, .35, 0));
        j.photo("shore-extended");
        j.action(() -> {
            verifyPool();
            inspectedTrays();
        });
        click("harvest-north", j.lowTray, .3125, Items.AIR, false,
                () -> j.age(j.lowTray) == 0 && j.hands.count(SHARD) == shards + 4);
        click("harvest-west", j.highTray, .3125, Items.AIR, false,
                () -> j.age(j.highTray) == 0 && j.hands.count(SHARD) == shards + 8);
        j.action(() -> j.hands.select(SHARD));
        j.photo("shore-eight");
        click("plant-north", j.lowTray, .3125, SHARD, false,
                () -> j.age(j.lowTray) == 1 && j.hands.count(SHARD) == shards + 7);
        click("plant-west", j.highTray, .3125, SHARD, false,
                () -> j.age(j.highTray) == 1 && j.hands.count(SHARD) == shards + 6);
        visit(SOUTH, Vec3.atCenterOf(POOL).add(0, .55, 0));
        j.photo("shore-replanted");
        j.action(() -> {
            verifyPool();
            keeper.identity(false, 2, 10);
            check(j.p.blockPosition().equals(SOUTH) && keeper.soul().revision() == revision && j.p.totalExperience == xp
                    && j.level.getDayTime() == j.now && j.age(j.lowTray) == 1 && j.age(j.highTray) == 1
                    && j.hands.count(SHARD) == shards + 6, "Invalid coastal handoff");
            log("complete");
        });
    }
}
