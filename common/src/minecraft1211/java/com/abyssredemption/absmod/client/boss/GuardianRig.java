package com.abyssredemption.absmod.client.boss;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.math.Axis;

/** A single render pass over prebuilt meshes. Every joint inherits the parent transform. */
final class GuardianRig {
    final PoseStack stack;
    private final VertexConsumer buffer;
    private final int light, overlay, color;
    private final boolean luminous;

    GuardianRig(PoseStack stack, VertexConsumer buffer, int light, int overlay, int color, boolean luminous) {
        this.stack = stack;
        this.buffer = buffer;
        this.light = light;
        this.overlay = overlay;
        this.color = color;
        this.luminous = luminous;
    }

    void joint(double x, double y, double z, double pitch, double yaw, double roll) {
        stack.pushPose();
        stack.translate(x,y,z);
        if (yaw != 0) stack.mulPose(Axis.YP.rotation((float)yaw));
        if (pitch != 0) stack.mulPose(Axis.XP.rotation((float)pitch));
        if (roll != 0) stack.mulPose(Axis.ZP.rotation((float)roll));
        stack.translate(-x,-y,-z);
    }

    void grow(double x, double y, double z, double scale) {
        stack.translate(x,y,z);
        stack.scale((float)scale,(float)scale,(float)scale);
        stack.translate(-x,-y,-z);
    }

    void pop() {
        stack.popPose();
    }

    void draw(HartMesh[] group) {
        var pose = stack.last();
        var m = pose.pose();
        var n = pose.normal();
        for (var patch : group) {
            if (luminous && patch.minimumLight < 14) continue;
            int illumination = light & 0xffff0000 | Math.max(light & 0xffff, patch.minimumLight << 4);
            var v = patch.vertices;
            for (int index : patch.quads) {
                float x = v[index], y = v[index+1], z = v[index+2];
                float a = v[index+5], b = v[index+6], c = v[index+7];
                buffer.addVertex(
                        m.m00()*x + m.m10()*y + m.m20()*z + m.m30(),
                        m.m01()*x + m.m11()*y + m.m21()*z + m.m31(),
                        m.m02()*x + m.m12()*y + m.m22()*z + m.m32(),
                        color, v[index+3], v[index+4], overlay, illumination,
                        n.m00()*a + n.m10()*b + n.m20()*c,
                        n.m01()*a + n.m11()*b + n.m21()*c,
                        n.m02()*a + n.m12()*b + n.m22()*c);
            }
        }
    }
}
