package com.abyssredemption.absmod.commission;

import java.util.List;
import java.util.Locale;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;

/** Compact orders for three independent routes. Preserve ordering within a route across upgrades. */
public record Commission(String name, List<Bundle> supplies, int target, Bundle left, Bundle right) {
    public enum Route {
        KITCHEN, WORKSHOP, HUNT;
        public String key() { return name().toLowerCase(Locale.ROOT); }
    }

    public record Bundle(ResourceLocation key, int amount) {
        public Bundle {
            if (amount < 1 || amount > 64) throw new IllegalArgumentException("Invalid bundle size");
        }
        public ItemStack stack() {
            var stack = BuiltInRegistries.ITEM.getOptional(key).orElseThrow().getDefaultInstance();
            stack.setCount(amount);
            return stack;
        }
    }

    private static Bundle bundle(String name, int amount) {
        return new Bundle(ResourceLocation.parse(name), amount);
    }

    private static Commission delivery(String key, String first, int a, String second, int b,
                                       String left, int c, String right, int d) {
        return new Commission(key, List.of(bundle(first, a), bundle(second, b)), 0,
                bundle(left, c), bundle(right, d));
    }

    private static Commission hunt(String key, int points, String left, int a, String right, int b) {
        return new Commission(key, List.of(), points, bundle(left, a), bundle(right, b));
    }

    private static final List<Commission> KITCHEN = List.of(
            delivery("picnic", "absmod:dew_cherries", 3, "bread", 2,
                    "amethyst_shard", 4, "pink_petals", 6),
            delivery("tea", "absmod:blossom_tea", 2, "cookie", 4,
                    "absmod:cherry_crystal", 1, "golden_carrot", 4),
            delivery("supper", "absmod:blossom_dumplings", 3, "baked_potato", 4,
                    "gold_ingot", 2, "absmod:cherry_crystal", 1),
            delivery("juice", "absmod:dew_cherry_cordial", 2, "glow_berries", 4,
                    "amethyst_block", 2, "slime_ball", 4),
            delivery("dessert", "absmod:cherry_tart", 2, "sweet_berries", 4,
                    "absmod:rose_gold_ingot", 1, "experience_bottle", 3),
            delivery("breakfast", "absmod:dew_cherries", 5, "cooked_cod", 3,
                    "absmod:cherry_crystal", 1, "honeycomb", 4));

    private static final List<Commission> WORKSHOP = List.of(
            delivery("timber", "cherry_planks", 16, "charcoal", 4,
                    "iron_ingot", 3, "amethyst_shard", 4),
            delivery("garden", "absmod:fragrant_cherry_blossom", 3, "flower_pot", 2,
                    "absmod:cherry_crystal", 1, "bone_meal", 12),
            delivery("scent", "absmod:incense_base", 3, "glass_bottle", 3,
                    "gold_ingot", 2, "slime_ball", 4),
            delivery("lighting", "lantern", 2, "cherry_fence", 6,
                    "amethyst_block", 2, "glowstone_dust", 8),
            delivery("greenhouse", "cherry_sapling", 3, "glass", 12,
                    "absmod:cherry_crystal", 1, "experience_bottle", 2),
            delivery("repair", "copper_ingot", 6, "iron_ingot", 3,
                    "absmod:rose_gold_ingot", 1, "gold_ingot", 2));

    private static final List<Commission> HUNT = List.of(
            hunt("patrol", 4, "absmod:cherry_crystal", 1, "golden_carrot", 4),
            hunt("watch", 6, "absmod:rose_gold_ingot", 1, "arrow", 32),
            hunt("night", 8, "absmod:cherry_crystal", 2, "ender_pearl", 2),
            hunt("scout", 5, "amethyst_block", 2, "experience_bottle", 3),
            hunt("escort", 7, "absmod:rose_gold_ingot", 1, "gold_ingot", 3),
            hunt("vanguard", 10, "absmod:cherry_crystal", 2, "experience_bottle", 6));

    private static final List<List<Commission>> ROTATIONS = List.of(KITCHEN, WORKSHOP, HUNT);

    public static int index(Route route, int finished) {
        return Math.floorMod(finished, ROTATIONS.get(route.ordinal()).size());
    }

    public static Commission at(Route route, int index) {
        return ROTATIONS.get(route.ordinal()).get(index);
    }

    public Bundle reward(boolean second) { return second ? right : left; }
}
