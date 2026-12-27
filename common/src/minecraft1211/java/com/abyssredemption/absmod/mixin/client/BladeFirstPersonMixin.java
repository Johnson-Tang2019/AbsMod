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
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Let the default-priority Iris hand filter cancel the wrong pass first, especially
// when glass in the off hand causes both the solid and translucent hand passes.
@Mixin(value = ItemInHandRenderer.class, priority = 900)
public abstract class BladeFirstPersonMixin {
    @Shadow public abstract void renderItem(LivingEntity entity,ItemStack item,ItemDisplayContext context,boolean left,PoseStack pose,MultiBufferSource collector,int light);
    @Inject(method="renderArmWithItem",at=@At("HEAD"),cancellable=true)
    private void bladeMotion(AbstractClientPlayer player,float partial,float pitch,InteractionHand hand,float attack,
            ItemStack item,float equip,PoseStack stack,MultiBufferSource collector,int light,CallbackInfo ci) {
        if(!BladeMotionPlayer.isReady() || hand!=InteractionHand.MAIN_HAND || (!(item.getItem() instanceof MeowBladeItem)
                && (!FinisherMotion.playing(player) || item.isEmpty()))) { return; }
        // During an equip transition vanilla may still submit the previous item for a frame.
        if(!player.getMainHandItem().is(item.getItem())) { return; }
        var pose=BladeMotionPlayer.pose(player,partial);
        var client=net.minecraft.client.Minecraft.getInstance();
        if(player.isUsingItem() || client.screen!=null && !BladeCalibration.preview(client, player, item)
                || client.gameMode==null || client.gameMode.isDestroying()) { return; }
        if(pose==null && !com.abyssredemption.absmod.client.BladeCombatClient.isAvailable()) { return; }
        if (pose == null) pose = ListeningGuardView.pose(player, item, partial);
        var framing = BladeCalibration.framing(client, player, item, pose);
        if (!framing.showIdle() && BladeFraming.influence(pose) >= 1) {
            ci.cancel();
            return;
        }
        stack.pushPose();
        // Attack cooldown and durability updates lower the vanilla hand as if re-equipping.
        // Blend that offset out only for this blade's pose. Real swaps retain vanilla lowering.
        try {
            float lowering = pose == null ? equip : equip * (1 - pose.weight());
            stack.translate(0,-.6F*lowering,0);
            var window = client.getWindow();
            float aspect = (float) window.getWidth() / Math.max(1, window.getHeight());
            BladeGrip.firstPerson(stack, pose, player.getMainArm(),
                    item.getItem() instanceof MeowBladeItem blade ? blade.stage() : null, aspect, framing);
            renderItem(player,item,ItemDisplayContext.NONE,false,stack,collector,light);
        } finally {
            stack.popPose();
        }
        ci.cancel();
    }
}
