package com.abyssredemption.absmod.neoforge.arsenal;

import com.abyssredemption.absmod.item.Petalweaver;
import com.tacz.guns.api.TimelessAPI;
import com.tacz.guns.client.animation.statemachine.GunAnimationStateContext;
import net.minecraft.client.Minecraft;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RegisterClientReloadListenersEvent;
import net.neoforged.neoforge.common.NeoForge;

/** A pack reload replaces the animation machine without changing the selected slot. */
public final class PetalPoseRecovery {
    private boolean pending;

    private PetalPoseRecovery() {}

    public static void register(IEventBus modBus) {
        var recovery = new PetalPoseRecovery();
        modBus.addListener((RegisterClientReloadListenersEvent event) -> event.registerReloadListener(
                (ResourceManagerReloadListener) resources -> recovery.pending = true));
        NeoForge.EVENT_BUS.addListener(recovery::afterReload);
    }

    private void afterReload(ClientTickEvent.Post event) {
        if (!pending) return;
        var mc = Minecraft.getInstance();
        if (mc.getOverlay() != null) return;
        pending = false;
        if (mc.player == null) return;
        var stack = mc.player.getMainHandItem();
        if (!Petalweaver.owns(PetalGuns.source(stack))) return;
        TimelessAPI.getGunDisplay(stack).ifPresent(display -> {
            var animation = display.getAnimationStateMachine();
            if (animation == null || animation.isInitialized()) return;
            // Only bind the replacement visual machine. No operator action or network packet.
            var context = new GunAnimationStateContext();
            context.setPartialTicks(1);
            context.setCurrentGunItem(stack);
            animation.setContext(context);
            animation.initialize();
            animation.trigger("draw");
        });
    }
}
