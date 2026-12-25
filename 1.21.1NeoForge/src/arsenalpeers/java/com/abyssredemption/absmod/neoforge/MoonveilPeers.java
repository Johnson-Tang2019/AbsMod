package com.abyssredemption.absmod.neoforge;

import com.abyssredemption.absmod.boss.GuardianKind;
import com.abyssredemption.absmod.boss.GuardianRewards;
import com.abyssredemption.absmod.boss.MoonveilHart;
import com.abyssredemption.absmod.item.Petalweaver;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;

/** Each reward check uses two connected survival players. Gear, player placement and inputs are scripted. */
final class MoonveilPeers {
    private static final BlockPos LOG = new BlockPos(0, 129, 4);
    private static final AABB AREA = new AABB(LOG).inflate(28);
    private MoonveilHart hart;
    private int round, tick, next, end;
    private boolean lateJoin;
    private ServerPlayer disconnected;
    private int freeSlotAt;

    private static void require(boolean ok, String msg) {
        if (!ok) throw new AssertionError("Moonveil multiplayer: " + msg);
    }

    private static Item item(String path) {
        return BuiltInRegistries.ITEM.getOptional(Petalweaver.id(path)).orElseThrow();
    }

    private static boolean completed(ServerPlayer player, String key) {
        var advancement = player.server.getAdvancements().get(Petalweaver.id("progression/moonveil_" + key));
        return player.getAdvancements().getOrStartProgress(advancement).isDone();
    }

    private static void move(ServerPlayer player, double x, double z) {
        player.teleportTo(player.server.overworld(), x, 130, z, Set.of(), 0, 2);
    }

    private void call(ServerLevel level, ServerPlayer owner, ServerPlayer guest) {
        round++;
        level.setDayTime(15000);
        for (var player : java.util.List.of(owner, guest)) {
            player.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.DIAMOND_HELMET));
            player.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.DIAMOND_CHESTPLATE));
            player.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.DIAMOND_LEGGINGS));
            player.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.DIAMOND_BOOTS));
            player.setHealth(player.getMaxHealth());
            player.getFoodData().setFoodLevel(20);
        }
        move(owner, .5, 1.5);
        move(guest, -4.5, .5);
        owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item("cherry_crystal")));
        owner.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(item("fragrant_cherry_blossom")));
        owner.setShiftKeyDown(true);
        try {
            owner.gameMode.useItemOn(owner, level, owner.getMainHandItem(), InteractionHand.MAIN_HAND,
                    new BlockHitResult(LOG.getCenter().add(0,.5,0), Direction.UP, LOG, false));
        } finally {
            owner.setShiftKeyDown(false);
        }
        var harts = level.getEntitiesOfClass(MoonveilHart.class, AREA, MoonveilHart::isAlive);
        require(harts.size() == 1 && owner.getMainHandItem().isEmpty() && owner.getOffhandItem().isEmpty(),
                "summon " + round + " " + harts.size());
        hart = harts.getFirst();
        require(hart.getHealth() == 320 && !hart.isNoAi(), "full health and AI");
        owner.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item("dark_blossom_staff_stage_8")));
        if (round == 2) {
            guest.setItemInHand(InteractionHand.MAIN_HAND, new ItemStack(item("dark_blossom_staff_stage_8")));
            for (int i = 0; i < guest.getInventory().items.size(); ++i) {
                if (guest.getInventory().getItem(i).isEmpty())
                    guest.getInventory().setItem(i, new ItemStack(Items.CHERRY_PLANKS, 64));
            }
        }
        move(owner, .5, -3.5);
        next = tick + 15;
        System.out.println("MOONVEIL_PEER_CALL " + round);
    }

    private void cast(ServerPlayer p, ServerPlayer ally, boolean guest) {
        // Keep both players on the inward side of the target and out of each other's line of fire.
        var inward = LOG.getCenter().subtract(hart.position()).multiply(1, 0, 1);
        if (inward.lengthSqr() < 4) inward = new net.minecraft.world.phys.Vec3(0, 0, -1);
        var lane = inward.normalize().scale(7);
        var offset = lane.yRot(guest ? -.52F : .52F);
        var other = lane.yRot(guest ? .52F : -.52F);
        double dx = offset.x;
        double dz = offset.z;
        move(ally, hart.getX() + other.x, hart.getZ() + other.z);
        move(p, hart.getX() + dx, hart.getZ() + dz);
        p.setYRot((float) Math.toDegrees(Math.atan2(dx,-dz)));
        p.setXRot(3);
        var held = p.getMainHandItem();
        float before = hart.getHealth();
        require(held.getItem().use(p.level(), p, InteractionHand.MAIN_HAND).getResult().consumesAction(), "cast");
        require(hart.getHealth() < before, "missed " + hart.position() + " from " + p.position());
        next = tick + 40;
    }

    private void checkRewards(ServerLevel level, ServerPlayer owner, ServerPlayer guest) {
        var prize = item("moonveil_heart");
        require(owner.getInventory().countItem(prize) == round && completed(owner, "victory"), "owner reward");
        if (round == 1) {
            require(!completed(guest,"call") && !completed(guest,"victory")
                    && guest.getInventory().countItem(prize) == 0 && guest.getHealth() == guest.getMaxHealth(),
                    "observer got credit or took damage");
            System.out.println("MOONVEIL_OBSERVER_PASS untouched, no credit");
        } else {
            require(lateJoin && completed(guest,"call") && completed(guest,"phase") && completed(guest,"victory"),
                    "credit after late join");
            var items = level.getEntitiesOfClass(ItemEntity.class, AREA, e -> e.getItem().is(prize));
            require(items.isEmpty() && guest.getInventory().countItem(prize) == 0
                    && GuardianRewards.pending(guest, GuardianKind.MOONVEIL_HART) == 1
                    && GuardianRewards.pending(owner, GuardianKind.MOONVEIL_HART) == 0, "secure pending reward");
            disconnected = guest;
            System.out.println("MOONVEIL_DELAYED full bag, no item entity, reconnecting");
            guest.connection.disconnect(net.minecraft.network.chat.Component.literal("PETAL_REJOIN"));
        }
    }

    boolean tick(ServerPlayer owner, ServerPlayer guest) {
        var level = owner.server.overworld();
        if (disconnected != null) {
            if (guest == disconnected || guest.tickCount < 30) return false;
            require(guest.getUUID().equals(disconnected.getUUID()), "not the same profile");
            var kind = GuardianKind.MOONVEIL_HART;
            var gift = item(kind.trophy());
            if (freeSlotAt == 0) {
                require(GuardianRewards.pending(guest, kind) == 1 && completed(guest, "victory")
                        && guest.getInventory().getFreeSlot() < 0, "pending reward after relog");
                guest.getInventory().setItem(7, ItemStack.EMPTY);
                freeSlotAt = guest.tickCount;
                return false;
            }
            if (guest.tickCount - freeSlotAt < 46) return false;
            require(guest.getInventory().countItem(gift) == 1 && GuardianRewards.pending(guest, kind) == 0
                    && owner.getInventory().countItem(gift) == 2, "single delayed delivery");
            disconnected = null;
            System.out.println("MOONVEIL_COOP_PASS late join, full bag, relog, one delivery to contributor");
        }
        require(++tick < 1100 && owner.isAlive() && guest.isAlive(), "battle timeout or player death at " + tick + " HP=" + owner.getHealth() + "/" + guest.getHealth());
        if (tick == 1) {
            for (int x=-22; x<=22; x++) for (int z=-18; z<=26; z++) {
                var floor = new BlockPos(x, 129, z);
                var material = Math.floorMod(x, 5) == 0 && Math.floorMod(z, 5) == 0
                        ? Blocks.SEA_LANTERN : Blocks.CHERRY_PLANKS;
                level.setBlock(floor, material.defaultBlockState(), 2);
                for (int i=1; i<=2; ++i) level.removeBlock(floor.above(i), false);
            }
            level.setBlockAndUpdate(LOG, Blocks.CHERRY_LOG.defaultBlockState());
            move(owner, .5, 1.5);
            move(guest, -4.5, .5);
            next = 35;
        }
        if (round == 3) {
            if (tick < end) return false;
            require(hart.isRemoved() && owner.getInventory().countItem(item("moonveil_heart")) == 2
                    && guest.getInventory().countItem(item("moonveil_heart")) == 1, "retreat or double payout");
            System.out.println("MOONVEIL_RETREAT_PASS empty party, no extra heart");
            return true;
        }
        if (hart == null) {
            if (tick >= next) {
                call(level, owner, guest);
                if (round == 3) {
                    move(owner, .5, 41.5);
                    end = tick + 4;
                }
            }
        } else if (!hart.isAlive()) {
            checkRewards(level, owner, guest);
            hart = null;
            next = tick + 46;
        } else if (hart.stance() == MoonveilHart.Stance.STARFALL && hart.stanceTicks() == 3) {
            move(owner, owner.getX() > .5 ? owner.getX()-5 : owner.getX()+5, owner.getZ());
            if (lateJoin) move(guest, guest.getX() > .5 ? guest.getX()-5 : guest.getX()+5, guest.getZ());
        } else if (tick >= next && hart.stance() != MoonveilHart.Stance.ASCEND
                && hart.stance() != MoonveilHart.Stance.CHARGE) {
            if (round == 2 && hart.awakened() && !lateJoin) {
                require(!completed(guest, "phase"), "spectator phase credit");
                cast(guest, owner, true);
                require(completed(guest, "phase") && completed(guest, "call"), "late join progress");
                lateJoin = true;
            } else {
                cast(owner, guest, false);
            }
        }
        return false;
    }
}
