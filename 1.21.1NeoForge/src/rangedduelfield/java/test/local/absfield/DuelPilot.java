package test.local.absfield;

import static test.local.absfield.DuelRound.*;
import static test.local.absfield.DuelRound.Plan.*;

import com.abyssredemption.absmod.boss.GuardianEncounter;
import com.abyssredemption.absmod.boss.GuardianZone.Lane;
import com.abyssredemption.absmod.boss.MoonveilHart.Stance;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;

/** Only local aim, movement keys and vanilla gameplay input are used once the guardian has spawned. */
final class DuelPilot {
    private final Minecraft mc;
    private final Plan plan;
    private final int round;
    private final Set<String> captures = new HashSet<>();
    private GuardianEncounter boss;
    private int age, attempts, entered, landed, cast = -50, released, control, pulses;
    private boolean open, switched, returned, casted;
    private long draw;
    private Vec3 forward, left;
    private double distance;

    DuelPilot(Minecraft mc, Plan plan, int round) {
        this.mc = mc;
        this.plan = plan;
        this.round = round;
    }

    private void move(double front, double side) {
        var keys = mc.options;
        keys.keyUp.setDown(front > .35);
        keys.keyDown.setDown(front < -.35);
        keys.keyLeft.setDown(side > .35);
        keys.keyRight.setDown(side < -.35);
    }

    private void approach(Vec3 goal) {
        var offset = goal.subtract(mc.player.position()).multiply(1, 0, 1);
        if (offset.length() < .32) move(0, 0);
        else move(offset.normalize().dot(forward), offset.normalize().dot(left));
    }

    private void radius(double target) {
        move(distance - target, 0);
    }

    void stop() {
        move(0, 0);
        mc.options.keyUse.setDown(false);
        mc.options.keySprint.setDown(false);
        check(captures.contains("") && attempts == plan.attempts(), "Incomplete attempt");
    }

    void photograph(String suffix) {
        if (!captures.add(suffix)) return;
        Screenshot.grab(mc.gameDirectory, "ranged-" + round + suffix + ".png", mc.getMainRenderTarget(), ignored -> {});
    }

    private void cast() {
        var player = mc.player;
        if (age - cast >= 4 && !player.getCooldowns().isOnCooldown(player.getMainHandItem().getItem())) {
            mc.gameMode.useItem(player, InteractionHand.MAIN_HAND);
            cast = age;
        }
    }

    private boolean full() {
        return mc.player.getTicksUsingItem() >= 22 && System.nanoTime() - draw >= 1_070_000_000L;
    }

    private void pull() {
        var player = mc.player;
        if (player.isUsingItem() || player.getCooldowns().isOnCooldown(player.getMainHandItem().getItem())) return;
        mc.options.keyUse.setDown(true);
        check(mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND).consumesAction(), "Draw rejected");
        draw = System.nanoTime();
    }

    private void fire() {
        mc.options.keyUse.setDown(false);
        mc.gameMode.releaseUsingItem(mc.player);
        released = age;
    }

    private void change(int elapsed) {
        if (!plan.swap()) return;
        if (!switched && elapsed >= 2) {
            KeyMapping.click(mc.options.keyHotbarSlots[2].getKey());
            switched = true;
        } else if (switched && !returned && elapsed >= 6 && mc.player.getInventory().selected == 2) {
            KeyMapping.click(mc.options.keyHotbarSlots[1].getKey());
            returned = true;
        }
    }

    private void warning() {
        int t = boss.stanceTicks();
        change(t);
        if (t >= 5) photograph("-start");
        if (plan.bow()) {
            radius(plan == HARE_EARLY ? 5.8 : 4.55);
            if (plan != HARE_SHORT && t >= 8 && released == 0 && mc.player.getInventory().selected == 1) pull();
            if (t >= 21) photograph("");
            if (plan == HARE_EARLY && released == 0 && t >= boss.stanceDuration() - 2 && full()) fire();
            return;
        }
        if (plan == CRANE_STILL) {
            move(0, 0);
            mc.options.keyUse.setDown(true);
            if (t >= 16) photograph("");
            return;
        }
        var lane = (Lane) boss.warnings().getFirst();
        var axis = lane.axis();
        var side = new Vec3(-axis.z, 0, axis.x);
        var feet = mc.player.position();
        var d = feet.subtract(lane.origin());
        double along = d.dot(axis), lateral = d.dot(side);
        if (entered == 0 && Math.abs(lateral) >= 1.5 && boss.warnings().stream().anyMatch(z -> z.contains(feet)))
            entered = age;
        if (entered != 0 && age - entered >= 3) photograph("-stripe");
        boolean outbound = entered == 0 || age - entered < 2 || plan == CRANE_EXIT && casted;
        double sideGoal = outbound ? (plan == CRANE_SLOW ? -1.95 : 1.95) : 0;
        approach(lane.origin().add(axis.scale(2.05)).add(side.scale(sideGoal)));
        if (!outbound && .4 < along && along < 2.75 && Math.abs(lateral) < .77
                && mc.player.getInventory().selected == 1 && !casted && (plan != CRANE_SLOW || t >= 27)) {
            cast();
            casted = cast == age;
        }
        if (casted) {
            photograph("");
            if (age - cast >= 4) photograph("-spell");
        }
    }

    private void closeAttempt() {
        attempts++;
        open = switched = returned = casted = false;
        entered = landed = released = 0;
        mc.options.keyUse.setDown(false);
    }

    private void afterImpact() {
        int since = age - landed;
        if (since >= 3) photograph("-land");
        if (!plan.bow()) {
            mc.options.keyUse.setDown(false);
            move(0, 0);
            if (since >= 5) closeAttempt();
            return;
        }
        move(0, 0);
        if (released == 0) {
            pull();
            int delay = switch (plan) {
                case HARE_LATE -> 45;
                case HARE_SLOW -> 24;
                case HARE_AWAKE -> 36;
                case HARE_SHORT -> 13;
                default -> 6;
            };
            if (since >= delay && (plan == HARE_SHORT || full())) fire();
        }
        if (released > 0 && age - released >= 7) photograph("-arrow");
        if (released > 0 && age - released >= 9) closeAttempt();
    }

    private void seek() {
        switch (boss.stance()) {
            case GATHER, CHARGE -> {
                if (boss.stance() == Stance.GATHER && boss.stanceTicks() < (plan == CRANE_AWAKE ? 10 : 16)) move(0, 1);
                else move(0, 0);
            }
            case REST, IDLE, STOMP -> radius(plan == HARE_FAR ? 4.8 : plan.bow() ? 2.3 : 2.05);
            default -> move(0, 0);
        }
    }

    private void finish() {
        if (plan.leave()) {
            approach(mc.player.position().add(mc.player.position().subtract(CENTER).normalize().scale(10)));
            return;
        }
        var stance = boss.stance();
        if (stance == Stance.GATHER && boss.stanceTicks() < 15 && !mc.player.isUsingItem()) move(0, 1);
        else if (stance == Stance.CHARGE) move(0, 0);
        else radius(5.8);
        boolean ready = stance != Stance.CHARGE && stance != Stance.ASCEND
                && mc.player.hasLineOfSight(boss) && distance < 16;
        if (plan.bow()) {
            if (!ready) return;
            if (!mc.player.isUsingItem()) pull();
            else if (full() && (control == 0 || age - control > 43)) fire();
        } else if (ready && stance != Stance.REAR) cast();
    }

    void step(GuardianEncounter enemy, int time) {
        age = time;
        boss = enemy;
        var delta = boss.position().subtract(mc.player.position()).multiply(1, 0, 1);
        distance = delta.horizontalDistance();
        forward = delta.normalize();
        left = new Vec3(forward.z, 0, -forward.x);
        var target = boss.getBoundingBox().getCenter();
        if (plan.bow()) target = target.add(0, .0025 * distance * distance + .08, 0);
        RangedDuelField.aim(mc, target);
        if (boss.stance() == Stance.REAR && boss.stanceTicks() <= 2 && plan.bow() && distance <= 3.7)
            control = age + boss.stanceDuration();
        if (attempts >= plan.attempts() || plan.secondPhase() && !boss.awakened()) {
            finish();
            return;
        }
        if (plan == CRANE_ABORT && !open && boss.getHealth() > 86) {
            if (boss.stance() != Stance.REAR) seek(); else move(0, 0);
            if (age > 7 && boss.stance() != Stance.CHARGE && boss.stance() != Stance.REAR) cast();
            return;
        }
        if (!open && boss.stance() == Stance.REAR && (boss.previousStance() == Stance.STOMP) == (plan == CRANE_WHEEL)
                && !boss.warnings().isEmpty() && boss.stanceTicks() < 7) {
            // A release used to reach half health belongs to the preceding phase.
            released = 0;
            open = true;
            mc.getToasts().clear();
            System.out.println("DUEL_CUE round=" + round + " count=" + ++pulses + " t=" + boss.stanceTicks());
        }
        if (!open) {
            seek();
        } else if (boss.stance() == Stance.REAR && landed == 0) {
            warning();
        } else if (plan == CRANE_ABORT && boss.stance() == Stance.ASCEND && casted) {
            closeAttempt();
        } else {
            if (landed == 0) {
                check(boss.stance() == Stance.STOMP && boss.previousStance() == Stance.REAR, "Missed impact");
                landed = age;
            }
            afterImpact();
        }
    }
}
