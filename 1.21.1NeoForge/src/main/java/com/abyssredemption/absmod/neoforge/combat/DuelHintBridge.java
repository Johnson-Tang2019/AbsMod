package com.abyssredemption.absmod.neoforge.combat;

import com.abyssredemption.absmod.boss.DuelChallenge;
import com.abyssredemption.absmod.network.ClientPayloadBridge;
import com.abyssredemption.absmod.network.DuelHintPayload;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** Own-client feedback only. Hit verification stays in the original combat pipeline. */
public final class DuelHintBridge {
    private DuelHintBridge() {}

    public static void register(IEventBus modBus) {
        modBus.addListener((RegisterPayloadHandlersEvent event) -> event.registrar("1")
                .playToClient(DuelHintPayload.TYPE, DuelHintPayload.CODEC,
                        (payload, context) -> ClientPayloadBridge.duelHint.accept(payload, context.connection())));
        DuelChallenge.bindHints((player, state) -> {
            if (!(player instanceof FakePlayer) && player.server.isSameThread() && player.connection != null
                    && player.connection.isAcceptingMessages()
                    && player.server.getPlayerList().getPlayer(player.getUUID()) == player) {
                PacketDistributor.sendToPlayer(player, DuelHintPayload.of(player, state));
            }
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> DuelChallenge.clear());
    }
}
