package com.abyssredemption.absmod.client;

import com.abyssredemption.absmod.client.animation.BladeChoreography;
import com.abyssredemption.absmod.growth.BladeColor;
import com.abyssredemption.absmod.network.BladeSwingStyle;
import net.minecraft.world.phys.Vec3;

/** Original, texture-free curved ribbons. All inputs are immutable frame snapshots. */
public final class MeowSlashGeometry {
    public static final int LIFETIME = 18;
    public static final int MOTE_COUNT = 32;
    private static final int SEGMENTS = 42;
    private static final int WIDTH_STEPS = 2;

    private MeowSlashGeometry() {}

    public record Slash(Vec3 origin, Vec3 right, Vec3 forward, Vec3 up,
                        float age, float scale, int direction, BladeSwingStyle style, float strike, int rank,
                        BladeColor color) {
        public Slash {
            if (style != BladeSwingStyle.NORMAL || color == null || color == BladeColor.AURORA)
                color = BladeColor.ORIGINAL;
        }

        public Slash(Vec3 origin, Vec3 right, Vec3 forward, Vec3 up, float age, float scale,
                     int direction, BladeSwingStyle style, float strike, int rank) {
            this(origin, right, forward, up, age, scale, direction, style, strike, rank, BladeColor.ORIGINAL);
        }

        public Slash(Vec3 origin, Vec3 right, Vec3 forward, Vec3 up, float age, float scale,
                     int direction, BladeSwingStyle style) {
            this(origin, right, forward, up, age, scale, direction, style, style.isHeavy() ? 2.5F : 3.5F, 0);
        }

        double front() { return .105 + .895 * BladeChoreography.sweep(age, strike); }

        double sweep() { return style == BladeSwingStyle.DARK ? 1.48 : 2.70; }

        double angle(double t, float progress) {
            return (t - .5) * sweep() + Math.max(0, progress - .27) * .48;
        }
    }

    /** RGB only. Alpha, geometry and shader-friendly quad grouping stay in the existing emitters. */
    private record Palette(int base, int body, int edge, int halo, int crossing, int ripple, int thread,
                           int petal, int core, int seam, int paw) {
        // Preserve all original sample colors exactly, including the accents on a tempered weapon.
        private static final Palette ORIGINAL = new Palette(0xFF52A0, 0xFF70B5, 0xFFD1E8, 0xFF4599, 0xFFB8DA,
                0xFF77BA, 0xFF8EC7, 0xFFBBDD, 0xFFF3F8, 0xFF94C8, 0xFFC9E3);
        private static final Palette DAWN = derive(0xFF8FA6, 0xFFBE92, 0xFFF3CB);
        private static final Palette EMBER = derive(0xF3447E, 0xFF806B, 0xFFE3B1);
        private static final Palette TIDE = derive(0x9867EF, 0x91B7FF, 0xDAFAFF);

        static Palette of(BladeColor color) {
            return switch (color) {
                case DAWN -> DAWN;
                case EMBER -> EMBER;
                case TIDE -> TIDE;
                default -> ORIGINAL;
            };
        }

        // Match the existing highlight relationships once per palette, never per vertex.
        private static Palette derive(int base, int body, int edge) {
            return new Palette(base, body, edge, mix(base, 0, 6), mix(body, edge, 74),
                    mix(body, edge, 8), mix(body, edge, 31), mix(body, edge, 77),
                    mix(edge, 0xFFFFFF, 74), mix(body, edge, 37), mix(body, edge, 92));
        }

        private static int mix(int a, int b, int percent) {
            int result = 0;
            for (int shift = 0; shift <= 16; shift += 8) {
                int left = (a >>> shift) & 255, right = (b >>> shift) & 255;
                result |= ((left * (100 - percent) + right * percent + 50) / 100) << shift;
            }
            return result;
        }
    }

    public static int lifetime(BladeSwingStyle style) {
        return switch (style) {
            case NORMAL -> LIFETIME;
            case DARK -> 10;
            case HEAVY, HEAVY_IMPACT -> 15;
        };
    }

    @FunctionalInterface
    public interface VertexSink {
        void vertex(double x, double y, double z, int color);
    }

    /** Some shader pipelines take one vertex color per triangle. Preserve a gradient across narrow
     * strips, but give both triangles in a quad exactly the same opacity. */
    private static final class UniformQuads implements VertexSink {
        private final VertexSink target;
        private final double[] firstThree = new double[9];
        private int index;
        private int alpha;

        private UniformQuads(VertexSink target) { this.target = target; }

        @Override
        public void vertex(double x, double y, double z, int color) {
            alpha += color >>> 24;
            if (index < firstThree.length) {
                firstThree[index++] = x;
                firstThree[index++] = y;
                firstThree[index++] = z;
                return;
            }
            int tint = ((alpha + 2) / 4 << 24) | (color & 0xFFFFFF);
            for (int i = 0; i < index; i += 3) {
                target.vertex(firstThree[i], firstThree[i + 1], firstThree[i + 2], tint);
            }
            target.vertex(x, y, z, tint);
            index = 0;
            alpha = 0;
        }
    }

    public static void emit(Slash slash, Vec3 cameraRight, Vec3 cameraUp, VertexSink sink) {
        emit(slash, cameraRight, cameraUp, false, false, sink);
    }

    public static void emit(Slash slash, Vec3 cameraRight, Vec3 cameraUp,
                            boolean conservative, boolean reduced, VertexSink sink) {
        float progress = Math.clamp(slash.age() / lifetime(slash.style()), 0.0F, 1.0F);
        if (progress >= 1 || slash.age() < 0 || !Float.isFinite(progress)
                || !Float.isFinite(slash.strike()) || slash.strike() <= 0) {
            return;
        }
        if (conservative) sink = new UniformQuads(sink);
        float after = Math.clamp((slash.age() - slash.strike()) / Math.max(1, lifetime(slash.style()) - slash.strike()), 0, 1);
        float fade = (1 - after) * (1 - .74F * after);
        var right = cameraRight.scale(slash.direction());
        // Camera-facing paw prints follow the world-space arc and dissolve from heel to toes.
        var palette = Palette.of(slash.color());
        if (!reduced) pawTrail(slash, progress, right, cameraUp, palette, sink);
        leadingEdge(slash, progress, fade, right, cameraUp, palette, sink);
        if (slash.style() != BladeSwingStyle.NORMAL) {
            emitDark(slash, progress, fade, sink);
            return;
        }
        // The three main ribbons share the menu swatch's base, body and edge.
        ribbon(slash, progress, fade * (conservative ? .16F : .24F), 1.60, 0.78, 0.0, palette.base(), sink);
        ribbon(slash, progress, fade * 0.72F, 1.80, 0.28, 0.6, palette.body(), sink);
        ribbon(slash, progress, fade, 1.96, 0.085, 0.0, palette.edge(), sink);
        if (reduced) return;
        // An expanding halo and two raised crossing ribbons give the sweep volume.
        if (!conservative) ribbon(slash, progress, fade * 0.16F, 2.05 + progress * .30, .88 - progress * .35, .4, palette.halo(), sink);
        ribbon(slash, progress, fade * 0.72F, 2.16, 0.045, 2.2, palette.crossing(), sink);
        ribbon(slash, progress, fade * 0.48F, 1.76, 0.15, 4.8, palette.ripple(), sink);
        for (int i = 0; i < 6; i += conservative ? 3 : 1) {
            ribbon(slash, progress, fade * 0.65F, 1.30 + i * 0.18,
                    0.035 + i * 0.012, 1.3 + i * 1.2, palette.thread(), sink);
        }
        // Rotating petal-shaped motes use the camera basis; the slash stays world-oriented.
        double front = slash.front();
        for (int i = 0; i < MOTE_COUNT; i += conservative ? 2 : 1) {
            double t = (i + 0.5) / MOTE_COUNT;
            if (t > front) break;
            double angle = slash.angle(t, progress);
            Vec3 point = point(slash, angle, 1.65 + 0.50 * Math.sin(i * 9.7) + progress * 0.40,
                    Math.sin(i * 4.1) * 0.28 + progress * (0.25 + t * 0.55));
            double size = (0.025 + 0.030 * (0.5 + 0.5 * Math.sin(i * 7.3))) * (1.0 - progress);
            double spin = i * 2.4 + progress * 3.0;
            Vec3 petalUp = cameraUp.scale(Math.cos(spin)).add(cameraRight.scale(Math.sin(spin)));
            Vec3 petalRight = cameraRight.scale(Math.cos(spin)).subtract(cameraUp.scale(Math.sin(spin)));
            int color = color(palette.petal(), fade * (float) (0.65 + 0.35 * Math.sin(Math.PI * t)));
            vertex(point.add(petalUp.scale(size * 2.1)), color, sink);
            vertex(point.add(petalRight.scale(size)), color, sink);
            vertex(point.add(petalUp.scale(-size * 1.3)), color, sink);
            vertex(point.add(petalRight.scale(-size)), color, sink);
        }
    }

    /** A moving white-hot tip, then one inner seam, a second crossing seam, and travelling star facets. */
    private static void leadingEdge(Slash slash, float progress, float fade, Vec3 right, Vec3 up,
                                    Palette palette, VertexSink sink) {
        boolean normal = slash.style() == BladeSwingStyle.NORMAL;
        int core = normal ? palette.core() : 0xEFE4FF;
        int tint = normal ? palette.seam() : 0xAE87FF;
        double radius = (normal ? 1.96 : slash.style().isHeavy() ? 2.17 : 1.63) * (1 + progress * .10);
        double front = slash.front();
        double length = Math.min(front, .29);
        double start = front - length;
        filament(slash, progress, start, front, radius, 0, .075, tint, fade * .7F, sink);
        filament(slash, progress, start, front, radius, 0, .029, core, fade, sink);
        if (slash.rank() >= 1) {
            filament(slash, progress, .05 * front, front, radius - .21, .15, .032, core, fade * .89F, sink);
        }
        if (slash.rank() >= 2) {
            filament(slash, progress, .11 * front, front, radius + .15, -.15, .038, tint, fade, sink);
        }
        int facets = slash.rank() == 3 ? 4 : 1;
        for (int i = 0; i < facets; i++) {
            double t = i == 0 ? front - length * .14 : front * (.13 + .22 * i + .08 * Math.sin(progress * 6));
            double angle = slash.angle(t, progress);
            var center = point(slash, angle, radius, 0);
            double size = (i == 0 ? .092 : .069) * slash.scale() * (1 - progress * .68);
            double spin = progress * 3.2 + i * .86;
            var a = up.scale(Math.cos(spin)).add(right.scale(Math.sin(spin))).scale(size);
            var b = right.scale(Math.cos(spin)).subtract(up.scale(Math.sin(spin))).scale(size);
            facet(center, a, b.scale(.21), color(core, fade), sink);
            facet(center, b.scale(.72), a.scale(.21), color(core, fade), sink);
        }
    }

    private static void facet(Vec3 point, Vec3 a, Vec3 b, int tint, VertexSink sink) {
        vertex(point.add(a), tint, sink);
        vertex(point.add(b), tint, sink);
        vertex(point.subtract(a), tint, sink);
        vertex(point.subtract(b), tint, sink);
    }

    private static void filament(Slash slash, float progress, double start, double end, double radius,
                                 double lift, double width, int rgb, float opacity, VertexSink sink) {
        int steps = Math.max(6, (int)Math.ceil((end - start) * SEGMENTS));
        Vec3 inner = null, outer = null;
        int color = 0;
        for (int i = 0; i <= steps; i++) {
            double f = i / (double) steps;
            double taper = Math.sin(Math.PI * f);
            double angle = slash.angle(start + (end - start) * f, progress);
            double height = lift * Math.sin(f * Math.PI * 2 + progress * 4);
            double half = width * taper;
            var a = point(slash, angle, radius - half, height - half * .65);
            var b = point(slash, angle, radius + half, height + half * .65);
            int next = color(rgb, opacity * (float) Math.sqrt(taper));
            if (i > 0) {
                vertex(inner, color, sink);
                vertex(a, next, sink);
                vertex(b, next, sink);
                vertex(outer, color, sink);
            }
            inner = a;
            outer = b;
            color = next;
        }
    }

    private static void pawTrail(Slash slash, float progress, Vec3 right, Vec3 up, Palette palette, VertexSink sink) {
        int count = slash.style().isHeavy() ? 5 : 3;
        int rgb = slash.style() == BladeSwingStyle.NORMAL ? palette.paw() : 0xD3AAFF;
        for (int i = 0; i < count; i++) {
            float age = progress - i * 0.075F;
            if (age <= 0 || age >= 0.8F || .18 + i * .163 > slash.front()) continue;
            Vec3 pad = point(slash, -0.85 + i * 0.44 + age * 0.45, 1.85 + age * 0.45, 0.12 + age * 0.68);
            double size = 0.078 * (1 - age * 0.5);
            int color = color(rgb, (float)Math.sin(Math.PI * age / 0.8F) * 0.87F);
            pawPad(pad, right, up, size, color, sink);
            for (int toe = -1; toe <= 1; toe++) {
                Vec3 center = pad.add(right.scale(toe * size * 0.95)).add(up.scale(size * (1.5 - Math.abs(toe) * 0.35)));
                pawPad(center, right, up, size * 0.43, color, sink);
            }
        }
    }

    private static void pawPad(Vec3 center, Vec3 right, Vec3 up, double size, int color, VertexSink sink) {
        vertex(center.add(up.scale(size)), color, sink);
        vertex(center.add(right.scale(size)), color, sink);
        vertex(center.subtract(up.scale(size * 0.8)), color, sink);
        vertex(center.subtract(right.scale(size)), color, sink);
    }

    private static void emitDark(Slash slash, float progress, float fade, VertexSink sink) {
        if (!slash.style().isHeavy()) {
            ribbon(slash, progress, fade * 0.55F, 1.36, 0.42, 0.0, 0x4830DC, sink);
            ribbon(slash, progress, fade * 0.90F, 1.53, 0.15, 0.0, 0x683DF7, sink);
            ribbon(slash, progress, fade * 0.86F, 1.63, 0.075, 0.0, 0xB8ACFF, sink);
            return;
        }
        ribbon(slash, progress, fade * 0.36F, 1.78, 0.69, 0.0, 0x7750EC, sink);
        ribbon(slash, progress, fade * 0.80F, 2.02, 0.28, 0.0, 0x9F68FF, sink);
        ribbon(slash, progress, fade, 2.17, 0.095, 0.0, 0xDBCCFF, sink);
        if (slash.style() == BladeSwingStyle.HEAVY_IMPACT && progress < 0.60F) {
            impactRing(slash, progress / 0.60F, sink);
        }
    }

    private static void impactRing(Slash slash, float progress, VertexSink sink) {
        Vec3 flatForward = new Vec3(slash.forward().x, 0, slash.forward().z).normalize();
        Vec3 origin = slash.origin().add(flatForward.scale(1.7)).add(0, -1.02, 0);
        double radius = 0.34 + 1.26 * progress;
        double width = 0.13 * (1 - progress) + 0.035;
        int bands = sink instanceof UniformQuads ? 6 : 2;
        float opacity = .82F * (1 - progress);
        for (int segment = 0; segment < 32; segment++) {
            double first = segment * (Math.PI / 16);
            double next = (segment + 1) * (Math.PI / 16);
            for (int band = 0; band < bands; band++) {
                float a = 2F * band / bands - 1;
                float b = 2F * (band + 1) / bands - 1;
                double inner = radius + a * width;
                double outer = radius + b * width;
                int innerColor = color(0xC1A8FF, opacity * (1 - Math.abs(a)));
                int outerColor = color(0xC1A8FF, opacity * (1 - Math.abs(b)));
                vertex(origin.add(Math.cos(first) * inner, 0, Math.sin(first) * inner), innerColor, sink);
                vertex(origin.add(Math.cos(next) * inner, 0, Math.sin(next) * inner), innerColor, sink);
                vertex(origin.add(Math.cos(next) * outer, 0, Math.sin(next) * outer), outerColor, sink);
                vertex(origin.add(Math.cos(first) * outer, 0, Math.sin(first) * outer), outerColor, sink);
            }
        }
    }

    private static void ribbon(Slash slash, float progress, float opacity, double radius,
                               double width, double wave, int rgb, VertexSink sink) {
        double front = slash.front();
        int steps = Math.max(6, (int)Math.ceil(front * SEGMENTS));
        int rows = sink instanceof UniformQuads ? 6 : WIDTH_STEPS;
        for (int segment = 0; segment < steps; segment++) {
            double t0 = front * segment / steps;
            double t1 = front * (segment + 1) / steps;
            for (int row = 0; row < rows; row++) {
                double v0 = row / (double) rows;
                double v1 = (row + 1.0) / rows;
                ribbonVertex(slash, progress, opacity, radius, width, wave, rgb, front, t0, v0, sink);
                ribbonVertex(slash, progress, opacity, radius, width, wave, rgb, front, t1, v0, sink);
                ribbonVertex(slash, progress, opacity, radius, width, wave, rgb, front, t1, v1, sink);
                ribbonVertex(slash, progress, opacity, radius, width, wave, rgb, front, t0, v1, sink);
            }
        }
    }

    private static void ribbonVertex(Slash slash, float progress, float opacity, double radius,
                                     double width, double wave, int rgb, double front, double t, double v,
                                     VertexSink sink) {
        double taper = Math.sin(Math.PI * t / front);
        double angle = slash.angle(t, progress);
        double ripple = wave == 0.0 ? 0.0 : Math.sin(t * 9.0 + wave + progress * 3.0);
        double r = radius + (v - 0.5) * width * taper + ripple * 0.055;
        double height = ripple * (0.12 + progress * 0.24) + (v - 0.5) * width * 0.38;
        float alpha = opacity * (float) (taper * Math.sin(Math.PI * v) * (.46 + .54 * t / front));
        // Avoid allocating vectors for every vertex in the render hot path.
        double radial = r * (1.0 + progress * 0.10) * slash.scale();
        double x = Math.sin(angle) * radial * slash.direction();
        double z = Math.cos(angle) * radial;
        double y = height * slash.scale();
        sink.vertex(slash.origin().x + slash.right().x * x + slash.forward().x * z + slash.up().x * y,
                slash.origin().y + slash.right().y * x + slash.forward().y * z + slash.up().y * y,
                slash.origin().z + slash.right().z * x + slash.forward().z * z + slash.up().z * y,
                color(rgb, alpha));
    }

    private static Vec3 point(Slash slash, double angle, double radius, double height) {
        return slash.origin()
                .add(slash.right().scale(Math.sin(angle) * radius * slash.scale() * slash.direction()))
                .add(slash.forward().scale(Math.cos(angle) * radius * slash.scale()))
                .add(slash.up().scale(height * slash.scale()));
    }

    private static int color(int rgb, float alpha) {
        return (Math.clamp(Math.round(alpha * 255), 0, 255) << 24) | rgb;
    }

    private static void vertex(Vec3 point, int color, VertexSink sink) {
        sink.vertex(point.x, point.y, point.z, color);
    }
}
