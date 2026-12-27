package com.abyssredemption.absmod.neoforge.survey;

import com.abyssredemption.absmod.survey.Geology;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

/** Discard transient lens bearings, never the player's ore notebook. */
@EventBusSubscriber(modid = "absmod")
public final class GeologyEvents {
    private GeologyEvents() {}

    @SubscribeEvent
    public static void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) Geology.forget(player);
    }

    @SubscribeEvent
    public static void dimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) Geology.forget(player);
    }

    @SubscribeEvent
    public static void clone(PlayerEvent.Clone event) {
        if (event.getOriginal() instanceof ServerPlayer player) Geology.forget(player);
    }

    @SubscribeEvent
    public static void mode(PlayerEvent.PlayerChangeGameModeEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) Geology.forget(player);
    }

    @SubscribeEvent
    public static void stop(ServerStoppedEvent event) { Geology.clear(); }
}
