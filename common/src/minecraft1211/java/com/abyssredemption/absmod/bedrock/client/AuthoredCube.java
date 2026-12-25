package com.abyssredemption.absmod.bedrock.client;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.util.Set;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.core.Direction;
import org.joml.Vector3f;

/**
 * ModelPart still owns the pose hierarchy, visibility and transforms. Emit the baked
 * faces directly because optimizers such as Sodium cache the constructor's box and
 * UV layout before our per-face atlas coordinates and mesh vertices are installed.
 */
public final class AuthoredCube extends ModelPart.Cube {
    public AuthoredCube(float x, float y, float z, float dx, float dy, float dz, Set<Direction> sides) {
        super(0, 0, x, y, z, dx, dy, dz, 0, 0, 0, false, 1, 1, sides);
    }

    @Override
    public void compile(PoseStack.Pose pose, VertexConsumer out, int light, int overlay, int color) {
        var point = new Vector3f();
        var normal = new Vector3f();
        for (var face : polygons) {
            pose.transformNormal(face.normal, normal);
            for (var vertex : face.vertices) {
                point.set(vertex.pos).mul(1.0F / 16);
                pose.pose().transformPosition(point);
                out.addVertex(point.x, point.y, point.z, color, vertex.u, vertex.v, overlay, light,
                        normal.x, normal.y, normal.z);
            }
        }
    }
}
