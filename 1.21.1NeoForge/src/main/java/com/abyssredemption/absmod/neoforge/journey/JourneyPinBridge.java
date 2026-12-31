package com.abyssredemption.absmod.neoforge.journey;

import com.abyssredemption.absmod.commission.JourneyPins;
import com.abyssredemption.absmod.growth.SupplyPlan;
import com.abyssredemption.absmod.growth.SupplyReview;
import com.abyssredemption.absmod.network.ClientPayloadBridge;
import com.abyssredemption.absmod.network.GuideCompanionPayload;
import com.abyssredemption.absmod.network.JourneyPinPayload;
import com.abyssredemption.absmod.network.PatrolJournalPayload;
import com.abyssredemption.absmod.network.TechniqueJournalPayload;
import com.abyssredemption.absmod.survey.PatrolJournal;
import com.abyssredemption.absmod.combat.TechniqueJournal;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.network.chat.Component;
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
    private static final int INTERVAL = 20;
    private record Supply(int tick, JourneyPinPayload packet) {}
    private record Last(int index, int tick, JourneyPinPayload packet, Supply supply) {}
    private final Map<ServerPlayer, Last> sent = new WeakHashMap<>();

    public JourneyPinBridge(IEventBus modBus) {
        com.abyssredemption.absmod.commission.GuideCompanion.bind(PacketDistributor::sendToPlayer);
        PatrolJournal.bind(PacketDistributor::sendToPlayer);
        TechniqueJournal.bind(PacketDistributor::sendToPlayer);
        modBus.addListener(this::payloads);
        NeoForge.EVENT_BUS.addListener(this::tick);
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerRespawnEvent event) -> sent.remove(event.getEntity()));
        NeoForge.EVENT_BUS.addListener((PlayerEvent.PlayerLoggedOutEvent event) -> sent.remove(event.getEntity()));
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> sent.clear());
    }

    private void payloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(GuideCompanionPayload.TYPE, GuideCompanionPayload.CODEC,
                (payload, context) -> ClientPayloadBridge.guideCompanion.accept(payload, context.connection()));
        event.registrar("1").playToClient(JourneyPinPayload.TYPE, JourneyPinPayload.CODEC,
                (payload, context) -> ClientPayloadBridge.pin.accept(payload));
        event.registrar("1").playToClient(PatrolJournalPayload.TYPE, PatrolJournalPayload.CODEC,
                (payload, context) -> ClientPayloadBridge.patrol.accept(payload));
        event.registrar("1").playToClient(TechniqueJournalPayload.TYPE, TechniqueJournalPayload.CODEC,
                (payload, context) -> ClientPayloadBridge.techniqueJournal.accept(payload));
    }

    private void tick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player instanceof FakePlayer
                || player.connection == null || player.isRemoved()) return;
        int index = JourneyPins.index(player);
        int now = player.tickCount;
        var previous = sent.get(player);
        if (previous != null && previous.index == index && now - previous.tick < INTERVAL) return;

        // An open stamp always wins. Dormant stamps keep their ID while the list uses the free slot.
        var packet = index < 0 ? JourneyPinPayload.EMPTY : JourneyPins.refresh(player);
        var supply = previous == null ? null : previous.supply;
        int checked = now;
        if (packet.page() < 0) {
            // Pinning and clearing repeatedly must not bypass the inventory scan interval.
            if (supply == null || now - supply.tick >= INTERVAL) supply = new Supply(now, supplies(player));
            packet = supply.packet;
            checked = supply.tick;
        }
        if (previous == null || !previous.packet.equals(packet)) PacketDistributor.sendToPlayer(player, packet);
        sent.put(player, new Last(JourneyPins.index(player), checked, packet, supply));
    }

    private static JourneyPinPayload supplies(ServerPlayer player) {
        var plan = SupplyPlan.snapshot(player);
        var review = SupplyReview.inspect(plan, player.getInventory());
        if (review.needsReview()) return new JourneyPinPayload(-2, -1, review.hint());
        if (plan.status() == SupplyPlan.Status.READY)
            return new JourneyPinPayload(-2, -1, Component.translatable("supply.absmod.hud.ready"));
        if (plan.status() == SupplyPlan.Status.ACTIVE) {
            for (var line : plan.lines()) {
                if (line.missing() > 0) return new JourneyPinPayload(-2, -1, Component.translatable(
                        "supply.absmod.hud.missing", line.item().getDescription(), line.missing()));
            }
        }
        return JourneyPinPayload.EMPTY;
    }
}
