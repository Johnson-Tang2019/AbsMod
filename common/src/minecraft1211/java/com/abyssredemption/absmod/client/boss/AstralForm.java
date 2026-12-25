package com.abyssredemption.absmod.client.boss;

import com.abyssredemption.absmod.client.boss.HartMesh.Builder;
import com.abyssredemption.absmod.client.boss.HartMesh.Vec;
import java.util.function.Consumer;

import static com.abyssredemption.absmod.client.boss.AstralForm.Material.*;

/** Rest positions are in metres, with the ground at y=0 and forward along -Z. */
abstract class AstralForm {
    static final int[] SIDES = {-1, 1};

    enum Material implements HartMesh.Paint {
        CARAPACE(0, 0), MAGMA(1, 0), CINDER(2, 0), GOLD(3, 0),
        SCARLET(0, 1), FLAME(1, 1), ROSE(2, 1), DOWN(3, 1),
        NIGHT(0, 2), AURORA(1, 2), PEARL(2, 2), NEBULA(3, 2),
        SCALE(0, 3), MIRROR(1, 3), OPAL(2, 3), AMETHYST(3, 3),
        INK(7, 728, 28, 749), GLINT(1072, 529, 1087, 549);

        private final int x, y, width, height;

        Material(int col, int row) {
            this(col*313+8, row*313+8, col*313+305, row*313+305);
        }

        Material(int left, int top, int right, int bottom) {
            x = left;
            y = top;
            width = right - x;
            height = bottom - y;
        }

        @Override public float u(double t) { return (float) ((x + t*width) / 1254); }
        @Override public float v(double t) { return (float) ((y + t*height) / 1254); }
    }

    /** Calculated from the current entity every draw. No per-entity animation history is retained. */
    static final class Motion {
        double time, look, breath, brace, rush, raise, slam, ascend, cast, release, recovery, phase;
    }

    abstract void render(GuardianRig rig, Motion m);

    static HartMesh[] mesh(Consumer<Builder> source) {
        var builder = new Builder();
        source.accept(builder);
        return builder.bake();
    }

    static void gem(Builder b, Material paint, double x, double y, double z,
                    double width, double height, double depth) {
        b.sweep(paint, 15, Vec.X, 6, x,y-height,z,.001,.001, x,y,z,width,depth, x,y+height,z,.001,.001);
    }

    /** A raised bezel, iris, pupil and pinpoint reflection, visible in profile and from the front. */
    static void eye(Builder b, Material iris, int side, double x, double y, double z, double r, double slit) {
        b.oval(INK, 10, x*side,y,z, r*1.14,r,r*1.09);
        b.oval(iris, 14, (x+r*.25)*side,y,z-r*.29, r*.96,r*.84,r*.97);
        b.oval(INK, 10, (x+r*.74)*side,y,z-r*.91, r*slit,r*.67,r*slit);
        b.ellipsoid(GLINT, 15, (x+r*.84)*side,y+r*.4,z-r*1.13, r*.18,r*.18,r*.18,5,7);
    }

    static void ornament(GuardianRig rig, HartMesh[] group, double x, double y, double z, double scale) {
        if (scale <= .001) return;
        rig.stack.pushPose();
        rig.grow(x,y,z,scale);
        rig.draw(group);
        rig.pop();
    }
}
