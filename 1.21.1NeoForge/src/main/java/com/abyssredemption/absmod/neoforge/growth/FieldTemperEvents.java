package com.abyssredemption.absmod.neoforge.growth;

import com.abyssredemption.absmod.survey.FieldTemper;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/** The existing mastery listener is the only source of kills. This bridge handles session lifetime only. */
public final class FieldTemperEvents {
    private FieldTemperEvents() {}

    public static void register() {
        var bus = NeoForge.EVENT_BUS;
        bus.addListener((PlayerTickEvent.Post event) -> {
            if (event.getEntity() instanceof ServerPlayer owner && !(owner instanceof FakePlayer))
                FieldTemper.tick(owner);
        });
        bus.addListener((PlayerEvent.PlayerChangedDimensionEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer owner) FieldTemper.leave(owner);
        });
        bus.addListener((PlayerEvent.Clone event) -> {
            if (event.getOriginal() instanceof ServerPlayer owner) FieldTemper.leave(owner);
        });
        bus.addListener((PlayerEvent.PlayerLoggedOutEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer owner) FieldTemper.forget(owner);
        });
        bus.addListener((ServerStoppedEvent event) -> FieldTemper.clear());
    }
}
