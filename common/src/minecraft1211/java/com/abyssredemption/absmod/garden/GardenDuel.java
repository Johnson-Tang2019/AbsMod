package com.abyssredemption.absmod.garden;

import com.abyssredemption.absmod.arena.CherryArena;
import com.abyssredemption.absmod.spirit.BladeAdvancements;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.entity.npc.Villager;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.AABB;

public final class GardenDuel {
    public static final BlockPos GUIDE = new BlockPos(4, CherryArena.FLOOR, 38);
    private static final UUID GUIDE_ID = UUID.fromString("42509c4a-2ab4-441d-a0f2-6c2fc24d7253");
    private static final String OWNER = "absmod_duelist_owner";
    private static final BlockPos START = new BlockPos(0, CherryArena.FLOOR, 25);

    private GardenDuel() {}

    public static boolean guide(Entity entity) {
        return entity instanceof Villager && GUIDE_ID.equals(entity.getUUID()) && entity.level().dimension() == CherryArena.DIMENSION;
    }

    public static void ensureGuide(ServerLevel level) {
        if (level.players().isEmpty() || !level.isPositionEntityTicking(GUIDE)) return;
        var current = level.getEntity(GUIDE_ID);
        if (current != null) {
            if (current.distanceToSqr(GUIDE.getCenter()) > 1) current.teleportTo(GUIDE.getX()+.5, GUIDE.getY(), GUIDE.getZ()+.5);
            return;
        }
        var guide = new Villager(EntityType.VILLAGER, level);
        guide.setUUID(GUIDE_ID);
        guide.setCustomName(Component.translatable("garden.absmod.guide"));
        guide.setCustomNameVisible(true);
        guide.setInvulnerable(true);
        guide.setNoAi(true);
        guide.setSilent(true);
        guide.setPersistenceRequired();
        guide.moveTo(GUIDE.getX()+.5, GUIDE.getY(), GUIDE.getZ()+.5, 90, 0);
        level.addFreshEntity(guide);
    }

    public static boolean opponent(Entity entity) {
        return entity instanceof Husk && entity.getPersistentData().hasUUID(OWNER);
    }

    public static boolean belongsTo(Entity entity, Entity player) {
        return opponent(entity) && player instanceof ServerPlayer && player.getUUID().equals(entity.getPersistentData().getUUID(OWNER));
    }

    public static boolean melee(DamageSource damage) {
        return damage.getDirectEntity() == damage.getEntity() && damage.getEntity() instanceof LivingEntity
                && (damage.is(DamageTypes.PLAYER_ATTACK) || damage.is(DamageTypes.MOB_ATTACK)
                || damage.is(DamageTypes.MOB_ATTACK_NO_AGGRO));
    }

    public static void meet(ServerPlayer player) {
        var level = player.serverLevel();
        BladeAdvancements.award(player, "meet_guide");
        if (GardenPath.unlocked(player) || GardenPath.done(player, "garden_duel")) {
            GardenPath.reward(player);
            return;
        }
        if (!GardenPath.done(player, "cherry_harvest") || !GardenPath.done(player, "light_incense")) {
            GardenPath.message(player, "errand");
            return;
        }
        if (level.getDifficulty() == Difficulty.PEACEFUL || player.isCreative() || player.isSpectator()) {
            GardenPath.message(player, "difficulty");
            return;
        }
        var rivals = level.getEntitiesOfClass(Husk.class, new AABB(START).inflate(90), mob -> belongsTo(mob, player));
        if (!rivals.isEmpty()) {
            GardenPath.message(player, "ongoing");
            return;
        }
        var guard = new Husk(EntityType.HUSK, level);
        guard.getPersistentData().putUUID(OWNER, player.getUUID());
        guard.setCustomName(Component.translatable("garden.absmod.rival", player.getName()));
        guard.setCustomNameVisible(true);
        guard.moveTo(START.getX()+.5, START.getY(), START.getZ()+.5, 0, 0);
        guard.setItemSlot(EquipmentSlot.MAINHAND, new ItemStack(Items.WOODEN_SWORD));
        guard.setDropChance(EquipmentSlot.MAINHAND, 0);
        guard.setCanPickUpLoot(false);
        guard.setPersistenceRequired();
        guard.setTarget(player);
        if (level.addFreshEntity(guard)) GardenPath.message(player, "begin");
    }

    public static void maintain(Husk guard) {
        if (!guard.isAlive()) return;
        var owner = guard.level().getPlayerByUUID(guard.getPersistentData().getUUID(OWNER));
        if (owner == null || !owner.isAlive() || owner.isSpectator() || owner.isCreative()
                || guard.level().dimension() != CherryArena.DIMENSION || owner.distanceToSqr(0,CherryArena.FLOOR,0) > 44*44
                || guard.tickCount >= 2400) {
            if (owner instanceof ServerPlayer player && player.isAlive()) GardenPath.message(player, "retry");
            guard.discard();
            return;
        }
        if (guard.getTarget() != owner) guard.setTarget(owner);
    }
}
