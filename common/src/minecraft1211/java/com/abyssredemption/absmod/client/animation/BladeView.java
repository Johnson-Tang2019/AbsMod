package com.abyssredemption.absmod.client.animation;

import com.abyssredemption.absmod.client.animation.BladeChoreography.Cue;
import com.abyssredemption.absmod.client.animation.BladeMotionPreset.Pose;
import com.abyssredemption.absmod.client.animation.BladeMotionPreset.Transform;
import java.util.Map;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Camera-space adaptation of the imported blade hardpoint, independent of the player's arm mesh. */
final class BladeView {
    private static final float DEG = (float) Math.PI / 180;

    private BladeView() {}

    private static final String ANGLES = "view angles";
    static final String CARRY_BLEND = "view carry";
    private static final Transform DRAWN = new Transform(new Vector3f(), new Quaternionf());
    private static final Transform AT_REST = new Transform(new Vector3f(1, 0, 0), new Quaternionf());

    // A return arc describes the intermediate guard, never a new strike. A custom roll keeps the neutral fold.
    private record Arc(float x, float y, float z, float bearing, float depth, float bank, float foldTicks) {}
    private static final Arc NEUTRAL = new Arc(.35F, -.391F, -1.55F, 28, 51, 10, 3.6F);
    private static final Arc CROSS = new Arc(.255F, -.375F, -1.56F, 72, 49, 14, 3.55F);
    private static final Arc REVERSE = new Arc(.425F, -.423F, -1.48F, 12, 37, -9, 3.10F);
    private static final Arc FALLING = new Arc(.215F, -.435F, -1.59F, 102, 56, 19, 3.65F);
    private static final Arc RISING = new Arc(.425F, -.337F, -1.51F, 24, 41, -4, 3.25F);
    private static final Arc FINISH = new Arc(.322F, -.325F, -1.61F, 52, 55, 5, 3.45F);

    private static Arc arc(float roll) {
        if (roll == -10) return CROSS;
        if (roll == 170) return REVERSE;
        if (roll == -61) return FALLING;
        if (roll == 138) return RISING;
        if (roll == 45) return FINISH;
        return NEUTRAL;
    }

    static Transform carry() {
        // Trail the edge out from the hip. Keep the pommel clear of the hotbar on narrow screens.
        return frame(.43F, -.505F, -1.51F, -7, -9, -16);
    }

    static void project(Pose source, Cue cue, float age, Map<String, Transform> bones) {
        var blade = source.bone("blade");
        var hand = blade.position();
        var edge = blade.rotation().transformPositiveX(new Vector3f());
        var wrist = source.bone("right arm").rotation().transformPositiveY(new Vector3f());
        float t = BladeChoreography.sweep(age, cue.strike());
        float travel = 2 * t - 1;
        float reach = 4 * t * (1 - t);
        float across = (float) Math.cos(cue.roll() * DEG);
        float rise = (float) Math.sin(cue.roll() * DEG);
        float direction = across < 0 ? -1 : 1;
        float draw = -across * travel;
        float lift = rise * travel;

        // The hilt and tip trace different paths. The hand draws out, reaches forward near
        // contact and crosses the torso. The sprite foreshortens as the edge passes the target.
        float x = .145F + (.476F + .013F * cue.rank()) * draw - .017F * hand.x + .039F * wrist.x;
        float y = -.347F + .308F * lift + .071F * reach
                + .012F * (hand.y - 12) - .028F * wrist.y;
        float z = -1.38F - .22F * reach - .014F * hand.z;
        float bearing = (across < 0 ? 270 : 90) - cue.roll()
                + direction * travel * (74 + cue.rank() * 1.6F) - 7 * edge.y;
        float depth = 13 + 37 * reach + 10 * edge.z;
        float bank = -14 + 12 * draw + 17 * edge.x;

        // Fold through a forward guard before returning to the hip. Interpolate the unwrapped
        // angle, so that a diagonal finish cannot flip to the other side at 180 degrees.
        float tail = Math.max(0, age - cue.strike());
        if (tail >= 7) {
            bones.put("grip", carry());
            bones.put(CARRY_BLEND, AT_REST);
            bones.put(ANGLES, new Transform(new Vector3f(-7, -9, -16), new Quaternionf()));
            return;
        }
        var arc = arc(cue.roll());
        float fold = ease(tail / arc.foldTicks);
        float home = ease((tail - 2.65F) / 4.35F);
        bones.put(CARRY_BLEND, home == 0 ? DRAWN : new Transform(new Vector3f(home, 0, 0), new Quaternionf()));
        float turn = (float) Math.sin(tail * Math.PI / 7);
        float flourish = cue.rank() * turn;
        x = mix(mix(x, arc.x, fold) + .005F * flourish, .43F, home);
        y = mix(mix(y, arc.y, fold) + .025F * turn, -.505F, home);
        z = mix(mix(z, arc.z, fold), -1.51F, home);
        bearing = mix(mix(bearing, arc.bearing, fold) + 3 * direction * flourish, -7, home);
        depth = mix(mix(depth, arc.depth, fold) + 1.7F * flourish, -9, home);
        bank = mix(mix(bank, arc.bank, fold) - 6 * flourish, -16, home);
        bones.put("grip", frame(x, y, z, bearing, depth, bank));
        bones.put(ANGLES, new Transform(new Vector3f(bearing, depth, bank), new Quaternionf()));
    }

    // The cut can cross the half-turn relative to carry, especially when a previous attack
    // has ended. Blend the continuous camera angles rather than flipping the short slerp arc.
    static Transform blend(Pose pose) {
        var grip = pose.bone("grip");
        var angles = pose.bone(ANGLES);
        if (angles == null) return carry().blend(grip, pose.weight());
        var v = new Vector3f(-7, -9, -16).lerp(angles.position(), pose.weight());
        var p = carry().position().lerp(grip.position(), pose.weight());
        return frame(p.x, p.y, p.z, v.x, v.y, v.z);
    }

    /** Capture the same wrist as blend(), prior to projection. Guard poses use the same camera channels. */
    static WristTrack.Point aim(Pose pose, float equip) {
        var rest = new WristTrack.Point(.43F, -.505F, -1.51F, -7, -9, -16, 1, equip);
        if (pose == null) return rest;
        var grip = pose.bone("grip").position();
        var angles = pose.bone(ANGLES).position();
        var carry = pose.bone(CARRY_BLEND);
        float home = carry == null ? 0 : Math.clamp(carry.position().x, 0, 1);
        var drawn = new WristTrack.Point(grip.x, grip.y, grip.z, angles.x, angles.y, angles.z, home, 0);
        return rest.mix(drawn, pose.weight());
    }

    static Transform frame(WristTrack.Point hand) {
        return frame(hand.x(), hand.y(), hand.z(), hand.bearing(), hand.depth(), hand.bank());
    }

    private static Transform frame(float x, float y, float z, float bearing, float depth, float bank) {
        return new Transform(new Vector3f(x, y, z),
                new Quaternionf().rotationZYX(bearing * DEG, depth * DEG, bank * DEG));
    }

    private static float mix(float a, float b, float t) { return a + (b - a) * t; }

    private static float ease(float progress) {
        float t = Math.clamp(progress, 0, 1);
        return t * t * (3 - 2 * t);
    }
}
