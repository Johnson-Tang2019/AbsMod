package com.abyssredemption.absmod.client.animation;

import com.abyssredemption.absmod.client.animation.BladeMotionPreset.Pose;
import com.abyssredemption.absmod.client.animation.BladeMotionPreset.Transform;
import com.abyssredemption.absmod.combat.BladeTiming;
import com.abyssredemption.absmod.network.BladeSwingStyle;
import java.util.HashMap;
import java.util.Map;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** One visual clock per accepted attack. No callbacks, hit detection or player movement. */
public final class BladeChoreography {
    private static final float DEG = (float) Math.PI / 180;

    private BladeChoreography() {}

    public record Cue(long received, float catchUp, float strike, float roll, int rank) {
        public float age(long now, float partial) {
            return (now - received) + catchUp + Math.clamp(partial, 0, 1);
        }
    }

    static float strikeTicks(float interval) {
        return Math.clamp(interval * .85F, 1.5F, 6F);
    }

    static Cue cue(long received, long serverStart, float interval, float roll, int rank, BladeSwingStyle style) {
        float duration = style.isHeavy() ? HeavyBladeMotion.STRIKE_TICKS : strikeTicks(interval);
        // The server clock can lead this client by several ticks. Start once on acknowledgement.
        // A late packet can skip the opening anticipation, never the entire cut or its recovery.
        float catchUp = Math.clamp((float) (received - serverStart), 0, .28F * duration);
        return new Cue(received, catchUp, duration, roll, Math.clamp(rank, 0, 3));
    }

    /** Smooth start and finish with a nonzero initial speed even at very high attack rates. */
    public static float sweep(float age, float strike) {
        float t = Math.clamp(age / strike, 0, 1);
        return t * (.38F + .62F * t * (3 - 2 * t));
    }

    static Pose windup(int remaining, float partial, int rank) {
        var raised = HeavyBladeMotion.sample(0);
        var cue = cue(0, 0, 1, raised.effectRoll(), rank, BladeSwingStyle.HEAVY);
        float t = Math.clamp((BladeTiming.WINDUP_TICKS - remaining + partial) / 9, 0, 1);
        return retarget(new Pose(raised.bones(), .06F + .94F * t * t * (3 - 2 * t), cue.roll()), cue, 0);
    }

    /** Project the authored blade and arms onto a short rigid Minecraft arm and a flat diagonal sprite. */
    static Pose retarget(Pose source, Cue cue, float age) {
        float t = sweep(age, cue.strike());
        float stroke = 2 * t - 1;
        float through = 4 * t * (1 - t);
        float recovery = Math.max(0, age - cue.strike());
        float guard = sweep(recovery, 5);
        float roll = cue.roll() * DEG;
        float across = (float) Math.cos(roll);
        float rise = (float) Math.sin(roll);
        // The source already encodes each reversal in roll, including A2 at 170 degrees.
        float side = -across * stroke;
        float height = rise * stroke;
        float flourish = cue.rank() * (float) Math.sin(Math.min(1, recovery / 4) * Math.PI);
        var blade = source.bone("blade");
        var offset = blade.position();
        var edge = blade.rotation().transformPositiveX(new Vector3f());
        var shoulder = source.bone("right arm").rotation().transformPositiveY(new Vector3f());
        var support = source.bone("left arm").rotation().transformPositiveY(new Vector3f());
        var chest = new Quaternionf(source.bone("body").rotation()).mul(source.bone("torso").rotation())
                .transformPositiveZ(new Vector3f());
        var bones = new HashMap<>(source.bones());

        // The hilt and tip describe different radii. Keep the face legible rather than showing the sprite edge.
        float x = mix(.16F + (.32F + .016F * cue.rank()) * side, .47F, guard) - .010F * offset.x;
        float y = mix(-.34F + .24F * height + .05F * through, -.49F, guard) + .009F * (offset.y - 12);
        float z = 1.31F + .14F * through + .009F * offset.z;
        float sign = across >= 0 ? 1 : -1;
        float arc = (across >= 0 ? 90 : 270) - cue.roll() + sign * stroke * (66 + 2 * cue.rank());
        float bearing = mix(arc, 63, guard) - 9 * edge.y + 6 * flourish * sign;
        bones.put("grip", new Transform(new Vector3f(x, y, -z),
                rotation(-11 * edge.y - 6 * flourish, -16 + 15 * edge.z + 10 * side, bearing)));

        // Do not apply the full MMD root to a cuboid torso. A 90-degree yaw has no unique Euler
        // decomposition, so project the forward vector instead and keep the pelvis below the shoulders.
        float turn = (23 * side - 11 * chest.x) * (1 - .72F * guard);
        bones.put("body", bone(0, 0, 0));
        bones.put("torso", bone(4 * through - 4 * height + 3 * chest.y, -turn, 0));
        float pitch = mix(94 + 44 * height + 8 * through, 35, guard) - 10 * shoulder.y;
        float yaw = mix(47 * side - 12, 4, guard) + 8 * shoulder.x;
        bones.put("right arm", bone(pitch, yaw, -9 * side + 10 * shoulder.z));
        bones.put("left arm", bone(21 + 17 * through + 13 * support.z, -11 * side + 8 * support.x,
                11 + 13 * through + 7 * support.y));
        bones.put("wrist", bone(mix(-52 + 23 * height + 9 * edge.z, -10, guard),
                (18 * side + 12 * edge.x) * (1 - guard) + 11 * flourish,
                mix(-side * (41 + 4 * cue.rank()) + 15 * edge.y, 6, guard) - sign * 14 * flourish));
        return new Pose(Map.copyOf(bones), source.weight(), cue.roll());
    }

    private static float mix(float from, float to, float t) { return from + (to - from) * t; }

    private static Transform bone(float pitch, float yaw, float roll) {
        return new Transform(new Vector3f(), rotation(pitch, yaw, roll));
    }

    private static Quaternionf rotation(float pitch, float yaw, float roll) {
        return new Quaternionf().rotationZYX(roll * DEG, yaw * DEG, pitch * DEG);
    }
}
