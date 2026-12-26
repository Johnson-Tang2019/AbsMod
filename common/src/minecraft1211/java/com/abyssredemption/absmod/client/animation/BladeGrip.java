package com.abyssredemption.absmod.client.animation;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;
import net.minecraft.world.entity.HumanoidArm;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Calibration for the existing diagonal 2D Meow Blade sprites, without a sheath asset. */
public final class BladeGrip {
    private BladeGrip() {}
    public static void firstPerson(PoseStack stack,BladeMotionPreset.Pose pose,HumanoidArm arm) {
        float mirror=arm==HumanoidArm.RIGHT?1:-1;
        var position=new Vector3f(.62F*mirror,-.68F,-1.35F);
        // Keep the resting blade outside the aiming area, with a slight perspective turn.
        var rotation=Axis.YP.rotationDegrees(-18*mirror).mul(Axis.ZP.rotationDegrees(58*mirror));
        float size=.78F;
        if(pose!=null) {
            size+=.07F*pose.weight();
            var grip = pose.bone("grip");
            if (grip != null) {
                var p = grip.position();
                var q = grip.rotation();
                position.lerp(new Vector3f(p.x * mirror, p.y, p.z), pose.weight());
                rotation.slerp(new Quaternionf(q.x, q.y * mirror, q.z * mirror, q.w), pose.weight());
                // Bring the grip back to the lower quarter during the return, then release it to idle.
                position.y += Math.max(0, .34F * position.z - position.y) * pose.weight();
                // During steep cuts, extend the wrist away from the camera before the tip hits the
                // lower edge of the default 70-degree hand projection. Keep the resting grip untouched.
                var tip = rotation.transformPositiveX(new Vector3f()).mul(mirror * size * 1.075F).add(position);
                float overshoot = Math.max(0, .47F * tip.z - tip.y);
                position.add(0, overshoot * .53F, -overshoot);
            } else {
                // Arena finishers still supply their own authored blade-space transform.
                var transform = pose.bone("blade");
                var p = transform.position();
                var q = transform.rotation();
                position.lerp(new Vector3f(-p.x * .035F * mirror, p.y * .035F - .65F, -1.15F - p.z * .02F), pose.weight());
                rotation.slerp(new Quaternionf(-q.x, q.y * mirror, -q.z * mirror, q.w), pose.weight());
            }
        }
        stack.translate(position.x,position.y,position.z);
        stack.mulPose(rotation);
        stack.mulPose(Axis.ZP.rotationDegrees(-45*mirror));
        // Reflect depth together with X. An X-only reflection reverses winding on the culled item
        // sheet, exposing the inside faces of every extruded pixel along a left-handed blade.
        stack.scale(size * mirror, size, .12F * mirror);
        stack.translate(.28F,.28F,0);
    }
}
