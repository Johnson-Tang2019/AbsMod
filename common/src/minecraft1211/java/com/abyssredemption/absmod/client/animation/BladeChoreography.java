package com.abyssredemption.absmod.client.animation;

import com.abyssredemption.absmod.client.animation.BladeMotionPreset.Pose;
import com.abyssredemption.absmod.combat.BladeTiming;
import com.abyssredemption.absmod.network.BladeSwingStyle;
import java.util.HashMap;
import java.util.Map;

/** One visual clock per accepted attack. No callbacks, hit detection or player movement. */
public final class BladeChoreography {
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

    /** Both projections use the same unmodified hardpoint sample and accepted attack clock. */
    static Pose retarget(Pose source, Cue cue, float age) {
        var bones = new HashMap<>(source.bones());
        BladeView.project(source, cue, age, bones);
        BladeStance.project(source, cue, age, bones);
        return new Pose(Map.copyOf(bones), source.weight(), cue.roll());
    }
}
