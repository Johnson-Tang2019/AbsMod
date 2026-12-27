package com.abyssredemption.absmod.commission;

import com.abyssredemption.absmod.growth.MasteryCombat;
import com.abyssredemption.absmod.growth.MineralSteps;
import com.abyssredemption.absmod.growth.ReserveArts;
import com.abyssredemption.absmod.growth.WeaponMastery;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;

/** An owner's next action. This preview never selects an item, spends a charge or starts a transaction. */
final class ReserveHints {
    private ReserveHints() {}

    private static Component note(String key, Object... args) {
        return Component.translatable("pin.absmod.hint.reserve." + key, args);
    }

    static Component hint(ServerPlayer player, String key) {
        int art = switch (key) {
            case "reserve.dawn" -> 1;
            case "reserve.tide" -> 2;
            case "reserve.ember" -> 3;
            default -> 0;
        };
        ItemStack selected = player.getMainHandItem();
        if (!ready(selected, art)) {
            selected = ItemStack.EMPTY;
            for (var stack : player.getInventory().items) {
                if (ready(stack, art)) {
                    selected = stack;
                    break;
                }
            }
            if (selected.isEmpty() && ready(player.getOffhandItem(), art)) selected = player.getOffhandItem();
        }
        if (selected.isEmpty()) {
            if (art != 0 && ReserveArts.available(player.getInventory(), art) == 0) return note("ore." + art);
            return note(JourneyHints.has(player, JourneyHints.item("resonance_heart")) ? "fit" : "heart");
        }

        var slot = ReserveArts.read(selected);
        int primary = WeaponMastery.read(selected).art();
        if (key.equals("reserve.fit")) return note("new");
        if (key.equals("reserve.refill") && slot.uses() <= ReserveArts.CAPACITY - ReserveArts.BATCH
                && slot.art() != primary) {
            if (ReserveArts.available(player.getInventory(), slot.art()) == 0) return note("ore." + slot.art());
            return note("refill");
        }
        if (selected != player.getMainHandItem()) return note("hold");
        if (slot.art() == primary) return note("switch");
        int ticks = MasteryCombat.cooldownTicks(player);
        return ticks > 0 ? note("wait", (ticks + 19) / 20) : note("prepare." + primary);
    }

    private static boolean ready(ItemStack stack, int art) {
        var slot = ReserveArts.read(stack);
        return slot.present() && (art == 0 || slot.art() == art)
                && MineralSteps.holdsWeapon(stack) && WeaponMastery.read(stack).rank() >= ReserveArts.MIN_RANK;
    }
}
