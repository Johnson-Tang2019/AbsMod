package com.abyssredemption.absmod.neoforge.growth;

import com.abyssredemption.absmod.network.ClientPayloadBridge;
import com.abyssredemption.absmod.network.FieldTemperPayload;
import com.abyssredemption.absmod.survey.FieldTemper;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.event.RegisterPayloadHandlersEvent;

/** The server owns the trial. Only its participant receives a display snapshot. */
public final class FieldTemperBridge {
    private FieldTemperBridge() {}

    public static void register(IEventBus bus) {
        bus.addListener(FieldTemperBridge::payloads);
        FieldTemper.bindUpdates((player, state) ->
                PacketDistributor.sendToPlayer(player, FieldTemperPayload.of(player, state)));
        FieldTemperEvents.register();
    }

    private static void payloads(RegisterPayloadHandlersEvent event) {
        event.registrar("1").playToClient(FieldTemperPayload.TYPE, FieldTemperPayload.CODEC,
                (payload, context) -> ClientPayloadBridge.fieldTemper.accept(payload, context.connection()));
    }
}
