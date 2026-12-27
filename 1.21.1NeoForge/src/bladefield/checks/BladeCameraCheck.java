package com.abyssredemption.absmod.client.animation;

import com.abyssredemption.absmod.client.animation.BladeChoreography.Cue;
import com.abyssredemption.absmod.client.animation.BladeMotionPreset.Pose;
import com.abyssredemption.absmod.item.BladeStage;
import com.abyssredemption.absmod.item.DarkBladeStage;
import com.abyssredemption.absmod.item.MeowBladeStage;
import com.abyssredemption.absmod.network.BladeSwingStyle;
import com.mojang.blaze3d.vertex.PoseStack;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Locale;
import java.util.Objects;
import net.minecraft.world.entity.HumanoidArm;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Check both projections of the packaged clips, including the transition across the half-turn. */
public final class BladeCameraCheck {
    private static final float TAN_HALF_FOV = (float) Math.tan(Math.toRadians(35));
    private static final float EPSILON = .0001F;
    private static BladeMotionPreset preset;
    private static int samples;
    private static float maxX, maxY, maxDegrees, maxStep, maxMirror;
    private static float minTipDot = 1, minGripDot = 1, minBodyDot = 1, minFace = 1;

    private record Frame(Vector3f tip, Vector3f grip, Vector3f direction, Vector3f bodyDirection, float face) {}

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static Matrix4f matrix(Pose pose, HumanoidArm hand, BladeStage stage, float aspect) {
        var stack = new PoseStack();
        BladeGrip.firstPerson(stack, pose, hand, stage, aspect);
        var matrix = stack.last().pose();
        check(matrix.isFinite() && matrix.determinant() > 0, "Invalid or reflected sprite winding");
        return matrix;
    }

    private static Vector3f position(Matrix4f matrix, float x, float y) {
        return new Vector3f(x, y, 0).mulPosition(matrix);
    }

    private static Vector3f project(Vector3f point, float aspect) {
        check(point.isFinite() && point.z < 0, "Sprite behind the camera");
        var screen = new Vector3f(point.x / -point.z, point.y / -point.z, 0);
        // Keep comparable distances in both axes. Use the aspect only for the horizontal viewport bound.
        maxX = Math.max(maxX, Math.abs(screen.x) / (TAN_HALF_FOV * aspect));
        maxY = Math.max(maxY, Math.abs(screen.y) / TAN_HALF_FOV);
        return screen;
    }

    private static Frame sample(Pose pose, BladeStage stage, float aspect) {
        var right = matrix(pose, HumanoidArm.RIGHT, stage, aspect);
        var left = matrix(pose, HumanoidArm.LEFT, stage, aspect);
        float offset = BladeThirdPerson.gripOffset(stage);
        var tip = position(right, .48F, .48F);
        var grip = position(right, -.28F + offset, -.28F - offset);
        var leftTip = position(left, .48F, .48F).mul(-1, 1, 1);
        var leftGrip = position(left, -.28F + offset, -.28F - offset).mul(-1, 1, 1);
        maxMirror = Math.max(maxMirror, Math.max(leftTip.distance(tip), leftGrip.distance(grip)));
        project(position(right, -.46F, -.46F), aspect);
        var normal = new Vector3f(0, 0, 1).mulDirection(right).normalize();
        var view = new Vector3f(tip).add(grip).normalize();
        var axis = new Vector3f(tip).sub(grip).normalize();
        // Looking down -Z, the model's positive X and Y axes both reverse in the hand projection.
        var body = BladeStance.rotation(pose, BladeStance.EDGE, false).transformPositiveX(new Vector3f()).mul(-1, -1, 1);
        ++samples;
        return new Frame(project(tip, aspect), project(grip, aspect), axis, body, Math.abs(normal.dot(view)));
    }

    private static Cue cue(int sequence, float interval, int rank) {
        boolean heavy = sequence == 6;
        float roll = heavy ? HeavyBladeMotion.EFFECT_ROLL : preset.roll(sequence);
        return BladeChoreography.cue(0, 0, interval, roll, rank, heavy ? BladeSwingStyle.HEAVY : BladeSwingStyle.NORMAL);
    }

    private static Pose pose(int sequence, float age, float interval, Cue cue) {
        var raw = sequence == 6 ? HeavyBladeMotion.sample(age) : preset.sample(sequence, age, interval);
        return BladeChoreography.retarget(raw, cue, age);
    }

    /** Match the accepted attack transition without changing the production player or manufacturing packets. */
    private static Pose opening(Pose previous, Pose current, float blend) {
        if (previous == null) return new Pose(current.bones(), .27F + .73F * blend, current.effectRoll());
        var bones = new HashMap<>(current.bones());
        bones.replaceAll((key, value) -> previous.bone(key).blend(value, blend));
        return new Pose(bones, previous.weight() + (1 - previous.weight()) * blend, current.effectRoll());
    }

    private static void continuity(Frame previous, Frame next, int sequence, int index, float previousAge) {
        if (previous == null) return;
        float step = previous.tip.distance(next.tip);
        float rotation = (float) Math.toDegrees(Math.acos(Math.clamp(previous.direction.dot(next.direction), -1, 1)));
        maxDegrees = Math.max(maxDegrees, rotation);
        maxStep = Math.max(maxStep, step);
        if (rotation > 8 || step > .10F || previous.bodyDirection.distance(next.bodyDirection) > .16F)
            throw new AssertionError("Blade jump at clip " + sequence + " substep " + index
                    + ", previous age " + previousAge + ", angle " + rotation + ", tip step " + step);
    }

    private static void exercise(int sequence, float interval, int rank, float aspect) {
        var cue = cue(sequence, interval, rank);
        BladeStage stage = sequence == 6 ? DarkBladeStage.STAGE_1
                : rank == 0 ? MeowBladeStage.STAGE_1 : MeowBladeStage.STAGE_9;
        float transition = Math.min(.85F, .31F * cue.strike());
        int oldSequence = sequence == 1 ? 5 : sequence - 1;
        var oldCue = cue(oldSequence, interval, rank);
        // Include isolated re-presses, immediate chains, interrupted recovery and faded poses.
        for (float oldAge : new float[]{-1, interval, 2.4F, 7.5F, 10.5F, 12.8F, 14.5F}) {
            if (sequence == 6 && oldAge != interval) continue;
            Pose previous = oldAge < 0 ? null : sequence == 6 ? BladeChoreography.windup(1, 0, rank)
                    : pose(oldSequence, oldAge, interval, oldCue);
            if (previous != null && previous.weight() <= 0) continue;
            Frame last = null;
            for (int step = 0; step <= 128; step++) {
                float t = step / 128F;
                var current = pose(sequence, t * transition, interval, cue);
                var frame = sample(opening(previous, current, t), stage, aspect);
                continuity(last, frame, sequence, step, oldAge);
                last = frame;
            }
        }

        Frame start = null, impact = null, last = null;
        for (int step = 0; step <= 512; step++) {
            float age = step <= 128 ? cue.strike() * step / 128F : cue.strike() + (step - 128) / 48F;
            var frame = sample(pose(sequence, age, interval, cue), stage, aspect);
            if (step == 0) start = frame;
            if (step == 128) impact = frame;
            if (step <= 128) minFace = Math.min(minFace, frame.face);
            continuity(last, frame, sequence, step, -2);
            last = frame;
        }
        var idle = matrix(null, HumanoidArm.RIGHT, stage, aspect);
        check(last.tip.distance(project(position(idle, .48F, .48F), aspect)) < EPSILON, "Did not return to carry");
        float angle = (float) Math.toRadians(cue.roll());
        var expected = new Vector3f(-(float) Math.cos(angle), (float) Math.sin(angle), 0);
        var fromBody = new Vector3f(impact.bodyDirection).sub(start.bodyDirection);
        fromBody.z = 0;
        minTipDot = Math.min(minTipDot, new Vector3f(impact.tip).sub(start.tip).normalize().dot(expected));
        minGripDot = Math.min(minGripDot, new Vector3f(impact.grip).sub(start.grip).normalize().dot(expected));
        minBodyDot = Math.min(minBodyDot, fromBody.normalize().dot(expected));
    }

    public static void main(String[] args) throws Exception {
        try (var reader = new InputStreamReader(Objects.requireNonNull(BladeCameraCheck.class.getResourceAsStream(
                "/assets/absmod/animations/slashblade_baseline.json")), StandardCharsets.UTF_8)) {
            preset = BladeMotionPreset.read(reader);
        }
        for (float aspect : new float[]{9F / 16, 4F / 3, 16F / 9, 2.2F}) {
            for (int rank : new int[]{0, 3})
                for (float interval : new float[]{1.5F, 4, 12.5F})
                    for (int sequence = 1; sequence <= 6; ++sequence)
                        exercise(sequence, interval, rank, aspect);
        }
        check(maxMirror < EPSILON, "Handle or tip not mirrored");
        check(maxX < .98F && maxY < .96F, "Representative sprite point escaped viewport");
        check(minTipDot > .98F && minGripDot > .8F && minBodyDot > .98F, "Cut reversed or detached from slash plane");
        check(minFace > .10F, "Blade presented its edge instead of its face");
        System.out.printf(Locale.ROOT, "BLADE_CAMERA_OK pairs=%d mirror=%.6f turn=%.3f step=%.5f"
                + " maxX=%.4f maxY=%.4f tipDot=%.5f gripDot=%.5f bodyDot=%.5f face=%.4f%n",
                samples, maxMirror, maxDegrees, maxStep, maxX, maxY, minTipDot, minGripDot, minBodyDot, minFace);
    }
}
