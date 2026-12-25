package com.abyssredemption.absmod.client.garden;

import com.abyssredemption.absmod.bedrock.client.BedrockGeometry;
import com.abyssredemption.absmod.garden.TrialGuard;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import java.io.IOException;
import java.util.Map;
import net.minecraft.client.model.EntityModel;
import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.MobRenderer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.PathfinderMob;

/** Resource-reloadable original Bedrock models for the two court roles. */
public final class CourtRenderer<T extends PathfinderMob> extends MobRenderer<T, CourtRenderer.CourtModel<T>> {
    private final ResourceLocation texture;

    public CourtRenderer(EntityRendererProvider.Context context, String name) {
        super(context, new CourtModel<>(load(context, name)), .37F);
        texture = ResourceLocation.parse("absmod:textures/entity/" + name + ".png");
    }

    private static BedrockGeometry.Baked load(EntityRendererProvider.Context context, String name) {
        var path = ResourceLocation.parse("absmod:models/entity/" + name + ".geo.json");
        try (var reader = context.getResourceManager().openAsReader(path)) {
            return BedrockGeometry.read(reader);
        } catch (IOException ex) {
            throw new IllegalStateException("Cannot read " + path, ex);
        }
    }

    @Override protected void setupRotations(T mob, PoseStack poses, float age, float yaw, float partial, float scale) {
        // The client body controller turns gradually. The attack must face the locked server lane.
        if (mob instanceof TrialGuard guard && guard.stance() != TrialGuard.PURSUE) yaw = guard.lockedYaw();
        super.setupRotations(mob, poses, age, yaw, partial, scale);
    }

    @Override public ResourceLocation getTextureLocation(T entity) { return texture; }

    static final class CourtModel<T extends PathfinderMob> extends EntityModel<T> {
        private final Map<String, ModelPart> parts;
        private final ModelPart root;

        CourtModel(BedrockGeometry.Baked baked) {
            root = baked.root();
            parts = baked.bones();
        }

        @Override public void setupAnim(T mob, float swing, float amount, float age, float yaw, float pitch) {
            root.getAllParts().forEach(ModelPart::resetPose);
            float tick = age + mob.getId() * 7;
            float breath = Mth.sin(tick * .092F);
            var head = parts.get("head");
            var right = parts.get("right_arm");
            var left = parts.get("left_arm");
            var body = parts.get("body");
            body.y += breath * .095F;
            head.yRot += Mth.clamp(yaw, -46, 46) * Mth.DEG_TO_RAD;
            head.xRot += Mth.clamp(pitch, -24, 24) * Mth.DEG_TO_RAD;
            parts.get("locks").xRot += Mth.sin(tick * .071F) * .048F + amount * .14F;
            parts.get("sash").zRot += Mth.sin(tick * .088F) * .094F;
            if (!(mob instanceof TrialGuard guard)) {
                right.xRot = -.37F + .048F * breath;
                right.zRot = .24F;
                left.zRot = -.12F;
                left.xRot = -.14F;
                var lamp = parts.get("light");
                lamp.xRot = -right.xRot + Mth.sin(tick * .11F) * .06F;
                lamp.zRot = -right.zRot + Mth.cos(tick * .08F) * .045F;
                head.zRot += .038F * breath;
                return;
            }
            if (guard.stance() != TrialGuard.PURSUE) head.yRot = 0;
            var crest = parts.get("crest");
            crest.visible = guard.advanced();
            crest.zRot += breath * .027F;
            float step = Mth.cos(swing * .67F) * Math.min(amount, 1);
            parts.get("left_leg").xRot += step;
            parts.get("right_leg").xRot -= step;
            left.xRot -= step * .59F;
            left.zRot = -.21F;
            right.zRot = .26F;
            right.xRot = -.26F + step * .14F;
            right.yRot = .36F;
            float phase = guard.elapsed(age - mob.tickCount);
            if (guard.stance() == TrialGuard.DRAW || guard.stance() == TrialGuard.CLEAVE) {
                float release = Mth.clamp((phase - guard.preparation() + 3) / 3F, 0, 1);
                float draw = Mth.clamp(phase / 8F, 0, 1) * (1 - release);
                if (guard.stance() == TrialGuard.DRAW) {
                    right.xRot -= draw * 1.74F;
                    right.yRot -= draw * .38F;
                    body.yRot += draw * .39F;
                } else {
                    right.xRot -= draw * .42F;
                    right.yRot += draw * .81F;
                    body.yRot += draw * .31F;
                }
                left.xRot -= draw * 1.1F;
                right.xRot += release * .58F;
                right.yRot -= release * 1.22F;
                body.yRot -= release * .5F;
                body.xRot += release * .28F;
            } else if (guard.stance() == TrialGuard.RECOVER) {
                float follow = Mth.clamp(1 - phase / 12F, 0, 1);
                right.xRot += follow * .58F;
                right.yRot -= follow * 1.22F;
                body.yRot -= follow * .5F;
                body.xRot += follow * .28F;
            }
        }

        @Override public void renderToBuffer(PoseStack stack, VertexConsumer buffer, int light, int overlay, int color) {
            root.render(stack, buffer, light, overlay, color);
        }
    }
}
