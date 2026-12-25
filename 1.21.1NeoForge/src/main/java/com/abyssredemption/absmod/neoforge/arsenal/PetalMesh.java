package com.abyssredemption.absmod.neoforge.arsenal;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.tacz.guns.client.model.bedrock.BedrockCube;
import net.minecraft.util.FastColor;
import java.util.Arrays;
import org.joml.Vector3f;

/**
 * An immutable indexed surface in a single TaCZ bone. Positions use that bone's local coordinates.
 * The BedrockCube API accepts vertex streams, including smooth meshes with individual vertex normals.
 */
final class PetalMesh implements BedrockCube {
    private static final int STRIDE = 8;
    private final float[] vertices;
    private final int[] indices;

    record Point(double x, double y, double z, double u, double v) {}

    @FunctionalInterface
    interface Surface {
        Point sample(double along, double across);
    }

    PetalMesh(int length, int width, boolean wrap, boolean reverse, Surface surface) {
        int columns = width + 1;
        vertices = new float[(length + 1) * columns * STRIDE];
        indices = new int[length * width * 4];
        var normal = new Vector3f();
        var tangent = new Vector3f();
        for (int i = 0; i <= length; i++) {
            for (int j = 0; j <= width; j++) {
                var point = surface.sample((double) i / length, (double) j / width);
                int base = (i * columns + j) * STRIDE;
                vertices[base] = (float) (point.x / 16);
                vertices[base + 1] = (float) (point.y / 16);
                vertices[base + 2] = (float) (point.z / 16);
                vertices[base + 3] = (float) (point.u / 2172);
                vertices[base + 4] = (float) (point.v / 1978);
            }
        }
        int at = 0;
        for (int i = 0; i <= length; i++) {
            for (int j = 0; j <= width; j++) {
                int a = i * columns + j;
                int v = a * STRIDE;
                int left = j == 0 ? wrap ? a + width - 1 : a : a - 1;
                int right = j == width ? wrap ? a - width + 1 : a : a + 1;
                vector(normal, left, right);
                vector(tangent, i == 0 ? a : a - columns, i == length ? a : a + columns);
                normal.cross(tangent);
                if (normal.lengthSquared() < 1e-18f) normal.set(1, 0, 0);
                normal.normalize(reverse ? -1F : 1F);
                vertices[v + 5] = normal.x;
                vertices[v + 6] = normal.y;
                vertices[v + 7] = normal.z;
                if (i == length || j == width) continue;
                indices[at++] = v;
                indices[at++] = v + STRIDE * (reverse ? columns : 1);
                indices[at++] = v + STRIDE * (columns + 1);
                indices[at++] = v + STRIDE * (reverse ? 1 : columns);
            }
        }
    }

    private PetalMesh(float[] data, int[] quads) {
        vertices = data;
        indices = quads;
    }

    /** Cull the part of the gun visible through the optical window, only for the aligned eye.
     *  The tangent plane follows the lower lip of the eyepiece in rig space. */
    PetalMesh belowLens(double pivotY, double pivotZ) {
        int[] visible = new int[indices.length];
        int size = 0;
        for (int i = 0; i < indices.length; i += 4) {
            boolean inside = false;
            for (int j = 0; j < 4; ++j) {
                int offset = indices[i+j];
                double y = pivotY - vertices[offset+1]*16;
                double z = pivotZ + vertices[offset+2]*16;
                if (y > 12.41 - .164*(17.23-z)) {
                    inside = true;
                    break;
                }
            }
            if (!inside) {
                System.arraycopy(indices, i, visible, size, 4);
                size += 4;
            }
        }
        return new PetalMesh(vertices, Arrays.copyOf(visible, size));
    }

    private void vector(Vector3f dst, int from, int to) {
        int a = from * STRIDE, b = to * STRIDE;
        dst.set(vertices[b] - vertices[a], vertices[b+1] - vertices[a+1], vertices[b+2] - vertices[a+2]);
    }

    @Override
    public void compile(PoseStack.Pose pose, VertexConsumer consumer, int light, int overlay,
                        float red, float green, float blue, float alpha) {
        int color = FastColor.ARGB32.colorFromFloat(alpha, red, green, blue);
        var m = pose.pose();
        var n = pose.normal();
        var v = vertices;
        for (int index : indices) {
            float x = v[index], y = v[index+1], z = v[index+2];
            float a = v[index+5], b = v[index+6], c = v[index+7];
            consumer.addVertex(
                    m.m00()*x + m.m10()*y + m.m20()*z + m.m30(),
                    m.m01()*x + m.m11()*y + m.m21()*z + m.m31(),
                    m.m02()*x + m.m12()*y + m.m22()*z + m.m32(),
                    color, v[index+3], v[index+4], overlay, light,
                    n.m00()*a + n.m10()*b + n.m20()*c,
                    n.m01()*a + n.m11()*b + n.m21()*c,
                    n.m02()*a + n.m12()*b + n.m22()*c);
        }
    }
}
