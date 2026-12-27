package com.abyssredemption.absmod.registry;

import com.abyssredemption.absmod.expedition.Expedition;
import com.abyssredemption.absmod.spirit.BladeAdvancements;
import com.abyssredemption.absmod.survey.AuroraGeodeItem;
import com.abyssredemption.absmod.survey.EmberHoningFileItem;
import com.abyssredemption.absmod.survey.RoseWayfinderItem;
import com.abyssredemption.absmod.survey.StarTideShuttleItem;
import com.abyssredemption.absmod.survey.VeinLensItem;
import com.abyssredemption.absmod.survey.VeinOreBlock;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.valueproviders.ConstantInt;
import net.minecraft.util.valueproviders.IntProvider;
import net.minecraft.util.valueproviders.UniformInt;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

public final class VeinSurveyContent {
    private VeinSurveyContent() {}

    public static void register() {
        var opal = UniformInt.of(2, 4);
        ore("dawn_opal_ore", Blocks.DIAMOND_ORE, opal, "opal");
        ore("deepslate_dawn_opal_ore", Blocks.DEEPSLATE_DIAMOND_ORE, opal, "opal");
        ore("ember_silver_ore", Blocks.NETHER_GOLD_ORE, ConstantInt.of(0), "silver");
        ore("star_tide_ore", Blocks.END_STONE, UniformInt.of(3, 7), "tide");

        var items = ModItems.ITEMS;
        items.registerSimpleItem("dawn_opal");
        items.registerSimpleItem("raw_ember_silver");
        var ingot = items.registerSimpleItem("ember_silver_ingot");
        items.registerSimpleItem("star_tide_crystal");
        items.registerItem("vein_lens", VeinLensItem::new);
        items.registerItem("rose_wayfinder", RoseWayfinderItem::new);
        items.registerItem("ember_honing_file", EmberHoningFileItem::new);
        items.registerItem("star_tide_shuttle", StarTideShuttleItem::new);
        items.registerItem("aurora_geode", AuroraGeodeItem::new);
        NeoForge.EVENT_BUS.addListener((PlayerEvent.ItemSmeltedEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player && Expedition.eligible(player)
                    && event.getSmelting().is(ingot.get())) {
                BladeAdvancements.award(player, "survey/smelt");
            }
        });
    }

    private static void ore(String name, Block host, IntProvider experience, String discovery) {
        var block = ModBlocks.BLOCKS.registerBlock(name,
                properties -> new VeinOreBlock(properties, experience, discovery),
                BlockBehaviour.Properties.ofFullCopy(host).requiresCorrectToolForDrops());
        ModItems.ITEMS.registerSimpleBlockItem(block);
    }
}
