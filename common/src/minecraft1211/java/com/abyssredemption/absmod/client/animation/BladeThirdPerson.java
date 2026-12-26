package com.abyssredemption.absmod.client.animation;

import com.abyssredemption.absmod.client.animation.BladeMotionPreset.Transform;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.model.geom.ModelPart;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Upper-body adaptation keeps the player's skin, walking legs, crouch and normal head tracking. */
public final class BladeThirdPerson {
    private BladeThirdPerson() {}

    public static void apply(PlayerModel<?> model, BladeMotionPreset.Pose pose, boolean left) {
        float mirror = left ? -1 : 1;
        float weight = pose.weight();
        var forward = new Quaternionf(pose.bone("body").rotation()).mul(pose.bone("torso").rotation())
                .transformPositiveZ(new Vector3f());
        float turn = -Math.clamp(forward.x, -.6F, .6F) * mirror;
        // Vanilla does not reset body.zRot between players. Never accumulate authored roll on the model.
        model.body.yRot += (turn - model.body.yRot) * weight;
        model.body.xRot -= Math.clamp(forward.y, -.15F, .15F) * weight;
        arm(model.rightArm, pose.bone(left ? "left arm" : "right arm"), weight, mirror, turn);
        arm(model.leftArm, pose.bone(left ? "right arm" : "left arm"), weight, mirror, turn);
    }

    private static void arm(ModelPart part, Transform transform, float weight, float mirror, float turn) {
        // A rigid arm has no MMD elbow. Carry its shoulder pivot with the chest, never the arm translation.
        var pivot = new Vector3f(part.x, 0, part.z).rotateY(turn * weight);
        part.x = pivot.x;
        part.z = pivot.z;
        var q = transform.rotation();
        var target = new Quaternionf(-q.x, q.y * mirror, -q.z * mirror, q.w);
        var euler = new Quaternionf().rotationZYX(part.zRot, part.yRot, part.xRot)
                .slerp(target, weight).getEulerAnglesZYX(new Vector3f());
        part.xRot = euler.x;
        part.yRot = euler.y;
        part.zRot = euler.z;
    }

    /** ItemInHandLayer has already placed the grip and will pop its own pose after one vanilla draw. */
    public static void wrist(PoseStack matrices, BladeMotionPreset.Pose pose, boolean left) {
        var wrist = pose.bone("wrist");
        if (wrist == null) return;
        float mirror = left ? -1 : 1;
        var q = wrist.rotation();
        matrices.mulPose(new Quaternionf().slerp(new Quaternionf(q.x, q.y * mirror, q.z * mirror, q.w), pose.weight()));
    }
}
