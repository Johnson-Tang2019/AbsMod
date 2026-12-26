package com.abyssredemption.absmod.mixin.client;

import com.abyssredemption.absmod.client.animation.BladePoseState;
import com.abyssredemption.absmod.client.animation.BladeThirdPerson;
import com.abyssredemption.absmod.item.MeowBladeItem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.client.renderer.entity.layers.RenderLayer;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Mixin(ItemInHandLayer.class)
public abstract class BladeWristMixin {
    @Inject(method = "renderArmWithItem", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/client/renderer/ItemInHandRenderer;renderItem(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/world/item/ItemStack;Lnet/minecraft/world/item/ItemDisplayContext;ZLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V"))
    private void absmod$wrist(LivingEntity entity, ItemStack item, ItemDisplayContext context, HumanoidArm arm,
                              PoseStack matrices, MultiBufferSource buffers, int light, CallbackInfo ci) {
        if (!(entity instanceof Player player) || player.getMainArm() != arm
                || !(item.getItem() instanceof MeowBladeItem) || !player.getMainHandItem().is(item.getItem())) return;
        if (((RenderLayer<?, ?>)(Object)this).getParentModel() instanceof BladePoseState state) {
            var pose = state.absmod$bladePose(player);
            if (pose != null) BladeThirdPerson.wrist(matrices, pose, arm == HumanoidArm.LEFT);
        }
    }
}
