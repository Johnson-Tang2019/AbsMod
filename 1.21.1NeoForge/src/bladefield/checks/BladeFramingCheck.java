package com.abyssredemption.absmod.client.animation;

import com.abyssredemption.absmod.client.animation.BladeMotionPreset.Pose;
import com.abyssredemption.absmod.item.BladeStage;
import com.abyssredemption.absmod.item.DarkBladeStage;
import com.abyssredemption.absmod.item.MeowBladeStage;
import com.abyssredemption.absmod.network.BladeSwingStyle;
import com.mojang.blaze3d.vertex.PoseStack;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Objects;
import net.minecraft.world.entity.HumanoidArm;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Independent CPU check against the packaged, unchanged blade assets. No packets or world. */
public final class BladeFramingCheck {
    private static final float EPS = .0001F, TAN = (float) Math.tan(Math.toRadians(35));
    private static int samples, idle;
    private static float mirror, maxStep, maxGripX, maxGripY, maxError;
    private static BladeMotionPreset preset;

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static Matrix4f view(Pose pose, HumanoidArm hand, BladeStage stage, float aspect, BladeFraming framing) {
        var stack = new PoseStack();
        BladeGrip.firstPerson(stack, pose, hand, stage, aspect, framing);
        var m = stack.last().pose();
        check(m.isFinite() && m.determinant() > 0, "Degenerate projection or inverted winding");
        return m;
    }

    private static Vector3f projected(Matrix4f matrix, float x, float y) {
        var p = new Vector3f(x, y, 0).mulPosition(matrix);
        check(p.isFinite() && p.z < -.1F, "Hand or tip crossed the near plane");
        return new Vector3f(p.x, p.y, 0).div(-p.z);
    }

    private static Vector3f grip(Matrix4f matrix, BladeStage stage) {
        float d = BladeThirdPerson.gripOffset(stage);
        return projected(matrix, -.28F + d, -.28F - d);
    }

    private static Vector3f project(Pose pose, BladeStage stage, float aspect, BladeFraming framing) {
        var right = view(pose, HumanoidArm.RIGHT, stage, aspect, framing);
        var left = view(pose, HumanoidArm.LEFT, stage, aspect, framing);
        var tip = projected(right, .48F, .48F);
        var handle = grip(right, stage);
        var otherTip = projected(left, .48F, .48F).mul(-1, 1, 1);
        var otherHandle = grip(left, stage).mul(-1, 1, 1);
        mirror = Math.max(mirror, Math.max(tip.distance(otherTip), handle.distance(otherHandle)));
        if (pose == null) {
            ++idle;
            var original = grip(view(null, HumanoidArm.RIGHT, stage, aspect, BladeFraming.DEFAULT), stage);
            float dx = (handle.x - original.x) / (aspect * TAN);
            float dy = (handle.y - original.y) / TAN;
            maxError = Math.max(maxError, Math.max(Math.abs(dx - framing.outward() * .01F),
                    Math.abs(dy - framing.lift() * .01F)));
            check(handle.x > 0 && handle.y < 0, "Resting grip moved across the reticle");
            maxGripX = Math.max(maxGripX, handle.x / (aspect * TAN));
            maxGripY = Math.max(maxGripY, -handle.y / TAN);
        } else if (BladeFraming.influence(pose) <= 0) {
            check(right.equals(view(pose, HumanoidArm.RIGHT, stage, aspect, BladeFraming.DEFAULT)),
                    "Active blade transform changed");
        }
        ++samples;
        return tip;
    }

    private static void swing(int sequence, BladeStage stage, float aspect, BladeFraming framing, Vector3f rest) {
        int rank = stage.number() == 1 ? 0 : 3;
        float interval = rank == 0 ? 12.5F : 1.5F;
        var cue = BladeChoreography.cue(0, 0, interval, preset.roll(sequence), rank, BladeSwingStyle.NORMAL);
        Vector3f previous = null;
        float opening = Math.min(.85F, .31F * cue.strike());
        // Match BladeCameraCheck: give the short initial blend its own 128 steps.
        for (int frame = 0; frame <= 640; ++frame) {
            float t = frame <= 128 ? opening * frame / 128F
                    : frame <= 256 ? opening + (cue.strike() - opening) * (frame - 128) / 128F
                    : cue.strike() + (frame - 256) / 48F;
            var pose = BladeChoreography.retarget(preset.sample(sequence, t, interval), cue, t);
            if (t < opening) pose = new Pose(pose.bones(), .27F + .73F * t / opening, pose.effectRoll());
            if (t >= opening && t <= cue.strike())
                check(BladeFraming.influence(pose) == 0, "Carry leaked into the cut");
            var now = project(pose, stage, aspect, framing);
            if (previous != null) maxStep = Math.max(maxStep, previous.distance(now));
            previous = now;
        }
        check(previous.distance(rest) < EPS, "Recovery diverged from calibrated carry");
    }

    public static void main(String[] args) throws Exception {
        try (var reader = new InputStreamReader(Objects.requireNonNull(BladeFramingCheck.class.getResourceAsStream(
                "/assets/absmod/animations/slashblade_baseline.json")), StandardCharsets.UTF_8)) {
            preset = BladeMotionPreset.read(reader);
        }
        for (float aspect : new float[]{9F / 16, 4F / 3, 16F / 9, 2.2F}) {
            for (int mask = 0; mask < 16; ++mask) {
                var framing = BladeFraming.DEFAULT;
                for (var control : BladeFraming.Control.values())
                    framing = framing.with(control, (mask & 1 << control.ordinal()) == 0 ? control.min : control.max);
                for (BladeStage stage : new BladeStage[]{MeowBladeStage.STAGE_1, MeowBladeStage.STAGE_9,
                        DarkBladeStage.STAGE_1, DarkBladeStage.STAGE_8}) {
                    var rest = project(null, stage, aspect, framing);
                    for (int sequence = 1; sequence <= 5; ++sequence) swing(sequence, stage, aspect, framing, rest);
                    project(ListeningGuardMotion.sample(1, 0), stage, aspect, framing);
                    project(ListeningGuardMotion.sample(1, 1), stage, aspect, framing);
                    project(HeavyBladeMotion.crossCut(.5F, 1), stage, aspect, framing);
                }
            }
        }
        System.out.printf(Locale.ROOT, "BLADE_VIEW_MATH pairs=%d idle=%d step=%.5f mirror=%.6f error=%.6f"
                + " gripX=%.4f gripY=%.4f%n", samples, idle, maxStep, mirror, maxError, maxGripX, maxGripY);
        check(mirror < EPS && maxError < EPS && maxGripX < .9F && maxGripY < .9F, "Handle offset");
        check(maxStep < .10F, "Sampling jump");
    }
}
