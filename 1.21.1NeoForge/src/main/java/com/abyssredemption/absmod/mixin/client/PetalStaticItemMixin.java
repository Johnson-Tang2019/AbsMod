package com.abyssredemption.absmod.mixin.client;

import com.abyssredemption.absmod.item.Petalweaver;
import com.abyssredemption.absmod.neoforge.arsenal.PetalGuns;
import com.mojang.blaze3d.vertex.PoseStack;
import com.tacz.guns.client.renderer.item.StaticGunRenderResult;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.item.ItemDisplayContext;
import net.minecraft.world.item.ItemStack;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** TaCZ's static VBO only reads JSON boxes. Request its animated Bedrock path for our meshes. */
@Pseudo
@Mixin(targets = "com.tacz.guns.client.renderer.item.ExternalGunItemVboRenderer", remap = false)
abstract class PetalStaticItemMixin {
    @Inject(method = "tryRender", at = @At("HEAD"), cancellable = true)
    private static void absmod$useLiveMesh(ItemStack stack, ItemDisplayContext view, boolean lod,
            PoseStack pose, MultiBufferSource buffers, int light, int overlay,
            CallbackInfoReturnable<StaticGunRenderResult> cir) {
        if (Petalweaver.owns(PetalGuns.source(stack))) cir.setReturnValue(StaticGunRenderResult.UNSUPPORTED);
    }
}
