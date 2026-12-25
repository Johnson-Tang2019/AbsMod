package com.abyssredemption.absmod.client.boss;

import java.util.ArrayList;
import java.util.List;

/**
 * An immutable indexed quad mesh in metres. Longitudinal splines carry an elliptical section.
 * Each species supplies UV windows into its own atlases. No image is generated at runtime.
 */
final class HartMesh {
    private static final double TAU = 2 * Math.PI;
    static final int STRIDE = 8;
    final float[] vertices;
    final int[] quads;
    final int minimumLight;

    interface Paint {
        float u(double t);
        float v(double t);
        default boolean alongAxis() { return false; }
    }

    enum Surface implements Paint {
        IVORY(14, 23, 611, 314),
        BLUSH(20, 330, 606, 610),
        COAT(18, 42, 615, 610),
        OPAL(646, 610, 1235, 19),
        ICE(678, 224, 1217, 18),
        QUARTZ(642, 610, 1239, 364),
        GOLD(9, 642, 148, 1177),
        RIBBON(161, 643, 306, 1244),
        OBSIDIAN(322, 638, 434, 972),
        SKY(481, 655, 616, 1219),
        EYE(637, 681, 1250, 1117);

        private final int left, top, width, height;

        Surface(int left, int top, int right, int bottom) {
            this.left = left;
            this.top = top;
            width = right - left;
            height = bottom - top;
        }

        public float u(double t) { return (float) ((left + width * t) / 1254); }
        public float v(double t) { return (float) ((top + height * t) / 1254); }
        public boolean alongAxis() { return this == COAT; }
    }

    record Vec(double x, double y, double z) {
        static final Vec X = new Vec(1, 0, 0);
        static final Vec Y = new Vec(0, 1, 0);
        static final Vec Z = new Vec(0, 0, 1);

        Vec plus(Vec a) { return new Vec(x+a.x, y+a.y, z+a.z); }
        Vec minus(Vec a) { return new Vec(x-a.x, y-a.y, z-a.z); }
        Vec times(double t) { return new Vec(x*t, y*t, z*t); }
        double dot(Vec a) { return x*a.x + y*a.y + z*a.z; }
        Vec cross(Vec a) { return new Vec(y*a.z-z*a.y, z*a.x-x*a.z, x*a.y-y*a.x); }
        Vec unit() {
            double length = Math.sqrt(dot(this));
            if (!(length > 1e-10)) throw new IllegalArgumentException("Degenerate Moonveil surface");
            return times(1/length);
        }
        Vec projectOntoPlane(Vec normal) {
            return minus(normal.times(normal.dot(this))).unit();
        }
    }

    record Sample(Vec point, double u, double v) {}

    @FunctionalInterface
    interface Chart { Sample at(double along, double around); }

    private HartMesh(Paint material, int minimumLight, int steps, int sides, boolean loop,
                     boolean reverse, Chart chart) {
        this.minimumLight = minimumLight;
        int columns = sides + 1;
        int size = (steps + 1)*columns;
        vertices = new float[size*STRIDE];
        quads = new int[steps*sides*4];
        Vec[] points = new Vec[size];
        for (int i=0; i<=steps; i++) for (int j=0; j<=sides; j++) {
            int id = i*columns+j;
            Sample sample = chart.at((double)i/steps, (double)j/sides);
            points[id] = sample.point;
            vertices[id*STRIDE+3] = material.u(sample.u);
            vertices[id*STRIDE+4] = material.v(sample.v);
        }
        int cursor = 0;
        for (int i=0; i<=steps; i++) for (int j=0; j<=sides; j++) {
            int id = i*columns+j;
            int base = id*STRIDE;
            Vec point = points[id];
            Vec along = points[i == steps ? id : id+columns].minus(points[i == 0 ? id : id-columns]);
            Vec radial = points[j == sides ? (loop ? id-sides+1 : id) : id+1]
                    .minus(points[j == 0 ? (loop ? id+sides-1 : id) : id-1]);
            Vec normal = (reverse ? along.cross(radial) : radial.cross(along)).unit();
            vertices[base] = (float)point.x;
            vertices[base+1] = (float)point.y;
            vertices[base+2] = (float)point.z;
            vertices[base+5] = (float)normal.x;
            vertices[base+6] = (float)normal.y;
            vertices[base+7] = (float)normal.z;
            if (i == steps || j == sides) continue;
            quads[cursor++] = base;
            quads[cursor++] = base + (reverse ? columns : 1)*STRIDE;
            quads[cursor++] = base + (columns+1)*STRIDE;
            quads[cursor++] = base + (reverse ? 1 : columns)*STRIDE;
        }
    }

    static final class Builder {
        private final List<HartMesh> parts = new ArrayList<>();
        private static final int SPLINE_STEPS = 3;

        HartMesh[] bake() { return parts.toArray(HartMesh[]::new); }

        void patch(Paint paint, int light, int rows, int columns, boolean reverse, Chart chart) {
            parts.add(new HartMesh(paint, light, rows, columns, false, reverse, chart));
        }

        void oval(Paint paint, int light, double x, double y, double z, double rx, double ry, double rz) {
            ellipsoid(paint, light, x, y, z, rx, ry, rz, 8, 12);
        }

        void ellipsoid(Paint paint, int light, double x, double y, double z, double rx, double ry,
                       double rz, int rings, int sides) {
            parts.add(new HartMesh(paint, light, rings, sides, true, false, (t, f) -> {
                double a = (t-.5)*(Math.PI-.012);
                double theta = TAU*f;
                return new Sample(new Vec(x+rx*Math.cos(a)*Math.cos(theta), y+ry*Math.sin(a),
                        z-rz*Math.cos(a)*Math.sin(theta)), f, t);
            }));
        }

        // Sweep a circular branch. Each knot is x, y, z, radius.
        void tine(Paint paint, int light, Vec reference, double... knots) {
            if (knots.length % 4 != 0) throw new IllegalArgumentException("Expected round sections");
            double[] profile = new double[knots.length/4*5];
            for (int i=0, j=0; i<knots.length; i+=4, j+=5) {
                System.arraycopy(knots, i, profile, j, 4);
                profile[j+4] = knots[i+3];
            }
            sweep(paint, light, reference, 8, profile);
        }

        // Each section is x, y, z, radius along the reference axis, perpendicular radius.
        void sweep(Paint paint, int light, Vec reference, int sides, double... profile) {
            if (profile.length < 10 || profile.length % 5 != 0) throw new IllegalArgumentException("Expected sections");
            int rows = (profile.length/5-1)*SPLINE_STEPS;
            Vec[] centers = new Vec[rows+1];
            for (int i=0; i<=rows; i++) {
                centers[i] = new Vec(value(profile, 0, i), value(profile, 1, i), value(profile, 2, i));
            }
            Vec[] major = new Vec[rows+1];
            Vec[] minor = new Vec[rows+1];
            for (int i=0; i<=rows; i++) {
                Vec tangent = centers[Math.min(i+1,rows)].minus(centers[Math.max(0,i-1)]).unit();
                Vec axis = i == 0 ? reference : major[i-1];
                major[i] = axis.projectOntoPlane(tangent);
                minor[i] = tangent.cross(major[i]);
            }
            parts.add(new HartMesh(paint, light, rows, sides, true, false, (t, f) -> {
                int i = (int)Math.round(t*rows);
                double a = f*TAU;
                Vec p = centers[i].plus(major[i].times(Math.cos(a)*Math.max(.0007,value(profile,3,i))))
                        .plus(minor[i].times(Math.sin(a)*Math.max(.0007,value(profile,4,i))));
                if (paint.alongAxis()) return new Sample(p, t, .5+.5*Math.sin(a));
                return new Sample(p, f, t);
            }));
        }

        private static double value(double[] data, int index, int row) {
            int max = data.length / 5 - 1;
            int i = row / SPLINE_STEPS;
            double t = (double)(row % SPLINE_STEPS) / SPLINE_STEPS;
            double a = data[Math.max(i-1,0)*5+index];
            double b = data[i*5+index];
            double c = data[Math.min(i+1,max)*5+index];
            double d = data[Math.min(i+2,max)*5+index];
            return b+.5*t*(c-a+t*(2*a-5*b+4*c-d+t*(3*(b-c)+d-a)));
        }
    }
}
