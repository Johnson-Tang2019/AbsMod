package com.abyssredemption.absmod.commission;

import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** A read-only projection of personal advancements, independent of FTB team progress. */
public final class JourneyLog {
    private JourneyLog() {}

    public enum Status { UNAVAILABLE, OPEN, EARNED }

    public record Entry(String key, ResourceLocation advancement, ResourceLocation icon, int page) {
        public ItemStack picture() {
            return BuiltInRegistries.ITEM.getOptional(icon).orElse(Items.PAPER).getDefaultInstance();
        }
    }

    private static Entry row(String path, String item, int page) {
        return new Entry(path.replace('/', '.'), ResourceLocation.fromNamespaceAndPath("absmod", "progression/" + path),
                ResourceLocation.parse(item), page);
    }

    public static final List<List<Entry>> PAGES = List.of(
            List.of(row("commissions/open", "paper", 113),
                    row("commissions/kitchen", "absmod:dew_cherries", 114),
                    row("commissions/workshop", "cherry_planks", 114),
                    row("commissions/hunt", "absmod:cherry_crystal", 115),
                    row("commissions/round", "cherry_sapling", 116),
                    row("commissions/veteran", "flowering_azalea", 116)),
            List.of(row("echoes/brook_wheel", "absmod:bell_hare_crest", 119),
                    row("echoes/dew_observatory", "absmod:dew_crane_crest", 119),
                    row("echoes/tide_arch", "absmod:spring_fox_crest", 119),
                    row("echoes/bloom_tea_house", "absmod:moonveil_heart", 120),
                    row("echoes/snow_bell_lodge", "snowball", 120),
                    row("echoes/sun_dial_ruins", "clock", 119)),
            List.of(row("tempering/plan", "absmod:resonance_heart", 117),
                    row("feedback/relay", "pink_petals", 118),
                    row("technique/blade", "absmod:meow_blade", 125),
                    row("technique/bow", "absmod:blossom_bow", 126),
                    row("technique/staff", "absmod:blossom_staff", 127),
                    row("technique/gun", "spyglass", 128)),
            List.of(row("keepsakes/four_flavors", "absmod:pink_milkshake", 121),
                    row("keepsakes/tea_game", "absmod:cherry_tea_table", 122),
                    row("outings/first", "absmod:gentle_brush", 123),
                    row("outings/album", "absmod:cat_nest", 124),
                    row("echoes/complete", "echo_shard", 120),
                    row("technique/complete", "pink_petals", 125)),
            List.of(row("survey/signal", "absmod:vein_lens", 129),
                    row("survey/opal", "absmod:dawn_opal", 130),
                    row("survey/mark", "absmod:rose_wayfinder", 131),
                    row("survey/silver", "absmod:raw_ember_silver", 132),
                    row("survey/smelt", "absmod:ember_silver_ingot", 133),
                    row("survey/hone", "absmod:ember_honing_file", 134)),
            List.of(row("survey/tide", "absmod:star_tide_crystal", 135),
                    row("survey/return", "absmod:star_tide_shuttle", 136),
                    row("survey/dawn", "absmod:dawn_opal_ore", 137),
                    row("survey/ember", "absmod:ember_silver_ore", 138),
                    row("survey/star", "absmod:star_tide_ore", 139),
                    row("survey/aurora", "absmod:aurora_geode", 140)),
            List.of(row("practice/draw", "minecraft:target", 141),
                    row("practice/chain", "absmod:meow_blade", 142),
                    row("practice/step", "minecraft:leather_boots", 143),
                    row("trek/opal", "absmod:dawn_opal", 144),
                    row("trek/silver", "absmod:raw_ember_silver", 145),
                    row("trek/tide", "absmod:star_tide_crystal", 146)),
            List.of(row("review/clear", "absmod:bell_hare_crest", 147),
                    row("review/again", "absmod:cherry_crystal", 148),
                    row("review/clean", "absmod:dew_crane_crest", 149),
                    row("review/overworld", "absmod:moonveil_heart", 150),
                    row("review/nether", "absmod:ember_phoenix_crest", 151),
                    row("review/end", "absmod:eclipse_drake_crest", 152)),
            List.of(row("patrol/overworld", "absmod:cherry_blossom_lantern", 153),
                    row("patrol/nether", "absmod:ember_silver_ingot", 154),
                    row("patrol/end", "absmod:star_tide_crystal", 155),
                    row("patrol/focus", "absmod:meow_blade", 156),
                    row("patrol/relay", "absmod:blossom_bow", 157),
                    row("patrol/complete", "absmod:rose_wayfinder", 158)),
            List.of(row("technique_encore/start", "minecraft:feather", 161),
                    row("technique_encore/repeat", "minecraft:book", 162),
                    row("technique_encore/blade", "absmod:meow_blade", 163),
                    row("technique_encore/bow", "absmod:blossom_bow", 164),
                    row("technique_encore/staff", "absmod:blossom_staff", 165),
                    row("technique_encore/relay", "minecraft:pink_petals", 166)),
            List.of(row("field_temper/sample", "absmod:vein_lens", 167),
                    row("field_temper/defeat", "absmod:meow_blade", 168),
                    row("field_temper/complete", "absmod:field_guide", 169),
                    row("field_temper/overworld", "absmod:dawn_opal", 170),
                    row("field_temper/nether", "absmod:ember_silver_ingot", 171),
                    row("field_temper/end", "absmod:star_tide_crystal", 172)),
            List.of(row("mineral_step/first", "absmod:ember_honing_file", 173),
                    row("mineral_step/dawn", "absmod:dawn_opal", 174),
                    row("mineral_step/ember", "absmod:ember_silver_ingot", 175),
                    row("mineral_step/tide", "absmod:star_tide_crystal", 176),
                    row("mineral_step/complete", "absmod:aurora_geode", 177),
                    row("mineral_step/follow_up", "absmod:meow_blade", 178)),
            List.of(row("listening_guard/ready", "absmod:meow_blade", 179),
                    row("listening_guard/deflect", "minecraft:iron_chestplate", 180),
                    row("listening_guard/answer", "absmod:meow_blade", 181),
                    row("listening_guard/night", "minecraft:clock", 182),
                    row("listening_guard/sidestep", "absmod:dawn_opal", 183),
                    row("listening_guard/steadfast", "absmod:ember_honing_file", 184)),
            List.of(row("picnic/share", "absmod:cherry_tea_table", 185),
                    row("picnic/wish", "absmod:blossom_tea", 186),
                    row("picnic/pair", "absmod:milkshake_tray", 187),
                    row("picnic/camp", "absmod:rose_wayfinder", 188),
                    row("picnic/moon", "minecraft:clock", 189),
                    row("picnic/album", "absmod:cherry_tart", 190)),
            List.of(row("treasure/riddle", "minecraft:spyglass", 191),
                    row("treasure/trace", "minecraft:chest", 192),
                    row("treasure/attune", "absmod:dawn_opal", 193),
                    row("treasure/clear", "absmod:meow_blade", 194),
                    row("treasure/volumes", "minecraft:book", 195),
                    row("treasure/all", "minecraft:writable_book", 196)),
            List.of(row("ranged/middle", "absmod:blossom_bow", 197),
                    row("ranged/close_in", "minecraft:arrow", 198),
                    row("ranged/all_ranges", "minecraft:target", 199),
                    row("ranged/left", "absmod:blossom_staff", 200),
                    row("ranged/right", "minecraft:amethyst_shard", 201),
                    row("ranged/reverse", "minecraft:pink_petals", 202)),
            List.of(row("gun_practice/tempo", "minecraft:clock", 203),
                    row("gun_practice/switch", "minecraft:spyglass", 204),
                    row("gun_practice/loop", "minecraft:target", 205),
                    row("gun_practice/reload", "minecraft:copper_ingot", 206),
                    row("gun_practice/follow", "minecraft:firework_star", 207),
                    row("gun_practice/reserve", "minecraft:amethyst_shard", 208)),
            List.of(row("geology/first", "minecraft:iron_pickaxe", 209),
                    row("geology/echo", "absmod:vein_lens", 210),
                    row("geology/layers", "absmod:deepslate_dawn_opal_ore", 211),
                    row("geology/span", "absmod:dawn_opal", 212),
                    row("geology/methods", "minecraft:enchanted_book", 213),
                    row("geology/worlds", "absmod:star_tide_crystal", 214)),
            List.of(row("reserve/fit", "absmod:resonance_heart", 215),
                    row("reserve/trigger", "absmod:meow_blade", 216),
                    row("reserve/refill", "absmod:resonance_heart", 217),
                    row("reserve/dawn", "absmod:dawn_opal", 218),
                    row("reserve/ember", "absmod:ember_silver_ingot", 219),
                    row("reserve/tide", "absmod:star_tide_crystal", 220)),
            List.of(row("ore_charms/bind", "minecraft:enchanted_book", 221),
                    row("ore_charms/trace", "minecraft:iron_pickaxe", 222),
                    row("ore_charms/gather", "minecraft:iron_chestplate", 223),
                    row("ore_charms/silk", "absmod:rose_gold_pickaxe", 224),
                    row("ore_charms/duet", "absmod:dawn_opal", 225),
                    row("ore_charms/bloom", "absmod:rose_chestplate", 226)),
            List.of(row("homecoming/sample", "absmod:dawn_opal", 227),
                    row("homecoming/victory", "absmod:bell_hare_crest", 228),
                    row("homecoming/picnic", "absmod:cherry_tea_table", 229),
                    row("homecoming/deep", "absmod:deepslate_dawn_opal_ore", 230),
                    row("homecoming/wish", "absmod:dew_cherries", 231),
                    row("homecoming/encore", "minecraft:clock", 232)),
            List.of(row("spring_tray/seed", "absmod:spring_crystal_tray", 233),
                    row("spring_tray/tint", "absmod:fragrant_cherry_blossom", 234),
                    row("spring_tray/chime", "minecraft:brush", 235),
                    row("spring_tray/harvest", "minecraft:amethyst_shard", 236),
                    row("spring_tray/blossom", "absmod:cherry_crystal", 237),
                    row("spring_tray/harmony", "minecraft:amethyst_cluster", 238)),
            List.of(row("sounding/signal", "minecraft:copper_ingot", 239),
                    row("sounding/closer", "minecraft:deepslate", 240),
                    row("sounding/chord", "minecraft:calcite", 241),
                    row("sounding/cradle", "minecraft:budding_amethyst", 242),
                    row("sounding/cluster", "minecraft:amethyst_cluster", 243),
                    row("sounding/sow", "absmod:spring_crystal_tray", 244)),
            List.of(row("spring_fishing/cast", "minecraft:fishing_rod", 245),
                    row("spring_fishing/catch", "minecraft:cod", 246),
                    row("spring_fishing/lantern", "absmod:cherry_blossom_lantern", 247),
                    row("spring_fishing/pair", "minecraft:salmon", 248),
                    row("spring_fishing/steam", "minecraft:cooked_cod", 249),
                    row("spring_fishing/gift", "absmod:meow_blade", 250)),
            List.of(row("spring_supper/meal", "minecraft:cooked_cod", 251),
                    row("spring_supper/tea", "absmod:blossom_tea", 252),
                    row("spring_supper/cordial", "absmod:dew_cherry_cordial", 253),
                    row("spring_supper/lantern", "absmod:cherry_blossom_lantern", 254),
                    row("spring_supper/cat", "minecraft:cat_spawn_egg", 255),
                    row("spring_supper/menu", "minecraft:bowl", 256)));

    /** Personal entries occupy the back of the guide, including any newly appended chapter. */
    public static final int LAST_GUIDE_PAGE = PAGES.stream()
            .flatMap(List::stream).mapToInt(Entry::page).max().orElseThrow();

    static Status status(ServerPlayer player, ResourceLocation id) {
        var holder = player.server.getAdvancements().get(id);
        if (holder == null) return Status.UNAVAILABLE;
        return player.getAdvancements().getOrStartProgress(holder).isDone() ? Status.EARNED : Status.OPEN;
    }

    static boolean earned(ServerPlayer player, String path) {
        return status(player, ResourceLocation.fromNamespaceAndPath("absmod", "progression/" + path)) == Status.EARNED;
    }

    // Six two-bit states fit in a signed menu short. Never fabricate a missing advancement as unearned.
    static int snapshot(ServerPlayer player, int page) {
        int result = 0;
        var rows = PAGES.get(page);
        for (int i = 0; i < rows.size(); i++) {
            var state = status(player, rows.get(i).advancement());
            result |= state.ordinal() << (i * 2);
        }
        return result;
    }

    static Status status(int snapshot, int row) {
        return switch (snapshot >>> (row * 2) & 3) {
            case 1 -> Status.OPEN;
            case 2 -> Status.EARNED;
            default -> Status.UNAVAILABLE;
        };
    }
}
