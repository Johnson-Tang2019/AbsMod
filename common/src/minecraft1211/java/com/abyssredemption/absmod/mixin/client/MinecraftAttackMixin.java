package com.abyssredemption.absmod.mixin.client;

import com.abyssredemption.absmod.client.BladeCombatClient;
import java.util.concurrent.CompletableFuture;
import net.minecraft.client.Minecraft;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

@Mixin(Minecraft.class)
public abstract class MinecraftAttackMixin {
    @Inject(method = "reloadResourcePacks(ZLnet/minecraft/client/Minecraft$GameLoadCookie;)Ljava/util/concurrent/CompletableFuture;",
            at = @At("HEAD"))
    private void absmod$stopBeforeReload(CallbackInfoReturnable<CompletableFuture<Void>> callback) {
        BladeCombatClient.beforeReload((Minecraft) (Object) this);
    }

    @Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
    private void absmod$routeAttackInput(CallbackInfoReturnable<Boolean> callback) {
        if (BladeCombatClient.interceptPress((Minecraft) (Object) this)) { callback.setReturnValue(false); }
    }
}
