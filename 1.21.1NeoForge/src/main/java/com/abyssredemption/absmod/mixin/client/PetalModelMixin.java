package com.abyssredemption.absmod.mixin.client;

import com.abyssredemption.absmod.neoforge.arsenal.PetalShell;
import com.tacz.guns.client.model.bedrock.BedrockModel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Append our immutable vertex surfaces to the newly built TaCZ skeleton, including after F3+T. */
@Pseudo
@Mixin(targets = "com.tacz.guns.client.model.bedrock.BedrockModel", remap = false)
abstract class PetalModelMixin {
    @Inject(method = "<init>(Lcom/tacz/guns/client/resource/pojo/model/BedrockModelPOJO;Lcom/tacz/guns/client/resource/pojo/model/BedrockVersion;)V",
            at = @At("RETURN"))
    private void absmod$bindPearlShell(CallbackInfo ci) {
        PetalShell.bind((BedrockModel) (Object) this);
    }
}
