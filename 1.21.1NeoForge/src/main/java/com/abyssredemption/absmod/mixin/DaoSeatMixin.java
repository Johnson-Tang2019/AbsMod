package com.abyssredemption.absmod.mixin;

import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.neoforged.neoforge.event.entity.EntityMountEvent;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

@Pseudo
@Mixin(targets = "com.abyssredemption.daomod.block.PuTuan", remap = false)
abstract class DaoSeatMixin {
    // DaoMod 1.0 discards the stand before its passenger detaches, recursively triggering dismount.
    @Inject(method = "onEntityDismount", at = @At("HEAD"), cancellable = true)
    private static void absmod$deferSeatRemoval(EntityMountEvent event, CallbackInfo callback) {
        if (!event.isDismounting() || !(event.getEntityBeingMounted() instanceof ArmorStand seat)
                || !seat.getTags().contains("daomod_seat")) return;
        callback.cancel();
        if (seat.level() instanceof ServerLevel level) {
            level.getServer().tell(new net.minecraft.server.TickTask(level.getServer().getTickCount() + 1, () -> {
                if (!seat.isRemoved() && !seat.isVehicle()) seat.discard();
            }));
        }
    }
}
