package com.abyssredemption.absmod.client.boss;

import com.abyssredemption.absmod.boss.GuardianEncounter;
import com.abyssredemption.absmod.boss.GuardianZone;
import com.abyssredemption.absmod.client.EffectBuffers;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.mojang.blaze3d.vertex.VertexFormat;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderStateShard;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Depth-tested floor warnings. Only the server selects the footprint and applies damage. */
public final class GuardianWarnings extends RenderStateShard {
    private static final RenderType FLOOR = RenderType.create("absmod_guardian_warning",
            DefaultVertexFormat.POSITION_COLOR, VertexFormat.Mode.QUADS, 65536, false, true,
            RenderType.CompositeState.builder().setShaderState(POSITION_COLOR_SHADER)
                    .setTransparencyState(TRANSLUCENT_TRANSPARENCY).setCullState(NO_CULL)
                    .setDepthTestState(LEQUAL_DEPTH_TEST).setWriteMaskState(COLOR_WRITE).createCompositeState(false));

    private GuardianWarnings() { super("absmod_guardian_warning", () -> {}, () -> {}); }

    public static void render(ClientLevel level, Iterable<GuardianEncounter> tracked, Vec3 eye, float partial,
                              PoseStack pose, MultiBufferSource.BufferSource buffers) {
        VertexConsumer buffer = null;
        for (var entity : tracked) {
            if (entity.level() != level || !entity.isAlive() || entity.warnings().isEmpty()
                    || entity.distanceToSqr(eye) > 72 * 72) continue;
            if (buffer == null) {
                buffers = EffectBuffers.immediate(buffers);
                buffer = buffers.getBuffer(FLOOR);
            }
            double progress = entity.progress(partial);
            int pigment = level.dimension() == Level.NETHER ? 0xff583f
                    : level.dimension() == Level.END ? 0xe553ff : 0xd32870;
            var brush = new Brush(buffer, pose.last(), eye, pigment,
                    pigment | (int) (39 + 66 * progress * progress) << 24,
                    pigment | 0xb4000000, 0xffe8ee | (int) (145 + 110 * progress) << 24,
                    (float) progress);
            for (var zone : entity.warnings()) brush.paint(zone);
        }
        if (buffer != null) buffers.endBatch(FLOOR);
    }

    private record Brush(VertexConsumer buffer, PoseStack.Pose pose, Vec3 eye, int pigment,
                         int fill, int border, int pearl, float progress) {
        void paint(GuardianZone zone) {
            switch (zone) {
                case GuardianZone.Lane lane -> lane(lane);
                case GuardianZone.Circle circle -> arc(circle.origin(), 0, Math.PI, circle.inner(), circle.outer());
                case GuardianZone.Fan fan -> arc(fan.origin(), Math.atan2(fan.axis().z, fan.axis().x),
                        fan.halfAngle(), 0, fan.radius());
            }
        }

        private void point(Vec3 pt, int color) {
            buffer.addVertex(pose, (float) pt.x, (float) pt.y, (float) pt.z).setColor(color);
        }

        private void band(Vec3 a, Vec3 b, Vec3 c, Vec3 d, int near, int far) {
            point(a, near);
            point(b, near);
            point(c, far);
            point(d, far);
        }

        private void line(Vec3 a, Vec3 b, Vec3 edge) {
            var c = b.add(edge);
            var d = a.add(edge);
            band(a, b, c, d, border, pearl);
        }

        private Vec3 base(Vec3 point) {
            return point.subtract(eye).add(0, .03125, 0);
        }

        private void lane(GuardianZone.Lane lane) {
            if (lane.length() <= 0) return;
            Vec3 start = base(lane.start());
            var along = lane.axis();
            var side = new Vec3(-along.z, 0, along.x);
            var width = side.scale(lane.halfWidth());
            var length = along.scale(lane.length());
            Vec3 a = start.subtract(width);
            Vec3 b = start.add(width);
            Vec3 c = b.add(length);
            Vec3 d = a.add(length);
            band(a, b, c, d, fill, fill);
            line(a, d, side.scale(.115));
            line(b, c, side.scale(-.115));
            line(a, b, along.scale(.08));
            line(d, c, along.scale(-.08));
            // A travelling stripe counts down to impact without moving the hazard boundary.
            var front = length.scale(progress);
            var rear = along.scale(Math.max(0, lane.length() * progress - .64));
            band(a.add(rear), b.add(rear), b.add(front), a.add(front), pigment, pearl);
        }

        private void arc(Vec3 center, double angle, double half, double inner, double outer) {
            var at = base(center);
            int steps = Math.max(12, (int) Math.ceil(outer * half * 5));
            double front = inner + (outer - inner) * progress;
            Vec3 last = null;
            for (int i = 0; i <= steps; ++i) {
                double theta = angle - half + 2 * half * i / steps;
                var ray = new Vec3(Math.cos(theta), 0, Math.sin(theta));
                if (last != null) {
                    radial(at, last, ray, inner, outer, fill, fill);
                    radial(at, last, ray, outer - .125, outer, pearl, border);
                    if (inner > 0) radial(at, last, ray, inner, inner + .125, border, pearl);
                    radial(at, last, ray, Math.max(inner, front - .46), front, pigment, pearl);
                }
                if (half < Math.PI - .001 && (i == 0 || i == steps)) {
                    var cross = new Vec3(-ray.z, 0, ray.x).scale(i == 0 ? .1 : -.1);
                    line(at, at.add(ray.scale(outer)), cross);
                }
                last = ray;
            }
        }

        private void radial(Vec3 center, Vec3 a, Vec3 b, double inner, double outer, int start, int end) {
            band(center.add(a.scale(inner)), center.add(b.scale(inner)),
                    center.add(b.scale(outer)), center.add(a.scale(outer)), start, end);
        }
    }
}
