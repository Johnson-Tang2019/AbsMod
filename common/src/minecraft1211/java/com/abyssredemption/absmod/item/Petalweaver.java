package com.abyssredemption.absmod.item;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/** TaCZ identities are GunIds on a shared item. Only these exact IDs can change path or tier. */
public final class Petalweaver {
    public static final ResourceLocation AMMO = id("petal_charge");
    public static final ResourceLocation BENCH = ResourceLocation.fromNamespaceAndPath("tacz", "gun_smith_table");
    private static final Map<ResourceLocation, BlossomWeaponStage> GUNS = new LinkedHashMap<>();
    private static final List<Item> DAY = List.of(Items.COPPER_INGOT, Items.AMETHYST_BLOCK, Items.GOLD_INGOT,
            Items.DIAMOND, Items.BLAZE_ROD, Items.ECHO_SHARD, Items.NETHERITE_INGOT, Items.NETHER_STAR);
    private static final List<Item> DUSK = List.of(Items.OBSIDIAN, Items.MAGMA_CREAM, Items.WITHER_SKELETON_SKULL,
            Items.SCULK_CATALYST, Items.ANCIENT_DEBRIS, Items.NETHERITE_INGOT, Items.NETHER_STAR);
    static {
        for (var route : BladeRoute.values()) {
            for (int i = 1; route.accepts(i); ++i) {
                var stage = new BlossomWeaponStage(route, i);
                GUNS.put(id(stage.itemId("gun")), stage);
            }
        }
    }

    private Petalweaver() {}

    public record Upgrade(ResourceLocation result, Item catalyst, Item material) {}

    public static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("absmod", path);
    }

    public static List<ResourceLocation> all() {
        return List.copyOf(GUNS.keySet());
    }

    public static Optional<BlossomWeaponStage> stage(ResourceLocation gun) {
        return Optional.ofNullable(GUNS.get(gun));
    }

    public static boolean owns(ResourceLocation gun) {
        return GUNS.containsKey(gun);
    }

    public static Optional<Upgrade> upgrade(ResourceLocation gun, boolean convert) {
        var current = GUNS.get(gun);
        if (current == null) return Optional.empty();
        if (convert) {
            if (current.number() != 1 || current.dark()) return Optional.empty();
            return Optional.of(new Upgrade(id("dark_blossom_gun"), Items.ECHO_SHARD, Items.CRYING_OBSIDIAN));
        }
        if (!current.route().accepts(current.number() + 1)) return Optional.empty();
        var next = new BlossomWeaponStage(current.route(), current.number() + 1);
        Item material = (current.dark() ? DUSK : DAY).get(current.number() - 1);
        return Optional.of(new Upgrade(id(next.itemId("gun")), Items.PINK_PETALS, material));
    }
}
