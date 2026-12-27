package com.abyssredemption.absmod.neoforge.survey;

import com.abyssredemption.absmod.survey.StarTideShuttleItem;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

@EventBusSubscriber(modid = "absmod")
public final class WaypointEvents {
    private WaypointEvents() {}

    @SubscribeEvent
    public static void combat(LivingDamageEvent.Post event) {
        if (event.getOriginalDamage() <= 0) return;
        if (event.getEntity() instanceof ServerPlayer player && !(player instanceof FakePlayer)) {
            StarTideShuttleItem.combat(player);
        }
        var attacker = event.getSource().getEntity();
        if (attacker != event.getEntity() && attacker instanceof ServerPlayer player && !(player instanceof FakePlayer)) {
            StarTideShuttleItem.combat(player);
        }
    }

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) StarTideShuttleItem.forget(player);
    }

    @SubscribeEvent
    public static void dimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) StarTideShuttleItem.forget(player);
    }
}
