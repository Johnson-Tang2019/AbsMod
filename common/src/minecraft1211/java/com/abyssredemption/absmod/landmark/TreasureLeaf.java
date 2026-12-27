package com.abyssredemption.absmod.landmark;

import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;

import static com.abyssredemption.absmod.landmark.Landmark.*;

/** Keep display order separate from the historic six-landmark guide. */
public enum TreasureLeaf {
    MILL(0, BROOK_WHEEL, 2, 1, SUN_DIAL_RUINS, BROOK_WHEEL, BLOOM_TEA_HOUSE),
    DIAL(1, SUN_DIAL_RUINS, 1, -1, SUN_DIAL_RUINS, DEW_OBSERVATORY, BROOK_WHEEL),
    STARS(2, DEW_OBSERVATORY, 0, 1, TIDE_ARCH, SNOW_BELL_LODGE, DEW_OBSERVATORY),
    TIDE(3, TIDE_ARCH, 2, -1, DEW_OBSERVATORY, TIDE_ARCH, SUN_DIAL_RUINS),
    TEA(4, BLOOM_TEA_HOUSE, 1, 1, SNOW_BELL_LODGE, BROOK_WHEEL, BLOOM_TEA_HOUSE),
    SNOW(5, SNOW_BELL_LODGE, 0, -1, SNOW_BELL_LODGE, BLOOM_TEA_HOUSE, DEW_OBSERVATORY);

    public enum Mineral {
        DAWN("dawn_opal"), EMBER("ember_silver_ingot"), TIDE("star_tide_crystal");

        private final String key;
        Mineral(String key) { this.key = key; }
        public String key() { return key; }
        public Component label() { return Component.translatable("item.absmod." + key); }
        public boolean matches(ItemStack stack) {
            if (stack.isEmpty()) return false;
            var id = BuiltInRegistries.ITEM.getKey(stack.getItem());
            return id.getNamespace().equals("absmod") && id.getPath().equals(key);
        }
    }

    private final int index;
    private final Landmark site;
    private final int origin;
    private final int turn;
    private final List<Landmark> options;

    TreasureLeaf(int index, Landmark site, int origin, int turn, Landmark... options) {
        this.index = index;
        this.site = site;
        this.origin = origin;
        this.turn = turn;
        this.options = List.of(options);
    }

    public int index() { return index; }
    public int volume() { return index / 2; }
    public Landmark site() { return site; }
    public String id() { return site.getSerializedName(); }
    public Component label() { return Component.translatable(site.title()); }
    public List<Landmark> options() { return options; }
    public Mineral mineral() { return Mineral.values()[TreasureRules.turn(origin, turn)]; }
    public int origin() { return origin; }
    public boolean forward() { return turn == 1; }
    public static TreasureLeaf at(int index) {
        for (var leaf : values()) if (leaf.index == index) return leaf;
        throw new IllegalArgumentException("Unknown leaf " + index);
    }
}
