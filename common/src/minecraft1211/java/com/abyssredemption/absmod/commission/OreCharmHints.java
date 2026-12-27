package com.abyssredemption.absmod.commission;

import com.abyssredemption.absmod.enchantment.OreCharms;
import com.abyssredemption.absmod.item.Petalweaver;
import com.abyssredemption.absmod.survey.Geology;
import com.abyssredemption.absmod.survey.GeologyNotes.Family;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;

import static com.abyssredemption.absmod.commission.JourneyHints.has;
import static com.abyssredemption.absmod.commission.JourneyHints.item;
import static com.abyssredemption.absmod.commission.JourneyHints.text;

/** A short personal equipment check. Never scan terrain, disclose a hidden vein or change a recipe. */
final class OreCharmHints {
    private OreCharmHints() {}

    static Component hint(ServerPlayer player, String key) {
        String next = next(player, key);
        return text("ore_charms." + next);
    }

    private static String next(ServerPlayer p, String key) {
        if (key.equals("ore_charms.bind")) {
            if (!has(p, item("dawn_opal"))) return "opal";
            if (!has(p, Items.BOOK)) return "book";
            if (has(p, Items.COPPER_INGOT) && has(p, Items.AMETHYST_SHARD)) return "echo_book";
            if (has(p, Items.IRON_INGOT) && has(p, Items.STRING)) return "gather_book";
            return "materials";
        }
        Family family = Geology.family(p.level());
        if (family == null) return "world";
        var pick = p.getMainHandItem();
        var chest = p.getItemBySlot(EquipmentSlot.CHEST);
        boolean trace = OreCharms.traceLevel(p, pick) > 0;
        boolean gather = OreCharms.gatherLevel(p) > 0;
        boolean bloom = key.equals("ore_charms.bloom");
        boolean rosePick = bloom && trace && OreCharms.patterned(pick);
        boolean roseChest = bloom && gather && OreCharms.patterned(chest);
        if (bloom && !rosePick && !roseChest) return "rose";
        boolean needTrace = key.equals("ore_charms.trace") || key.equals("ore_charms.duet") || rosePick && !roseChest;
        boolean needGather = key.equals("ore_charms.gather") || key.equals("ore_charms.silk")
                || key.equals("ore_charms.duet") || roseChest;
        if (needTrace && !trace) {
            return p.getInventory().items.stream().anyMatch(s -> OreCharms.traceLevel(p, s) > 0)
                    ? "hold" : "anvil_pick";
        }
        if (needGather && !gather) return "wear";
        String ore = switch (family) {
            case OPAL -> "dawn_opal_ore";
            case SILVER -> "ember_silver_ore";
            case TIDE -> "star_tide_ore";
        };
        var state = BuiltInRegistries.BLOCK.get(Petalweaver.id(ore)).defaultBlockState();
        if (!pick.is(ItemTags.PICKAXES) || !pick.isCorrectToolForDrops(state))
            return family == Family.TIDE ? "diamond" : "iron";
        if (key.equals("ore_charms.silk") && p.registryAccess().registryOrThrow(Registries.ENCHANTMENT)
                .getHolder(Enchantments.SILK_TOUCH).filter(h -> pick.getEnchantmentLevel(h) > 0).isEmpty()) return "silk";
        if (needGather && (!p.onGround() || p.isInWater() || p.isInLava() || p.isPassenger())) return "stand";
        if (needTrace && needGather) return "duet";
        if (needTrace) return OreCharms.traceLevel(p, pick) == 2 ? "expose_six" : "expose_four";
        return OreCharms.gatherLevel(p) == 2 ? "near_six" : "near_four";
    }
}
