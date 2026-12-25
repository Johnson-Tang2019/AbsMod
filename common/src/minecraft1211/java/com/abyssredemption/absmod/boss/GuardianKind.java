package com.abyssredemption.absmod.boss;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/** Registry keys are stable across loads. Tier order is also the order of the field journal. */
public enum GuardianKind {
    BELL_HARE("bell_hare", Level.OVERWORLD, Blocks.CHERRY_PLANKS, Items.CARROT, 96, 0.95F, 1.55F),
    DEW_CRANE("dew_crane", Level.OVERWORLD, Blocks.BIRCH_LOG, Items.FEATHER, 156, 1.25F, 2.45F),
    SPRING_FOX("spring_fox", Level.OVERWORLD, Blocks.MOSS_BLOCK, Items.GLOW_INK_SAC, 228, 1.45F, 1.78F),
    MOONVEIL_HART("moonveil_hart", Level.OVERWORLD, Blocks.CHERRY_LOG, null, 320, 1.6F, 2.6F),
    CINDER_LION("cinder_lion", Level.NETHER, Blocks.NETHERRACK, Items.BLAZE_POWDER, 420, 1.9F, 2.25F),
    MAGMA_SCORPION("magma_scorpion", Level.NETHER, Blocks.BASALT, Items.MAGMA_CREAM, 560, 2.15F, 1.65F),
    EMBER_PHOENIX("ember_phoenix", Level.NETHER, Blocks.CRYING_OBSIDIAN, Items.GHAST_TEAR, 720, 1.7F, 2.65F),
    ASTRAL_RAY("astral_ray", Level.END, Blocks.END_STONE, Items.CHORUS_FRUIT, 900, 2.7F, 1.5F),
    ECLIPSE_DRAKE("eclipse_drake", Level.END, Blocks.PURPUR_BLOCK, Items.DRAGON_BREATH, 1000, 2.6F, 3.2F);

    private static final String[] RANKS = {"I", "II", "III", "IV", "V", "VI", "VII", "VIII", "IX"};
    private final String id;
    private final ResourceKey<Level> dimension;
    private final Block altar;
    private final Item offering;
    private final float health;
    private final float width;
    private final float height;

    GuardianKind(String id, ResourceKey<Level> dimension, Block altar, Item offering, float health,
                 float width, float height) {
        this.id = id;
        this.dimension = dimension;
        this.altar = altar;
        this.offering = offering;
        this.health = health;
        this.width = width;
        this.height = height;
    }

    public int tier() {
        return ordinal() + 1;
    }

    public String rankLabel() {
        return RANKS[ordinal()];
    }

    public String id() {
        return id;
    }

    public ResourceLocation typeId() {
        return ResourceLocation.fromNamespaceAndPath("absmod", id);
    }

    public ResourceKey<Level> dimension() {
        return dimension;
    }

    public Block altar() {
        return altar;
    }

    public Item offering() {
        if (offering != null) return offering;
        return BuiltInRegistries.ITEM.getOptional(
                ResourceLocation.fromNamespaceAndPath("absmod", "fragrant_cherry_blossom")).orElseThrow();
    }

    public float health() {
        return health;
    }

    public float width() {
        return width;
    }

    public float height() {
        return height;
    }

    public boolean isHart() {
        return this == MOONVEIL_HART;
    }

    public String trophy() {
        return isHart() ? "moonveil_heart" : id + "_crest";
    }

    public String advancement() {
        return isHart() ? "moonveil_victory" : id + "_victory";
    }
}
