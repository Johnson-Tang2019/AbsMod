package com.abyssredemption.absmod.client;

import com.abyssredemption.absmod.network.FieldTemperPayload;
import com.abyssredemption.absmod.survey.FieldTemper;
import com.abyssredemption.absmod.survey.FieldTemper.Snapshot;
import java.util.Locale;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/** An optional presentation of the current player's server-confirmed field trial. */
public final class FieldTemperHud {
    public static final KeyMapping FOLD = new KeyMapping("key.absmod.field_temper_fold",
            GLFW.GLFW_KEY_UNKNOWN, "key.categories.gameplay");
    private static final int HEIGHT = 25, COMPACT = 14, STALE_TICKS = 60;
    private static ClientPacketListener owner;
    private static ClientLevel world;
    private static LocalPlayer player;
    private static Snapshot current;
    private static long lastSync = Long.MIN_VALUE;
    private static int received;
    private static boolean folded;

    private FieldTemperHud() {}

    public static boolean active() { return current != null; }

    public static void clear() {
        owner = null;
        world = null;
        player = null;
        current = null;
        lastSync = Long.MIN_VALUE;
        folded = false;
    }

    private static boolean sameSession(Minecraft mc) {
        return owner != null && owner == mc.getConnection() && owner.getConnection().isConnected()
                && world == mc.level && player == mc.player && player.isAlive() && !player.isSpectator();
    }

    public static void accept(Minecraft mc, FieldTemperPayload payload) {
        if (!sameSession(mc)) clear();
        var connection = mc.getConnection();
        if (connection == null || !connection.getConnection().isConnected() || mc.level == null || mc.player == null
                || !mc.player.isAlive() || mc.player.isSpectator() || mc.player.getId() != payload.owner()
                || !mc.level.dimension().location().equals(payload.dimension()) || payload.serverTick() < lastSync) return;
        owner = connection;
        player = mc.player;
        world = mc.level;
        lastSync = payload.serverTick();
        received = player.tickCount;
        var snapshot = payload.snapshot();
        current = snapshot != null && valid(snapshot) ? snapshot : null;
    }

    private static boolean valid(Snapshot state) {
        if (state.remainingTicks() < 1 || state.remainingTicks() > FieldTemper.LIMIT_TICKS
                || state.settleTicks() < 0 || state.settleTicks() >= FieldTemper.SETTLE_TICKS) return false;
        return switch (state.phase()) {
            case SEARCH -> state.distance() == -1 && state.role() == null;
            case DEFEAT -> state.distance() >= 0 && state.role() == null;
            case RETURN -> state.distance() >= 0 && state.role() != null;
        };
    }

    public static void tick(Minecraft mc) {
        if (owner != null && !sameSession(mc)) clear();
        // The player clock stops in a paused game. Silence only hides the estimate, never concludes the trial.
        if (current != null && player.tickCount - received > STALE_TICKS) current = null;
        while (FOLD.consumeClick()) {
            if (current != null && mc.screen == null && mc.getOverlay() == null && mc.isWindowActive()
                    && !mc.options.hideGui && !mc.getDebugOverlay().showDebugScreen()
                    && BladeCombatClient.hudEnabled()) folded = !folded;
        }
    }

    private static Component text(String key, Object... values) {
        return Component.translatable("field_temper.absmod.hud." + key, values);
    }

    private static Component title(Snapshot state) {
        if (state.phase() == FieldTemper.Phase.SEARCH)
            return text("search", text("ore." + state.ore().name().toLowerCase(Locale.ROOT)));
        var direction = state.direction() == null ? text("here") : text("direction." + state.direction().getName());
        var distance = state.distance() > 999 ? "999+" : Integer.toString(state.distance());
        var location = state.distance() == 0 ? text("here") : text("location", direction, distance);
        return text(state.phase() == FieldTemper.Phase.DEFEAT ? "defeat" : "return", location);
    }

    private static Component hint(Snapshot state) {
        return switch (state.phase()) {
            case SEARCH -> text("mine");
            case DEFEAT -> {
                if (!state.inRange()) yield text("near", FieldTemper.HUNT_RADIUS, FieldTemper.HUNT_HEIGHT);
                if (!state.holdingWeapon()) yield text("equip");
                yield text("fight", FieldTemper.HUNT_RADIUS, FieldTemper.HUNT_HEIGHT);
            }
            case RETURN -> {
                if (!state.inRange()) yield text("approach", FieldTemper.RETURN_RADIUS);
                if (!state.holdingWeapon()) yield text("restore", ArtFeedback.role(state.role()));
                if (!state.holdingLens()) yield text("lens");
                if (state.settleTicks() > 0) yield text("settle", state.settleTicks(), FieldTemper.SETTLE_TICKS);
                yield text("sneak", FieldTemper.SETTLE_TICKS);
            }
        };
    }

    public static void render(Minecraft mc, GuiGraphics g, int bossLeft, int bossBottom) {
        if (current == null || !sameSession(mc) || !BladeCombatClient.hudEnabled()) return;
        var room = JourneyPinHud.column(mc, g, bossLeft, bossBottom, true);
        if (room == null || room.y() + COMPACT > room.ceiling()) return;
        int x = room.x(), y = room.y(), width = room.width();
        int height = folded || y + HEIGHT > room.ceiling() ? COMPACT : HEIGHT;
        int elapsed = Math.max(0, player.tickCount - received);
        if (elapsed > STALE_TICKS) return;
        int seconds = Math.max(1, (current.remainingTicks() - elapsed + 19) / 20);
        var timer = Component.literal(seconds / 60 + ":" + (seconds % 60 < 10 ? "0" : "") + seconds % 60);
        int timeWidth = mc.font.width(timer);
        TemperingScreen.panel(g, x, y, width, height, 0xF3CCA0BE, 0xEDFFF7FC);
        g.fill(x + 1, y + 3, x + 3, y + height - 3, 0xFFAE6997);
        TemperingScreen.fit(g, mc.font, title(current), x + 7, y + 3, width - timeWidth - 16, 0xFF58314D, false);
        g.drawString(mc.font, timer, x + width - 5 - timeWidth, y + 3, seconds <= 30 ? 0xFFAA2243 : 0xFF76385F, false);
        if (height == HEIGHT)
            TemperingScreen.fit(g, mc.font, hint(current), x + 7, y + 14, width - 12, 0xFF783F64, false);
        if (current.settleTicks() > 0) {
            int fill = (width - 4) * current.settleTicks() / FieldTemper.SETTLE_TICKS;
            g.fill(x + 2, y + height - 2, x + 2 + fill, y + height - 1, 0xFF28957F);
        }
    }
}
