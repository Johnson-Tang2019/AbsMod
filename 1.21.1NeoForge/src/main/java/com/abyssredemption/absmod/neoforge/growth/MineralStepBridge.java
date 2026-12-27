package com.abyssredemption.absmod.neoforge.growth;

import com.abyssredemption.absmod.growth.MineralSteps;
import com.abyssredemption.absmod.network.ClientPayloadBridge;
import com.abyssredemption.absmod.network.MineralStepIntent;
import com.abyssredemption.absmod.network.MineralStepPayload;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.AdvancementEvent.AdvancementProgressEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** One input gate per connection and one reply to the acting player. No key repeats are queued. */
public final class MineralStepBridge {
    private final Map<ServerPlayer, Integer> lastInput = new HashMap<>();
    private final Map<ServerPlayer, Long> readyAt = new HashMap<>();
    private final Set<UUID> pending = new HashSet<>();

    public MineralStepBridge(IEventBus modBus) {
        MineralSteps.bindUpdates(this::send);
        modBus.addListener(this::payloads);
        var bus = NeoForge.EVENT_BUS;
        bus.addListener((PlayerEvent.PlayerLoggedInEvent event) -> queue(event.getEntity()));
        bus.addListener((PlayerEvent.PlayerChangeGameModeEvent event) -> queue(event.getEntity()));
        bus.addListener((PlayerEvent.PlayerRespawnEvent event) -> queue(event.getEntity()));
        bus.addListener((PlayerEvent.PlayerChangedDimensionEvent event) -> {
            forget(event.getEntity());
            queue(event.getEntity());
        });
        bus.addListener((PlayerEvent.Clone event) -> forget(event.getOriginal()));
        bus.addListener((PlayerEvent.PlayerLoggedOutEvent event) -> forget(event.getEntity()));
        bus.addListener(EventPriority.LOWEST, (LivingDeathEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) forget(player);
        });
        bus.addListener((OnDatapackSyncEvent event) -> event.getRelevantPlayers().forEach(this::queue));
        bus.addListener(this::progress);
        bus.addListener(this::tick);
        bus.addListener((ServerStoppedEvent event) -> {
            lastInput.clear();
            readyAt.clear();
            pending.clear();
            MineralSteps.clear();
        });
    }

    private void payloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1")
                .playToServer(MineralStepIntent.TYPE, MineralStepIntent.CODEC, (input, context) -> {
                    if (context.player() instanceof ServerPlayer player && player.connection != null
                            && player.connection.getConnection() == context.connection()) use(player, input);
                })
                .playToClient(MineralStepPayload.TYPE, MineralStepPayload.CODEC,
                        (payload, context) -> ClientPayloadBridge.mineralStep.accept(payload, context.connection()));
    }

    private static boolean current(ServerPlayer player) {
        return !(player instanceof FakePlayer) && player.server.isSameThread() && !player.isRemoved()
                && player.connection != null && player.connection.isAcceptingMessages()
                && player.server.getPlayerList().getPlayer(player.getUUID()) == player;
    }

    private void use(ServerPlayer player, MineralStepIntent input) {
        if (!current(player) || !input.valid() || !player.level().dimension().location().equals(input.dimension())) return;
        int now = player.server.getTickCount();
        var last = lastInput.get(player);
        if (last != null && now - last < 4) return;
        lastInput.put(player, now);
        MineralSteps.use(player, input.forward(), input.strafe());
    }

    private void send(ServerPlayer player, MineralSteps.Snapshot state) {
        if (!current(player)) return;
        if (state.cooldownTicks() > 0)
            readyAt.put(player, player.server.overworld().getGameTime() + state.cooldownTicks());
        else readyAt.remove(player);
        PacketDistributor.sendToPlayer(player, MineralStepPayload.of(player, state));
    }

    private void queue(Player player) {
        if (player instanceof ServerPlayer owner && !(owner instanceof FakePlayer) && owner.server.isSameThread())
            pending.add(owner.getUUID());
    }

    private void progress(AdvancementProgressEvent event) {
        var id = event.getAdvancement().id();
        if (id.getNamespace().equals("absmod") && id.getPath().startsWith("progression/field_temper/"))
            queue(event.getEntity());
    }

    private void tick(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || player instanceof FakePlayer) return;
        MineralSteps.tick(player);
        // Loading a world can suspend client ticks while the server clock keeps advancing.
        // Send the exact zero transition once, even when the follow-up has long since ended.
        Long deadline = readyAt.isEmpty() ? null : readyAt.get(player);
        boolean expired = deadline != null && player.server.overworld().getGameTime() >= deadline;
        if ((expired || !pending.isEmpty() && pending.contains(player.getUUID())) && current(player)) {
            pending.remove(player.getUUID());
            send(player, MineralSteps.snapshot(player));
        }
    }

    private void forget(Player entity) {
        if (!(entity instanceof ServerPlayer player) || player instanceof FakePlayer) return;
        MineralSteps.forget(player);
        lastInput.remove(player);
        readyAt.remove(player);
        var newer = player.server.getPlayerList().getPlayer(player.getUUID());
        if (newer == null || newer == player) pending.remove(player.getUUID());
    }
}
