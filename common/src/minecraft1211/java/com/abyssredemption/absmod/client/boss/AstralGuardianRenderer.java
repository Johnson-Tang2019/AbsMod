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

/** The final four guardians share the server's timing vocabulary and the two material atlases. */
public final class AstralGuardianRenderer extends MobRenderer<BlossomGuardian, AstralGuardianRenderer.Model> {
    private static final ResourceLocation BASE = ResourceLocation.parse("absmod:textures/entity/astral_guardians.png");
    private static final ResourceLocation AWAKENED = ResourceLocation.parse("absmod:textures/entity/astral_guardians_awakened.png");

    public AstralGuardianRenderer(EntityRendererProvider.Context context) {
        super(context, new Model(), 1.02F);
        addLayer(new Highlights(this));
    }

    @Override
    public ResourceLocation getTextureLocation(BlossomGuardian entity) {
        return entity.awakened() ? AWAKENED : BASE;
    }

    @Override
    protected void setupRotations(BlossomGuardian entity, PoseStack stack, float age, float yaw, float partial, float scale) {
        super.setupRotations(entity, stack, age, entity.lockedYaw(), partial, scale);
    }

    private static final class Highlights extends RenderLayer<BlossomGuardian, Model> {
        private Highlights(AstralGuardianRenderer parent) { super(parent); }

        @Override
        public void render(PoseStack poses, MultiBufferSource source, int light, BlossomGuardian entity,
                           float swing, float amount, float partial, float age, float yaw, float pitch) {
            if (entity.isInvisible()) return;
            var type = RenderType.entityTranslucentEmissive(getTextureLocation(entity), false);
            var model = getParentModel();
            var pose = model.motion;
            double accent = Math.max(pose.ascend, Math.max(pose.cast, pose.raise));
            int alpha = (int) (82 + 56*pose.phase + 47*accent + 18*Math.sin(pose.time*.22));
            model.render(new GuardianRig(poses, source.getBuffer(type), light, OverlayTexture.NO_OVERLAY,
                    alpha << 24 | 0xffffff, true));
        }
    }

    static final class Model extends EntityModel<BlossomGuardian> {
        private final AstralForm.Motion motion = new AstralForm.Motion();
        private AstralForm form;

        private static double ease(double t) {
            t = Mth.clamp(t, 0, 1);
            return t*t*(3-2*t);
        }

        @Override
        public void setupAnim(BlossomGuardian entity, float swing, float amount, float age, float yaw, float pitch) {
            form = switch (entity.kind()) {
                case MAGMA_SCORPION -> MagmaScorpionForm.INSTANCE;
                case EMBER_PHOENIX -> EmberPhoenixForm.INSTANCE;
                case ASTRAL_RAY -> AstralRayForm.INSTANCE;
                case ECLIPSE_DRAKE -> EclipseDrakeForm.INSTANCE;
                default -> throw new IllegalArgumentException("Unexpected astral guardian " + entity.kind());
            };
            var stance = entity.stance();
            double t = entity.progress(Mth.clamp(age - entity.tickCount, 0, 1));
            motion.time = age + entity.getId()*1.51;
            motion.breath = Math.sin(motion.time*.125);
            motion.look = stance == Stance.IDLE ? Mth.clamp(yaw, -30, 30)*Mth.DEG_TO_RAD : 0;
            motion.rush = stance == Stance.CHARGE ? 1-ease((t-.81)*5.26) : 0;
            motion.brace = stance == Stance.GATHER ? ease(t*2.4) : motion.rush*(1-ease(t*4));
            motion.raise = switch (stance) {
                case REAR -> ease(t*1.65);
                case STOMP -> 1-ease(t*4);
                default -> 0;
            };
            motion.slam = stance == Stance.STOMP ? ease(t*4)*(1-ease((t-.27)*1.37)) : 0;
            motion.ascend = stance == Stance.ASCEND ? Math.sin(t*Math.PI) : 0;
            motion.phase = entity.awakened() ? (stance == Stance.ASCEND ? ease(t*1.6) : 1) : 0;
            motion.cast = stance == Stance.STARFALL ? ease(t*3.2)*(1-ease((t-.78)*4.55)) : 0;
            motion.release = stance == Stance.STARFALL ? ease((t-.76)*5.6)*(1-ease((t-.95)*20)) : 0;
            motion.recovery = stance == Stance.REST ? 1-ease(t*1.3) : 0;
        }

        @Override
        public void renderToBuffer(PoseStack stack, VertexConsumer buffer, int light, int overlay, int color) {
            render(new GuardianRig(stack, buffer, light, overlay, color, false));
        }

        private void render(GuardianRig rig) {
            rig.stack.pushPose();
            rig.stack.translate(0, 1.501, 0);
            rig.stack.scale(1, -1, 1);
            form.render(rig, motion);
            rig.pop();
        }
    }
}
