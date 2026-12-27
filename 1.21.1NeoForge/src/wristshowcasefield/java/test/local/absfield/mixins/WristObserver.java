package test.local.absfield.mixins;

import com.mojang.blaze3d.vertex.PoseStack;
import net.minecraft.client.renderer.ItemInHandRenderer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import test.local.absfield.WristFrames;

/** Read only the submitted item matrix. Do not participate in renderArmWithItem's cancellable head chain. */
@Mixin(value = ItemInHandRenderer.class, remap = false)
abstract class WristObserver {
    @Inject(method = "renderItem", at = @At("HEAD"))
    private void wristOutput(LivingEntity player, ItemStack item, ItemDisplayContext context, boolean left,
                             PoseStack stack, MultiBufferSource buffers, int light, CallbackInfo ci) {
        WristFrames.output(player, item, context, stack);
    }
}
