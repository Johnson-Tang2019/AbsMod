package com.abyssredemption.absmod.landmark;

import java.util.Locale;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.StringRepresentable;

/** Stable template and treasure keys, in the field guide's display order. */
public enum Landmark implements StringRepresentable {
    BLOOM_TEA_HOUSE,
    BROOK_WHEEL,
    DEW_OBSERVATORY,
    SNOW_BELL_LODGE,
    SUN_DIAL_RUINS,
    TIDE_ARCH;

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
