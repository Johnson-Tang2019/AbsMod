package com.abyssredemption.absmod.client.boss;

import com.abyssredemption.absmod.boss.BlossomGuardian;
import com.abyssredemption.absmod.boss.MoonveilHart.Stance;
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

/** Shared submission and timing only. Each species has independent, immutable art and choreography. */
public final class WildGuardianRenderer extends MobRenderer<BlossomGuardian, WildGuardianRenderer.Model> {
    private static final ResourceLocation NORMAL = ResourceLocation.parse("absmod:textures/entity/wild_guardians.png");
    private static final ResourceLocation AWAKENED = ResourceLocation.parse("absmod:textures/entity/wild_guardians_awakened.png");

    public WildGuardianRenderer(EntityRendererProvider.Context context) {
        super(context, new Model(), .46F);
        addLayer(new JewelLight(this));
    }

    @Override
    public ResourceLocation getTextureLocation(BlossomGuardian entity) {
        return entity.awakened() ? AWAKENED : NORMAL;
    }

    @Override
    protected float getShadowRadius(BlossomGuardian entity) {
        return entity.getBbWidth() * .47F;
    }

    @Override
    protected void setupRotations(BlossomGuardian mob, PoseStack stack, float age, float yaw, float partial, float scale) {
        if (mob.stance() != Stance.IDLE) yaw = mob.lockedYaw();
        super.setupRotations(mob, stack, age, yaw, partial, scale);
    }

    private static final class JewelLight extends RenderLayer<BlossomGuardian, Model> {
        private JewelLight(WildGuardianRenderer parent) { super(parent); }

        @Override
        public void render(PoseStack stack, MultiBufferSource source, int light, BlossomGuardian mob,
                           float swing, float amount, float partial, float age, float yaw, float pitch) {
            if (mob.isInvisible()) return;
            var type = RenderType.entityTranslucentEmissive(getTextureLocation(mob), false);
            int alpha = (int)((mob.awakened() ? 172 : 117) + 25*Mth.sin(age*.23F));
            getParentModel().draw(new GuardianRig(stack, source.getBuffer(type), light, OverlayTexture.NO_OVERLAY,
                    alpha << 24 | 0xffffff, true));
        }
    }

    static final class Model extends EntityModel<BlossomGuardian> {
        private final WildForm.Motion motion = new WildForm.Motion();
        private WildForm form;

        @Override
        public void setupAnim(BlossomGuardian mob, float swing, float amount, float age, float yaw, float pitch) {
            form = switch (mob.kind()) {
                case BELL_HARE -> BellHareForm.INSTANCE;
                case DEW_CRANE -> DewCraneForm.INSTANCE;
                case SPRING_FOX -> SpringFoxForm.INSTANCE;
                case CINDER_LION -> CinderLionForm.INSTANCE;
                default -> throw new IllegalArgumentException("Wrong guardian renderer for " + mob.kind());
            };
            var stance = mob.stance();
            float progress = mob.progress(Mth.clamp(age-mob.tickCount, 0, 1));
            boolean tracking = stance == Stance.IDLE;
            motion.time = age + 3.1*mob.getId();
            motion.breath = Math.sin(motion.time*.14);
            motion.turn = tracking ? Mth.clamp(yaw, -43, 43)*Mth.DEG_TO_RAD : 0;
            motion.nod = tracking ? -Mth.clamp(pitch, -18, 22)*Mth.DEG_TO_RAD : 0;
            motion.dash = stance == Stance.CHARGE ? 1 : 0;
            motion.prep = stance == Stance.GATHER ? ease(progress*2.6) : 0;
            motion.loft = switch (stance) {
                case REAR -> ease(progress*1.65);
                case STOMP -> mob.previousStance() == Stance.REAR ? 1-ease(progress*4.2) : 0;
                default -> 0;
            };
            motion.impact = stance == Stance.STOMP ? ease(progress*4)*(1-ease((progress-.4)*1.67)) : 0;
            motion.ascend = stance == Stance.ASCEND ? Math.sin(progress*Math.PI) : 0;
            motion.cast = stance == Stance.STARFALL ? ease(progress*3)*(1-ease((progress-.75)*4)) : 0;
            motion.rest = stance == Stance.REST ? 1-ease(progress) : 0;
            motion.bloom = mob.awakened() ? (stance == Stance.ASCEND ? ease(progress*1.8) : 1) : 0;
            motion.gait = motion.dash > 0 ? progress*4*Math.PI : swing;
            motion.stride = tracking ? Math.min(1,amount*1.5) : motion.dash;
            motion.progress = progress;
        }

        private static double ease(double t) {
            t = Mth.clamp(t,0,1);
            return t*t*(3-2*t);
        }

        @Override
        public void renderToBuffer(PoseStack stack, VertexConsumer buffer, int light, int overlay, int color) {
            draw(new GuardianRig(stack, buffer, light, overlay, color, false));
        }

        private void draw(GuardianRig rig) {
            rig.stack.pushPose();
            rig.stack.translate(0,1.501,0);
            rig.stack.scale(1,-1,1);
            form.render(rig, motion);
            rig.pop();
        }
    }
}
