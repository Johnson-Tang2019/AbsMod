package com.abyssredemption.absmod.client.animation;

import com.abyssredemption.absmod.client.animation.BladeChoreography.Cue;
import com.abyssredemption.absmod.client.animation.BladeMotionPreset.Pose;
import com.abyssredemption.absmod.client.animation.BladeMotionPreset.Transform;
import java.util.Map;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Project the source skeleton into player model space. X points left, Y down and -Z forwards. */
final class BladeStance {
    static final String CHEST = "stance chest";
    static final String HAND = "stance main";
    static final String GUARD = "stance guard";
    static final String EDGE = "stance edge";
    private static final float DEG = (float) Math.PI / 180;
    private static final Quaternionf LOW_GUARD = blade(-.54F, .20F, -.82F, -.36F);

    // A slight turn leaves the leading shoulder back. The blade trails out from the hip, not into the leg.
    static final Pose REST = new Pose(Map.of(
            CHEST, joint(new Quaternionf().rotationYXZ(11 * DEG, 2 * DEG, 0)),
            HAND, joint(arm(-.115F, .87F, -.485F)),
            GUARD, joint(arm(.14F, .97F, -.18F)),
            EDGE, edge(blade(-.695F, .31F, .65F, -24 * DEG))), 1, 0);

    private BladeStance() {}

    /** Attach only third-person channels before the shared player blends a new attack with its predecessor. */
    static void project(Pose source, Cue cue, float age, Map<String, Transform> bones) {
        float returning = Math.max(0, age - cue.strike());
        float settle = BladeChoreography.sweep(returning, 7);
        if (settle >= 1) {
            bones.putAll(REST.bones());
            return;
        }

        var hilt = source.bone("blade");
        var p = hilt.position();
        var edge = hilt.rotation().transformPositiveX(new Vector3f());
        var chest = new Quaternionf(source.bone("body").rotation()).mul(source.bone("torso").rotation())
                .transformPositiveZ(new Vector3f());
        var lead = source.bone("right arm").rotation().transformPositiveY(new Vector3f());
        var support = source.bone("left arm").rotation().transformPositiveY(new Vector3f());

        // The trail's tilted-right axis in the player model. A2 and A3b already reverse this axis.
        float x = (float) Math.cos(cue.roll() * DEG);
        float y = -(float) Math.sin(cue.roll() * DEG);
        float t = BladeChoreography.sweep(age, cue.strike());
        float stroke = 2 * t - 1;
        float drive = 4 * t * (1 - t);
        float reach = Math.clamp(p.z * .017F, -.14F, .22F);
        float lift = Math.clamp((p.y - 12) * .024F, -.26F, .29F);
        float cross = Math.clamp(.022F * p.x, -.23F, .23F);
        float side = stroke * x;
        float drop = stroke * y;
        float turn = Math.clamp(-.55F * side - .22F * chest.x - .11F * drive, -.79F, .71F);
        var torso = new Quaternionf().rotationYXZ(turn, .085F * drive + .078F * drop - .064F * chest.y, 0);

        // A rigid cuboid has no elbow. Drive its wrist along the cut and rotate the shoulder with the torso.
        var main = arm(.28F + 1.06F * side - cross + .15F * lead.x,
                .22F + .98F * drop - .38F * Math.max(0, drop) - lift - .12F * drive + .15F * lead.y,
                -.81F - reach - .18F * drive + .12F * lead.z);
        var guard = arm(.24F + .29F * side - .14F * support.x,
                .86F - .31F * drive + .13F * support.y,
                -.34F - .28F * drive + .23F * side - .16F * support.z);

        // The edge follows on a larger radius. Keep some depth even on a lateral cut and roll the blade
        // face across the viewer instead of presenting its thin edge for the entire motion.
        float arc = DEG * ((61 + 2 * cue.rank() - 17 * Math.max(0, drop)) * stroke - 8 * drive + 5 * edge.z);
        float sweep = (float) Math.sin(arc);
        float bank = .24F * drive + .12F * edge.y - .05F * lift;
        var sword = blade(x * sweep - y * bank, y * sweep + x * bank, -(float) Math.cos(arc),
                -.32F + .29F * edge.x + .22F * side);

        put(bones, CHEST, torso, settle);
        put(bones, HAND, main, settle);
        put(bones, GUARD, guard, settle);
        // Pass through a low forward guard. A direct slerp at a near 180 degree separation can select
        // the other side of the body when a recovery sample changes by only a fraction of a degree.
        sword.slerp(LOW_GUARD, Math.min(1, settle * 1.8F));
        put(bones, EDGE, sword, Math.max(0, (settle - .25F) / .75F));
    }

    /** Windup, initial anticipation and clip fade blend against the same resting guard. */
    static Quaternionf rotation(Pose pose, String name, boolean left) {
        if (EDGE.equals(name)) {
            var a = new Vector3f(REST.bone(EDGE).position()).lerp(pose.bone(EDGE).position(), pose.weight());
            var edge = new Quaternionf().rotationY(a.x).rotateZ(a.y).rotateX(a.z);
            if (left) edge.set(edge.x, -edge.y, -edge.z, edge.w);
            return edge;
        }
        var target = pose.bone(name).rotation();
        var q = pose.weight() >= 1 ? new Quaternionf(target)
                : new Quaternionf(REST.bone(name).rotation()).slerp(target, pose.weight());
        if (left) q.set(q.x, -q.y, -q.z, q.w);
        return q;
    }

    private static Quaternionf arm(float x, float y, float z) {
        return new Quaternionf().rotationTo(0, 1, 0, x, y, z);
    }

    private static Quaternionf blade(float x, float y, float z, float roll) {
        // Local +X is the hilt-to-tip axis after the sprite's 45 degree correction.
        float yaw = (float) Math.atan2(-z, x);
        float tilt = (float) Math.atan2(y, Math.sqrt(x * x + z * z));
        return new Quaternionf().rotationY(yaw).rotateZ(tilt).rotateX(roll);
    }

    // A trailing blade must leave the hip on the outside, even if the next cut starts across the chest.
    // Carry continuous yaw, tilt and bank through the same linear channel as the camera angles.
    private static Transform edge(Quaternionf rotation) {
        var axis = rotation.transformPositiveX(new Vector3f());
        float yaw = (float) Math.atan2(-axis.z, axis.x);
        if (yaw < -90 * DEG) yaw += 360 * DEG;
        float tilt = (float) Math.atan2(axis.y, Math.sqrt(axis.x * axis.x + axis.z * axis.z));
        var twist = new Quaternionf().rotationY(yaw).rotateZ(tilt).conjugate().mul(rotation);
        float bank = (float) Math.atan2(2 * twist.x * twist.w, 1 - 2 * twist.x * twist.x);
        return new Transform(new Vector3f(yaw, tilt, bank), rotation);
    }

    private static Transform joint(Quaternionf rotation) {
        return new Transform(new Vector3f(), rotation);
    }

    private static void put(Map<String, Transform> bones, String name, Quaternionf rotation, float settle) {
        if (settle > 0) rotation.slerp(REST.bone(name).rotation(), settle);
        bones.put(name, EDGE.equals(name) ? edge(rotation) : joint(rotation));
    }
}
