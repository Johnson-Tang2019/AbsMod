package com.abyssredemption.absmod.neoforge.journey;

import com.abyssredemption.absmod.commission.JourneyPins;
import com.abyssredemption.absmod.network.ClientPayloadBridge;
import com.abyssredemption.absmod.network.JourneyPinPayload;
import com.abyssredemption.absmod.network.PatrolJournalPayload;
import com.abyssredemption.absmod.survey.PatrolJournal;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** Owner-only HUD updates. A replacement player after respawn receives a fresh snapshot. */
public final class JourneyPinBridge {
    private record Last(int index, int tick, JourneyPinPayload packet) {}
    private final Map<ServerPlayer, Last> sent = new WeakHashMap<>();

    public JourneyPinBridge(IEventBus modBus) {
        PatrolJournal.bind(PacketDistributor::sendToPlayer);
        modBus.addListener(this::payloads);
        NeoForge.EVENT_BUS.addListener(this::tick);
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent event) -> sent.remove(event.getEntity()));
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> sent.clear());
    }

    private void payloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(JourneyPinPayload.TYPE, JourneyPinPayload.CODEC,
                (payload, context) -> ClientPayloadBridge.pin.accept(payload));
        event.registrar("1").playToClient(PatrolJournalPayload.TYPE, PatrolJournalPayload.CODEC,
                (payload, context) -> ClientPayloadBridge.patrol.accept(payload));
    }

    private void tick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player instanceof FakePlayer
                || player.connection == null || player.isRemoved()) return;
        int index = JourneyPins.index(player);
        var previous = sent.get(player);
        if (previous != null && previous.index == index
                && (index < 0 || player.tickCount - previous.tick < 20)) return;
        var packet = JourneyPins.refresh(player);
        if (previous == null || !previous.packet.equals(packet)) PacketDistributor.sendToPlayer(player, packet);
        sent.put(player, new Last(JourneyPins.index(player), player.tickCount, packet));
    }
}
