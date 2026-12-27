package com.abyssredemption.absmod.client;

import com.abyssredemption.absmod.growth.ReserveArts;
import com.abyssredemption.absmod.growth.TemperingMenu;
import com.abyssredemption.absmod.growth.WeaponMastery;
import java.util.Locale;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;

/** Reserve choices share the workshop's original three art controls and selected-slot revision. */
final class ReservePage {
    private static final int INK = 0xFF552039, PLUM = 0xFF873A62, RIM = 0xFFE5AEC4;
    private static final int OK = 0xFF20665B, NEED = 0xFFA32F46;
    private ReservePage() {}

    static Component text(String key, Object... args) {
        return Component.translatable("reserve.absmod." + key, args);
    }

    static int preferred(ItemStack weapon) {
        var saved = ReserveArts.read(weapon);
        if (saved.present()) return saved.art();
        return WeaponMastery.read(weapon).art() == 1 ? 2 : 1;
    }

    private static Component art(int id) {
        return Component.translatable("mastery.absmod.art." + id);
    }

    static ItemStack draw(GuiGraphics g, Font font, TemperingMenu menu, int choice, Inventory bag) {
        var weapon = menu.weapon();
        var slot = ReserveArts.read(weapon);
        int primary = WeaponMastery.read(weapon).art();
        boolean dormant = slot.present() && slot.art() == primary;
        var current = !slot.valid() ? text("unreadable")
                : slot.present() ? text(dormant ? "dormant" : "loaded", art(slot.art()), slot.uses(), ReserveArts.CAPACITY)
                : text("empty");
        if (menu.done()) {
            if (!slot.present()) return ItemStack.EMPTY;
            var icon = ReserveArts.material(slot.art()).getDefaultInstance();
            g.renderItem(icon, 140, 95);
            center(g, font, text("done", art(slot.art())), 118, OK);
            center(g, font, current, 134, INK);
            center(g, font, text("rule"), 150, PLUM);
            center(g, font, text("shared"), 165, PLUM);
            return ItemStack.EMPTY;
        }
        var status = menu.reserveCheck(choice);
        var icon = ReserveArts.material(choice).getDefaultInstance();
        int count = ReserveArts.available(bag, choice);
        center(g, font, current, 116, !slot.valid() || dormant ? NEED : INK);
        TemperingScreen.panel(g, 15, 128, 266, 22, RIM, 0xFFFFF2F7);
        g.renderItem(icon, 18, 131);
        TemperingScreen.fit(g, font, text("price", icon.getHoverName()), 38, 135, 155, INK, false);
        TemperingScreen.fit(g, font, text("bag", count), 195, 135, 83, count > 0 ? OK : NEED, true);
        var detail = status == ReserveArts.State.READY
                ? text("state.ready", slot.uses(), slot.uses() + ReserveArts.BATCH)
                : text(dormant && (status == ReserveArts.State.PRIMARY || status == ReserveArts.State.OCCUPIED)
                        ? "switch_primary" : "state." + status.name().toLowerCase(Locale.ROOT));
        center(g, font, detail, 154, status == ReserveArts.State.READY ? OK : NEED);
        center(g, font, text("rule"), 168, PLUM);
        TemperingScreen.fit(g, font, text("batch", ReserveArts.BATCH), 88, 195, 96, PLUM, true);
        return icon;
    }

    private static void center(GuiGraphics g, Font font, Component text, int y, int color) {
        TemperingScreen.fit(g, font, text, 16, y, 264, color, true);
    }
}
