package com.abyssredemption.absmod.commission;

import static com.abyssredemption.absmod.commission.JourneyHints.has;
import static com.abyssredemption.absmod.commission.JourneyHints.item;
import static com.abyssredemption.absmod.commission.JourneyHints.text;

import com.abyssredemption.absmod.entity.BladeSpiritEntity;
import com.abyssredemption.absmod.item.MeowBladeItem;
import com.abyssredemption.absmod.landmark.Landmark;
import com.abyssredemption.absmod.spirit.TeaKeepsakes;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;

/** No journal reconciliation or soul recovery from a passive display. Gameplay still validates every interaction. */
final class CompanionHints {
    private CompanionHints() {}

    private static ItemStack bell(ServerPlayer player) {
        var bell = item("bond_bell");
        if (player.getMainHandItem().is(bell)) return player.getMainHandItem();
        if (player.getOffhandItem().is(bell)) return player.getOffhandItem();
        for (var stack : player.getInventory().items) if (stack.is(bell)) return stack;
        return ItemStack.EMPTY;
    }

    static Component tea(ServerPlayer player, boolean game) {
        var chosen = bell(player);
        if (chosen.isEmpty()) return text("tea.bell");
        var data = chosen.getOrDefault(DataComponents.CUSTOM_DATA, CustomData.EMPTY).copyTag();
        // UUID lookup sees only the current level's loaded entity map. Do not call active(), which can recover saves.
        if (!data.hasUUID("absmod_tea_spirit")
                || !(player.serverLevel().getEntity(data.getUUID("absmod_tea_spirit")) instanceof BladeSpiritEntity spirit)
                || !spirit.isAlive() || spirit.soulId() == null || !player.getUUID().equals(spirit.ownerId())) {
            return text(player.getMainHandItem().getItem() instanceof MeowBladeItem ? "tea.summon" : "tea.choose");
        }
        if (game) {
            int seconds = spirit.tea.secondsLeft(player);
            return seconds > 0 ? text("tea.game", seconds) : text("tea.serve");
        }
        var history = TeaKeepsakes.read(player, spirit.soulId());
        if (history != null) {
            for (var flavor : TeaKeepsakes.FLAVORS) {
                if (!history.tasted().contains(flavor))
                    return text("tea." + flavor.itemId(), history.tasted().size());
            }
        }
        return text("tea.notes");
    }

    static Component outing(ServerPlayer player, boolean album) {
        if (player.level().dimension() != Level.OVERWORLD) return text("travel.overworld");
        var rows = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getCompound("absmod:cat_outings");
        // Never aggregate unrelated cats. Large kennels can be inspected individually using the existing bell.
        if (rows.size() > 64) return text("cat.bell");
        int best = 0;
        boolean waiting = false;
        var sites = Landmark.values();
        for (String id : rows.getAllKeys()) {
            var row = rows.getCompound(id);
            var printed = row.getCompound("album");
            var pending = row.getCompound("pending");
            int cards = 0;
            boolean fresh = false;
            for (var site : sites) {
                String key = site.getSerializedName();
                if (printed.contains(key, Tag.TAG_LONG)) cards++;
                else if (pending.contains(key, Tag.TAG_LONG)) fresh = true;
            }
            if (cards > best || cards == best && fresh) {
                best = cards;
                waiting = fresh;
            }
        }
        if (waiting) return text("cat.rest");
        if (best == sites.length) return text("cat.bell");
        if (!has(player, item("gentle_brush"))) return text("cat.brush");
        return album ? text("cat.same", best) : text("cat.first");
    }
}
