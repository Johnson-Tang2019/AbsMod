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
                    row("technique/complete", "pink_petals", 125)));

    // Six two-bit states fit in a signed menu short. Never fabricate a missing advancement as unearned.
    static int snapshot(ServerPlayer player, int page) {
        int result = 0;
        var rows = PAGES.get(page);
        for (int i = 0; i < rows.size(); i++) {
            var holder = player.server.getAdvancements().get(rows.get(i).advancement());
            var state = holder == null ? Status.UNAVAILABLE
                    : player.getAdvancements().getOrStartProgress(holder).isDone() ? Status.EARNED : Status.OPEN;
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
