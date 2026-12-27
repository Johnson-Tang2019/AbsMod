package com.abyssredemption.absmod.client;

import com.abyssredemption.absmod.growth.MineralStep;
import com.abyssredemption.absmod.growth.MineralSteps;
import com.abyssredemption.absmod.item.Petalweaver;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import org.joml.Vector3f;

/** The menu and the in-world reminder share the same names, gems and three accent colors. */
record MineralStepStyle(MineralStep step, String gem, int ink, int edge, int paper, DustParticleOptions dust) {
    static final MineralStepStyle DAWN = new MineralStepStyle(MineralStep.DAWN, "dawn_opal",
            0xFF942C57, 0xFFED8DAB, 0xFFFFE2EA, new DustParticleOptions(new Vector3f(1F, .57F, .76F), .68F));
    static final MineralStepStyle EMBER = new MineralStepStyle(MineralStep.EMBER, "ember_silver_ingot",
            0xFF953F36, 0xFFED977D, 0xFFFFE7DC, new DustParticleOptions(new Vector3f(1F, .64F, .45F), .68F));
    static final MineralStepStyle TIDE = new MineralStepStyle(MineralStep.TIDE, "star_tide_crystal",
            0xFF63418D, 0xFFB69AE1, 0xFFF2E9FF, new DustParticleOptions(new Vector3f(.77F, .68F, 1F), .68F));

    static Component text(String key, Object... args) {
        return Component.translatable("mineral_step.absmod." + key, args);
    }

    static MineralStepStyle of(MineralStep step) {
        return switch (step) {
            case DAWN -> DAWN;
            case EMBER -> EMBER;
            case TIDE -> TIDE;
            case OFF -> null;
        };
    }

    ItemStack icon() {
        return BuiltInRegistries.ITEM.get(Petalweaver.id(gem)).getDefaultInstance();
    }

    Component name() { return text("name." + step.key()); }
    Component source() { return text("source." + step.key()); }
    Component detail() {
        return step == MineralStep.DAWN ? text("detail.dawn") : text("detail." + step.key(), MineralSteps.EFFECT_TICKS / 20);
    }
}
