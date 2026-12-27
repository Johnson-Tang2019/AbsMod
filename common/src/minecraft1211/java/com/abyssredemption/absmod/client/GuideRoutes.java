package com.abyssredemption.absmod.client;

import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** Reading shortcuts for the ordinary field guide. These are neither unlocks nor personalized recommendations. */
public final class GuideRoutes {
    private static final String PREFIX = "guide.absmod.routes.";
    private static final List<Route> ROUTES = List.of(
            route("start", "absmod:field_guide",
                    step("guide", 1, "absmod:field_guide"),
                    step("materials", 2, "minecraft:amethyst_shard"),
                    step("crystal", 77, "absmod:cherry_crystal"),
                    step("orders", 113, "minecraft:paper"),
                    step("estimate", 117, "absmod:resonance_heart"),
                    step("list", 159, "minecraft:amethyst_shard")),
            route("blade", "absmod:meow_blade",
                    step("forge", 2, "absmod:meow_blade"),
                    step("drill", 141, "minecraft:target"),
                    step("spirit", 10, "absmod:spectral_meow_blade"),
                    step("resonance", 3, "absmod:resonance_heart"),
                    step("mirror", 60, "absmod:heart_mirror"),
                    step("palette", 160, "absmod:aurora_geode")),
            route("arsenal", "absmod:blossom_bow",
                    step("bow", 63, "absmod:blossom_bow"),
                    step("staff", 64, "absmod:blossom_staff"),
                    step("smith", 65, "minecraft:smithing_table"),
                    step("dusk", 66, "minecraft:echo_shard"),
                    step("gun", 89, "minecraft:iron_block"),
                    step("gun_upgrade", 92, "minecraft:pink_petals")),
            route("trials", "absmod:bell_hare_crest",
                    step("temper", 107, "absmod:resonance_heart"),
                    step("spirit_points", 108, "absmod:meow_blade"),
                    step("art", 110, "minecraft:pink_petals"),
                    step("record", 161, "minecraft:feather"),
                    step("relay", 166, "minecraft:clock"),
                    step("hare", 147, "absmod:bell_hare_crest")),
            route("survey", "absmod:vein_lens",
                    step("lens", 129, "absmod:vein_lens"),
                    step("opal", 130, "absmod:dawn_opal"),
                    step("camp", 131, "absmod:rose_wayfinder"),
                    step("silver", 132, "absmod:raw_ember_silver"),
                    step("tide", 135, "absmod:star_tide_crystal"),
                    step("patrol", 153, "absmod:cherry_blossom_lantern")),
            route("cats", "absmod:bond_bell",
                    step("tame", 13, "minecraft:cod"),
                    step("pair", 15, "minecraft:salmon"),
                    step("collection", 25, "absmod:field_guide"),
                    step("bell", 28, "absmod:bond_bell"),
                    step("nest", 27, "absmod:cat_nest"),
                    step("outing", 123, "absmod:gentle_brush")),
            route("home", "absmod:cherry_tea_table",
                    step("harvest", 70, "absmod:dew_cherries"),
                    step("cordial", 71, "absmod:dew_cherry_cordial"),
                    step("sweets", 72, "absmod:cherry_tart"),
                    step("table", 55, "absmod:cherry_tea_table"),
                    step("tea", 56, "absmod:milkshake_tray"),
                    step("spring", 73, "absmod:blossom_spring_stone")),
            route("expedition", "minecraft:compass",
                    step("track", 101, "minecraft:compass"),
                    step("listen", 102, "minecraft:enchanted_book"),
                    step("echo", 119, "absmod:bell_hare_crest"),
                    step("optional", 104, "minecraft:map"),
                    step("close", 105, "absmod:blossom_bow"),
                    step("ranged", 106, "absmod:blossom_staff")));

    private GuideRoutes() {}

    public record Route(String key, ResourceLocation iconId, List<Step> steps) {
        public Route { steps = List.copyOf(steps); }
        public Component name() { return Component.translatable(PREFIX + "theme." + key); }
        public ItemStack icon() { return picture(iconId); }
    }

    /** The page number is one-based, just like the existing guide index and bookmarks. */
    public record Step(String key, int page, ResourceLocation iconId) {
        public Component name() { return Component.translatable(PREFIX + "step." + key + ".name"); }
        public Component hint() { return Component.translatable(PREFIX + "step." + key + ".hint"); }
        public ItemStack icon() { return picture(iconId); }
    }

    public static List<Route> all() { return ROUTES; }

    private static Route route(String key, String icon, Step... steps) {
        return new Route(key, ResourceLocation.parse(icon), List.of(steps));
    }

    private static Step step(String key, int page, String icon) {
        return new Step(key, page, ResourceLocation.parse(icon));
    }

    /** Resolve lazily and return a fresh stack. Icons never need optional registries or a player inventory. */
    private static ItemStack picture(ResourceLocation id) {
        return BuiltInRegistries.ITEM.getOptional(id).orElse(Items.BOOK).getDefaultInstance();
    }
}
