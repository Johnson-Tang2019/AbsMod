package com.abyssredemption.absmod.neoforge.enchantment;

import com.abyssredemption.absmod.enchantment.TrailEnchantments;
import com.mojang.logging.LogUtils;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.inventory.AnvilMenu;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.CraftingMenu;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;

/** Synchronous fixture for a disposable integrated Overworld. No commands or direct advancement grants. */
public final class HarmonyVerification {
    private HarmonyVerification() {}

    public static void run(ServerPlayer player) {
        var world = player.serverLevel();
        check(Boolean.getBoolean("absmod.harmonyTest")
                && System.getProperty("absmod.landmarkWorld", "").matches("absmod-landmarks-[0-9]+"),
                "disposable landmark client only");
        check(player.server.isSameThread() && !player.server.isDedicatedServer() && player.isAlive()
                && world.dimension() == Level.OVERWORLD, "integrated Overworld server thread required");
        var mode = player.gameMode.getGameModeForPlayer();
        var slots = Map.of(EquipmentSlot.HEAD, player.getItemBySlot(EquipmentSlot.HEAD),
                EquipmentSlot.FEET, player.getItemBySlot(EquipmentSlot.FEET),
                EquipmentSlot.MAINHAND, player.getMainHandItem(), EquipmentSlot.OFFHAND, player.getOffhandItem());
        var original = player.position();
        boolean sneak = player.isShiftKeyDown();
        long cooldown = player.getPersistentData().getLong(TrailEvents.NEXT_ECHO);
        int xp = player.experienceLevel;
        int totalXp = player.totalExperience;
        float progress = player.experienceProgress;
        try {
            player.setGameMode(GameType.SURVIVAL);
            player.setExperienceLevels(40);
            player.getPersistentData().remove(TrailEvents.NEXT_ECHO);
            int floor = world.getMaxBuildHeight() - 32;
            player.setPos(player.getBlockX() + .5, floor, player.getBlockZ() + .5);
            var cap = anvil(player, new ItemStack(Items.IRON_HELMET), TrailEnchantments.CHEST_WHISPER);
            var roseCap = anvil(player, item("rose_helmet"), TrailEnchantments.CHEST_WHISPER);
            var boots = anvil(player, new ItemStack(Items.IRON_BOOTS), TrailEnchantments.LANTERN_FEATHER);
            var roseBoots = anvil(player, item("rose_boots"), TrailEnchantments.LANTERN_FEATHER);
            check(done(player, "travel_bindery"), "crafting advancement");
            LogUtils.getLogger().info("HARMONY_BOOKS_PASS recipes=2 anvil=4 stored=1 effective=1/2");
            survey(player, cap, roseCap);
            land(player, boots, roseBoots);
        } finally {
            player.setPos(original);
            player.setShiftKeyDown(sneak);
            slots.forEach(player::setItemSlot);
            player.setExperienceLevels(xp);
            player.totalExperience = totalXp;
            player.experienceProgress = progress;
            if (cooldown == 0) player.getPersistentData().remove(TrailEvents.NEXT_ECHO);
            else player.getPersistentData().putLong(TrailEvents.NEXT_ECHO, cooldown);
            player.setGameMode(mode);
        }
        LogUtils.getLogger().info("HARMONY_PASS crafted=4 anvil=4 compass=12/16 fall=2/3/4 advancements=4");
    }

    private static ItemStack anvil(ServerPlayer player, ItemStack armor, ResourceKey<Enchantment> key) {
        boolean helmet = key == TrailEnchantments.CHEST_WHISPER;
        var holder = player.registryAccess().registryOrThrow(Registries.ENCHANTMENT).getHolderOrThrow(key);
        var table = new CraftingMenu(74, player.getInventory(),
                ContainerLevelAccess.create(player.level(), player.blockPosition()));
        table.getSlot(1).set(item("cherry_crystal"));
        table.getSlot(2).set(new ItemStack(Items.BOOK));
        table.getSlot(4).set(new ItemStack(helmet ? Items.REDSTONE : Items.TORCH));
        table.getSlot(5).set(new ItemStack(helmet ? Items.AMETHYST_SHARD : Items.FEATHER));
        var slot = table.getSlot(0);
        var book = slot.remove(1);
        check(book.is(Items.ENCHANTED_BOOK) && book.has(DataComponents.STORED_ENCHANTMENTS)
                && book.get(DataComponents.STORED_ENCHANTMENTS).getLevel(holder) == 1, "recipe " + key);
        slot.onTake(player, book);
        for (int i = 1; i <= 9; i++) check(!table.getSlot(i).hasItem(), "crafting remainder");
        var menu = new AnvilMenu(75, player.getInventory());
        menu.getSlot(0).set(new ItemStack(helmet ? Items.IRON_BOOTS : Items.IRON_HELMET));
        menu.getSlot(1).set(book);
        var result = menu.getSlot(menu.getResultSlot());
        check(!result.hasItem(), "wrong equipment accepted");
        menu.getSlot(0).set(armor);
        int cost = menu.getCost();
        int before = player.experienceLevel;
        check(cost > 0 && result.hasItem() && result.mayPickup(player), "anvil result " + key);
        ItemStack gear = result.remove(1);
        result.onTake(player, gear);
        check(gear.getTagEnchantments().getLevel(holder) == 1 && !menu.getSlot(0).hasItem()
                && !menu.getSlot(1).hasItem() && player.experienceLevel == before - cost, "anvil transaction");
        return gear;
    }

    private static void survey(ServerPlayer player, ItemStack cap, ItemStack roseCap) {
        var world = player.serverLevel();
        BlockPos pos = player.blockPosition().above(14);
        var before = world.getBlockState(pos);
        check(before.isAir() && world.getBlockEntity(pos) == null, "test space occupied");
        var table = ResourceKey.create(Registries.LOOT_TABLE, id("chests/landmarks/brook_wheel"));
        var data = player.getPersistentData();
        check(!done(player, "chest_chime"), "fresh save required for compass checks");
        try {
            world.setBlock(pos, Blocks.CHEST.defaultBlockState(), Block.UPDATE_CLIENTS);
            var chest = (ChestBlockEntity) world.getBlockEntity(pos);
            check(chest != null, "chest placement");
            chest.setLootTable(table, 7129L);
            player.setItemSlot(EquipmentSlot.HEAD, ItemStack.EMPTY);
            player.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.COMPASS));
            player.setShiftKeyDown(true);
            check(!listen(player), "bare compass changed");
            player.setItemSlot(EquipmentSlot.HEAD, cap);
            player.setShiftKeyDown(false);
            check(!listen(player), "standing compass changed");
            player.setShiftKeyDown(true);
            check(TrailEnchantments.range(player) == 12 && listen(player) && !done(player, "chest_chime"),
                    "level I range");
            check(data.getLong(TrailEvents.NEXT_ECHO) == world.getGameTime() + 100, "miss cooldown");
            player.setItemSlot(EquipmentSlot.HEAD, roseCap);
            player.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.COMPASS));
            check(TrailEnchantments.range(player) == 16 && listen(player) && !done(player, "chest_chime"),
                    "cooldown bypass on gear swap");
            chest.setLootTable(ResourceKey.create(Registries.LOOT_TABLE, ResourceLocation.withDefaultNamespace(
                    "chests/simple_dungeon")), 7129L);
            data.remove(TrailEvents.NEXT_ECHO);
            check(listen(player) && !done(player, "chest_chime"), "unrelated chest detected");
            chest.setLootTable(null);
            data.remove(TrailEvents.NEXT_ECHO);
            check(listen(player) && !done(player, "chest_chime"), "opened chest detected");
            chest.setLootTable(table, 7129L);
            data.remove(TrailEvents.NEXT_ECHO);
            check(listen(player) && done(player, "chest_chime"), "unopened chest missed");
            check(table.equals(chest.getLootTable()) && chest.getLootTableSeed() == 7129L,
                    "scanning rolled or changed loot");
            LogUtils.getLogger().info("HARMONY_COMPASS_PASS distance=14.5 misses=bare/standing/12/cooldown/unrelated/open hit=16 lootSeed=7129");
        } finally {
            if (world.getBlockEntity(pos) instanceof ChestBlockEntity chest) chest.setLootTable(null);
            world.setBlock(pos, before, Block.UPDATE_CLIENTS);
        }
        check(world.getBlockState(pos) == before && world.getBlockEntity(pos) == null, "test chest cleanup");
    }

    private static boolean listen(ServerPlayer player) {
        return player.gameMode.useItem(player, player.level(), player.getMainHandItem(), InteractionHand.MAIN_HAND)
                .consumesAction();
    }

    private static void land(ServerPlayer player, ItemStack boots, ItemStack roseBoots) {
        player.setShiftKeyDown(false);
        player.setItemSlot(EquipmentSlot.FEET, boots);
        player.setItemSlot(EquipmentSlot.OFFHAND, new ItemStack(Items.LANTERN));
        check(distance(player, 9) == 9, "ordinary lantern activated");
        player.setItemSlot(EquipmentSlot.OFFHAND, item("cherry_blossom_lantern"));
        player.setItemSlot(EquipmentSlot.FEET, ItemStack.EMPTY);
        check(distance(player, 9) == 9, "unenchanted landing changed");
        player.setItemSlot(EquipmentSlot.FEET, boots);
        check(distance(player, 9) == 7 && distance(player, 2) == 2, "level I reduction or short fall");
        float health = player.getHealth();
        check(!player.causeFallDamage(4, 1, player.damageSources().fall()) && player.getHealth() == health
                && done(player, "light_landing") && !done(player, "precious_cargo"), "first assisted landing");
        player.setItemSlot(EquipmentSlot.MAINHAND, item("brook_wheel_keepsake"));
        check(distance(player, 9) == 6 && !done(player, "precious_cargo"), "unsafe fall counted");
        check(!player.causeFallDamage(6, 1, player.damageSources().fall()) && player.getHealth() == health
                && done(player, "precious_cargo"), "keepsake landing");
        player.setItemSlot(EquipmentSlot.FEET, roseBoots);
        check(distance(player, 9) == 5 && player.getMainHandItem().getCount() == 1
                && player.getOffhandItem().getCount() == 1, "effective level II or consumed items");
        player.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
        check(distance(player, 9) == 6, "rose boot reduction");
    }

    private static float distance(ServerPlayer player, float blocks) {
        return NeoForge.EVENT_BUS.post(new LivingFallEvent(player, blocks, 1)).getDistance();
    }

    private static boolean done(ServerPlayer player, String path) {
        var entry = player.server.getAdvancements().get(id("harmony/" + path));
        check(entry != null, "missing advancement " + path);
        return player.getAdvancements().getOrStartProgress(entry).isDone();
    }

    private static ItemStack item(String path) {
        return new ItemStack(BuiltInRegistries.ITEM.getOptional(id(path)).orElseThrow());
    }

    private static ResourceLocation id(String path) {
        return ResourceLocation.fromNamespaceAndPath("absmod", path);
    }

    private static void check(boolean success, String label) {
        if (!success) throw new IllegalStateException("Harmony verification: " + label);
    }
}
