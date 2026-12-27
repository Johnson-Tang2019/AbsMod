package com.abyssredemption.absmod.client;

import com.abyssredemption.absmod.commission.JourneyLog;
import com.abyssredemption.absmod.network.JourneyPinPayload;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** A private, server-selected reminder. A world change may keep the same play connection. */
public final class JourneyPinHud {
    private static final int X = 6, TOP = 5, HEIGHT = 27, MAX_WIDTH = 198;
    private static ClientPacketListener owner;
    private static JourneyPinPayload current;
    private static ItemStack icon = ItemStack.EMPTY;
    private static Component title, reference, fallback;

    private JourneyPinHud() {}

    public static void accept(Minecraft mc, JourneyPinPayload payload) {
        var connection = mc.getConnection();
        if (connection == null || payload == null) {
            clear();
            return;
        }
        // Only the exact supply sentinel bypasses the page table. A regular clear still uses (-1, -1).
        int page = payload.page(), row = payload.row();
        boolean supplies = page == -2 && row == -1;
        if (!supplies && (page < 0 || row < 0 || page >= JourneyLog.PAGES.size()
                || row >= JourneyLog.PAGES.get(page).size())) {
            clear();
            return;
        }
        if (owner != connection || current == null || current.page() != page || current.row() != row) {
            if (supplies) {
                icon = Items.AMETHYST_SHARD.getDefaultInstance();
                title = Component.translatable("supply.absmod.hud.title");
                fallback = Component.translatable("supply.absmod.hud.fallback");
                reference = Component.translatable("supply.absmod.hud.tag");
            } else {
                var entry = JourneyLog.PAGES.get(page).get(row);
                icon = entry.picture();
                title = Component.translatable("journey.absmod." + entry.key() + ".name");
                fallback = Component.translatable("journey.absmod." + entry.key() + ".action");
                reference = Component.translatable("journey.absmod.pin.page", entry.page());
            }
        }
        owner = connection;
        current = payload;
    }

    public static void clear() {
        owner = null;
        current = null;
        icon = ItemStack.EMPTY;
        title = reference = fallback = null;
    }

    public static boolean active() {
        return current != null;
    }

    public static void tick(Minecraft mc) {
        if (owner == null) return;
        var connection = mc.getConnection();
        if ((connection != null && connection != owner) || !owner.getConnection().isConnected()) clear();
    }

    record Column(int x, int y, int width, int ceiling) {}

    /** Both optional reminders reserve the same space for boss bars, combat, chat and the toast lane. */
    static Column column(Minecraft mc, GuiGraphics g, int bossLeft, int bossBottom, boolean belowPin) {
        if (mc.player == null || mc.level == null || mc.screen != null || mc.getOverlay() != null
                || mc.options.hideGui || mc.getDebugOverlay().showDebugScreen()
                || !mc.player.isAlive() || mc.player.isSpectator() || mc.player.isSleeping()) return null;

        int width = Math.min(MAX_WIDTH, g.guiWidth() - X - 168);
        int y = TOP;
        if (bossBottom > 0 && bossLeft < X + width + 4) {
            int room = bossLeft - X - 4;
            if (room >= 140) width = room;
            else y = bossBottom + 4;
        }
        var chat = mc.gui.getChat();
        int chatTop = g.guiHeight() - 40 - (int) Math.ceil(chat.getHeight() * chat.getScale());
        int ceiling = Math.min(BladeCombatHud.feedbackY(mc, g.guiHeight()) - 26, chatTop - 4);
        if (belowPin && current != null && owner == mc.getConnection()) y += HEIGHT + 3;
        return width < 128 ? null : new Column(X, y, width, ceiling);
    }

    public static void render(Minecraft mc, GuiGraphics g, int bossLeft, int bossBottom) {
        if (current == null || owner != mc.getConnection()) return;
        var room = column(mc, g, bossLeft, bossBottom, false);
        if (room == null || room.y() + HEIGHT > room.ceiling()) return;
        int width = room.width(), y = room.y();

        TemperingScreen.panel(g, X, y, width, HEIGHT, 0xF4DE90B1, 0xEAFFF6F9);
        g.fill(X + 1, y + 3, X + 3, y + HEIGHT - 3, 0xFFE681AB);
        // Keep both text lines clear of the icon, including the tall lantern and the three-digit page label.
        g.renderItem(icon, X + 6, y + (HEIGHT - 16) / 2);
        int left = X + 26;
        int space = width - 31;
        int natural = Math.min(40, mc.font.width(reference));
        int number = Math.clamp(space - mc.font.width(title) - 4, (int) Math.ceil(natural * .8), natural);
        TemperingScreen.fit(g, mc.font, title, left, y + 4, space - number - 4, 0xFF621D41, false);
        TemperingScreen.fit(g, mc.font, reference, left + space - number, y + 4, number, 0xFF924463, false);
        var hint = current.hint();
        if (hint == null || hint.getString().isBlank()) hint = fallback;
        TemperingScreen.fit(g, mc.font, hint, left, y + 15, space, 0xFF773452, false);
    }
}
