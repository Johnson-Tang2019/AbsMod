package test.local.absfield.mixins;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.player.AbstractClientPlayer;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import test.local.absfield.WristFrames;

/** Observe output without replacing the render. The cancellable blade hook can skip this input injection,
 * so the test also observes NeoForge's earlier RenderHandEvent with the original hand arguments. */
@Mixin(value = ItemInHandRenderer.class, priority = 950, remap = false)
abstract class WristObserver {
    @Inject(method = "renderArmWithItem", at = @At("HEAD"))
    private void wristInput(AbstractClientPlayer player, float partial, float pitch, InteractionHand hand, float attack,
                            ItemStack item, float equip, PoseStack stack, MultiBufferSource buffers, int light,
                            CallbackInfo ci) {
        if (hand == InteractionHand.MAIN_HAND) WristFrames.input(player, item, stack, partial, equip);
    }

    @Inject(method = "renderItem", at = @At("HEAD"))
    private void wristOutput(LivingEntity player, ItemStack item, ItemDisplayContext context, boolean left,
                             PoseStack stack, MultiBufferSource buffers, int light, CallbackInfo ci) {
        WristFrames.output(player, item, context, stack);
    }
}
