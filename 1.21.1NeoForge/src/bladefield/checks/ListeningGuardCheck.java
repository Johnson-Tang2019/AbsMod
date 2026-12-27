package com.abyssredemption.absmod.client.animation;

import com.abyssredemption.absmod.client.animation.BladeMotionPreset.Pose;
import com.abyssredemption.absmod.item.BladeStage;
import com.abyssredemption.absmod.item.MeowBladeStage;
import com.mojang.blaze3d.vertex.PoseStack;
import java.util.Locale;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.world.entity.HumanoidArm;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** Exercise the guard separately from attacks, using the actual blade camera and wrist transforms. */
public final class ListeningGuardCheck {
    private static final float TAN_HALF_FOV = (float) Math.tan(Math.toRadians(35));
    private static final float EPSILON = .0001F;
    private static int samples, frames;
    private static float maxTipY = -Float.MAX_VALUE;
    private static float maxBodyStep, minFace = 1, minRise = Float.MAX_VALUE, minDeflect = Float.MAX_VALUE;
    private static float maxX, maxY, maxDegrees, maxStep, maxMirror;

    private record Frame(Vector3f tip, Vector3f direction) {}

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
        project(grip, aspect);
        minFace = Math.min(minFace, Math.abs(normal.dot(view)));
        ++samples;
        return new Frame(project(tip, aspect), axis);
    }

    private static PlayerModel<?> model(boolean slim) {
        var mesh = PlayerModel.createMesh(CubeDeformation.NONE, slim);
        var root = LayerDefinition.create(mesh, 64, 64).bakeRoot();
        return new PlayerModel<>(root, slim);
    }

    private static Vector3f sample(PlayerModel<?> model, Pose pose, boolean left, BladeStage stage, boolean free) {
        for (var part : new net.minecraft.client.model.geom.ModelPart[]{model.body, model.leftArm, model.rightArm})
            part.resetPose();
        model.body.xRot = model.crouching ? .5F : 0;
        model.body.yRot = 0;
        model.body.zRot = .013F;
        var hand = left ? model.leftArm : model.rightArm;
        var support = left ? model.rightArm : model.leftArm;
        if (model.crouching) {
            hand.y = 5.2F;
            hand.xRot = .4F;
        }
        support.xRot = .31F;
        BladeThirdPerson.apply(model, pose, left, free);
        check(model.body.zRot == .013F && (free || support.xRot == .31F), "Body roll or occupied hand changed");

        var matrices = new PoseStack();
        model.translateToHand(left ? HumanoidArm.LEFT : HumanoidArm.RIGHT, matrices);
        var palm = new Vector3f((left ? 1 : -1) / 16F, 8F / 16, -.25F / 16)
                .mulPosition(matrices.last().pose());
        BladeThirdPerson.wrist(matrices, hand, pose, left, model.crouching, stage);
        var matrix = matrices.last().pose();
        check(matrix.isFinite() && matrix.determinant() > 0, "Degenerate or inside-out item");
        float offset = BladeThirdPerson.gripOffset(stage);
        var grip = new Vector3f(-.28F + offset, -.28F - offset, 0).mulPosition(matrix);
        check(grip.distance(palm) < EPSILON, "Hilt drift " + grip.distance(palm));
        var tip = new Vector3f(.48F, .48F, 0).mulPosition(matrix);
        check(tip.distance(grip) > 1.17F && tip.distance(grip) < 1.32F, "Short or stretched blade");
        if (!model.crouching) {
            maxTipY = Math.max(maxTipY, tip.y * 16);
            for (int n = 1; n <= 24; ++n) {
                var point = new Vector3f(grip).lerp(tip, n / 24F).mul(16);
                if (point.y < -8 || point.y > 12) continue;
                check(Math.abs(point.x) >= 4 || Math.abs(point.z) >= (point.y < 0 ? 4 : 2),
                        "Blade axis crossed the central head or torso volume");
            }
        }
        check(tip.y * 16 < (model.crouching ? 22 : 24), "Tip below ground");
        ++frames;
        return tip;
    }

    private static Vector3f mirrored(PlayerModel<?> model, Pose pose, BladeStage stage, boolean free) {
        var right = sample(model, pose, false, stage, free);
        var left = sample(model, pose, true, stage, free);
        check(right.distance(left.mul(-1, 1, 1)) < EPSILON, "Asymmetric tip " + right + " and " + left);
        return right;
    }

    private static void compare(Frame previous, Frame next) {
        if (previous == null) return;
        float step = previous.tip.distance(next.tip);
        float turn = (float) Math.toDegrees(Math.acos(Math.clamp(previous.direction.dot(next.direction), -1, 1)));
        maxDegrees = Math.max(maxDegrees, turn);
        maxStep = Math.max(maxStep, step);
        check(turn < 8 && step < .10F, "First-person discontinuity");
    }

    private static void compare(Vector3f previous, Vector3f tip) {
        if (previous == null) return;
        float step = previous.distance(tip);
        maxBodyStep = Math.max(maxBodyStep, step);
        check(step < .32F, "Third-person discontinuity");
    }

    private static void camera(BladeStage stage, float aspect) {
        // Both the lifting axis and the impact axis must remain smooth, even for an early impact.
        var previousRow = new Frame[129];
        var idle = sample(null, stage, aspect);
        Frame high = null;
        for (int v = 0; v <= 32; ++v) {
            Frame previous = idle;
            for (int i = 1; i <= 128; ++i) {
                var next = sample(ListeningGuardMotion.sample(i / 128F, v / 32F), stage, aspect);
                compare(previous, next);
                compare(previousRow[i], next);
                previous = previousRow[i] = next;
            }
            if (v == 0) {
                high = previous;
                minRise = Math.min(minRise, high.tip.distance(idle.tip));
            }
            if (v == 32) minDeflect = Math.min(minDeflect, previous.tip.distance(high.tip));
        }
        check(sample(null, stage, aspect).tip.distance(idle.tip) < EPSILON, "Carry changed after guard");
    }

    private static void body(BladeStage stage, PlayerModel<?> player, boolean free) {
        var previousRow = new Vector3f[129];
        var idle = mirrored(player, BladeStance.REST, stage, free);
        for (int v = 0; v <= 32; ++v) {
            Vector3f previous = idle;
            for (int i = 1; i <= 128; ++i) {
                var pose = ListeningGuardMotion.sample(i / 128F, v / 32F);
                check(BladeThirdPerson.anchored(pose), "Missing edge projection");
                var next = mirrored(player, pose, stage, free);
                compare(previous, next);
                compare(previousRow[i], next);
                previous = previousRow[i] = next;
            }
        }
        check(mirrored(player, BladeStance.REST, stage, free).distance(idle) < EPSILON, "Rest changed after guard");
    }

    public static void main(String[] args) {
        check(ListeningGuardMotion.sample(0, 1) == null && ListeningGuardMotion.sample(-1, 0) == null
                && ListeningGuardMotion.sample(Float.NaN, 0) == null
                && ListeningGuardMotion.sample(1, Float.POSITIVE_INFINITY) == null, "Invalid pose accepted");
        for (var stage : new MeowBladeStage[]{MeowBladeStage.STAGE_1, MeowBladeStage.STAGE_9}) {
            for (float aspect : new float[]{9F / 16, 4F / 3, 16F / 9, 2.2F}) camera(stage, aspect);
            for (boolean slim : new boolean[]{false, true}) for (boolean crouching : new boolean[]{false, true}) {
                var model = model(slim);
                // Crouching and a busy off-hand are stress tests, not legal entry conditions.
                model.crouching = crouching;
                body(stage, model, true);
                body(stage, model, false);
            }
        }
        check(maxMirror < EPSILON && maxX < .98F && maxY < .96F && minFace > .10F, "Bad hand projection");
        check(minRise > .20F && minDeflect > .10F, "Indistinguishable blade poses");
        System.out.printf(Locale.ROOT, "GUARD_GEOMETRY_OK pairs=%d body=%d x=%.4f y=%.4f face=%.4f turn=%.4f"
                        + " step=%.5f bodyStep=%.5f mirror=%.6f rise=%.4f deflect=%.4f tipY=%.4f%n",
                samples, frames, maxX, maxY, minFace, maxDegrees, maxStep, maxBodyStep, maxMirror, minRise, minDeflect, maxTipY);
    }
}
