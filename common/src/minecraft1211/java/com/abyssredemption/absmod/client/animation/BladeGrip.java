package com.abyssredemption.absmod.client.animation;

import com.abyssredemption.absmod.item.BladeStage;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.world.entity.HumanoidArm;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Position the actual sprite's handle at a camera-space hardpoint. The blade is rendered once. */
public final class BladeGrip {
    private BladeGrip() {}

    public static void firstPerson(PoseStack stack, BladeMotionPreset.Pose pose, HumanoidArm arm,
                                   BladeStage stage, float aspect) {
        firstPerson(stack, pose, arm, stage, aspect, BladeFraming.DEFAULT);
    }

    public static void firstPerson(PoseStack stack, BladeMotionPreset.Pose pose, HumanoidArm arm,
                                   BladeStage stage, float aspect, BladeFraming framing) {
        boolean animated = pose != null && pose.bone("grip") != null;
        var frame = animated ? BladeView.blend(pose) : BladeView.carry();
        if (pose != null && !animated) {
            // Arena finishers supply their own authored transform and can carry a non-blade item.
            var transform = pose.bone("blade");
            var p = transform.position();
            var q = transform.rotation();
            frame = frame.blend(new BladeMotionPreset.Transform(
                    new Vector3f(-p.x * .035F, p.y * .035F - .65F, -1.15F - p.z * .02F),
                    new Quaternionf(-q.x, q.y, -q.z, q.w)), pose.weight());
        }

        place(stack, frame, arm, stage, aspect, framing, BladeFraming.influence(pose));
    }

    static void project(PoseStack stack, WristTrack.Point wrist, HumanoidArm arm,
                        BladeStage stage, float aspect, BladeFraming framing) {
        stack.translate(0, -.6F * wrist.lowering(), 0);
        place(stack, BladeView.frame(wrist), arm, stage, aspect, framing, wrist.home());
    }

    private static void place(PoseStack stack, BladeMotionPreset.Transform frame, HumanoidArm arm,
                              BladeStage stage, float aspect, BladeFraming framing, float influence) {
        float mirror = arm == HumanoidArm.RIGHT ? 1 : -1;
        var position = frame.position();
        var rotation = frame.rotation();
        float length = .99F;
        // Minecraft's hand pass uses its own projection. Compensate for portrait and 4:3 windows
        // with depth instead of changing the weapon on screen or hiding the other hand.
        float width = .64F * Math.clamp(aspect, .55F, 2.2F);
        float push = 0;
        var axis = rotation.transformPositiveX(new Vector3f()).mul(length);
        for (int i = 0; i < 2; i++) {
            var point = new Vector3f(position).fma(i == 0 ? -.30F : 1.075F, axis);
            float projected = Math.max(Math.abs(point.x) / width, Math.max(-point.y / .46F, point.y / .59F));
            push = Math.max(push, point.z + projected);
        }
        stack.translate(position.x * mirror, position.y, position.z - push);
        if (stage != null && !framing.equals(BladeFraming.DEFAULT))
            framing.apply(stack, influence, mirror, aspect, push - position.z);
        stack.mulPose(new Quaternionf(rotation.x, rotation.y * mirror, rotation.z * mirror, rotation.w));
        // Mirroring depth with X preserves front-face winding for left-handed players.
        stack.scale(length * mirror, .77F, .14F * mirror);
        stack.mulPose(Axis.ZP.rotationDegrees(-45));
        float offset = stage == null ? 0 : BladeThirdPerson.gripOffset(stage);
        stack.translate(.28F - offset, .28F + offset, 0);
    }
}
