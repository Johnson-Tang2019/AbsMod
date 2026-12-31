package com.abyssredemption.absmod.neoforge;

import com.abyssredemption.absmod.commission.JourneyLog;
import com.abyssredemption.absmod.garden.GardenTimer;
import com.abyssredemption.absmod.garden.SpringCrystalTray;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayerFactory;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

@Mod("absmod")
public final class RoseStandaloneTest {
    public RoseStandaloneTest() { NeoForge.EVENT_BUS.addListener(this::started); }

    private static void springTray(MinecraftServer server) {
        var id = ResourceLocation.fromNamespaceAndPath("absmod", "spring_crystal_tray");
        var grid = CraftingInput.of(3, 2, List.of(
                new ItemStack(Items.COPPER_INGOT), new ItemStack(Items.CALCITE), new ItemStack(Items.COPPER_INGOT),
                new ItemStack(Items.CHERRY_PLANKS), new ItemStack(Items.CHERRY_PLANKS), new ItemStack(Items.CHERRY_PLANKS)));
        var result = server.getRecipeManager().getRecipeFor(RecipeType.CRAFTING, grid, server.overworld()).orElseThrow();
        if (!result.id().equals(id) || !(BuiltInRegistries.BLOCK.get(id) instanceof SpringCrystalTray tray)
                || !result.value().assemble(grid, server.registryAccess()).is(tray.asItem())) {
            throw new IllegalStateException("Missing standalone Spring Tray or recipe");
        }
        var state = tray.defaultBlockState();
        var timer = tray.newBlockEntity(BlockPos.ZERO, state);
        if (!(timer instanceof GardenTimer) || !timer.getType().isValid(state)) {
            throw new IllegalStateException("Invalid Spring Tray timer");
        }
        for (String path : List.of("seed", "tint", "chime", "harvest", "blossom", "harmony")) {
            var advancement = ResourceLocation.fromNamespaceAndPath("absmod", "progression/spring_tray/" + path);
            if (server.getAdvancements().get(advancement) == null) {
                throw new IllegalStateException("Missing advancement " + path);
            }
        }
        com.mojang.logging.LogUtils.getLogger().info("SPRING_TRAY_STANDALONE_PASS recipe, timer, six advancements");
    }

    private static void journal(MinecraftServer server, int tabIndex, int page, String chapter, List<String> paths) {
        var tab = JourneyLog.PAGES.get(tabIndex);
        if (tab.size() != paths.size()) throw new IllegalStateException("Incomplete journal for " + chapter);
        for (int i = 0; i < paths.size(); i++) {
            var id = ResourceLocation.fromNamespaceAndPath("absmod", "progression/" + chapter + "/" + paths.get(i));
            var entry = tab.get(i);
            if (server.getAdvancements().get(id) == null || !entry.advancement().equals(id) || entry.page() != page + i)
                throw new IllegalStateException("Unmatched journal entry " + id);
        }
    }

    private void started(ServerStartedEvent event) {
        var server = event.getServer();
        TemperingPathsTest.run(server);
        springTray(server);
        journal(server, 22, 239, "sounding", List.of("signal", "closer", "chord", "cradle", "cluster", "sow"));
        com.mojang.logging.LogUtils.getLogger().info("SOUNDING_STANDALONE_PASS six advancements and journal pages");
        journal(server, 23, 245, "spring_fishing", List.of("cast", "catch", "lantern", "pair", "steam", "gift"));
        com.mojang.logging.LogUtils.getLogger().info("FISHING_STANDALONE_PASS six advancements and journal pages");
        journal(server, 24, 251, "spring_supper", List.of("meal", "tea", "cordial", "lantern", "cat", "menu"));
        com.mojang.logging.LogUtils.getLogger().info("SUPPER_STANDALONE_PASS six advancements and journal pages");
        if (ModList.get().isLoaded("curios") || ModList.get().isLoaded("farmersdelight")) throw new IllegalStateException("Expected standalone environment");
        for (String path : java.util.List.of("cherry_blossom_lantern", "blossom_bow_stage_9", "blossom_staff_stage_9",
                "dark_blossom_bow_stage_8", "dark_blossom_staff_stage_8")) {
            var id = ResourceLocation.fromNamespaceAndPath("absmod", path);
            if (!BuiltInRegistries.ITEM.containsKey(id) || server.getRecipeManager().byKey(id).isEmpty())
                throw new IllegalStateException("Missing standalone blossom item or recipe: " + path);
        }
        com.mojang.logging.LogUtils.getLogger().info("BLOSSOM_STANDALONE_PASS lantern and professions available");
        var kitchen = ResourceLocation.fromNamespaceAndPath("absmod", "rose_cooking_pot");
        if (BuiltInRegistries.BLOCK.containsKey(kitchen) || server.getRecipeManager().byKey(kitchen).isPresent()) throw new IllegalStateException("Unloaded kitchen");
        if (ModList.get().isLoaded("kaleidoscope_cookery") ||
                server.getRecipeManager().byKey(ResourceLocation.parse("absmod:cookery_finish/stockpot")).isPresent())
            throw new IllegalStateException("Unexpected optional Cookery recipe");
        if (server.getRecipeManager().byKey(ResourceLocation.parse("absmod:rose_gold_pickaxe")).isEmpty())
            throw new IllegalStateException("Missing standalone rose gold upgrade");
        com.mojang.logging.LogUtils.getLogger().info("ROSE_ALLOY_STANDALONE_PASS rose gold present with optional kitchens absent");
        for (String id : java.util.List.of("pink_display_frame", "pink_glowing_glass", "pink_glowing_glass_pane",
                "cherry_floor_lamp", "cherry_table_lamp", "cherry_tea_table", "cherry_flower_stand", "cherry_display_cabinet")) {
            if (server.getRecipeManager().byKey(ResourceLocation.fromNamespaceAndPath("absmod", id)).isEmpty())
                throw new IllegalStateException("Missing standalone furniture recipe " + id);
        }
        com.mojang.logging.LogUtils.getLogger().info("CHERRY_INTERIORS_STANDALONE_PASS all eight recipes without optional mods");
        var player = FakePlayerFactory.getMinecraft(server.overworld());
        var charm = ResourceLocation.fromNamespaceAndPath("absmod", "paw_signet");
        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(BuiltInRegistries.ITEM.get(charm)));
        RoseCharms.tick(new PlayerTickEvent.Post(player));
        if (!player.hasEffect(MobEffects.LUCK)) throw new IllegalStateException("Missing offhand effect");
        var compass=BuiltInRegistries.ITEM.get(ResourceLocation.fromNamespaceAndPath("absmod","whisker_compass"));
        player.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(compass));
        player.setShiftKeyDown(true);
        RoseCharms.tick(new PlayerTickEvent.Post(player));
        if (!player.getCooldowns().isOnCooldown(compass)) throw new IllegalStateException("Standalone companion search");
        com.mojang.logging.LogUtils.getLogger().info("BLUSH_STANDALONE_PASS offhand compass activated with Curios absent");
        com.mojang.logging.LogUtils.getLogger().info("ROSE_STANDALONE_PASS optional integrations absent, offhand charm active");
        server.halt(false);
    }
}
