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
import net.minecraft.world.phys.AABB;

public final class GardenDuel {
    public static final BlockPos GUIDE = new BlockPos(4, CherryArena.FLOOR, 38);
    private static final UUID GUIDE_ID = UUID.fromString("42509c4a-2ab4-441d-a0f2-6c2fc24d7253");

    private static final BlockPos START = new BlockPos(0, CherryArena.FLOOR, 25);

    private GardenDuel() {}

    public static boolean guide(Entity entity) {
        return entity instanceof GardenGuide && GUIDE_ID.equals(entity.getUUID()) && entity.level().dimension() == CherryArena.DIMENSION;
    }

    /** Only the two markers written by 0.13.0 are eligible for retirement. */
    public static boolean legacy(Entity entity) {
        return entity.level().dimension() == CherryArena.DIMENSION
                && ((entity.getType() == EntityType.VILLAGER && GUIDE_ID.equals(entity.getUUID()))
                || (entity.getType() == EntityType.HUSK && entity.getPersistentData().hasUUID("absmod_duelist_owner")));
    }

    public static void ensureGuide(ServerLevel level) {
        if (level.players().isEmpty() || !level.isPositionEntityTicking(GUIDE)) return;
        var current = level.getEntity(GUIDE_ID);
        if (current != null) {
            if (current.distanceToSqr(GUIDE.getCenter()) > 1) current.teleportTo(GUIDE.getX()+.5, GUIDE.getY(), GUIDE.getZ()+.5);
            return;
        }
        var guide = new GardenGuide(GardenGuide.type(), level);
        guide.setUUID(GUIDE_ID);
        guide.setCustomName(Component.translatable("garden.absmod.guide"));
        guide.setCustomNameVisible(true);
        guide.setInvulnerable(true);
        guide.setSilent(true);
        guide.setPersistenceRequired();
        guide.moveTo(GUIDE.getX()+.5, GUIDE.getY(), GUIDE.getZ()+.5, 90, 0);
        level.addFreshEntity(guide);
    }

    public static boolean opponent(Entity entity) {
        return entity instanceof TrialGuard;
    }

    public static boolean belongsTo(Entity entity, Entity player) {
        return entity instanceof TrialGuard guard && guard.belongsTo(player);
    }

    public static boolean melee(DamageSource damage) {
        return damage.getDirectEntity() == damage.getEntity() && damage.getEntity() instanceof LivingEntity
                && (damage.is(DamageTypes.PLAYER_ATTACK) || damage.is(DamageTypes.MOB_ATTACK)
                || damage.is(DamageTypes.MOB_ATTACK_NO_AGGRO));
    }

    public static void meet(ServerPlayer player) {
        var level = player.serverLevel();
        BladeAdvancements.award(player, "meet_guide");
        boolean advanced = GardenPath.unlocked(player);
        if (advanced) {
            if (!player.isShiftKeyDown()) {
                GardenPath.report(player);
                return;
            }
            if (!GardenPath.done(player, "first_meditation")) {
                GardenPath.message(player, "meditate");
                return;
            }
        } else if (GardenPath.done(player, "garden_duel")) {
            GardenPath.reward(player);
            return;
        } else if (!GardenPath.done(player, "cherry_harvest") || !GardenPath.done(player, "light_incense")) {
            GardenPath.message(player, !GardenPath.done(player, "cherry_harvest") ? "need_wood" : "need_scent");
            return;
        }
        if (level.getDifficulty() == Difficulty.PEACEFUL || player.isCreative() || player.isSpectator()) {
            GardenPath.message(player, "difficulty");
            return;
        }
        var rivals = level.getEntitiesOfClass(TrialGuard.class, new AABB(START).inflate(95), mob -> mob.isAlive() && belongsTo(mob, player));
        if (!rivals.isEmpty()) {
            GardenPath.message(player, "ongoing");
            return;
        }
        var guard = new TrialGuard(TrialGuard.type(), level);
        guard.challenge(player, advanced);
        guard.moveTo(START.getX()+.5, START.getY(), START.getZ()+.5, 0, 0);
        if (level.addFreshEntity(guard)) GardenPath.message(player, advanced ? "spar" : "begin");
    }
}
