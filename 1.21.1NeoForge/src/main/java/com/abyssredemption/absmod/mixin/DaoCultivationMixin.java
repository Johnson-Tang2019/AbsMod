package com.abyssredemption.absmod.mixin;

import com.abyssredemption.absmod.garden.GardenPath;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** DaoMod owns all progression, breakthroughs and synchronisation. */
@Pseudo
@Mixin(targets = "com.abyssredemption.daomod.event.ModEvent", remap = false)
abstract class DaoCultivationMixin {
    @Inject(method = {"handleMeditation", "recoverQi"}, at = @At("HEAD"), cancellable = true)
    private static void absmod$requireInitiation(Player player, CallbackInfo callback) {
        if (!GardenPath.unlocked(player)) callback.cancel();
    }

    // Only a real, successful cushion session reaches this call. Pills and idle ticks do not count.
    @Inject(method = "handleMeditation", at = @At(value = "INVOKE",
            target = "Lcom/abyssredemption/daomod/event/ModEvent;increaseRealmProgress(Lnet/minecraft/world/entity/player/Player;I)V",
            shift = At.Shift.AFTER))
    private static void absmod$firstMeditation(Player player, CallbackInfo callback) {
        if (player instanceof net.minecraft.server.level.ServerPlayer server) GardenPath.meditation(server);
    }

    @Inject(method = "increaseRealmProgress", at = @At("HEAD"), cancellable = true)
    private static void absmod$gateProgress(Player player, int amount, CallbackInfo callback) {
        if (amount > 0 && !GardenPath.unlocked(player)) callback.cancel();
    }
}
