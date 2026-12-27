package com.abyssredemption.absmod.neoforge.client;

import com.abyssredemption.absmod.client.BladeKeys;
import com.abyssredemption.absmod.client.ListeningGuardView;
import com.abyssredemption.absmod.growth.ListeningGuard;
import com.abyssredemption.absmod.network.ClientPayloadBridge;
import com.abyssredemption.absmod.network.GuardIntent;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.HitResult;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** A quick tap can start a stance. Repeated vanilla uses during a single held press cannot rearm it. */
public final class ListeningGuardClient {
    private LocalPlayer owner;
    private ClientLevel world;
    private boolean held;
    private ItemStack pending;
    private int slot, cancelUntil;

    public ListeningGuardClient() {
        ClientPayloadBridge.guard = (payload, connection) -> {
            Minecraft mc = Minecraft.getInstance();
            var current = mc.getConnection();
            if (current == null || current.getConnection() != connection || !connection.isConnected()
                    || mc.player == null || mc.player.getId() != payload.owner() || mc.level == null
                    || !mc.level.dimension().location().equals(payload.dimension())) return;
            var state = payload.snapshot();
            ListeningGuardView.accept(mc, state.stanceTicks(), state.cooldownTicks(), state.answerTicks(), state.event());
            if (state.event() == 2 || state.event() == 3 || state.stanceTicks() == 0) cancelUntil = 0;
        };
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(EventPriority.LOWEST, this::observe);
        bus.addListener((ClientTickEvent.Post event) -> tick(Minecraft.getInstance()));
        bus.addListener((RenderGuiEvent.Post event) ->
                ListeningGuardView.render(Minecraft.getInstance(), event.getGuiGraphics()));
        bus.addListener((ClientPlayerNetworkEvent.LoggingOut event) -> clear());
    }

    private void clear() {
        owner = null;
        world = null;
        held = false;
        pending = null;
        cancelUntil = 0;
        ListeningGuardView.clear();
    }

    private static boolean awake(Minecraft mc) {
        return mc.isWindowActive() && !mc.isPaused() && mc.screen == null && mc.getOverlay() == null;
    }

    private boolean eligible(Minecraft mc) {
        return awake(mc) && owner.isAlive() && !owner.isSpectator() && !owner.isCreative()
                && owner.getOffhandItem().isEmpty() && !owner.isShiftKeyDown() && !owner.isUsingItem()
                && !owner.isHandsBusy() && !mc.options.keyAttack.isDown() && !BladeKeys.HEAVY.isDown()
                && mc.gameMode != null && !mc.gameMode.isDestroying()
                && ListeningGuard.holdsBlade(owner.getMainHandItem());
    }

    private void observe(PlayerInteractEvent.RightClickItem event) {
        if (event.getHand() != InteractionHand.MAIN_HAND || !(event.getEntity() instanceof LocalPlayer player)) return;
        var mc = Minecraft.getInstance();
        if (owner != player || mc.player != owner || mc.level != world || held || pending != null) return;
        if (!eligible(mc) || mc.hitResult == null || mc.hitResult.getType() == HitResult.Type.BLOCK) return;
        pending = player.getMainHandItem();
        slot = player.getInventory().selected;
    }

    private void tick(Minecraft mc) {
        var link = mc.getConnection();
        if (link == null || !link.getConnection().isConnected() || mc.player == null || mc.level == null) {
            if (owner != null) clear();
            return;
        }
        if (owner != mc.player || world != mc.level) {
            owner = mc.player;
            world = mc.level;
            pending = null;
            cancelUntil = 0;
            held = mc.options.keyUse.isDown();
        }
        ListeningGuardView.tick(mc);
        var requested = pending;
        pending = null;
        if (!awake(mc)) {
            held |= mc.options.keyUse.isDown() || requested != null;
            if (cancelUntil > owner.tickCount || ListeningGuardView.stance() > 0 && cancelUntil != -1) {
                PacketDistributor.sendToServer(new GuardIntent(world.dimension().location(), GuardIntent.CANCEL));
                cancelUntil = -1;
            }
            return;
        }
        boolean previous = held;
        held = mc.options.keyUse.isDown();
        if (previous || requested == null || requested != owner.getMainHandItem()
                || slot != owner.getInventory().selected || !eligible(mc)) return;

        // At this point the vanilla use packet has already been sent. The server consumes its observation once.
        ListeningGuardView.request(mc);
        PacketDistributor.sendToServer(new GuardIntent(world.dimension().location(), slot));
        cancelUntil = owner.tickCount + ListeningGuard.STANCE_TICKS;
    }
}
