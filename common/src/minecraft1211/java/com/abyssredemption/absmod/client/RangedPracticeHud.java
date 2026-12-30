package com.abyssredemption.absmod.client;

import com.abyssredemption.absmod.combat.RangedPractice;
import com.abyssredemption.absmod.item.BlossomBowItem;
import com.abyssredemption.absmod.item.BlossomStaffItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.multiplayer.ClientPacketListener;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

/** Personal feedback only. Hold a matching weapon to see an already confirmed practice window. */
public final class RangedPracticeHud {
    private static final int INK = 0xFFFFF8FC, HINT = 0xFFFAD2E7, HIT = 0xFF9FF3E4;
    private static ClientPacketListener connection;
    private static ClientLevel level;
    private static LocalPlayer player;
    private static RangedPractice.Snapshot sample;
    private static long received;

    private RangedPracticeHud() {}

    public static void clear() {
        sample = null;
        connection = null;
        level = null;
        player = null;
        received = 0;
    }

    public static void accept(Minecraft mc, int role, int amount, int ticks, int mask, int extraTicks) {
        var owner = mc.getConnection();
        boolean bow = role == RangedPractice.BOW;
        if (owner == null || !owner.getConnection().isConnected() || mc.player == null || mc.level == null
                || !mc.player.isAlive() || mc.player.isSpectator()
                || !bow && role != RangedPractice.STAFF || mask < 0 || mask > (bow ? 7 : 15)
                || bow && (amount < 0 || amount > 85_000_000)
                || !bow && (mask & 8) != 0 && (mask & 4) == 0
                || !bow && (amount < -850_000_000 || amount > 850_000_000 || (mask & 3) == 3)
                || ticks < 0 || ticks > (bow ? RangedPractice.ARCHERY_TICKS : RangedPractice.SIDE_TICKS)
                || extraTicks < 0 || extraTicks > (bow ? RangedPractice.APPROACH_TICKS : RangedPractice.RETURN_TICKS)) {
            clear();
            return;
        }
        connection = owner;
        level = mc.level;
        player = mc.player;
        sample = new RangedPractice.Snapshot(role, amount, ticks, mask, extraTicks);
        received = level.getGameTime();
    }

    private static boolean current(Minecraft mc) {
        if (sample == null || mc.getConnection() != connection || !connection.getConnection().isConnected()
                || level != mc.level || player != mc.player || !player.isAlive() || player.isSpectator()) return false;
        long age = level.getGameTime() - received;
        // Regular updates arrive every five ticks. The brief final result can legitimately stay unchanged.
        return age >= 0 && age <= 45;
    }

    public static void tick(Minecraft mc) {
        if (sample != null && !current(mc)) clear();
    }

    private static boolean matches(ItemStack item) {
        return sample.role() == RangedPractice.BOW ? item.getItem() instanceof BlossomBowItem
                : item.getItem() instanceof BlossomStaffItem;
    }

    private static Component text(String key, Object... args) {
        return Component.translatable("hud.absmod.ranged." + key, args);
    }

    private static int remain(int ticks) {
        return (Math.clamp(ticks - (level.getGameTime() - received), 0, ticks) + 19) / 20;
    }

    public static void render(Minecraft mc, GuiGraphics gui) {
        if (!current(mc) || !BladeCombatClient.hudEnabled() || mc.options.hideGui || DuelHintHud.active(mc)
                || mc.screen != null || mc.getOverlay() != null || mc.getDebugOverlay().showDebugScreen()
                || mc.getCameraEntity() != player || player.isSleeping() || player.isPassenger()
                || !matches(player.getMainHandItem()) && !matches(player.getOffhandItem())) return;

        // Above Mineral Steps, outside the heart, hunger, offhand and crosshair lanes.
        int width = Math.min(100, gui.guiWidth() / 2 - 100);
        int x = gui.guiWidth() - width - 4;
        int y = gui.guiHeight() - 63;
        // Vanilla chat draws over this corner when the GUI is scaled up. Reserve its entire closed height.
        var chat = mc.gui.getChat();
        if (x < chat.getWidth() + 12) {
            int top = gui.guiHeight() - 40 - (int) Math.ceil(chat.getHeight() * chat.getScale());
            y = Math.min(y, top - 35);
        }
        if (width < 56 || y < 32) return;
        boolean bow = sample.role() == RangedPractice.BOW;
        int mask = sample.mask();
        int amount = sample.amount();
        int duration = remain(sample.ticks()), extra = remain(sample.extraTicks());
        boolean reverse = !bow && (mask & 8) != 0;
        boolean result = bow ? mask == 7 : (mask & 4) != 0;
        TemperingScreen.panel(gui, x, y, width, 31, result ? HIT : HINT, 0xE63B223A);
        String tip;
        Component caption;
        int slots;
        if (bow) {
            slots = 3;
            caption = text("distance", amount);
            tip = extra > 0 ? "approach" : result ? "poem" : "range";
        } else {
            slots = 2;
            int distance = Math.abs(amount);
            String blocks = distance / 10 + "." + distance % 10;
            caption = text(amount == 0 ? "start" : amount < 0 ? "left" : "right", blocks);
            tip = reverse ? "reverse" : extra > 0 ? (mask & 1) != 0 ? "to_right" : "to_left" : "sides";
        }
        int timer = duration > 0 ? mc.font.width(duration + "s") + 3 : 0;
        TemperingScreen.fit(gui, mc.font, caption, x + 4, y + 3, width - 8 - timer, INK, false);
        if (duration > 0) gui.drawString(mc.font, duration + "s", x + width - timer - 1, y + 3, HINT, false);
        for (int index = 0; index < slots; index++) {
            int start = x + 3 + (width - 5) * index / slots;
            int end = x + 1 + (width - 5) * (index + 1) / slots;
            boolean active = reverse || (mask & (1 << index)) != 0;
            boolean claim = !bow && duration > 0 && (index == 0 ? -amount : amount) >= RangedPractice.FOLD_DISTANCE * 10;
            gui.fill(start, y + 14, end, y + 17, claim ? 0xFFFFDA87 : active ? HIT : 0xFF865E7C);
        }
        TemperingScreen.fit(gui, mc.font, text(tip, extra), x + 3, y + 19, width - 6, result ? HIT : HINT, true);
    }
}
