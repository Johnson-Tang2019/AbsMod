package com.abyssredemption.absmod.landmark;

import java.util.Locale;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.StringRepresentable;

/** Stable template and treasure keys, in the field guide's display order. */
public enum Landmark implements StringRepresentable {
    BLOOM_TEA_HOUSE(0),
    BROOK_WHEEL(4),
    DEW_OBSERVATORY(0),
    SNOW_BELL_LODGE(-3),
    SUN_DIAL_RUINS(0),
    TIDE_ARCH(-2);

    private final int pathOffset;

    Landmark(int pathOffset) {
        this.pathOffset = pathOffset;
    }

    /** The last walkable tile of the local south path, measured from the center of the rotated piece. */
    public net.minecraft.core.BlockPos entrance(net.minecraft.core.BlockPos center, int halfDepth,
                                                net.minecraft.world.level.block.Rotation rotation) {
        return center.offset(new net.minecraft.core.BlockPos(pathOffset, 0, halfDepth).rotate(rotation));
    }

    @Override
    public String getSerializedName() {
        return name().toLowerCase(Locale.ROOT);
    }

    public ResourceLocation template() {
        return ResourceLocation.fromNamespaceAndPath("absmod", "landmarks/" + getSerializedName());
    }

    public String keepsake() {
        return getSerializedName() + "_keepsake";
    }

    public String title() {
        return "landmark.absmod." + getSerializedName();
    }
}
