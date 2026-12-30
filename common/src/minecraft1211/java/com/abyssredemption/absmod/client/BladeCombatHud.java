package com.abyssredemption.absmod.client;

import com.abyssredemption.absmod.combat.BladeTiming;
import com.abyssredemption.absmod.item.MeowBladeItem;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;

/** The owner sees combat and mastery in one column, clear of the grip and the vanilla action bar. */
public final class BladeCombatHud {
    static final int TEXT_X = 11;

    private BladeCombatHud() {}

    static int feedbackY(Minecraft minecraft, int height) {
        var chat = minecraft.gui.getChat();
        int chatHeight = (int) Math.ceil(chat.getHeight() * chat.getScale());
        return Math.max(46, Math.min(height / 2 - 24, height - 58 - chatHeight));
    }

    public static void draw(GuiGraphics graphics) {
        var minecraft = Minecraft.getInstance();
        var status = BladeCombatClient.visibleStatus(minecraft);
        if (status.slot() < 0 || minecraft.options.hideGui) return;
        Component text;
        int color;
        int accent;
        float progress;
        if (status.dark()) {
            color = 0xFFE3CAFF;
            accent = 0xFFE4ACFF;
            if (status.windupTicks() > 0) {
                text = Component.translatable("combat.absmod.hud.heavy_preparing");
                progress = 1 - (float) status.windupTicks() / BladeTiming.WINDUP_TICKS;
            } else if (status.cooldownSeconds() > 0) {
                text = Component.translatable("combat.absmod.hud.heavy_cooldown", status.cooldownSeconds());
                progress = 1 - (float) status.cooldownSeconds() / BladeTiming.COOLDOWN_SECONDS;
                accent = 0xFFC9B2E7;
            } else if (BladeCombatClient.heavyProblem() != null) {
                text = Component.translatable(BladeKeys.HEAVY.isUnbound()
                        ? "combat.absmod.hud.heavy_unbound" : "combat.absmod.hud.heavy_conflict");
                color = 0xFFFFCF75;
                progress = 0;
            } else {
                text = Component.translatable("combat.absmod.hud.heavy_ready", BladeKeys.HEAVY.getTranslatedKeyMessage());
                progress = 1;
            }
        } else {
            if (status.comboStacks() <= 0) return;
            var blade = (MeowBladeItem) minecraft.player.getMainHandItem().getItem();
            int maximum = blade.stage().maxComboStacks();
            String label = status.decaying() ? "combo_decaying"
                    : status.comboStacks() >= maximum ? "combo_full" : "combo";
            text = Component.translatable("combat.absmod.hud." + label, status.comboStacks(), maximum);
            progress = (float) status.comboStacks() / Math.max(1, maximum);
            color = status.decaying() ? 0xFFD6BDD0 : 0xFFFFDBEB;
            accent = status.decaying() ? 0xFFD6BDD0 : 0xFFFFA4C9;
        }
        // Both rows keep the same left edge. The upper row never moves when a defeat cue expires.
        int x = TEXT_X, y = feedbackY(minecraft, graphics.guiHeight()) - 20;
        int width = Math.min(graphics.guiWidth() - 2 * x, Math.max(94, minecraft.font.width(text)));
        int fill = Math.round(width * Math.clamp(progress, 0F, 1F));
        graphics.fill(x - 5, y - 4, x + width + 5, y + 12, 0xC4382034);
        graphics.fill(x, y + 10, x + width, y + 11, 0xFF70526C);
        if (fill > 0) graphics.fill(x, y + 10, x + fill, y + 11, accent);
        graphics.drawString(minecraft.font, text, x, y, color, false);
    }
}
