package com.abyssredemption.absmod.client;

import com.abyssredemption.absmod.combat.BlossomRelay.Role;
import com.abyssredemption.absmod.growth.WeaponPaths;
import com.abyssredemption.absmod.item.BladeRoute;
import com.abyssredemption.absmod.spirit.ResonanceMenu;
import java.util.LinkedHashSet;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/** Page numbers refer only to the ordinary handbook. Never open a journal or trigger an offhand action. */
final class MaterialPages {
    private MaterialPages() {}

    static List<Integer> forItem(Item item, @Nullable WeaponPaths.Path source, boolean convert, int target) {
        // A dedicated field route takes priority over pages that merely list this ingredient.
        if (item == Items.ECHO_SHARD) return List.of(151, 119, 120, 109);
        if (item == Items.AMETHYST_SHARD || item == Items.AMETHYST_BLOCK) return List.of(233, 235, 236, 238);
        String id = BuiltInRegistries.ITEM.getKey(item).toString();
        if (id.equals("absmod:cherry_crystal")) return List.of(234, 235, 237, 77);
        if (id.equals("absmod:rose_gold_ingot")) return List.of(78, 45, 109, 151);
        if (source == null) return List.of(109, 108, 110);
        if (source.role() != Role.BLADE) {
            boolean dark = convert || source.route() == BladeRoute.DARK;
            var pages = new LinkedHashSet<Integer>();
            if (source.role() == Role.GUN) pages.add(dark ? 93 : 92);
            pages.add(dark ? 66 : 65);
            if (item == Items.CRYING_OBSIDIAN || item == Items.MAGMA_CREAM) pages.add(151);
            pages.add(117);
            pages.add(159);
            return pages.stream().limit(4).toList();
        }

        // A cumulative blade bill may need the same material at more than one tier.
        var pages = new LinkedHashSet<Integer>();
        for (int tier = source.stage() + 1; tier <= target; ++tier) {
            if (ResonanceMenu.costs(source.route(), tier).stream().noneMatch(cost -> cost.item() == item)) continue;
            if (source.route() == BladeRoute.DARK) pages.add(tier <= 4 ? 7 : 8);
            else pages.add(tier <= 4 ? 4 : tier <= 6 ? 5 : 6);
        }
        pages.add(3);
        pages.add(117);
        pages.add(159);
        return pages.stream().limit(4).toList();
    }
}
