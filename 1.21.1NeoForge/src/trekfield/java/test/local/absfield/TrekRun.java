package test.local.absfield;

import static test.local.absfield.TrekChecks.*;
import static test.local.absfield.TrekField.check;

import java.util.ArrayDeque;
import java.util.function.BooleanSupplier;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Drive real mark, lens, harvest and report actions on explicitly controlled high platforms. */
final class TrekRun {
    private static final BlockPos MIN = CAMP.east(24), MAX = CAMP.east(96);
    private static final BlockPos SLOPE = CAMP.offset(16, 16, 8), RIDGE = CAMP.offset(64, 64, 32);
    private static final BlockPos PEER = SLOPE.offset(3, 4, 0);
    private record Step(String label, int delay, BooleanSupplier run) {}
    private final ArrayDeque<Step> steps = new ArrayDeque<>();
    private final ServerPlayer player;
    private long due, deadline;
    private Dig digging;
    private String shot;

    TrekRun(ServerPlayer player, boolean reopen) {
        this.player = player;
        check(CAMP.distSqr(SLOPE) == 24 * 24 && CAMP.distSqr(RIDGE) == 96 * 96
                && PEER.distSqr(SLOPE) == 25, "Fixture geometry");
        check(player.level().dimension() == Level.OVERWORLD && goals(player) == 0 && quests(player, false),
                "Unexpected initial credit or dimension");
        System.out.println("TREK_OWNER " + player.getUUID());
        if (reopen) finishTrips();
        else prepareTrips();
        until("personal and FTB", 10, () -> goals(player) == (reopen ? 7 : 0) && quests(player, reopen));
        run("save", 0, () -> {
            player.server.saveEverything(true, true, true);
            System.out.println("TREK_PASS reopen=" + reopen + " personal=" + goals(player) + " ftb=" + (reopen ? 3 : 0));
            shot = "end";
        });
        deadline = clock(player) + 240;
    }

    private void run(String label, int delay, Runnable action) {
        until(label, delay, () -> { action.run(); return true; });
    }

    private void until(String label, int delay, BooleanSupplier action) {
        steps.addLast(new Step(label, delay, action));
    }

    String tick() {
        check(player.isAlive() && player.gameMode.getGameModeForPlayer() == GameType.SURVIVAL
                && player.server.getPlayerList().getPlayer(player.getUUID()) == player, "Lost survival player");
        long now = clock(player);
        if (now < due) return null;
        var task = steps.getFirst();
        check(now <= deadline, "Step timeout " + task.label + " at " + player.position());
        shot = null;
        if (!task.run.getAsBoolean()) return null;
        steps.removeFirst();
        due = now + task.delay;
        deadline = due + 260;
        return shot;
    }

    private void photo(String name) {
        run("image " + name, 4, () -> shot = name);
    }

    private void travel(ResourceKey<Level> dimension, BlockPos at, float yaw, float pitch) {
        run("position " + at, 8, () -> move(player, player.server.getLevel(dimension), at, yaw, pitch));
        until("ground " + at, 1, () -> player.level().dimension() == dimension && player.onGround()
                && player.distanceToSqr(Vec3.atBottomCenterOf(at)) < 1.0E-5);
    }

    private void camp(ResourceKey<Level> dimension, BlockPos at) {
        travel(dimension, at, 0, -20);
    }

    private void markHere(boolean explore) {
        run("wayfinder mark", 16, () -> mark(player, explore));
    }

    private void handIn(String name, int mask) {
        run("report " + name, 16, () -> report(player, name, mask));
    }

    private void reportAtHome(String name, int mask) {
        camp(Level.OVERWORLD, CAMP);
        handIn(name, mask);
    }

    private void row(String district, BlockPos home, BlockPos echo, BlockPos sample) {
        run("check " + district, 0, () -> {
            var data = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG)
                    .getCompound("absmod:survey_treks");
            check(data.contains(district, Tag.TAG_COMPOUND) == (home != null), "Wrong active trip " + data);
            var note = data.getCompound(district);
            String[] names = {"home", "echo", "sample"};
            BlockPos[] expected = {home, echo, sample};
            for (int i = 0; i < names.length; i++) {
                var spot = expected[i];
                check(spot == null ? !note.contains(names[i]) : note.contains(names[i], Tag.TAG_LONG)
                        && note.getLong(names[i]) == spot.asLong(), "Unexpected " + district + " " + names[i] + " " + note);
            }
            System.out.println("TREK_ROW " + district + " stage=" + (home == null ? 0 : echo == null ? 1 : sample == null ? 2 : 3));
        });
    }

    private void abandoned(String district) {
        row(district, null, null, null);
    }

    private void clear(BlockPos pos, String ore) {
        run("clear staged signal", 1, () -> {
            check(player.level().getBlockState(pos).getBlock().asItem() == item(ore), "Changed beacon " + pos);
            check(player.level().removeBlock(pos, false), "Cannot clear controlled beacon");
        });
    }

    private void scan(ResourceKey<Level> dimension, BlockPos ore, String type, boolean east) {
        var viewer = east ? ore.east(2) : ore.west(2);
        travel(dimension, viewer, east ? 90 : -90, 12);
        run("specimen " + type, 5, () -> {
            stow(player);
            hold(player, item(LENS));
            sample(player, ore, type, false);
        });
        readSignal(ore, type);
    }

    private void readSignal(BlockPos pos, String type) {
        until("signal " + type, 12, () -> {
            long ready = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getLong("absmod:vein_lens_ready");
            if (ready > clock(player)) return false;
            hold(player, item(LENS));
            use(player, false);
            check(player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG)
                    .getLong("absmod:vein_lens_ready") > clock(player), "No lens request");
            System.out.println("TREK_SCAN " + type + " distance2=" + (long) CAMP.distSqr(pos)
                    + " player2=" + (long) CAMP.distSqr(player.blockPosition()));
            return true;
        });
    }

    private void mine(ResourceKey<Level> dimension, BlockPos at, String type, boolean placed, boolean silk) {
        travel(dimension, at.south(2), 180, 29);
        run("sample " + type, 6, () -> sample(player, at, type, placed));
        run("start mining " + type, 1, () -> digging = start(player, at, type, placed, silk));
        until("collect " + type, 7, () -> finish(player, digging));
    }

    private void breakOpal(BlockPos target) {
        mine(Level.OVERWORLD, target, DAWN, false, false);
    }

    private void snapshot() {
        row("opal", CAMP, SLOPE, null);
        row("silver", CAMP, MAX, MAX);
        row("tide", CAMP, null, null);
        run("three separate states", 0, () -> {
            check(player.getInventory().countItem(item("raw_ember_silver")) == 0, "Silver not kept in locker");
            System.out.println("TREK_SNAPSHOT opal=2 silver=3 tide=1");
        });
    }


    private void prepareTrips() {
        run("survival kit", 0, () -> seed(player));
        camp(Level.OVERWORLD, CAMP);
        markHere(false);
        scan(Level.OVERWORLD, MIN, DAWN, false);
        breakOpal(MIN);
        abandoned("opal");
        reportAtHome("ORDINARY", 0);

        markHere(true);
        row("opal", CAMP, null, null);
        breakOpal(MIN);
        reportAtHome("NO_SCAN", 0);
        for (boolean near : new boolean[] {true, false}) {
            var ore = CAMP.east(near ? 23 : 97);
            scan(Level.OVERWORLD, ore, DAWN, near);
            breakOpal(near ? MIN : MAX);
            row("opal", CAMP, null, null);
            clear(ore, DAWN);
            reportAtHome(near ? "SIGNAL_23" : "SIGNAL_97", 0);
        }

        scan(Level.OVERWORLD, MIN, DAWN, false);
        row("opal", CAMP, MIN, null);
        breakOpal(CAMP.east(23));
        reportAtHome("MINE_23", 0);
        breakOpal(CAMP.east(30));
        reportAtHome("OFFSET_6", 0);
        mine(Level.OVERWORLD, CAMP.east(25), OTHER, false, false);
        reportAtHome("OTHER", 0);
        mine(Level.OVERWORLD, CAMP.east(25), DAWN, true, false);
        row("opal", CAMP, MIN, null);
        reportAtHome("PLACED", 0);
        breakOpal(CAMP.east(25));
        row("opal", CAMP, MIN, CAMP.east(25));
        clear(MIN, DAWN);
        camp(Level.OVERWORLD, CAMP.east(8));
        markHere(false);
        abandoned("opal");
        handIn("MOVED", 0);

        // Auto should find cherry first. Explicit opal mode must find the second, farther sample.
        camp(Level.OVERWORLD, CAMP);
        markHere(true);
        travel(Level.OVERWORLD, SLOPE.west(2), -90, 12);
        run("controlled pair", 5, () -> {
            stow(player);
            hold(player, item(LENS));
            sample(player, SLOPE, DAWN, false);
            sample(player, SLOPE.west(), OTHER, false);
        });
        readSignal(SLOPE.west(), OTHER);
        row("opal", CAMP, null, null);
        for (int i = 0; i < 3; i++) run("select ore", 8, () -> use(player, true));
        readSignal(SLOPE, DAWN);
        row("opal", CAMP, SLOPE, null);
        photo("survey");

        camp(Level.NETHER, CAMP);
        markHere(true);
        scan(Level.NETHER, MAX, SILVER, true);
        mine(Level.NETHER, CAMP.east(97), SILVER, false, false);
        row("silver", CAMP, MAX, null);
        camp(Level.NETHER, CAMP);
        handIn("MINE_97", 0);
        mine(Level.NETHER, MAX, SILVER, false, false);
        row("silver", CAMP, MAX, MAX);
        camp(Level.NETHER, CAMP);
        run("store raw silver", 8, () -> locker(player, true));
        handIn("MISSING", 0);
        photo("missing");
        camp(Level.END, CAMP);
        markHere(true);
        camp(Level.OVERWORLD, CAMP);
        snapshot();
    }

    private void finishTrips() {
        snapshot();
        camp(Level.OVERWORLD, CAMP);
        markHere(true);
        row("opal", CAMP, SLOPE, null);
        mine(Level.OVERWORLD, PEER, DEEP, false, false);
        row("opal", CAMP, SLOPE, PEER);
        camp(Level.OVERWORLD, CAMP.east(4));
        handIn("OUTSIDE", 0);
        camp(Level.OVERWORLD, CAMP.east(3));
        handIn("OPAL", 1);
        abandoned("opal");
        photo("opal");

        camp(Level.NETHER, CAMP);
        handIn("REOPEN_MISSING", 1);
        run("retrieve silver directly to offhand", 5, () -> locker(player, false));
        handIn("SILVER", 3);
        abandoned("silver");
        photo("silver");
        run("store spare silver", 2, () -> stow(player));

        scan(Level.END, RIDGE, TIDE, true);
        mine(Level.END, RIDGE, TIDE, false, true);
        camp(Level.END, CAMP);
        handIn("TIDE", 7);
        abandoned("tide");
        photo("tide");
        markHere(true);
        scan(Level.END, MIN, TIDE, false);
        mine(Level.END, MIN, TIDE, false, false);
        row("tide", CAMP, MIN, MIN);
        camp(Level.END, CAMP);
        handIn("REPEAT", 7);
        abandoned("tide");
        photo("repeat");
    }
}
