package com.abyssredemption.absmod.neoforge;

import com.abyssredemption.absmod.item.Petalweaver;
import com.abyssredemption.absmod.spirit.BladeSoulService;
import com.abyssredemption.absmod.spirit.BladeSoulStore;
import com.tacz.guns.api.item.builder.AmmoItemBuilder;
import com.tacz.guns.api.item.builder.GunItemBuilder;
import com.tacz.guns.api.item.gun.FireMode;
import com.tacz.guns.util.DefaultGunAttachments;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.data.worldgen.features.TreeFeatures;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.RandomSource;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

import java.util.Set;

import static com.abyssredemption.absmod.neoforge.MoonveilVerification.check;

/** A bright, open platform above terrain, only built in the opt-in disposable test world. */
final class MoonveilGarden {
    static final BlockPos ALTAR = new BlockPos(0, 225, 0);
    static final BlockPos SECOND = ALTAR.south(6);

    private MoonveilGarden() {}

    static ItemStack stack(String path, int count) {
        var item = BuiltInRegistries.ITEM.get(Petalweaver.id(path));
        check(item != Items.AIR, "missing absmod:" + path);
        return new ItemStack(item, count);
    }

    static void prepare(ServerPlayer player) {
        var level = player.server.overworld();
        level.setWeatherParameters(6000, 0, false, false);
        level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, player.server);
        player.server.setDifficulty(Difficulty.NORMAL, true);
        level.setDayTime(6000);
        plant(level);
        player.stopRiding();
        player.setGameMode(GameType.SURVIVAL);
        player.removeAllEffects();
        player.setHealth(player.getMaxHealth());
        player.getFoodData().setFoodLevel(20);
        move(player, .5, 3.5);
        var bag = player.getInventory();
        bag.clearContent();
        bag.selected = 0;
        var blade = stack("meow_blade_stage_5", 1);
        BladeSoulService.initialize(BladeSoulStore.forInitialization(player.server), blade, player.getUUID());
        var gun = Petalweaver.id("blossom_gun_stage_9");
        bag.setItem(0, stack("cherry_crystal", 3));
        bag.setItem(1, blade);
        bag.setItem(2, GunItemBuilder.create().setCount(1).setId(gun).setFireMode(FireMode.AUTO)
                .putAllVirtualAttachment(DefaultGunAttachments.defaults(gun)).setAmmoCount(40).build(level.registryAccess()));
        bag.setItem(3, stack("blossom_bow_stage_9", 1));
        bag.setItem(4, stack("blossom_staff_stage_9", 1));
        bag.setItem(6, new ItemStack(Items.ARROW, 32));
        bag.setItem(7, AmmoItemBuilder.create().setId(Petalweaver.AMMO).setCount(64).build());
        player.setItemInHand(InteractionHand.OFF_HAND, stack("fragrant_cherry_blossom", 3));
        player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.DIAMOND_HELMET));
        player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.DIAMOND_CHESTPLATE));
        player.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.DIAMOND_LEGGINGS));
        player.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.DIAMOND_BOOTS));
        player.inventoryMenu.broadcastFullState();
    }

    static void move(ServerPlayer player, double x, double z) {
        check(Math.hypot(x - .5, z - .5) < 17, "player outside garden");
        player.teleportTo(player.server.overworld(), x, ALTAR.getY() + 1, z, Set.of(), 180, 0);
        player.setDeltaMovement(Vec3.ZERO);
        player.fallDistance = 0;
    }

    static void offer(ServerPlayer player, BlockPos pos, int remaining) {
        var level = player.serverLevel();
        check(player.gameMode.getGameModeForPlayer() == GameType.SURVIVAL && level.getDifficulty() == Difficulty.NORMAL,
                "expected survival / normal difficulty");
        check(player.canInteractWithBlock(pos, 0), "altar out of reach");
        player.setShiftKeyDown(true);
        try {
            player.gameMode.useItemOn(player, level, player.getMainHandItem(), InteractionHand.MAIN_HAND,
                    new BlockHitResult(pos.getCenter().add(0, .5, 0), Direction.UP, pos, false));
        } finally {
            player.setShiftKeyDown(false);
        }
        check(player.getMainHandItem().getCount() == remaining && player.getOffhandItem().getCount() == remaining,
                "offer cost at " + pos + " expected " + remaining + " of each, found "
                        + player.getMainHandItem() + " / " + player.getOffhandItem());
    }

    private static void plant(ServerLevel level) {
        for (int x = -23; x <= 23; x++) {
            for (int z = -23; z <= 23; z++) {
                var pos = ALTAR.offset(x, 0, z);
                double r = Math.hypot(x, z);
                if (r > 23) continue;
                var floor = r >= 17 ? Blocks.GRASS_BLOCK : Blocks.CHERRY_PLANKS;
                if (Math.abs(r - 15) < 1 || Math.abs(r - 9) < .6) floor = Blocks.SMOOTH_QUARTZ;
                if (r < 5 || Math.abs(r - 13) < .5) floor = Blocks.STRIPPED_CHERRY_WOOD;
                if (r < 18 && Math.floorMod(x, 5) == 2 && Math.floorMod(z, 5) == 2) floor = Blocks.SEA_LANTERN;
                level.setBlock(pos, floor.defaultBlockState(), 2);
            }
        }
        var random = RandomSource.create(918L);
        var tree = level.registryAccess().registryOrThrow(Registries.CONFIGURED_FEATURE).getOrThrow(TreeFeatures.CHERRY);
        for (int i = 0; i < 16; i++) {
            double angle = i * Math.PI / 8;
            int radius = 19 + i % 3;
            var base = ALTAR.offset((int) Math.round(radius * Math.cos(angle)), 1,
                    (int) Math.round(radius * Math.sin(angle)));
            tree.place(level, level.getChunkSource().getGenerator(), random, base);
            var lamp = ALTAR.offset((int) Math.round(17 * Math.cos(angle + .15)), 1,
                    (int) Math.round(17 * Math.sin(angle + .15)));
            level.setBlockAndUpdate(lamp, Blocks.CHERRY_FENCE.defaultBlockState());
            level.setBlockAndUpdate(lamp.above(), Blocks.LANTERN.defaultBlockState());
        }
        level.setBlockAndUpdate(ALTAR, Blocks.CHERRY_LOG.defaultBlockState());
        level.setBlockAndUpdate(SECOND, Blocks.CHERRY_LOG.defaultBlockState());
    }
}
