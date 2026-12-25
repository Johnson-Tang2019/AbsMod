package com.abyssredemption.absmod.neoforge.arsenal;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.blaze3d.vertex.VertexConsumer;
import com.tacz.guns.api.client.gameplay.IClientPlayerGunOperator;
import com.tacz.guns.client.model.bedrock.BedrockPart;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.world.item.ItemDisplayContext;

/** Display the reflection off-axis and the reticle at the eye. Never mutate a shared part's visibility. */
final class PetalLens extends BedrockPart {
    private final boolean sight;

    PetalLens(String name, boolean sight) {
        super(name);
        this.sight = sight;
    }

    @Override
    public void render(PoseStack poses, ItemDisplayContext context, VertexConsumer vertices,
                       int light, int overlay, float r, float g, float b, float alpha, MultiBufferSource source) {
        var mc = Minecraft.getInstance();
        boolean aligned = context.firstPerson() && mc.player != null
                && IClientPlayerGunOperator.fromLocalPlayer(mc.player)
                .getClientAimingProgress(mc.getTimer().getGameTimeDeltaPartialTick(true)) >= .78F;
        if (aligned == sight) {
            super.render(poses, context, vertices, light, overlay, r, g, b, alpha, source);
        }
    }
}
