package com.abyssredemption.absmod.neoforge.client;

import com.abyssredemption.absmod.client.MineralStepHud;
import com.abyssredemption.absmod.client.MineralStepInput;
import com.abyssredemption.absmod.network.ClientPayloadBridge;
import com.abyssredemption.absmod.network.MineralStepIntent;
import net.minecraft.client.Minecraft;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;

/** Client distribution only. Movement is applied by vanilla server velocity synchronization. */
public final class MineralStepEvents {
    private MineralStepEvents() {}

    public static void register(IEventBus bus) {
        bus.addListener((RegisterKeyMappingsEvent event) -> {
            MineralStepInput.KEY.setKeyConflictContext(net.neoforged.neoforge.client.settings.KeyConflictContext.IN_GAME);
            event.register(MineralStepInput.KEY);
        });
        ClientPayloadBridge.mineralStep = (payload, connection) -> {
            Minecraft mc = Minecraft.getInstance();
            var current = mc.getConnection();
            if (current == null || current.getConnection() != connection || !connection.isConnected()
                    || mc.player == null || mc.player.getId() != payload.owner() || mc.level == null
                    || !mc.level.dimension().location().equals(payload.dimension())) return;
            var sample = payload.snapshot();
            MineralStepHud.accept(mc, sample.mode(), sample.cooldownTicks(), sample.durationTicks(), sample.activated());
        };
        var events = NeoForge.EVENT_BUS;
        events.addListener((ClientTickEvent.Post event) -> {
            var mc = Minecraft.getInstance();
            MineralStepHud.tick(mc);
            MineralStepInput.tick(mc, (forward, strafe) -> {
                if (mc.level != null && mc.player != null && mc.getConnection() != null
                        && mc.getConnection().getConnection().isConnected()) {
                    PacketDistributor.sendToServer(new MineralStepIntent(mc.level.dimension().location(), forward, strafe));
                }
            });
        });
        events.addListener((RenderGuiEvent.Post event) ->
                MineralStepHud.render(Minecraft.getInstance(), event.getGuiGraphics()));
        events.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> {
            MineralStepInput.clear();
            MineralStepHud.clear();
        });
    }
}
