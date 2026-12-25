package com.abyssredemption.absmod.neoforge.expedition;

import com.abyssredemption.absmod.expedition.Expedition;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;

/** Resolve only the owner of the fatal damage. A previous attacker, pet or teammate is not the killer. */
@EventBusSubscriber(modid = "absmod")
public final class ExpeditionEvents {
    private ExpeditionEvents() {}

    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void onDeath(LivingDeathEvent event) {
        if (event.isCanceled() || !(event.getSource().getEntity() instanceof ServerPlayer player)
                || player instanceof FakePlayer || !Expedition.eligible(player)) {
            return;
        }
        var victim = event.getEntity();
        if (victim.level() != player.level() || !victim.isDeadOrDying()) {
            return;
        }
        var expedition = Expedition.identify(victim);
        if (expedition == null || expedition.completed(player)) {
            return;
        }
        // LivingDeathEvent fires before death is committed. A later listener may still cancel it.
        // tell() always enqueues, even when called from the server thread.
        var server = player.serverLevel().getServer();
        server.tell(new TickTask(server.getTickCount(), () -> {
            if (!event.isCanceled() && server.getPlayerList().getPlayer(player.getUUID()) == player) {
                expedition.finish(player, victim);
            }
        }));
    }
}
