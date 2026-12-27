package com.abyssredemption.absmod.neoforge;

import com.abyssredemption.absmod.landmark.LandmarkTrail;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.RegisterCommandsEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

@EventBusSubscriber(modid = "absmod")
public final class LandmarkTrailEvents {
    private static final LandmarkTrail TRAILS = new LandmarkTrail();

    private LandmarkTrailEvents() {}

    public static void chestFeedback(ServerPlayer player) {
        TRAILS.chestFeedback(player);
    }

    static void payloads(net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToServer(LandmarkTrailPayload.TYPE, LandmarkTrailPayload.CODEC,
                (payload, context) -> TRAILS.select((net.minecraft.server.level.ServerPlayer) context.player(),
                        payload.selection()));
    }

    @SubscribeEvent
    public static void register(RegisterCommandsEvent event) {
        TRAILS.register(event.getDispatcher());
    }

    @SubscribeEvent
    public static void tick(ServerTickEvent.Post event) {
        TRAILS.tick(event.getServer());
    }

    @SubscribeEvent
    public static void disconnect(PlayerEvent.PlayerLoggedOutEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) TRAILS.cancel(player.getUUID());
    }

    @SubscribeEvent
    public static void dimension(PlayerEvent.PlayerChangedDimensionEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) TRAILS.clearFeedback(player.getUUID());
    }

    @SubscribeEvent
    public static void respawn(PlayerEvent.PlayerRespawnEvent event) {
        if (event.getEntity() instanceof ServerPlayer player) TRAILS.clearFeedback(player.getUUID());
    }

    @SubscribeEvent
    public static void stop(ServerStoppedEvent event) {
        TRAILS.clear();
    }
}
