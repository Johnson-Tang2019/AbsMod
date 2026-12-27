package com.abyssredemption.absmod.neoforge.client;

import com.abyssredemption.absmod.client.BladeCalibration;
import net.minecraft.client.Minecraft;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.settings.KeyConflictContext;
import net.neoforged.neoforge.common.NeoForge;

/** Client distribution only. Calibration does not register a server payload. */
public final class BladeCalibrationEvents {
    private BladeCalibrationEvents() {}

    public static void register(IEventBus bus) {
        bus.addListener((RegisterKeyMappingsEvent event) -> {
            BladeCalibration.KEY.setKeyConflictContext(KeyConflictContext.IN_GAME);
            event.register(BladeCalibration.KEY);
        });
        NeoForge.EVENT_BUS.addListener((ClientTickEvent.Post event) -> BladeCalibration.tick(Minecraft.getInstance()));
        NeoForge.EVENT_BUS.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> BladeCalibration.clear());
    }
}
