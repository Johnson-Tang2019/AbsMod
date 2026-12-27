package test.local.absfield;

import static test.local.absfield.RangedField.check;
import static test.local.absfield.RangedField.server;

import com.abyssredemption.absmod.combat.RangedPractice;
import com.abyssredemption.absmod.combat.RangedPractice.Snapshot;
import java.util.Locale;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.lwjgl.glfw.GLFW;

/** Use ordinary client input, actual firing and actual container menus. Never call practice mutation methods. */
final class RangedRoute {
    private final RangedField run;
    private final RangedTarget probe = new RangedTarget();
    private RangedLedger ledger;
    private long start, lastFold;
    private double from;

    RangedRoute(RangedField run) { this.run = run; }

    void schedule(boolean reopen) {
        ledger = new RangedLedger(reopen);
        run.step("owner", 0, ledger::attach);
        if (reopen) {
            run.until("restore", mc -> server(mc, probe::restored));
            state("cold", 63);
            run.photo("13-restored");
            run.step("no replay", 15, RangedTarget::cleared);
            return;
        }
        run.step("platform", 15, probe::setup);
        run.until("ground", mc -> mc.player.onGround());
        state("fresh", 0);
        archery();
        staff();
        run.slot(0);
        run.step("last arrow position", 14, p -> RangedTarget.move(p, .5));
        run.until("ready for save", mc -> mc.player.onGround());
        shoot("pending", 12, true, 2);
        state("pending", 63);
        run.photo("12-pending");
        run.step("active before exit", 0, p -> check(RangedPractice.snapshot(p, 1).ticks() > 500, "No active progress"));
    }

    private void state(String label, int expected) {
        run.step("check " + label, 1, p -> ledger.state(p, label, expected));
    }

    private void archery() {
        run.slot(0);
        shoot("partial", 12, false, 0);
        state("partial", 0);
        run.photo("01-partial");
        run.slot(2);
        shoot("pierce", 8, true, 1);
        state("pierce", 0);
        run.photo("02-pierce");
        chest("chest", true);
        state("chest", 0);
        run.slot(0);
        shoot("teleport", 27, true, 0);
        state("teleport", 0);
        run.photo("04-transit");
        run.step("reset shooting position", 14, p -> RangedTarget.move(p, .5));
        run.until("land", mc -> mc.player.onGround());
        shoot("middle", 12, true, 2);
        state("middle", 1);
        run.photo("05-middle");
        run.slot(4);
        run.step("sheathed still running", 1, p -> {
            var state = RangedPractice.snapshot(p, 1);
            check(RangedPractice.snapshot(p).equals(Snapshot.EMPTY) && state.mask() == 2 && state.ticks() > 0, "Swap erased shot");
        });
        state("stowed", 1);
        run.slot(0);
        shoot("repeat", 12, true, 2);
        state("repeat", 1);
        shoot("far", 24, true, 6);
        state("far", 1);
        run.photo("06-far");
        shoot("near", 8, true, 7);
        state("near", 7);
        run.photo("07-poem");
    }

    private void chest(String label, boolean photo) {
        run.slot(4);
        run.act("turn to chest", 2, mc -> aim(mc, Vec3.atCenterOf(RangedTarget.CHEST)));
        run.until("chest aim", mc -> mc.hitResult instanceof BlockHitResult block
                && block.getType() == HitResult.Type.BLOCK && block.getBlockPos().equals(RangedTarget.CHEST));
        run.act("open container", 1, mc -> KeyMapping.click(mc.options.keyUse.getKey()));
        run.until("chest open", mc -> mc.screen instanceof ContainerScreen);
        run.step("actual open chest", 0, p -> {
            check(p.containerMenu instanceof ChestMenu, "No server chest menu");
            RangedTarget.cleared(p);
            System.out.println("RANGED_CONTAINER " + label + " reset=true");
        });
        if (photo) run.photo("03-chest");
        run.act("exit chest", 1, mc -> mc.screen.keyPressed(GLFW.GLFW_KEY_ESCAPE, 0, 0));
        run.until("chest closed", mc -> mc.screen == null);
        run.step("cleared after closing", 1, RangedTarget::cleared);
    }

    private static void aim(Minecraft mc, Vec3 target) {
        var d = target.subtract(mc.player.getEyePosition());
        mc.player.setYRot((float) Math.toDegrees(Math.atan2(-d.x, d.z)));
        mc.player.setXRot((float) -Math.toDegrees(Math.atan2(d.y, d.horizontalDistance())));
    }

    private void shoot(String name, int distance, boolean full, int mask) {
        run.step("place target " + name, 5, p -> probe.begin(p, name, distance));
        run.act("aim " + name, 3, mc -> {
            mc.player.setYRot(0);
            mc.player.setXRot(-3);
        });
        run.act("draw " + name, full ? 24 : 13, mc -> {
            mc.options.keyUse.setDown(true);
            KeyMapping.click(mc.options.keyUse.getKey());
        });
        run.act("release " + name, 0, mc -> {
            int duration = mc.player.getTicksUsingItem();
            check(mc.player.isUsingItem() && duration >= 10 && (duration >= 20) == full, "Draw " + duration);
            mc.options.keyUse.setDown(false);
            mc.gameMode.releaseUsingItem(mc.player);
        });
        if (name.equals("teleport")) run.until("in-flight teleport", mc -> server(mc, probe::transit));
        run.act("flight", 14, RangedField::release);
        run.step("impact " + name, 1, p -> {
            probe.finish(p, distance, full);
            var bow = RangedPractice.snapshot(p, 1);
            check(bow.mask() == mask && (mask == 0 ? bow.equals(Snapshot.EMPTY) : bow.amount() == distance && bow.role() == 1),
                    "Unexpected range " + name + " " + bow);
            long now = p.level().getGameTime();
            if (name.equals("middle")) start = now + bow.ticks();
            if (name.equals("repeat") || name.equals("far")) check(now + bow.ticks() == start, "Refreshed triple clock");
            if (name.equals("far")) check(bow.extraTicks() > 200, "Missing approach timer");
            if (name.equals("near")) check(bow.extraTicks() == 0 && bow.ticks() == 0, "Triple did not finish");
        });
    }

    private void staff() {
        run.slot(1);
        run.step("wand line", 4, p -> probe.relocate());
        cast("wall", 0);
        state("wall", 7);
        run.slot(3);
        cast("splash", 0);
        state("splash", 7);
        run.slot(1);
        run.step("front target", 6, p -> probe.relocate());
        cast("preChest", 1);
        chest("staff", false);
        run.slot(1);
        move(true);
        cast("broken", -1);
        state("broken", 7);
        // The original four-trial session may outlive a chest menu. It cannot grant the new fold.
        run.step("separate drills", 88, p -> RangedTarget.move(p, .5));
        run.step("no stale anchor", 0, RangedTarget::cleared);
        cast("first", 1);
        state("first", 7);
        run.photo("08-anchor");
        move(true);
        cast("left", 5);
        state("left", 15);
        run.photo("09-left");
        // A return move followed by one hit only establishes a new starting point.
        move(false);
        cast("again", 1);
        state("again", 15);
        move(true);
        cast("same", 5);
        state("same", 15);
        run.photo("10-same");
        cast("reverseStart", 1);
        state("reverseStart", 15);
        move(false);
        cast("right", 14);
        state("right", 63);
        run.photo("11-reverse");
    }

    private void move(boolean left) {
        run.act("align for physical sidestep", 2, mc -> {
            mc.player.setYRot(0);
            mc.player.setXRot(0);
            from = mc.player.getX();
        });
        run.act("start walking", 0, mc -> {
            mc.options.keyLeft.setDown(left);
            mc.options.keyRight.setDown(!left);
        });
        run.until("walk " + (left ? "left" : "right"), mc -> {
            double d = (mc.player.getX() - from) * (left ? 1 : -1);
            if (d < 3.5) return false;
            RangedField.release(mc);
            return true;
        });
        run.act("stop walking", 6, RangedField::release);
        run.step("server sidestep", 0, p -> {
            double dx = p.getX() - from;
            check(p.onGround() && dx * (left ? 1 : -1) >= 3.4 && Math.abs(dx) < 5.5, "Wrong sidestep " + dx);
            System.out.printf(Locale.ROOT, "RANGED_WALK side=%s dx=%.4f tick=%d%n",
                    left ? "left" : "right", dx, p.level().getGameTime());
        });
    }

    private void cast(String name, int step) {
        run.until("staff ready", mc -> !mc.player.getCooldowns().isOnCooldown(mc.player.getMainHandItem().getItem())
                && mc.player.onGround() && !mc.player.isUsingItem());
        run.step("cast " + name, 2, p -> probe.begin(p, name, 0));
        run.act("point at target", 3, mc -> aim(mc, new Vec3(.5, RangedTarget.Y + 1.6, 10.5)));
        run.act("fire " + name, name.equals("preChest") ? 2 : 6,
                mc -> check(mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND).consumesAction(),
                "Failed cast " + name));
        run.step("direct " + name, 0, p -> {
            probe.finish(p, 0, false);
            var row = RangedPractice.snapshot(p, 2);
            if (step == 0) check(row.equals(Snapshot.EMPTY), "Wall or splash counted " + row);
            if (step == -1) check(row.mask() == 0, "Container anchor reused");
            if (step == 1) check(row.role() == 2 && row.ticks() > 0 && (row.mask() & 4) == 0,
                    "No new anchor " + name + " " + row);
            if (step > 1) {
                long now = p.level().getGameTime();
                check(row.role() == 2 && row.mask() == step && row.ticks() == 0 && row.extraTicks() > 180
                        && (step == 5 ? row.amount() <= -30 : row.amount() >= 30), "Wrong fold direction " + row);
                if (lastFold > 0) check(now - lastFold <= 200, "Opposite fold timed out");
                lastFold = now;
            }
        });
    }
}
