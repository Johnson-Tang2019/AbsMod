package com.abyssredemption.absmod.mixin.client;

import com.abyssredemption.absmod.client.BladeCalibration;
import com.abyssredemption.absmod.client.ListeningGuardView;
import com.abyssredemption.absmod.client.animation.*;
import com.abyssredemption.absmod.item.MeowBladeItem;
import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.LivingEntity;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Let Iris reject the other hand pass before our cancellable draw.
// Use injector order explicitly. Mixin class priority alone can run us first.
@Mixin(ItemInHandRenderer.class)
public abstract class BladeFirstPersonMixin {
    @Unique private final FirstPersonWrist absmod$wrist = new FirstPersonWrist();

    @Shadow public abstract void renderItem(LivingEntity entity,ItemStack item,ItemDisplayContext context,boolean left,PoseStack pose,MultiBufferSource collector,int light);
    @Inject(method = "renderArmWithItem", at = @At("HEAD"), cancellable = true, order = 1100)
    private void bladeMotion(AbstractClientPlayer player,float partial,float pitch,InteractionHand hand,float attack,
            ItemStack item,float equip,PoseStack stack,MultiBufferSource collector,int light,CallbackInfo ci) {
        if (hand != InteractionHand.MAIN_HAND) return;
        // During an equip transition vanilla may still submit the previous item for a frame.
        var client = net.minecraft.client.Minecraft.getInstance();
        if (!BladeMotionPlayer.isReady()
                || !(item.getItem() instanceof MeowBladeItem) && (!FinisherMotion.playing(player) || item.isEmpty())
                || !player.getMainHandItem().is(item.getItem()) || player.isUsingItem()
                || client.screen != null && !BladeCalibration.preview(client, player, item)
                || client.gameMode == null || client.gameMode.isDestroying()) {
            absmod$wrist.clear();
            return;
        }
        var pose = BladeMotionPlayer.pose(player, partial);
        boolean attacking = pose != null;
        if (pose == null && !com.abyssredemption.absmod.client.BladeCombatClient.isAvailable()) {
            absmod$wrist.clear();
            return;
        }
        if (pose == null) pose = ListeningGuardView.pose(player, item, partial);
        var framing = BladeCalibration.framing(client, player, item, pose);
        if (!framing.showIdle() && BladeFraming.influence(pose) >= 1) {
            absmod$wrist.clear();
            ci.cancel();
            return;
        }
        stack.pushPose();
        try {
            var window = client.getWindow();
            float aspect = (float) window.getWidth() / Math.max(1, window.getHeight());
            absmod$wrist.position(client, player, stack, pose, attacking, partial, equip,
                    item.getItem() instanceof MeowBladeItem blade ? blade.stage() : null, aspect, framing);
            renderItem(player,item,ItemDisplayContext.NONE,false,stack,collector,light);
        } finally {
            stack.popPose();
        }
        ci.cancel();
    }
}
