package com.abyssredemption.absmod.neoforge.growth;

import com.abyssredemption.absmod.growth.BladeColor;
import com.abyssredemption.absmod.growth.BladeColors;
import com.abyssredemption.absmod.network.BladeColorPayload;
import com.abyssredemption.absmod.network.ClientPayloadBridge;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.entity.player.AdvancementEvent.AdvancementProgressEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** A private cosmetic state. A replacement player gets a fresh sample even if the UUID is unchanged. */
public final class BladeColorBridge {
    private record Last(ServerPlayer owner, BladeColor color) {}
    private final Map<UUID, Last> sent = new HashMap<>();
    private final Set<UUID> pending = new HashSet<>();

    public BladeColorBridge(IEventBus modBus) {
        BladeColors.bindChanged(this::send);
        modBus.addListener(this::payloads);
        var bus = NeoForge.EVENT_BUS;
        bus.addListener((PlayerEvent.PlayerLoggedInEvent event) -> queue(event.getEntity()));
        bus.addListener((PlayerEvent.PlayerRespawnEvent event) -> queue(event.getEntity()));
        bus.addListener((PlayerEvent.PlayerChangedDimensionEvent event) -> queue(event.getEntity()));
        bus.addListener((OnDatapackSyncEvent event) -> event.getRelevantPlayers().forEach(this::queue));
        bus.addListener(this::progress);
        bus.addListener(this::flush);
        bus.addListener(this::logout);
        bus.addListener((ServerStoppedEvent event) -> {
            pending.clear();
            sent.clear();
        });
    }

    private void payloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(BladeColorPayload.TYPE, BladeColorPayload.CODEC,
                (payload, context) -> ClientPayloadBridge.bladeColor.accept(payload, context.connection()));
    }

    private void queue(Player player) {
        if (player instanceof ServerPlayer owner && !(owner instanceof FakePlayer) && owner.server.isSameThread())
            pending.add(owner.getUUID());
    }

    private void progress(AdvancementProgressEvent event) {
        var id = event.getAdvancement().id();
        if (!id.getNamespace().equals("absmod")) return;
        switch (id.getPath()) {
            case "progression/survey/dawn", "progression/survey/ember",
                 "progression/survey/star", "progression/survey/aurora" -> queue(event.getEntity());
        }
    }

    /** Read after the grant, revoke or datapack reload finishes. No periodic inventory or advancement scans. */
    private void flush(ServerTickEvent.Post event) {
        if (pending.isEmpty()) return;
        var players = event.getServer().getPlayerList();
        for (var id : Set.copyOf(pending)) {
            pending.remove(id);
            var owner = players.getPlayer(id);
            if (owner != null && !(owner instanceof FakePlayer)) send(owner, BladeColors.selected(owner));
        }
    }

    private void send(ServerPlayer owner, BladeColor color) {
        if (owner instanceof FakePlayer || !owner.server.isSameThread() || owner.isRemoved()
                || owner.connection == null || !owner.connection.isAcceptingMessages()
                || owner.server.getPlayerList().getPlayer(owner.getUUID()) != owner) return;
        var last = sent.get(owner.getUUID());
        if (last != null && last.owner == owner && last.color == color) return;
        PacketDistributor.sendToPlayer(owner, new BladeColorPayload(color));
        sent.put(owner.getUUID(), new Last(owner, color));
    }

    private void logout(PlayerEvent.PlayerLoggedOutEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer owner) || owner instanceof FakePlayer) return;
        var id = owner.getUUID();
        var current = owner.server.getPlayerList().getPlayer(id);
        if (current != null && current != owner) return;
        pending.remove(id);
        sent.remove(id);
    }
}
