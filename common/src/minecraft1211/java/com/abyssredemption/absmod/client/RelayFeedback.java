package com.abyssredemption.absmod.client;

import com.abyssredemption.absmod.combat.BlossomRelay;
import com.abyssredemption.absmod.combat.BossPressure;
import com.abyssredemption.absmod.growth.WeaponPaths;
import com.abyssredemption.absmod.network.RelayCue;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;

/** This is a hint for the current aim, never a targeting or damage request. */
final class RelayFeedback {
    private RelayCue cue;
    private int age;

    void clear() { cue = null; }

    void accept(RelayCue next) {
        if (cue != null && next.serverTick() < cue.serverTick()) return;
        cue = next;
        age = 0;
    }

    void tick(Minecraft mc) {
        if (cue == null) return;
        age++;
        if (remaining(mc) == 0 || !mc.player.isAlive() || mc.player.isSpectator()) clear();
    }

    private int remaining(Minecraft mc) {
        // The server allows a second role on the last tick of WINDOW, but not on the next tick.
        int duration = cue.recovering() ? BlossomRelay.RECOVERY : BlossomRelay.WINDOW + 1;
        int elapsed = Math.max(age, Math.clamp(mc.level.getGameTime() - cue.serverTick(), 0, duration));
        return Math.max(0, duration - elapsed);
    }

    private boolean onTarget(Minecraft mc) {
        var entity = mc.level.getEntity(cue.target());
        if (!(entity instanceof LivingEntity enemy) || !enemy.isAlive() || !enemy.getUUID().equals(cue.targetId())
                || enemy.isInvisibleTo(mc.player) || !mc.player.hasLineOfSight(enemy)) return false;
        if (mc.crosshairPickEntity != null) return BossPressure.ownerOfHit(mc.crosshairPickEntity) == enemy;
        // Vanilla's melee target stops at interaction range. Check only the server-marked entity for ranged use.
        var eye = mc.player.getEyePosition();
        var box = enemy.getBoundingBox().inflate(.1);
        var end = eye.add(mc.player.getLookAngle().scale(eye.distanceTo(box.getCenter()) + box.getSize() + 1));
        return box.contains(eye) || box.clip(eye, end).isPresent();
    }

    void draw(Minecraft mc, GuiGraphics g) {
        if (cue == null || !BladeCombatClient.hudEnabled() || mc.getCameraEntity() != mc.player) return;
        int left = remaining(mc);
        if (left <= 0 || !cue.recovering() && !onTarget(mc)) return;
        var active = WeaponPaths.identify(mc.player.getUseItem());
        if (active == null) active = WeaponPaths.identify(mc.player.getMainHandItem());
        if (active == null) active = WeaponPaths.identify(mc.player.getOffhandItem());
        if (active == null) return;
        boolean switchRole = active.role() == cue.role();
        String key = cue.recovering() ? "relay_wait" : switchRole ? "window" : active.role().name().toLowerCase(Locale.ROOT);
        int total = cue.recovering() ? BlossomRelay.RECOVERY : BlossomRelay.WINDOW;
        left = Math.min(total, left);
        var hint = Component.translatable("feedback.absmod.relay_timer",
                Component.translatable("feedback.absmod." + key), (left + 19) / 20);
        int width = Math.max(86, mc.font.width(hint));
        int x = (g.guiWidth() - width) / 2;
        int y = g.guiHeight() / 2 + 19;
        int color = cue.recovering() ? 0xFFD6B6FA : switchRole ? 0xFFFFBED1 : 0xFF8FE8DC;
        g.fill(x - 4, y - 3, x + width + 4, y + 12, 0xBD382034);
        g.fill(x, y + 9, x + width, y + 10, 0xFF654860);
        int fill = Math.round(width * (cue.recovering() ? 1 - left / (float) total : left / (float) total));
        g.fill(x, y + 9, x + fill, y + 10, color);
        g.drawString(mc.font, hint, (g.guiWidth() - mc.font.width(hint)) / 2, y, 0xFFFFF3F8, false);
    }
}
