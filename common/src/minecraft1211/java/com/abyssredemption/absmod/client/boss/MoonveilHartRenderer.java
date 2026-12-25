package com.abyssredemption.absmod.client.boss;

import com.abyssredemption.absmod.boss.MoonveilHart;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.RenderType;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.client.renderer.texture.OverlayTexture;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;

/** Skin both phases to the same rest shape. Only the server chooses attacks or applies hits. */
public final class MoonveilHartRenderer extends MobRenderer<MoonveilHart, MoonveilHartRenderer.Model> {
    private static final ResourceLocation DAWN = ResourceLocation.parse("absmod:textures/entity/moonveil_hart.png");
    private static final ResourceLocation MOON = ResourceLocation.parse("absmod:textures/entity/moonveil_hart_awakened.png");

    public MoonveilHartRenderer(EntityRendererProvider.Context context) {
        super(context, new Model(), .76F);
        addLayer(new CrystalLight(this));
    }

    @Override
    public ResourceLocation getTextureLocation(MoonveilHart entity) {
        return entity.awakened() ? MOON : DAWN;
    }

    @Override
    protected void setupRotations(MoonveilHart hart, PoseStack stack, float age, float yaw, float partial, float scale) {
        if (hart.stance() != MoonveilHart.Stance.IDLE) yaw = hart.lockedYaw();
        super.setupRotations(hart, stack, age, yaw, partial, scale);
    }

    /** Only crystal inlays and eyes catch the additional light. Keep the body shaded by the world. */
    private static final class CrystalLight extends RenderLayer<MoonveilHart, Model> {
        private CrystalLight(MoonveilHartRenderer parent) { super(parent); }

        @Override
        public void render(PoseStack poses, MultiBufferSource source, int light, MoonveilHart hart,
                           float swing, float amount, float partial, float age, float yaw, float pitch) {
            if (hart.isInvisible()) return;
            var type = RenderType.entityTranslucentEmissive(getTextureLocation(hart), false);
            float pulse = Mth.sin(age*.20F);
            int alpha = (int)((hart.awakened() ? 166 : 118) + 24*pulse);
            getParentModel().render(new GuardianRig(poses, source.getBuffer(type), light, OverlayTexture.NO_OVERLAY,
                    alpha << 24 | 0xffffff, true));
        }
    }

    static final class Model extends EntityModel<MoonveilHart> {
        private final HartForm form = new HartForm();
        private float time, turn, nod, gait, stride, rise, brace, sprint, chant, recovery, impact, open;

        private static float ease(float t) {
            t = Mth.clamp(t, 0, 1);
            return t*t*(3-2*t);
        }

        @Override
        public void setupAnim(MoonveilHart hart, float swing, float amount, float age, float yaw, float pitch) {
            var stance = hart.stance();
            float p = hart.progress(Mth.clamp(age-hart.tickCount, 0, 1));
            time = age + hart.getId()*3.0F;
            boolean tracking = stance == MoonveilHart.Stance.IDLE;
            turn = tracking ? Mth.clamp(yaw, -48, 48)*Mth.DEG_TO_RAD : 0;
            nod = tracking ? -Mth.clamp(pitch, -18, 22)*Mth.DEG_TO_RAD : 0;
            sprint = stance == MoonveilHart.Stance.CHARGE ? 1 : 0;
            brace = stance == MoonveilHart.Stance.GATHER ? ease(p*2.6F) : sprint*.85F;
            rise = switch (stance) {
                case REAR -> ease(p*1.5F);
                case STOMP -> 1-ease(p*3.7F);
                case ASCEND -> .54F*Mth.sin(p*Mth.PI);
                default -> 0;
            };
            impact = stance == MoonveilHart.Stance.STOMP ? ease(p*4)*(1-ease((p-.26F)*2.2F)) : 0;
            chant = switch (stance) {
                case ASCEND -> Mth.sin(p*Mth.PI);
                case STARFALL -> ease(p*4)*(1-ease((p-.72F)*3.57F));
                default -> 0;
            };
            recovery = stance == MoonveilHart.Stance.REST ? 1-ease(p) : 0;
            open = hart.awakened() ? (stance == MoonveilHart.Stance.ASCEND ? ease(p*1.5F) : 1) : 0;
            gait = sprint > 0 ? age*.95F : swing*.81F;
            stride = tracking ? Math.min(1,amount*1.6F) : sprint;
        }

        @Override
        public void renderToBuffer(PoseStack stack, VertexConsumer buffer, int light, int overlay, int color) {
            render(new GuardianRig(stack, buffer, light, overlay, color, false));
        }

        private void render(GuardianRig out) {
            var stack = out.stack;
            stack.pushPose();
            stack.translate(0,1.501,0);
            stack.scale(1,-1,1);
            float breath = Mth.sin(time*.125F);
            float lift = -.009F + breath*.008F - stride*(.058F+.023F*Mth.cos(2*gait))
                    - brace*.043F - impact*.091F - recovery*.041F - rise*.016F;
            float pitch = rise*.48F - brace*.126F - recovery*.119F - impact*.139F;
            stack.translate(0, lift, 0);
            out.joint(0,1.34,.485, pitch,0,0);
            out.draw(form.body);
            out.joint(0,1.47,.727, .05F*breath+.21F*sprint,.19F*Mth.sin(time*.16F),0);
            out.draw(form.tail);
            stack.popPose();
            gait(out, form.left, pitch, lift);
            gait(out, form.right, pitch, lift);

            float neckPitch = -.685F*brace + .168F*chant - .225F*rise - .297F*recovery
                    - .353F*impact + .021F*breath + stride*.046F*Mth.cos(gait*2);
            out.joint(0,1.49,-.552, neckPitch,turn*.29F,0);
            out.draw(form.neck);
            out.joint(0,1.68,-1.016, -.7F*(pitch+neckPitch),0,.069F*Mth.sin(time*.141F));
            out.draw(form.jewel);
            stack.popPose();
            float headPitch = nod - .398F*brace + .098F*chant - .181F*rise - .176F*recovery - .1F*impact;
            out.joint(0,2.076,-.874, headPitch,turn*.71F,.032F*Mth.cos(time*.072F));
            out.draw(form.head);
            float look = pitch+neckPitch+headPitch;
            head(out, form.left, look);
            head(out, form.right, look);
            if (open > 0) {
                out.joint(0,3.025,-.825,0,0,.14F*Mth.cos(time*.097F));
                stack.translate(0,3.025,-.825);
                stack.scale(open,open,open);
                stack.translate(0,-3.025,.825);
                out.draw(form.crown);
                stack.popPose();
            }
            stack.popPose();
            stack.popPose();
            stack.popPose();
            stack.popPose();
        }

        private void head(GuardianRig out, HartForm.Flank side, float look) {
            int s = side.side;
            out.joint(.15*s,2.18,-.89, -.54F*brace, .077F*s*Mth.sin(time*.171F+s),
                    s*(.089F*Mth.sin(time*.15F)-.33F*recovery));
            out.draw(side.ear);
            out.stack.popPose();
            out.draw(side.rack);
            out.joint(1.082*s,2.857,-.766, -.73F*look+.13F*Mth.sin(time*.18F+s),0,.081F*turn);
            out.draw(side.pendants);
            out.stack.popPose();
            if (open > 0) {
                out.stack.pushPose();
                out.stack.translate(.829*s,2.73,-.78);
                out.stack.scale(open,open,open);
                out.stack.translate(-.829*s,-2.73,.78);
                out.draw(side.plume);
                out.stack.popPose();
            }
        }

        private void gait(GuardianRig out, HartForm.Flank side, float pitch, float lift) {
            leg(out, side.front, pitch, lift);
            leg(out, side.back, pitch, lift);
            int s = side.side;
            float air = .12F + .13F*stride + .08F*chant;
            out.joint(.257*s,1.728,-.646, .34F*brace-air*Mth.sin(time*.128F+s), .067F*s*Mth.sin(time*.103F),0);
            out.draw(side.train);
            out.joint(.486*s,1.637,.434, -air*Mth.sin(time*.19F+s-.97F), .16F*Mth.cos(time*.22F+s),0);
            out.draw(side.tassel);
            out.stack.popPose();
            out.stack.popPose();
        }

        /** Solve each two-link leg toward an ankle target before orienting the hoof against the ground. */
        private void leg(GuardianRig out, HartForm.Leg leg, float pitch, float lift) {
            float phase = gait + (leg.front ? 0 : Mth.PI + .26F) + (leg.side > 0 ? Mth.PI : 0);
            double swing = stride*Mth.sin(phase);
            double step = Math.max(0,stride*Mth.cos(phase));
            double tuck = leg.front ? rise : 0;
            double up = step*(.163+.054*sprint) + tuck*(.824+leg.side*.089);
            double forward = swing*(.308+.085*sprint) + .177*tuck;
            double y = .165 + up - lift - 1.34;
            double z = leg.ankle - forward - .485;
            double dy = Mth.cos(pitch)*y + Mth.sin(pitch)*z;
            double dz = Mth.cos(pitch)*z - Mth.sin(pitch)*y + .485 - leg.z;
            double a = Math.hypot(.582,leg.knee-leg.z);
            double b = Math.hypot(.593,leg.ankle-leg.knee);
            double length = Mth.clamp(Math.hypot(dy,dz), Math.abs(a-b)+1e-5, a+b);
            double rotation = Math.atan2(-dz,-dy);
            double hip = rotation - Math.acos(Mth.clamp((a*a + length*length - b*b)/(2*a*length), -1, 1))
                    - Math.atan2(leg.z-leg.knee,.582);
            double knee = rotation + Math.acos(Mth.clamp((b*b + length*length - a*a)/(2*b*length), -1, 1))
                    - Math.atan2(leg.knee-leg.ankle,.593);
            out.joint(leg.x,1.34,leg.z, (float)hip,0,0);
            out.draw(leg.thigh);
            out.joint(leg.x,.758,leg.knee, (float)(knee-hip),0,0);
            out.draw(leg.shin);
            out.joint(leg.x,.165,leg.ankle, (float)(.35*step-.73*tuck-knee-pitch),0,0);
            out.draw(leg.hoof);
            out.stack.popPose();
            out.stack.popPose();
            out.stack.popPose();
        }
    }
}
