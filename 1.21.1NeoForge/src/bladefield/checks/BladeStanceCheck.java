package com.abyssredemption.absmod.client.animation;

import com.abyssredemption.absmod.client.animation.BladeMotionPreset.Pose;
import com.abyssredemption.absmod.item.BladeStage;
import com.abyssredemption.absmod.item.DarkBladeStage;
import com.abyssredemption.absmod.item.MeowBladeStage;
import com.abyssredemption.absmod.network.BladeSwingStyle;
import com.mojang.blaze3d.vertex.PoseStack;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Objects;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.builders.CubeDeformation;
import net.minecraft.client.model.geom.builders.LayerDefinition;
import net.minecraft.world.entity.HumanoidArm;
import org.joml.Vector3f;

/** Run against the release JAR and client libraries. No Minecraft window, world, or graphics context. */
public final class BladeStanceCheck {
    private static final float EPS = .0001F;
    private static int frames;
    private static float maxTipY = -Float.MAX_VALUE;
    private static float maxCrouchingY = -Float.MAX_VALUE;

    private static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private static PlayerModel<?> model(boolean slim) {
        var mesh = PlayerModel.createMesh(CubeDeformation.NONE, slim);
        var root = LayerDefinition.create(mesh, 64, 64).bakeRoot();
        return new PlayerModel<>(root, slim);
    }

    private static Vector3f sample(PlayerModel<?> model, Pose pose, boolean left, BladeStage stage) {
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
        BladeThirdPerson.apply(model, pose, left, false);
        check(model.body.zRot == .013F && support.xRot == .31F, "Body roll or occupied hand changed");

        var matrices = new PoseStack();
        model.translateToHand(left ? HumanoidArm.LEFT : HumanoidArm.RIGHT, matrices);
        var palm = new Vector3f((left ? 1 : -1) / 16F, 8F / 16, -.25F / 16)
                .mulPosition(matrices.last().pose());
        BladeThirdPerson.wrist(matrices, hand, pose, left, model.crouching, stage);
        var matrix = matrices.last().pose();
        check(matrix.isFinite() && matrix.determinant() > 0, "Degenerate or inside-out item");
        float offset = BladeThirdPerson.gripOffset(stage);
        var grip = new Vector3f(-.28F + offset, -.28F - offset, 0).mulPosition(matrix);
        check(grip.distance(palm) < EPS, "Hilt drift " + grip.distance(palm));
        var tip = new Vector3f(.48F, .48F, 0).mulPosition(matrix);
        check(tip.distance(grip) > 1.17F && tip.distance(grip) < 1.32F, "Short or stretched blade");
        if (model.crouching) {
            maxCrouchingY = Math.max(maxCrouchingY, tip.y * 16);
        } else {
            maxTipY = Math.max(maxTipY, tip.y * 16);
            for (int n = 1; n <= 24; ++n) {
                var point = new Vector3f(grip).lerp(tip, n / 24F).mul(16);
                if (point.y < -8 || point.y > 12) continue;
                check(Math.abs(point.x) >= 4 || Math.abs(point.z) >= (point.y < 0 ? 4 : 2),
                        "Blade axis crossed the central head or torso volume");
            }
        }
        ++frames;
        return tip;
    }

    private static Vector3f mirrored(PlayerModel<?> model, Pose pose, BladeStage stage) {
        var right = sample(model, pose, false, stage);
        var left = sample(model, pose, true, stage);
        check(right.distance(left.mul(-1, 1, 1)) < EPS, "Asymmetric tip " + right + " and " + left);
        return right;
    }

    private static void opening(PlayerModel<?> model, BladeMotionPreset preset, int sequence, float interval, int rank,
                                BladeStage stage, BladeChoreography.Cue cue) {
        float transition = Math.min(.85F, .31F * cue.strike());
        int oldSequence = sequence == 1 ? 5 : sequence - 1;
        var oldCue = BladeChoreography.cue(0, 0, interval, preset.roll(oldSequence), rank, BladeSwingStyle.NORMAL);
        var old = BladeChoreography.retarget(preset.sample(oldSequence, interval, interval), oldCue, interval);
        for (boolean chained : new boolean[]{false, true}) {
            var previous = new Vector3f();
            for (int frame = 0; frame <= 32; ++frame) {
                float blend = frame / 32F;
                float age = transition * blend;
                var pose = BladeChoreography.retarget(preset.sample(sequence, age, interval), cue, age);
                if (chained) {
                    var bones = new HashMap<>(pose.bones());
                    bones.replaceAll((name, bone) -> old.bone(name).blend(bone, blend));
                    pose = new Pose(bones, old.weight() + (1 - old.weight()) * blend, cue.roll());
                } else {
                    pose = new Pose(pose.bones(), .27F + .73F * blend, cue.roll());
                }
                var tip = mirrored(model, pose, stage);
                if (frame > 0) check(previous.distance(tip) < .32F, "Opening flip " + sequence + "/" + frame
                        + " rank=" + rank + " interval=" + interval + " previous=" + chained);
                previous.set(tip);
            }
        }
    }

    private static void motion(PlayerModel<?> model, BladeMotionPreset preset, int sequence, float interval, int rank) {
        boolean heavy = sequence == 6;
        var style = heavy ? BladeSwingStyle.HEAVY : BladeSwingStyle.NORMAL;
        float roll = heavy ? HeavyBladeMotion.EFFECT_ROLL : preset.roll(sequence);
        var cue = BladeChoreography.cue(0, 0, interval, roll, rank, style);
        BladeStage stage = heavy ? DarkBladeStage.STAGE_1 : rank == 0 ? MeowBladeStage.STAGE_1 : MeowBladeStage.STAGE_9;
        if (!heavy) opening(model, preset, sequence, interval, rank, stage, cue);
        var first = new Vector3f();
        var last = new Vector3f();
        var previous = new Vector3f();
        for (int frame = 0; frame <= 128; ++frame) {
            float age = frame <= 64 ? cue.strike() * frame / 64F : cue.strike() + (frame - 64) * .125F;
            var source = heavy ? HeavyBladeMotion.sample(age) : preset.sample(sequence, age, interval);
            var pose = BladeChoreography.retarget(source, cue, age);
            check(BladeThirdPerson.anchored(pose), "Missing source projection");
            var tip = mirrored(model, pose, stage);
            if (frame == 0) first.set(tip);
            if (frame == 64) last.set(tip);
            if (frame > 0) check(previous.distance(tip) < .36F, "Discontinuous tip " + sequence + "/" + frame);
            previous.set(tip);
        }

        var expected = new Vector3f((float) Math.cos(Math.toRadians(roll)), -(float) Math.sin(Math.toRadians(roll)), 0);
        var change = last.sub(first);
        check(change.dot(expected) > 1.9F && change.normalize().dot(expected) > .9F, "Wrong arc " + sequence);
        check(previous.distance(mirrored(model, BladeStance.REST, stage)) < EPS, "Recovery did not settle");
    }

    public static void main(String[] args) throws Exception {
        BladeMotionPreset preset;
        try (var reader = new InputStreamReader(Objects.requireNonNull(BladeStanceCheck.class
                .getResourceAsStream("/assets/absmod/animations/slashblade_baseline.json")), StandardCharsets.UTF_8)) {
            preset = BladeMotionPreset.read(reader);
        }
        check(!BladeThirdPerson.anchored(null), "A non-blade has a pose");
        check(!BladeThirdPerson.anchored(HeavyBladeMotion.crossCut(.6F, 1)), "Arena item draw intercepted");
        for (boolean slim : new boolean[]{false, true}) for (boolean crouched : new boolean[]{false, true}) {
            var model = model(slim);
            model.crouching = crouched;
            var idle = mirrored(model, BladeStance.REST, MeowBladeStage.STAGE_1);
            check(idle.x < -.95F && idle.y > .75F && idle.z > .55F, "Resting geometry " + idle);
            for (int rank : new int[]{0, 3}) {
                for (float interval : new float[]{1.5F, 4, 12.5F})
                    for (int sequence = 1; sequence <= 6; ++sequence)
                        motion(model, preset, sequence, interval, rank);
                for (int remaining = 12; remaining >= 1; --remaining)
                    mirrored(model, BladeChoreography.windup(remaining, .5F, rank), DarkBladeStage.STAGE_8);
            }
        }
        check(maxTipY < 24, "Blade crossed ground at rest height " + maxTipY);
        check(maxCrouchingY < 22, "Crouching blade crossed ground at " + maxCrouchingY);
        System.out.println("BLADE_STANCE_OK frames=" + frames + " maxTipY=" + maxTipY + " crouchY=" + maxCrouchingY);
    }
}
