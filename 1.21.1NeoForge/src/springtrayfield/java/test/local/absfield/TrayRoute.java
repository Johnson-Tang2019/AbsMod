package test.local.absfield;

import static test.local.absfield.SpringTrayField.check;
import static test.local.absfield.SpringTrayField.server;
import static test.local.absfield.TrayShore.*;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;

/** Twin natural crops are followed by a cold restart and a separate set of controlled edge cases. */
final class TrayRoute {
    private final SpringTrayField run;
    private final TrayShore shore;
    private final TrayInputs input;
    private long original, shield, replacement;

    TrayRoute(SpringTrayField run, TrayShore shore) {
        this.run = run;
        this.shore = shore;
        this.input = new TrayInputs(run);
    }

    void schedule(String mode) {
        run.inspect("site", 2, p -> shore.setup(p, mode));
        run.step("allow scene to settle", 35, mc -> check(mc.player.onGround(), "Not standing"));
        if (mode.equals("resume")) {
            resume();
            return;
        }
        input.craft();
        if (mode.equals("edges")) edges();
        else if (mode.equals("replant") || mode.equals("unload")) replant(mode.equals("unload"));
        else grow();
    }

    private void state(String step, BlockPos pos, int age, boolean tinted, int notes, int credits) {
        run.inspect(step, 5, p -> inspect(p, step, pos, age, tinted, notes, credits));
    }

    private void tap(BlockPos pos, int slot, String hint) {
        input.touch(pos, slot, "center", hint);
    }

    private void correct(BlockPos pos, int n, boolean pink, int credits) {
        input.touch(pos, 4, "correct", n == 3 ? "chime" : "note");
        state((pos.equals(A) ? "a" : "b") + "-note-" + n, pos, 3, pink, n, credits);
    }

    private void grow() {
        var pin = Boolean.getBoolean("absmod.trayFullHint") ? new TrayPin(run) : null;
        if (pin != null) pin.open();
        tap(A, 2, "seed");
        state("seed-a", A, 1, false, 0, 1);
        tap(B, 2, "seed");
        state("seed-b", B, 1, false, 0, 1);
        run.capture("03-sown");
        run.inspect("cool one spring", 2, p -> heat(p, B, false));
        tap(B, 0, "heat");
        state("cold-b", B, 1, false, 0, 1);
        tap(A, 0, "bud");
        state("warm-a", A, 1, false, 0, 1);
        if (pin != null) {
            pin.hint("wait", 1);
            run.capture("03-wait");
        }
        run.until("first growth and missed heat", 1300, mc -> server(mc, p -> stage(p.serverLevel(), A) == 2
                && remaining(p.serverLevel(), B) > 600));
        state("bud-a", A, 2, false, 0, 1);
        state("retry-b", B, 1, false, 0, 1);
        run.capture("04-bud");
        run.inspect("restore heat", 3, p -> heat(p, B, true));
        run.until("first full crop", 1300, mc -> server(mc, p -> stage(p.serverLevel(), A) == 3
                && stage(p.serverLevel(), B) == 2));
        state("ripe-a", A, 3, false, 0, 1);
        state("bud-b", B, 2, false, 0, 1);
        if (pin != null) pin.hint("tint", 3);
        run.capture("05-ripe");
        tap(A, 3, "tint");
        state("pink-a", A, 3, true, 0, 9);
        if (pin != null) pin.clear();
        input.touch(A, 4, "wrong", "wrong");
        state("wrong-a", A, 3, true, 0, 9);
        correct(A, 1, true, 9);
        input.touch(A, 4, "center", "wrong");
        state("center-a", A, 3, true, 1, 9);
        correct(A, 2, true, 9);
        run.capture("06-two-notes");
        state("save-b", B, 2, false, 0, 9);
    }

    private void recheck(String name, BlockPos pos, int age, int credits) {
        run.inspect(name, 5, p -> inspect(p, name, pos, age, false, 0, credits, 2));
    }

    private void replant(boolean unload) {
        tap(A, 2, "seed");
        state("original-a", A, 1, false, 0, 1);
        tap(B, 2, "seed");
        state("covered-b", B, 1, false, 0, 1);
        run.inspect("cover second crop", 3, p -> {
            p.serverLevel().setBlockAndUpdate(B.above(), Blocks.CALCITE.defaultBlockState());
            original = ticket(p, "initial", A);
            shield = ticket(p, "cover", B);
        });
        run.capture("03-covered");
        run.step("let seed grow briefly", 70, mc -> check(mc.player.onGround(), "Not standing"));
        input.mine(A);
        run.inspect("recover only early inputs", 5, p -> {
            signal(p.serverLevel(), A, "removed");
            var drops = new HashMap<String,Integer>();
            for (var entity : p.serverLevel().getAllEntities())
                if (entity instanceof ItemEntity drop)
                    drops.merge(id(drop.getItem()), drop.getItem().getCount(), Integer::sum);
            check(drops.equals(Map.of("absmod:" + TRAY, 1, "minecraft:amethyst_shard", 1))
                    && p.serverLevel().getBlockEntity(A) == null, "Early returns " + drops);
            System.out.println("TRAY_RETURN tray=1 shard=1 flower=0 crystal=0");
        });
        run.capture("04-returns");
        run.step("walk to drops", 2, mc -> mc.options.keyUp.setDown(true));
        run.step("stop at drops", 10, mc -> mc.options.keyUp.setDown(false));
        run.until("pick up seed and tray", 60, mc -> server(mc, p -> p.getInventory().getItem(0).is(item(TRAY))
                && p.getOffhandItem().is(Items.AMETHYST_SHARD) && p.getOffhandItem().getCount() == 2
                && plain(p, Items.AMETHYST_SHARD) == 10));
        run.step("step back", 5, mc -> mc.options.keyDown.setDown(true));
        run.step("stop at bank", 10, mc -> mc.options.keyDown.setDown(false));
        run.step("stand still", 12, mc -> check(mc.player.onGround(), "Not back on shore"));
        input.replace(A);
        recheck("replace-a", A, 0, 1);
        tap(A, 2, "seed");
        recheck("new-a", A, 1, 1);
        run.inspect("compare old and new deadlines", 3, p -> {
            replacement = ticket(p, "replaced", A);
            check(p.serverLevel().getGameTime() < original && replacement > original && replacement < original + 900
                    && plain(p, item(TRAY)) == 0, "Replant must precede the original scheduled tick");
        });
        if (unload) {
            shore.unload.schedule(run, input, () -> original, () -> shield, () -> replacement);
            return;
        }
        run.until("first original deadline", 1100, mc -> server(mc, p -> p.serverLevel().getGameTime() >= original));
        recheck("old-due", A, 1, 1);
        run.inspect("check rescheduled seed", 2, p -> ticket(p, "old-due", A));
        run.until("first covered deadline", 120, mc -> server(mc, p -> p.serverLevel().getGameTime() >= shield));
        recheck("missed-b", B, 1, 1);
        input.touch(B, 0, "front", "space");
        run.capture("05-missed");
        run.inspect("restore air", 3, p -> {
            ticket(p, "missed", B);
            p.serverLevel().removeBlock(B.above(), false);
            ticket(p, "open", B);
        });
        run.until("new first deadline", 700, mc -> server(mc, p -> p.serverLevel().getGameTime() >= replacement));
        recheck("new-bud", A, 2, 1);
        run.inspect("next deadline", 3, p -> ticket(p, "new-bud", A));
        tap(A, 0, "bud");
        run.capture("06-new-bud");
        run.until("restored growth", 1200, mc -> server(mc, p -> p.serverLevel().getGameTime() >= shield + 900));
        recheck("restored-b", B, 2, 1);
        run.inspect("next restored deadline", 3, p -> ticket(p, "restored", B));
        run.until("new second deadline", 700, mc -> server(mc, p -> p.serverLevel().getGameTime() >= replacement + 900));
        recheck("new-ripe", A, 3, 1);
        run.capture("07-replanted");
        tap(A, 0, "harvest");
        recheck("new-harvest", A, 0, 5);
        run.capture("08-harvest");
    }

    private void resume() {
        input.touch(A, 4, "wrong", "wrong");
        state("resume-wrong", A, 3, true, 2, 9);
        run.capture("07-preserved");
        correct(A, 3, true, 11);
        run.capture("08-chime");
        run.inspect("cool ripe tray", 3, p -> heat(p, A, false));
        run.select(0);
        run.inspect("occupy 35 slots", 4, p -> fill(p, true));
        tap(A, 0, "full");
        state("full-a", A, 3, true, 3, 11);
        run.capture("09-full");
        run.inspect("remove filler", 4, p -> fill(p, false));
        tap(A, 0, "harvest");
        state("harvest-a", A, 0, false, 0, 59);
        run.capture("10-crystals");
        tap(A, 0, "empty");
        state("repeat-a", A, 0, false, 0, 59);
        run.until("second timed crop", 1150, mc -> server(mc, p -> stage(p.serverLevel(), B) == 3));
        state("ripe-b", B, 3, false, 0, 59);
        for (int n = 1; n <= 3; n++) correct(B, n, false, 59);
        run.capture("11-bright");
        boolean upgrade = Boolean.getBoolean("absmod.trayUpgrade");
        if (upgrade) {
            tap(B, 3, "tint_full");
            state("tint-last-b", B, 3, true, 3, 59);
            run.capture("11-tint-last");
        }
        input.hold(B);
        state("hold-b", B, 0, false, 0, upgrade ? 59 : 63);
        run.capture("12-complete");
    }

    private void edges() {
        tap(A, 7, "-");
        state("offhand-seed", A, 0, false, 0, 0);
        run.step("start sneaking", 3, mc -> mc.options.keyShift.setDown(true));
        run.until("sneaking on server", 45, mc -> server(mc, p -> p.isShiftKeyDown()));
        tap(A, 2, "-");
        state("sneak-seed", A, 0, false, 0, 0);
        run.step("stand", 3, mc -> mc.options.keyShift.setDown(false));
        run.until("standing on server", 45, mc -> server(mc, p -> !p.isShiftKeyDown()));
        tap(A, 5, "plain");
        state("named-seed", A, 0, false, 0, 0);
        run.inspect("remove heat", 3, p -> heat(p, A, false));
        tap(A, 2, "heat");
        state("no-heat", A, 0, false, 0, 0);
        run.inspect("restore heat and obstruct", 3, p -> {
            heat(p, A, true);
            p.serverLevel().setBlockAndUpdate(A.above(), Blocks.CALCITE.defaultBlockState());
        });
        input.touch(A, 2, "front", "space");
        state("blocked", A, 0, false, 0, 0);
        run.inspect("clear obstruction and change mode", 2, p -> {
            p.serverLevel().removeBlock(A.above(), false);
            check(p.setGameMode(GameType.CREATIVE), "Cannot enter controlled mode");
        });
        tap(A, 2, "survival");
        state("creative", A, 0, false, 0, 0);
        run.inspect("restore survival", 3, p -> check(p.setGameMode(GameType.SURVIVAL), "Cannot restore survival"));
        tap(A, 2, "seed");
        state("paid-a", A, 1, false, 0, 1);
        tap(A, 2, "bud");
        state("second-seed", A, 1, false, 0, 1);
        run.inspect("mature plain tray", 3, p -> ripe(p, A, Direction.EAST));
        tap(A, 0, "harvest");
        state("four", A, 0, false, 0, 5);
        run.capture("03-four");
        tap(B, 2, "seed");
        run.inspect("mature pink tray", 3, p -> ripe(p, B, Direction.SOUTH));
        tap(B, 6, "plain");
        state("named-flower", B, 3, false, 0, 5);
        tap(B, 3, "tint");
        tap(B, 3, "ready");
        state("second-tint", B, 3, true, 0, 13);
        tap(B, 0, "harvest");
        state("one", B, 0, false, 0, 29);
        run.capture("04-one");
        tap(A, 2, "seed");
        run.inspect("mature for reverse order", 3, p -> ripe(p, A, Direction.WEST));
        for (int i = 1; i <= 3; i++) correct(A, i, false, i == 3 ? 31 : 29);
        tap(A, 4, "chime");
        state("extra-brush", A, 3, false, 3, 31);
        tap(A, 3, Boolean.getBoolean("absmod.trayFullHint") ? "tint_full" : "tint");
        state("tint-last", A, 3, true, 3, 31);
        run.capture("05-reverse");
        tap(A, 0, "harvest");
        state("two", A, 0, false, 0, 63);
        tap(B, 2, "seed");
        run.inspect("mature for harvest refusal by mining", 3, p -> ripe(p, B, Direction.NORTH));
        tap(B, 3, "tint");
        for (int i = 1; i <= 3; i++) correct(B, i, true, 63);
        run.capture("06-before-break");
        input.mine(B);
        run.inspect("verify returned inputs", 5, p -> {
            signal(p.serverLevel(), B, "removed");
            Map<String,Integer> drops = new HashMap<>();
            for (var entity : p.serverLevel().getAllEntities())
                if (entity instanceof ItemEntity drop)
                    drops.merge(id(drop.getItem()), drop.getItem().getCount(), Integer::sum);
            check(drops.equals(Map.of("absmod:" + TRAY, 1, "minecraft:amethyst_shard", 1, "absmod:" + FLOWER, 1))
                    && marks(p) == 63 && plain(p, item(CRYSTAL)) == 3 && p.getInventory().getItem(8).is(Items.IRON_PICKAXE),
                    "Unexpected break result " + drops);
            System.out.println("TRAY_RETURN tray=1 shard=1 flower=1 crystal=0");
        });
        run.capture("07-drops");
        run.step("walk to returned inputs", 2, mc -> mc.options.keyUp.setDown(true));
        run.step("stop at tray", 10, mc -> mc.options.keyUp.setDown(false));
        run.until("collected all three returned items", 80, mc -> server(mc, p ->
                plain(p, Items.AMETHYST_SHARD) == 12 && p.getOffhandItem().is(Items.AMETHYST_SHARD)
                && p.getOffhandItem().getCount() == 2 && plain(p, item(FLOWER)) == 6
                && plain(p, item(CRYSTAL)) == 3 && plain(p, item(TRAY)) == 1));
        run.inspect("collected original materials", 3, p -> {
            for (var entity : p.serverLevel().getAllEntities())
                check(!(entity instanceof ItemEntity), "Uncollected item");
            System.out.println("TRAY_COLLECT tray=1 gems=12 offhand=2 flowers=6 crystals=3");
        });
    }
}
