package com.abyssredemption.absmod.neoforge.growth;

import com.abyssredemption.absmod.growth.ListeningGuard;
import com.abyssredemption.absmod.network.ClientPayloadBridge;
import com.abyssredemption.absmod.network.GuardIntent;
import com.abyssredemption.absmod.network.GuardPayload;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** Observe vanilla item use and damage. Never replace an interaction or synthesize a hit. */
public final class ListeningGuardBridge {
    private final Map<ServerPlayer, Long> readyAt = new HashMap<>();
    private final Set<UUID> pending = new HashSet<>();

    public ListeningGuardBridge(IEventBus modBus) {
        modBus.addListener(this::payloads);
        ListeningGuard.bindUpdates(this::send);
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(EventPriority.LOWEST, this::observe);
        bus.addListener(EventPriority.LOWEST, this::beforeDamage);
        bus.addListener(EventPriority.LOWEST, this::afterDamage);
        bus.addListener(EventPriority.LOWEST, (LivingDeathEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer owner) forget(owner);
        });
        bus.addListener(this::tick);
        bus.addListener((PlayerEvent.PlayerLoggedInEvent event) -> queue(event.getEntity()));
        bus.addListener((PlayerEvent.PlayerChangedDimensionEvent event) -> {
            forget(event.getEntity());
            queue(event.getEntity());
        });
        bus.addListener((PlayerEvent.Clone event) -> forget(event.getOriginal()));
        bus.addListener((PlayerEvent.PlayerRespawnEvent event) -> queue(event.getEntity()));
        bus.addListener((PlayerEvent.PlayerLoggedOutEvent event) -> forget(event.getEntity()));
        bus.addListener((ServerStoppedEvent event) -> {
            ListeningGuard.clear();
            readyAt.clear();
            pending.clear();
        });
    }

    private static boolean live(ServerPlayer owner) {
        return !(owner instanceof FakePlayer) && owner.connection != null && owner.server.isSameThread()
                && owner.connection.isAcceptingMessages() && !owner.isRemoved()
                && owner.server.getPlayerList().getPlayer(owner.getUUID()) == owner;
    }

    private void payloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1")
                .playToServer(GuardIntent.TYPE, GuardIntent.CODEC, (payload, context) -> {
                    if (!(context.player() instanceof ServerPlayer owner) || !live(owner)
                            || owner.connection.getConnection() != context.connection()
                            || !owner.level().dimension().location().equals(payload.dimension())) return;
                    int slot = payload.slot();
                    if (slot == GuardIntent.CANCEL) ListeningGuard.cancel(owner);
                    else if (slot >= 0 && slot < 9) ListeningGuard.use(owner, slot);
                })
                .playToClient(GuardPayload.TYPE, GuardPayload.CODEC,
                        (payload, context) -> ClientPayloadBridge.guard.accept(payload, context.connection()));
    }

    private void observe(PlayerInteractEvent.RightClickItem event) {
        if (event.getHand() == InteractionHand.MAIN_HAND && event.getEntity() instanceof ServerPlayer owner
                && live(owner)) ListeningGuard.observeUse(owner);
    }

    private void beforeDamage(LivingDamageEvent.Pre event) {
        if (!(event.getEntity() instanceof ServerPlayer owner) || !live(owner)) return;
        float damage = event.getNewDamage();
        float reduced = ListeningGuard.reduce(owner, event.getSource(), damage);
        if (reduced < damage) event.setNewDamage(reduced);
    }

    private void afterDamage(LivingDamageEvent.Post event) {
        if (event.getEntity() instanceof ServerPlayer owner && live(owner))
            ListeningGuard.confirm(owner, event.getSource(), event.getNewDamage(),
                    event.getReduction(DamageContainer.Reduction.ABSORPTION));
    }

    private void send(ServerPlayer owner, ListeningGuard.Snapshot sample) {
        if (!live(owner)) return;
        if (sample.cooldownTicks() > 0)
            readyAt.put(owner, owner.server.overworld().getGameTime() + sample.cooldownTicks());
        else readyAt.remove(owner);
        PacketDistributor.sendToPlayer(owner, GuardPayload.of(owner, sample));
    }

    private void queue(Player entity) {
        if (entity instanceof ServerPlayer owner && !(owner instanceof FakePlayer))
            pending.add(owner.getUUID());
    }

    private void tick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer owner) || owner instanceof FakePlayer) return;
        ListeningGuard.tick(owner);
        Long deadline = readyAt.isEmpty() ? null : readyAt.get(owner);
        boolean expired = deadline != null && owner.server.overworld().getGameTime() >= deadline;
        if ((expired || !pending.isEmpty() && pending.contains(owner.getUUID())) && live(owner)) {
            pending.remove(owner.getUUID());
            send(owner, ListeningGuard.snapshot(owner));
        }
    }

    private void forget(Player entity) {
        if (!(entity instanceof ServerPlayer owner) || owner instanceof FakePlayer) return;
        ListeningGuard.forget(owner);
        readyAt.remove(owner);
        var current = owner.server.getPlayerList().getPlayer(owner.getUUID());
        if (current == null || current == owner) pending.remove(owner.getUUID());
    }
}
