package com.abyssredemption.absmod.mixin.client;

import com.abyssredemption.absmod.client.animation.BladePoseState;
import com.abyssredemption.absmod.client.animation.BladeThirdPerson;
import com.abyssredemption.absmod.item.MeowBladeItem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.model.PlayerModel;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemInHandLayer.class)
public abstract class BladeWristMixin {
    @Shadow @Final private ItemInHandRenderer itemInHandRenderer;

    @Inject(method = "renderArmWithItem", at = @At("HEAD"), cancellable = true)
    private void absmod$wrist(LivingEntity entity, ItemStack item, ItemDisplayContext context, HumanoidArm arm,
                              PoseStack matrices, MultiBufferSource buffers, int light, CallbackInfo ci) {
        if (!(entity instanceof Player player) || player.getMainArm() != arm
                || !(item.getItem() instanceof MeowBladeItem blade) || !player.getMainHandItem().is(blade)) return;
        var parent = ((RenderLayer<?, ?>)(Object)this).getParentModel();
        if (!(parent instanceof PlayerModel<?> model) || !(parent instanceof BladePoseState state)) return;
        var pose = state.absmod$bladePose(player);
        if (!BladeThirdPerson.anchored(pose)) return;

        boolean left = arm == HumanoidArm.LEFT;
        matrices.pushPose();
        try {
            // Retain the skin's slim-arm offset. NONE avoids applying the handheld JSON transform a second time.
            model.translateToHand(arm, matrices);
            BladeThirdPerson.wrist(matrices, left ? model.leftArm : model.rightArm, pose, left,
                    model.crouching, blade.stage());
            itemInHandRenderer.renderItem(player, item, ItemDisplayContext.NONE, false, matrices, buffers, light);
        } finally {
            matrices.popPose();
        }
        ci.cancel();
    }
}
