package com.abyssredemption.absmod.client;

import com.abyssredemption.absmod.network.DuelHintPayload;
import com.abyssredemption.absmod.network.DuelHintPayload.Cue;
import java.lang.ref.WeakReference;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.Connection;
import net.minecraft.network.chat.Component;

/** Replace the weapon relay suggestion only while the original hand is needed for a solo technique. */
public final class DuelHintHud {
    private static WeakReference<LocalPlayer> recipient = new WeakReference<>(null);
    private static Cue cue = Cue.OFF;
    private static int received;

    private DuelHintHud() {}

    public static void accept(DuelHintPayload payload, Connection connection) {
        var mc = Minecraft.getInstance();
        if (mc.getConnection() == null || mc.getConnection().getConnection() != connection
                || !connection.isConnected() || mc.player == null || mc.player.getId() != payload.owner()
                || mc.level == null || !mc.level.dimension().location().equals(payload.dimension())) return;
        recipient = new WeakReference<>(mc.player);
        received = mc.player.tickCount;
        cue = payload.cue();
    }

    static void clear() {
        recipient.clear();
        cue = Cue.OFF;
    }

    /** Other combat tips yield to this instruction without stopping their own timers. */
    static boolean active(Minecraft mc) {
        if (cue == Cue.OFF || mc.player == null) return false;
        int elapsed = mc.player.tickCount - received;
        if (recipient.get() != mc.player || elapsed < 0 || elapsed > 45) {
            clear();
            return false;
        }
        return BladeCombatClient.hudEnabled() && mc.getCameraEntity() == mc.player
                && !mc.getDebugOverlay().showDebugScreen();
    }

    static boolean draw(Minecraft mc, GuiGraphics g) {
        if (!active(mc)) return false;
        var label = Component.translatable(cue.key());
        int width = Math.min(g.guiWidth() - 20, mc.font.width(label) + 14);
        int x = (g.guiWidth() - width) / 2;
        int y = g.guiHeight() / 2 + 16;
        int edge = switch (cue) {
            case SECURED, FOX_FIRE, HART_STRIKE, HARE_FIRE, WING_AIM -> 0xFF99E9D8;
            case FOX_WAIT, FOX_LOADING, WING_HOLD -> 0xFFE4C3F9;
            default -> 0xFFFFB2C8;
        };
        TemperingScreen.panel(g, x, y, width, 15, edge, 0xFF36243B);
        TemperingScreen.fit(g, mc.font, label, x + 5, y + 3, width - 10, 0xFFFFF5F9, true);
        return true;
    }
}
