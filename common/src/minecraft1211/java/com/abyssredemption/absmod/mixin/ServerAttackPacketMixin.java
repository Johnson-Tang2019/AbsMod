package com.abyssredemption.absmod.mixin;

import com.abyssredemption.absmod.boss.DuelChallenge;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.ServerGamePacketListenerImpl;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Raw attacks are rejected at Player.attack, after the vanilla packet thread handoff. */
@Mixin(ServerGamePacketListenerImpl.class)
public abstract class ServerAttackPacketMixin {
    @Shadow public ServerPlayer player;

    /** Inspect the hand after vanilla applies a packet. A swap out and back can fit in a single mob tick. */
    @Inject(method = {"handleSetCarriedItem", "handlePlayerAction", "handleContainerClick"}, at = @At("RETURN"))
    private void absmod$observeMainHand(CallbackInfo callback) {
        DuelChallenge.handChanged(player);
    }
}
