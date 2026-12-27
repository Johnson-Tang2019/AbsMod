package com.abyssredemption.absmod.neoforge.client;

import com.abyssredemption.absmod.client.RangedPracticeHud;
import com.abyssredemption.absmod.network.ClientPayloadBridge;
import net.minecraft.client.Minecraft;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Discard deliveries to a different player, dimension or connection. */
public final class RangedPracticeEvents {
    private RangedPracticeEvents() {}

    public static void register() {
        ClientPayloadBridge.rangedPractice = (payload, connection) -> {
            Minecraft mc = Minecraft.getInstance();
            var current = mc.getConnection();
            if (current == null || current.getConnection() != connection || !connection.isConnected()
                    || mc.player == null || mc.player.getId() != payload.owner() || mc.level == null
                    || !mc.level.dimension().location().equals(payload.dimension())) return;
            var state = payload.snapshot();
            RangedPracticeHud.accept(mc, state.role(), state.amount(), state.ticks(), state.mask(), state.extraTicks());
        };
        var events = NeoForge.EVENT_BUS;
        events.addListener((ClientTickEvent.Post event) -> RangedPracticeHud.tick(Minecraft.getInstance()));
        events.addListener((RenderGuiEvent.Post event) ->
                RangedPracticeHud.render(Minecraft.getInstance(), event.getGuiGraphics()));
        events.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> RangedPracticeHud.clear());
    }
}
