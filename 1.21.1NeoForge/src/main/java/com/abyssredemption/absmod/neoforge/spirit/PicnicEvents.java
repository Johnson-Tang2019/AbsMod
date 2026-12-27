package com.abyssredemption.absmod.neoforge.spirit;

import com.abyssredemption.absmod.spirit.Picnic;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/** Listen to a real meal after the server has processed the food and any container return. */
public final class PicnicEvents {
    private PicnicEvents() {}

    private static boolean real(ServerPlayer player) {
        return !(player instanceof FakePlayer) && player.server.isSameThread();
    }

    public static void register() {
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(EventPriority.LOWEST, (LivingEntityUseItemEvent.Start event) -> {
            if (event.getEntity() instanceof ServerPlayer player && real(player))
                Picnic.start(player, event.getItem());
        });
        bus.addListener(EventPriority.LOWEST, (LivingEntityUseItemEvent.Finish event) -> {
            if (event.getEntity() instanceof ServerPlayer player && real(player))
                Picnic.finish(player, event.getItem(), event.getResultStack());
        });
        bus.addListener(EventPriority.LOWEST, (LivingEntityUseItemEvent.Stop event) -> {
            if (event.getEntity() instanceof ServerPlayer player && real(player)) Picnic.stop(player);
        });
        bus.addListener((PlayerTickEvent.Post event) -> {
            if (event.getEntity() instanceof ServerPlayer player && real(player)) Picnic.tick(player);
        });
        bus.addListener(EventPriority.LOWEST, (LivingDeathEvent event) -> forget(event.getEntity()));
        bus.addListener((PlayerEvent.PlayerLoggedOutEvent event) -> forget(event.getEntity()));
        bus.addListener((PlayerEvent.PlayerChangedDimensionEvent event) -> forget(event.getEntity()));
        bus.addListener((PlayerEvent.Clone event) -> forget(event.getOriginal()));
        bus.addListener((ServerStoppedEvent event) -> Picnic.clear());
    }

    private static void forget(Entity entity) {
        if (entity instanceof ServerPlayer player && real(player)) Picnic.forget(player);
    }
}
