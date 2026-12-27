package com.abyssredemption.absmod.client;

import com.abyssredemption.absmod.combat.BlossomRelay.Role;
import com.abyssredemption.absmod.growth.MasteryCombat;
import com.abyssredemption.absmod.growth.WeaponMastery;
import com.abyssredemption.absmod.growth.WeaponPaths;
import com.abyssredemption.absmod.network.MasteryCue;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.chat.Component;

/** The defeat belongs to the weapon which struck. Recovery belongs to the player across all four roles. */
final class ArtFeedback {
    private static final int DEFEAT_TICKS = 45;
    private static final int READY_TICKS = 30;
    private MasteryCue recent;
    private int notice;
    private long lastSync;
    private int cooldown;
    private int age;
    private int ready;

    void clear() {
        recent = null;
        lastSync = Long.MIN_VALUE;
        cooldown = age = ready = notice = 0;
    }

    void defeat(MasteryCue cue) {
        if (cue.serverTick() < lastSync) return;
        recent = cue;
        notice = DEFEAT_TICKS;
        recover(cue.serverTick(), cue.cooldown());
    }

    void recover(long tick, int ticks) {
        if (tick < lastSync) return;
        if (ticks == 0 && cooldown > 0) ready = READY_TICKS;
        if (ticks > 0) ready = 0;
        lastSync = tick;
        cooldown = Math.clamp(ticks, 0, MasteryCombat.COOLDOWN);
        age = 0;
    }

    void tick() {
        if (recent != null && --notice <= 0) recent = null;
        if (ready > 0) ready--;
        if (age < cooldown) age++;
    }

    private static Component mastery(String key, Object... args) {
        return Component.translatable("mastery.absmod." + key, args);
    }

    static Component role(Role role) {
        return Component.translatable("feedback.absmod.role." + role.name().toLowerCase(Locale.ROOT));
    }

    private static int heldArt(LocalPlayer player) {
        int art = WeaponMastery.read(player.getUseItem()).art();
        if (art == 0) art = WeaponMastery.read(player.getMainHandItem()).art();
        return art != 0 ? art : WeaponMastery.read(player.getOffhandItem()).art();
    }

    void draw(Minecraft mc, GuiGraphics g) {
        boolean timer = BladeCombatClient.hudEnabled() && (cooldown > 0 || ready > 0);
        if (recent == null && !timer) return;
        int held = timer ? heldArt(mc.player) : 0;
        if (recent == null && held == 0) return;
        int elapsed = Math.max(age, Math.clamp(mc.level.getGameTime() - lastSync, 0, cooldown));
        // Wait for the server's final zero instead of announcing readiness early on a slow server.
        int left = cooldown > 0 ? Math.max(1, cooldown - elapsed) : 0;
        int seconds = (left + 19) / 20;
        int accent;
        float progress;
        Component line;
        if (recent != null) {
            int rank = recent.rank();
            int cost = rank < WeaponPaths.MAX_RANK ? WeaponPaths.price(rank + 1).points() : 0;
            var art = mastery("art." + recent.art());
            var result = recent.triggered() ? mastery("activated", art)
                    : cost > 0 && recent.points() >= cost ? mastery("ready_short") : art;
            var hit = mastery("hit", recent.gain(), recent.points(), result);
            line = Component.translatable("feedback.absmod.hit", role(recent.role()), hit);
            if (seconds > 0) line = Component.translatable("feedback.absmod.timed", line, seconds);
            accent = recent.dark() ? 0xEEB0FF : 0xFFC0DC;
            progress = cost == 0 ? 1 : Math.min(1F, recent.points() / (float) cost);
        } else {
            var name = mastery("art." + held);
            line = seconds > 0 ? Component.translatable("feedback.absmod.recovery", name, seconds)
                    : Component.translatable("feedback.absmod.restored", name);
            accent = seconds > 0 ? 0xD3A9F5 : 0x86E5D4;
            progress = 1 - left / (float) MasteryCombat.COOLDOWN;
        }
        int x = BladeCombatHud.TEXT_X, y = BladeCombatHud.feedbackY(mc, g.guiHeight());
        int width = Math.min(g.guiWidth() - 2 * x, Math.max(94, mc.font.width(line)));
        float opacity = recent != null && held == 0 ? Math.min(1F, notice / 8F)
                : recent == null && cooldown == 0 ? Math.min(1F, ready / 8F) : 1;
        int alpha = (int) (255 * opacity) << 24;
        g.fill(x - 5, y - 4, x + width + 5, y + 12, ((int) (180 * opacity) << 24) | 0x382034);
        g.fill(x, y + 10, x + width, y + 11, alpha | 0x6E4968);
        g.fill(x, y + 10, x + Math.round(width * progress), y + 11, alpha | accent);
        g.drawString(mc.font, mc.font.plainSubstrByWidth(line.getString(), width), x, y, alpha | 0xFFF2F7, false);
    }
}
