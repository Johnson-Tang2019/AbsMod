package com.abyssredemption.absmod.garden;

import com.abyssredemption.absmod.arena.CherryArena;
import java.util.UUID;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.*;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.*;
import net.minecraft.world.entity.ai.attributes.*;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** A transient personal opponent. A fixed aim and one hit frame make each cut dodgeable. */
public final class TrialGuard extends PathfinderMob implements Enemy {
    private static final ResourceLocation ID = ResourceLocation.parse("absmod:trial_guard");
    private static final EntityDataAccessor<Integer> STANCE = SynchedEntityData.defineId(TrialGuard.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Long> SINCE = SynchedEntityData.defineId(TrialGuard.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Float> FACING = SynchedEntityData.defineId(TrialGuard.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Boolean> ADVANCED = SynchedEntityData.defineId(TrialGuard.class, EntityDataSerializers.BOOLEAN);
    public static final int PURSUE = 0, DRAW = 1, CLEAVE = 2, RECOVER = 3;
    private UUID owner;
    private Vec3 aim = Vec3.ZERO;
    private int sequence;

    public TrialGuard(EntityType<? extends TrialGuard> type, Level level) {
        super(type, level);
        setPersistenceRequired();
    }

    public static EntityType<TrialGuard> create() {
        return EntityType.Builder.of(TrialGuard::new, MobCategory.MISC).sized(.76F, 2.05F)
                .eyeHeight(1.77F).noSave().clientTrackingRange(9).build(ID.toString());
    }

    @SuppressWarnings("unchecked")
    public static EntityType<TrialGuard> type() {
        return (EntityType<TrialGuard>) BuiltInRegistries.ENTITY_TYPE.get(ID);
    }

    public static AttributeSupplier.Builder attributes() {
        return createMobAttributes().add(Attributes.MAX_HEALTH, 24).add(Attributes.ARMOR, 2)
                .add(Attributes.MOVEMENT_SPEED, .27).add(Attributes.FOLLOW_RANGE, 64)
                .add(Attributes.KNOCKBACK_RESISTANCE, .35);
    }

    @Override protected void defineSynchedData(SynchedEntityData.Builder builder) {
        super.defineSynchedData(builder);
        builder.define(STANCE, PURSUE);
        builder.define(SINCE, 0L);
        builder.define(ADVANCED, false);
        builder.define(FACING, 0F);
    }

    void challenge(ServerPlayer player, boolean advanced) {
        owner = player.getUUID();
        entityData.set(ADVANCED, advanced);
        if (advanced) {
            getAttribute(Attributes.MAX_HEALTH).setBaseValue(40);
            setHealth(getMaxHealth());
        }
        setCustomName(Component.translatable(advanced ? "garden.absmod.master" : "garden.absmod.rival", player.getName()));
        setCustomNameVisible(true);
        setTarget(player);
    }

    public boolean belongsTo(Entity player) {
        return player instanceof ServerPlayer && player.getUUID().equals(owner);
    }

    @Override public boolean isPushable() { return false; }
    @Override public boolean canBeLeashed() { return false; }
    @Override public boolean hurt(DamageSource source, float amount) {
        return belongsTo(source.getEntity()) && GardenDuel.melee(source) && super.hurt(source, amount);
    }

    public float lockedYaw() { return entityData.get(FACING); }
    public boolean advanced() { return entityData.get(ADVANCED); }
    public int stance() { return entityData.get(STANCE); }
    public float elapsed(float partial) { return level().getGameTime() - entityData.get(SINCE) + partial; }
    public int preparation() { return stance() == CLEAVE ? 22 : 14; }

    private void enter(int stance) {
        entityData.set(STANCE, stance);
        entityData.set(SINCE, level().getGameTime());
    }

    @Override public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel level) || !isAlive()) return;
        var challenger = owner == null ? null : level.getPlayerByUUID(owner);
        if (!(challenger instanceof ServerPlayer player) || !player.isAlive() || player.isSpectator() || player.isCreative()
                || level.dimension() != CherryArena.DIMENSION || level.getDifficulty() == Difficulty.PEACEFUL
                || player.distanceToSqr(0, CherryArena.FLOOR, 0) > 44 * 44 || tickCount >= 2400) {
            if (challenger instanceof ServerPlayer p && p.isAlive()) GardenPath.message(p, "retry");
            discard();
            return;
        }
        if (isNoAi()) return;
        if (tickCount % 20 == 0 && stance() == PURSUE) {
            player.displayClientMessage(Component.translatable("garden.absmod.clock",
                    (2400 - tickCount) / 20, (int)Math.ceil(getHealth())), true);
        }
        if (stance() == PURSUE) {
            getLookControl().setLookAt(player, 45, 35);
            if (tickCount < 20) return;
            if (distanceToSqr(player) > 2.7 * 2.7 || !hasLineOfSight(player)) {
                if (tickCount % 6 == 0 || getNavigation().isDone()) getNavigation().moveTo(player, advanced() ? 1.17 : 1);
                return;
            }
            getNavigation().stop();
            aim = player.position().subtract(position()).multiply(1, 0, 1).normalize();
            if (aim.lengthSqr() < .1) aim = new Vec3(0, 0, 1);
            entityData.set(FACING, (float)Math.toDegrees(Math.atan2(-aim.x, aim.z)));
            enter(advanced() && (++sequence % 2 == 0) ? CLEAVE : DRAW);
            player.displayClientMessage(Component.translatable(stance() == CLEAVE ? "garden.absmod.retreat" : "garden.absmod.sidestep"), true);
        }
        float facing = lockedYaw();
        setYRot(facing);
        setYHeadRot(facing);
        yBodyRot = facing;
        if (stance() == RECOVER) {
            if (elapsed(0) >= (advanced() ? 13 : 21)) enter(PURSUE);
            return;
        }
        boolean sweep = stance() == CLEAVE;
        double reach = sweep ? 3.6 : 3.1;
        if (tickCount % 3 == 0) {
            for (int i = -5; i <= 5; i++) {
                var point = sweep ? aim.yRot(i * .29F).scale(reach) : aim.scale((i + 6) * reach / 11);
                level.sendParticles(ParticleTypes.CHERRY_LEAVES, getX()+point.x, getY()+.22, getZ()+point.z, 1, 0, .04, 0, .01);
            }
        }
        if (elapsed(0) < preparation()) return;
        var delta = player.position().subtract(position());
        var flat = delta.multiply(1, 0, 1);
        double along = flat.dot(aim);
        if (hasLineOfSight(player) && Math.abs(delta.y) < 1.8 && flat.lengthSqr() <= reach * reach
                && along >= 0 && (sweep || flat.subtract(aim.scale(along)).lengthSqr() <= .85 * .85)) {
            player.hurt(damageSources().mobAttack(this), sweep ? 7 : 4);
        }
        level.sendParticles(ParticleTypes.SWEEP_ATTACK, getX()+aim.x, getY()+1.1, getZ()+aim.z, 1, 0, 0, 0, 0);
        enter(RECOVER);
    }
}
