package test.local.absfield;

import com.abyssredemption.absmod.boss.GuardianEncounter;
import com.abyssredemption.absmod.boss.GuardianZone;
import com.abyssredemption.absmod.boss.MoonveilHart.Stance;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;

/** Use the same client-side warning avoidance as NineFootwork with one tempered staff. Read only the current client warning, not server aim. */
final class TreasureSteps {
    private List<GuardianZone> warnings = List.of();
    private int forward, left, delay, lastCast;

    static void release(Minecraft mc) {
        mc.options.keyUp.setDown(false);
        mc.options.keyDown.setDown(false);
        mc.options.keyLeft.setDown(false);
        mc.options.keyRight.setDown(false);
    }

    void steer(Minecraft mc, GuardianEncounter boss) {
        var player = mc.player;
        if (boss.stance() != Stance.CHARGE && boss.warnings() != warnings) {
            warnings = boss.warnings();
            delay = warnings.isEmpty() ? 0 : 4;
        }
        if (delay > 0) --delay;
        else if (boss.tickCount % 2 == 0) {
            var ahead = boss.position().subtract(player.position()).multiply(1, 0, 1).normalize();
            var side = new Vec3(ahead.z, 0, -ahead.x);
            double stride = warnings.isEmpty() ? 1.5
                    : Math.min(2.6, .206 * Math.max(3, boss.stanceDuration() - boss.stanceTicks()));
            int nextForward = 0, nextLeft = 0;
            double best = -Double.MAX_VALUE;
            for (int a = -1; a <= 1; ++a) for (int b = -1; b <= 1; ++b) {
                var step = ahead.scale(a).add(side.scale(b)).normalize().scale(stride);
                double score = score(player.position().add(step), boss);
                if (a == forward && b == left) score += .38;
                if (score > best) {
                    best = score;
                    nextForward = a;
                    nextLeft = b;
                }
            }
            forward = nextForward;
            left = nextLeft;
        }
        mc.options.keyUp.setDown(forward > 0);
        mc.options.keyDown.setDown(forward < 0);
        mc.options.keyLeft.setDown(left > 0);
        mc.options.keyRight.setDown(left < 0);
        var delta = boss.getBoundingBox().getCenter().subtract(player.getEyePosition());
        player.setYRot((float) Math.toDegrees(Math.atan2(-delta.x, delta.z)));
        player.setXRot((float) -Math.toDegrees(Math.atan2(delta.y, delta.horizontalDistance())));
        if (boss.tickCount < 45 || boss.stance() == Stance.ASCEND || boss.stance() == Stance.CHARGE
                || boss.tickCount - lastCast < 4 || delta.length() > 15) return;
        var staff = TreasureRitual.staff();
        if (player.getMainHandItem().is(staff) && !player.getCooldowns().isOnCooldown(staff)) {
            mc.gameMode.useItem(player, InteractionHand.MAIN_HAND);
            lastCast = boss.tickCount;
        }
    }

    private double score(Vec3 feet, GuardianEncounter boss) {
        double radius = feet.subtract(TreasureRitual.CENTER).horizontalDistance();
        double score = -Math.abs(feet.subtract(boss.position()).horizontalDistance() - 9.5);
        score -= Math.max(0, radius - 12) * 3 + Math.max(0, radius - 17) * 40;
        for (var zone : warnings) {
            if (zone.contains(feet)) score -= 30;
            for (int i = 0; i < 8; ++i) {
                var ray = new Vec3(Math.cos(i * Math.PI / 4), 0, Math.sin(i * Math.PI / 4));
                if (zone.contains(feet.add(ray.scale(.7)))) score -= 3;
                if (zone.contains(feet.add(ray.scale(1.4)))) score -= .55;
            }
        }
        return score;
    }
}
