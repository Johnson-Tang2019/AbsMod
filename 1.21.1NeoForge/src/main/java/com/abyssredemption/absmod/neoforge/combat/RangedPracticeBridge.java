package com.abyssredemption.absmod.neoforge.combat;

import com.abyssredemption.absmod.combat.RangedPractice;
import com.abyssredemption.absmod.network.ClientPayloadBridge;
import com.abyssredemption.absmod.network.RangedPracticePayload;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** Own-client feedback only. Hit verification stays in the original combat pipeline. */
public final class RangedPracticeBridge {
    private RangedPracticeBridge() {}

    public static void register(IEventBus modBus) {
        modBus.addListener((RegisterPayloadHandlersEvent event) -> event.registrar("1")
                .playToClient(RangedPracticePayload.TYPE, RangedPracticePayload.CODEC,
                        (payload, context) -> ClientPayloadBridge.rangedPractice.accept(payload, context.connection())));
        RangedPractice.bindUpdates((player, state) -> {
            if (!(player instanceof FakePlayer) && player.server.isSameThread() && player.connection != null
                    && player.connection.isAcceptingMessages()
                    && player.server.getPlayerList().getPlayer(player.getUUID()) == player) {
                PacketDistributor.sendToPlayer(player, RangedPracticePayload.of(player, state));
            }
        });
        NeoForge.EVENT_BUS.addListener((PlayerTickEvent.Post event) -> {
            if (event.getEntity() instanceof ServerPlayer player && !(player instanceof FakePlayer)) {
                RangedPractice.tick(player);
            }
        });
        NeoForge.EVENT_BUS.addListener((ServerStoppedEvent event) -> RangedPractice.clear());
    }
}
