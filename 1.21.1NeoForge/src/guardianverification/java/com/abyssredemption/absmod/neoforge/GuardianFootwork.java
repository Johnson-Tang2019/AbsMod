package com.abyssredemption.absmod.neoforge;

import com.abyssredemption.absmod.boss.GuardianEncounter;
import com.abyssredemption.absmod.boss.GuardianZone;
import com.abyssredemption.absmod.boss.MoonveilHart.Stance;
import com.abyssredemption.absmod.item.BlossomStaffItem;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.Vec3;

/** A local test driver. Only reads the displayed warning, then presses movement keys and uses the equipped staff. */
final class GuardianFootwork {
    private List<GuardianZone> warnings = List.of();
    private int left;
    private int forward;
    private int delay;
    private int lastCast;
    private int encounter = -1;

    void release(Minecraft mc) {
        mc.options.keyUp.setDown(false);
        mc.options.keyDown.setDown(false);
        mc.options.keyLeft.setDown(false);
        mc.options.keyRight.setDown(false);
    }

    void walk(Minecraft mc, GuardianEncounter boss) {
        var player = mc.player;
        if (player == null || mc.gameMode == null || !boss.isAlive()) return;
        if (encounter != boss.getId()) {
            encounter = boss.getId();
            warnings = List.of();
            forward = left = delay = lastCast = 0;
        }
        if (boss.stance() != Stance.CHARGE && boss.warnings() != warnings) {
            warnings = boss.warnings();
            // Delay reaction to a new visible wind-up. Never aim at a future server state.
            delay = warnings.isEmpty() ? 0 : 4;
        }
        if (delay > 0) delay--;
        else if (boss.tickCount % 2 == 0) {
            Vec3 feet = player.position();
            Vec3 ahead = boss.position().subtract(feet).multiply(1, 0, 1).normalize();
            Vec3 side = new Vec3(ahead.z, 0, -ahead.x);
            double stride = Math.min(2.6, .206 * Math.max(3, boss.stanceDuration() - boss.stanceTicks()));
            if (warnings.isEmpty()) stride = 1.5;
            double best = -Double.MAX_VALUE;
            int nextLeft = 0, nextForward = 0;
            for (int a = -1; a <= 1; ++a) {
                for (int b = -1; b <= 1; ++b) {
                    var heading = ahead.scale(a).add(side.scale(b)).normalize();
                    var destination = feet.add(heading.scale(stride));
                    double score = value(destination, boss);
                    if (a == forward && b == left) score += .38;
                    if (score > best) {
                        best = score;
                        nextForward = a;
                        nextLeft = b;
                    }
                }
            }
            left = nextLeft;
            forward = nextForward;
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
        if (player.getMainHandItem().getItem() instanceof BlossomStaffItem staff && !player.getCooldowns().isOnCooldown(staff)) {
            mc.gameMode.useItem(player, InteractionHand.MAIN_HAND);
            lastCast = boss.tickCount;
        }
    }

    private double value(Vec3 feet, GuardianEncounter boss) {
        double radius = feet.subtract(GuardianGrounds.ORIGIN).horizontalDistance();
        double score = -Math.abs(feet.subtract(boss.position()).horizontalDistance() - 9.5);
        score -= Math.max(0, radius - 12) * 3 + Math.max(0, radius - 17) * 40;
        // Prefer points with space to spare. This probes movement at normal walking speed on a flat site.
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
