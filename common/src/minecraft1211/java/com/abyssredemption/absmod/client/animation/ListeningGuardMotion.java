package com.abyssredemption.absmod.client.animation;

import com.abyssredemption.absmod.client.animation.BladeMotionPreset.Pose;
import com.abyssredemption.absmod.client.animation.BladeMotionPreset.Transform;
import java.util.Map;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** A raised diagonal and a yielding wrist. Display channels only, with no attack clip or slash plane. */
public final class ListeningGuardMotion {
    private static final float DEG = (float) Math.PI / 180;
    private static final String ANGLES = "view angles";

    private ListeningGuardMotion() {}

    /** The existing grip and wrist renderers interpolate from their own carry pose, including left-hand mirroring. */
    public static Pose sample(float raised, float deflection) {
        if (!Float.isFinite(raised) || !Float.isFinite(deflection) || raised <= 0) return null;
        float strength = Math.clamp(raised, 0, 1);
        float yield = Math.clamp(deflection, 0, 1);
        // Keep the diagonal below the crosshair. Turn the point forward on the way up, then open the face.
        float bearing = 154 - 28 * yield;
        float depth = 19 + 23 * yield + 52 * (1 - strength);
        float bank = -14 + 32 * yield;
        var camera = new Transform(new Vector3f(.36F + .072F * yield, -.32F + .014F * yield, -1.37F + .11F * yield),
                new Quaternionf().rotationZYX(bearing * DEG, depth * DEG, bank * DEG));
        var angles = new Transform(new Vector3f(bearing, depth, bank), new Quaternionf());

        // Model space is X left, Y down, -Z forward. The edge uses continuous yaw, tilt and roll in radians.
        var edge = new Vector3f((28 + 27 * yield) * DEG, (-22 - 19 * yield) * DEG, (-18 + 26 * yield) * DEG);
        var blade = new Transform(edge, new Quaternionf().rotationY(edge.x).rotateZ(edge.y).rotateX(edge.z));
        var torso = new Transform(new Vector3f(), new Quaternionf().rotationYXZ(
                (-19 + 29 * yield) * DEG, (7 - 9 * yield) * DEG, 0));
        var swordHand = arm(.27F - .38F * yield, .22F + .14F * yield, -.96F);
        var balanceHand = arm(-.35F + .46F * yield, .62F + .22F * yield, -.72F + .23F * yield);
        return new Pose(Map.of("grip", camera, ANGLES, angles, BladeStance.CHEST, torso,
                BladeStance.HAND, swordHand, BladeStance.GUARD, balanceHand, BladeStance.EDGE, blade), strength, 0);
    }

    private static Transform arm(float x, float y, float z) {
        return new Transform(new Vector3f(), new Quaternionf().rotationTo(0, 1, 0, x, y, z));
    }
}
