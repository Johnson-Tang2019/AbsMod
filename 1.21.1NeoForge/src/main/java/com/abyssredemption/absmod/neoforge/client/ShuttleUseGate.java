package com.abyssredemption.absmod.neoforge.client;

import com.abyssredemption.absmod.survey.StarTideShuttleItem;
import net.minecraft.client.Minecraft;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.phys.HitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import org.lwjgl.glfw.GLFW;

/** Vanilla retries use every four ticks after a channel ends. A shuttle needs a new press. */
@EventBusSubscriber(modid = "absmod", value = Dist.CLIENT)
public final class ShuttleUseGate {
    private static boolean waiting;
    private static boolean downInGame;

    private ShuttleUseGate() {}

    private static boolean interactive(Minecraft client) {
        return client.player != null && client.screen == null && client.getOverlay() == null
                && client.isWindowActive() && client.options.keyUse.getKeyConflictContext().isActive();
    }

    @SubscribeEvent
    public static void use(InputEvent.InteractionKeyMappingTriggered event) {
        if (!event.isUseItem() || event.getHand() != InteractionHand.MAIN_HAND) return;
        var client = Minecraft.getInstance();
        if (client.player == null || !(client.player.getMainHandItem().getItem() instanceof StarTideShuttleItem)) return;
        if (waiting) {
            event.setSwingHand(false);
            event.setCanceled(true);
        } else if (client.hitResult != null && client.hitResult.getType() == HitResult.Type.MISS) {
            waiting = true;
            downInGame = interactive(client) && client.options.keyUse.isDown();
        }
    }

    @SubscribeEvent
    public static void release(ClientTickEvent.Post event) {
        if (!waiting) return;
        var client = Minecraft.getInstance();
        // Menus and focus loss forcibly clear mappings. Only trust a down-to-up edge during gameplay.
        if (!interactive(client)) downInGame = false;
        else if (client.options.keyUse.isDown()) downInGame = true;
        else if (downInGame) waiting = downInGame = false;
    }

    // Recover after a release outside gameplay. Keyboard auto-repeat does not count as a fresh press.
    @SubscribeEvent
    public static void mouse(InputEvent.MouseButton.Pre event) {
        if (waiting && event.getAction() == GLFW.GLFW_PRESS) {
            var client = Minecraft.getInstance();
            if (interactive(client) && client.options.keyUse.matchesMouse(event.getButton())) waiting = downInGame = false;
        }
    }

    @SubscribeEvent
    public static void key(InputEvent.Key event) {
        if (waiting && event.getAction() == GLFW.GLFW_PRESS) {
            var client = Minecraft.getInstance();
            if (interactive(client) && client.options.keyUse.matches(event.getKey(), event.getScanCode()))
                waiting = downInGame = false;
        }
    }

    @SubscribeEvent
    public static void leave(ClientPlayerNetworkEvent.LoggingOut event) {
        waiting = downInGame = false;
    }
}
