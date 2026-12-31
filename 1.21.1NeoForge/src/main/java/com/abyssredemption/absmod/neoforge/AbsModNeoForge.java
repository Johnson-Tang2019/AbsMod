package com.abyssredemption.absmod.neoforge;

import com.abyssredemption.absmod.AbsMod;
import com.abyssredemption.absmod.spirit.ResonanceMenu;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.inventory.MenuType;
import net.neoforged.neoforge.registries.DeferredRegister;
import com.abyssredemption.absmod.command.ModCommands;
import com.abyssredemption.absmod.registry.ModItems;
import net.minecraft.world.item.CreativeModeTabs;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.BuildCreativeModeTabContentsEvent;
import net.neoforged.neoforge.event.RegisterCommandsEvent;

@Mod(AbsMod.MOD_ID)
public final class AbsModNeoForge {
    private static final DeferredRegister<MenuType<?>> MENUS = DeferredRegister.create(Registries.MENU, AbsMod.MOD_ID);
    static {
        MENUS.register("resonance", () -> ResonanceMenu.TYPE);
        MENUS.register("commissions", () -> com.abyssredemption.absmod.commission.CommissionMenu.TYPE);
        MENUS.register("tempering", () -> com.abyssredemption.absmod.growth.TemperingMenu.TYPE);
        MENUS.register("mineral_step", () -> com.abyssredemption.absmod.growth.MineralStepMenu.TYPE);
        MENUS.register("blade_color", () -> com.abyssredemption.absmod.growth.BladeColorMenu.TYPE);
        MENUS.register("supply_plan", () -> com.abyssredemption.absmod.growth.SupplyPlanMenu.TYPE);
        MENUS.register("cat_journal", () -> com.abyssredemption.absmod.cat.CatJournalMenu.TYPE);
    }

    private static final net.neoforged.neoforge.registries.DeferredRegister<net.minecraft.world.entity.animal.CatVariant> CAT_COATS =
        net.neoforged.neoforge.registries.DeferredRegister.create(net.minecraft.core.registries.Registries.CAT_VARIANT, AbsMod.MOD_ID);
    static {
        for(String name:new String[]{"chocolate","lilac","seal_point","blue_point","chocolate_point","lilac_point"})
            CAT_COATS.register(name,()->new net.minecraft.world.entity.animal.CatVariant(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("absmod","textures/entity/cat/"+name+".png")));
    }
    static {
        for(int c=0;c<9;c++)for(int m=0;m<8;m++)for(int w=0;w<4;w++)for(int e=0;e<4;e++)for(int p=0;p<2;p++) {
            String name=com.abyssredemption.absmod.cat.CatCoat.variant(c,m,w,e,p==1);
            CAT_COATS.register(name,()->new net.minecraft.world.entity.animal.CatVariant(net.minecraft.resources.ResourceLocation.fromNamespaceAndPath("absmod","textures/entity/cat/"+name+".png")));
        }
    }
    private static final net.neoforged.neoforge.registries.DeferredRegister<net.minecraft.world.entity.EntityType<?>> ENTITIES =
            net.neoforged.neoforge.registries.DeferredRegister.create(
                    net.minecraft.core.registries.Registries.ENTITY_TYPE, AbsMod.MOD_ID);
    static {
        ENTITIES.register("garden_guide", com.abyssredemption.absmod.garden.GardenGuide::create);
        ENTITIES.register("trial_guard", com.abyssredemption.absmod.garden.TrialGuard::create);
        ENTITIES.register("mirror_echo", com.abyssredemption.absmod.entity.MirrorEchoEntity::create);
        ENTITIES.register("blade_spirit", com.abyssredemption.absmod.entity.SpiritEntityType::create);
    }
    private static void attributes(net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent event) {
        event.put(com.abyssredemption.absmod.garden.GardenGuide.type(), com.abyssredemption.absmod.garden.GardenGuide.attributes().build());
        event.put(com.abyssredemption.absmod.garden.TrialGuard.type(), com.abyssredemption.absmod.garden.TrialGuard.attributes().build());
        event.put(com.abyssredemption.absmod.entity.MirrorEchoEntity.type(), com.abyssredemption.absmod.entity.MirrorEchoEntity.attributes().build());
        event.put(com.abyssredemption.absmod.entity.SpiritEntityType.get(),
                com.abyssredemption.absmod.entity.BladeSpiritEntity.attributes().build());
    }
    private static final net.neoforged.neoforge.registries.DeferredRegister<net.minecraft.world.item.CreativeModeTab> TABS =
            net.neoforged.neoforge.registries.DeferredRegister.create(
                    net.minecraft.core.registries.Registries.CREATIVE_MODE_TAB, AbsMod.MOD_ID);
    static {
        TABS.register(com.abyssredemption.absmod.item.ModCreativeTab.ID.getPath(), () ->
                com.abyssredemption.absmod.item.ModCreativeTab.create(net.minecraft.world.item.CreativeModeTab.builder(),
                        stage -> ModItems.MEOW_BLADES.get(stage.number() - 1).get(),
                        variant -> ModItems.MILKSHAKES.get(variant.ordinal()).get()));
    }
    private static final net.neoforged.neoforge.registries.DeferredRegister<net.minecraft.core.component.DataComponentType<?>> COMPONENTS =
            net.neoforged.neoforge.registries.DeferredRegister.create(
                    net.minecraft.core.registries.Registries.DATA_COMPONENT_TYPE, AbsMod.MOD_ID);
    static {
        COMPONENTS.register("blade_soul", () -> com.abyssredemption.absmod.spirit.BladeSoulComponents.REFERENCE);
    }

    private static final net.neoforged.neoforge.registries.DeferredRegister<net.minecraft.world.item.crafting.RecipeSerializer<?>> RECIPES = net.neoforged.neoforge.registries.DeferredRegister.create(net.minecraft.core.registries.Registries.RECIPE_SERIALIZER,AbsMod.MOD_ID);
    static { RECIPES.register("meow_blade_crafting",()->com.abyssredemption.absmod.item.MeowBladeRecipe.SERIALIZER); RECIPES.register("dark_blade_crafting",()->com.abyssredemption.absmod.item.MeowBladeRecipe.DARK_SERIALIZER); }
    private static final DeferredRegister<net.minecraft.world.level.block.entity.BlockEntityType<?>> BLOCK_ENTITIES =
            DeferredRegister.create(Registries.BLOCK_ENTITY_TYPE, AbsMod.MOD_ID);
    static {
        BLOCK_ENTITIES.register("milkshake_tray", () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
                com.abyssredemption.absmod.block.MilkshakeTrayBlockEntity::new,
                com.abyssredemption.absmod.registry.ModBlocks.MILKSHAKE_TRAY.get(),
                com.abyssredemption.absmod.registry.ModBlocks.LAID_TEA_TABLE.get()).build(null));
        MENUS.register("spirit_game", () -> com.abyssredemption.absmod.spirit.SpiritGameMenu.TYPE);
    }
    public AbsModNeoForge(IEventBus modEventBus) {
        RECIPES.register("rose_upgrade", () -> com.abyssredemption.absmod.item.RoseUpgradeRecipe.SERIALIZER);
        com.abyssredemption.absmod.registry.ArenaEvents.register();
        com.abyssredemption.absmod.registry.DuelEvents.register();
        com.abyssredemption.absmod.neoforge.boss.MoonveilEncounters.register(modEventBus);
        com.abyssredemption.absmod.registry.CherryOrchard.register(modEventBus);
        com.abyssredemption.absmod.registry.CherryInteriors.register(modEventBus);
        com.abyssredemption.absmod.registry.RoseGold.register(modEventBus);
        NeoForge.EVENT_BUS.addListener(com.abyssredemption.absmod.registry.RoseGold::enchantments);
        NeoForge.EVENT_BUS.addListener(com.abyssredemption.absmod.registry.RosePatternEnchantments::boost);
        NeoForge.EVENT_BUS.addListener(com.abyssredemption.absmod.registry.RosePatternEnchantments::tooltip);
        if (net.neoforged.fml.ModList.get().isLoaded("kaleidoscope_cookery")) {
            com.abyssredemption.absmod.compat.CookeryKitchen.register(modEventBus);
        }
        com.abyssredemption.absmod.registry.CherryGarden.register(modEventBus);
        com.abyssredemption.absmod.registry.VeinSurveyContent.register();
        com.abyssredemption.absmod.neoforge.survey.CrystalSoundingEvents.register();
        com.abyssredemption.absmod.neoforge.orchard.SpringFishingEvents.register();
        BLOCK_ENTITIES.register("garden_timer", () -> net.minecraft.world.level.block.entity.BlockEntityType.Builder.of(
                com.abyssredemption.absmod.garden.GardenTimer::new,
                com.abyssredemption.absmod.registry.CherryGarden.SAPLING.get(),
                com.abyssredemption.absmod.registry.CherryGarden.DIFFUSER.get(),
                com.abyssredemption.absmod.registry.CherryOrchard.TRAY.get()).build(null));
        BLOCK_ENTITIES.register(modEventBus);
        com.abyssredemption.absmod.registry.RoseEquipment.register(modEventBus);
        NeoForge.EVENT_BUS.addListener(com.abyssredemption.absmod.neoforge.RoseCharms::engrave);
        NeoForge.EVENT_BUS.addListener(com.abyssredemption.absmod.neoforge.RoseCharms::tune);
        NeoForge.EVENT_BUS.addListener(com.abyssredemption.absmod.neoforge.RoseCharms::land);
        NeoForge.EVENT_BUS.addListener(com.abyssredemption.absmod.neoforge.RoseCharms::catchRain);
        NeoForge.EVENT_BUS.addListener(com.abyssredemption.absmod.neoforge.RoseCharms::tick);
        if (net.neoforged.fml.ModList.get().isLoaded("farmersdelight")) {
            com.abyssredemption.absmod.compat.RoseKitchen.register(modEventBus);
        }
        MENUS.register(modEventBus);
        CAT_COATS.register(modEventBus);
        RECIPES.register(modEventBus);
        if (net.neoforged.fml.ModList.get().isLoaded("tacz")) {
            com.abyssredemption.absmod.neoforge.arsenal.PetalGuns.register(modEventBus);
        }
        com.abyssredemption.absmod.neoforge.arsenal.BlossomCombat.register();
        com.abyssredemption.absmod.neoforge.growth.TemperingEvents.register(modEventBus);
        new NeoForgeCombatProbe(modEventBus);
        new com.abyssredemption.absmod.neoforge.journey.JourneyPinBridge(modEventBus);
        new com.abyssredemption.absmod.neoforge.growth.MineralStepBridge(modEventBus);
        com.abyssredemption.absmod.neoforge.combat.RangedPracticeBridge.register(modEventBus);
        com.abyssredemption.absmod.neoforge.combat.DuelHintBridge.register(modEventBus);
        new com.abyssredemption.absmod.neoforge.growth.ListeningGuardBridge(modEventBus);
        com.abyssredemption.absmod.neoforge.spirit.PicnicEvents.register();
        new com.abyssredemption.absmod.neoforge.growth.BladeColorBridge(modEventBus);
        com.abyssredemption.absmod.neoforge.growth.FieldTemperBridge.register(modEventBus);
        COMPONENTS.register(modEventBus);
        var structures = DeferredRegister.create(Registries.STRUCTURE_TYPE, AbsMod.MOD_ID);
        structures.register("landmark", () -> com.abyssredemption.absmod.landmark.LandmarkStructure.TYPE);
        structures.register(modEventBus);
        var pieces = DeferredRegister.create(Registries.STRUCTURE_PIECE, AbsMod.MOD_ID);
        pieces.register("landmark", () -> com.abyssredemption.absmod.landmark.LandmarkPiece.TYPE);
        pieces.register(modEventBus);
        ENTITIES.register(modEventBus);
        modEventBus.addListener(AbsModNeoForge::attributes);
        com.abyssredemption.absmod.registry.ModBlocks.BLOCKS.register(modEventBus);
        ModItems.ITEMS.register(modEventBus);
        TABS.register(modEventBus);
        modEventBus.addListener(AbsModNeoForge::addCreativeItems);
        modEventBus.addListener(LandmarkTrailEvents::payloads);
        NeoForge.EVENT_BUS.addListener(AbsModNeoForge::registerCommands);
    }

    private static void registerCommands(RegisterCommandsEvent event) {
        ModCommands.register(event.getDispatcher(),
                stage -> ModItems.MEOW_BLADES.get(stage.number() - 1).get(),
                variant -> ModItems.MILKSHAKES.get(variant.ordinal()).get());
    }

    private static void addCreativeItems(BuildCreativeModeTabContentsEvent event) {
        if (event.getTabKey().equals(CreativeModeTabs.TOOLS_AND_UTILITIES)) {
            event.accept(ModItems.FIELD_GUIDE);
            event.accept(ModItems.BOND_BELL);
            event.accept(ModItems.CAT_NEST);
        }
        if (event.getTabKey().equals(CreativeModeTabs.COMBAT)) {
            ModItems.BLOSSOM_BOWS.forEach(event::accept);
            ModItems.BLOSSOM_STAVES.forEach(event::accept);
            ModItems.MEOW_BLADES.forEach(item -> event.accept(item));
            ModItems.DARK_BLADES.forEach(item -> event.accept(item));
            event.accept(ModItems.RESONANCE_HEART);
        }
        if (event.getTabKey().equals(CreativeModeTabs.FOOD_AND_DRINKS)) {
            ModItems.MILKSHAKES.forEach(item -> event.accept(item));
        }
    }
}
