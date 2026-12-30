package com.abyssredemption.absmod.boss;

import com.abyssredemption.absmod.boss.MoonveilHart.Stance;
import com.abyssredemption.absmod.landmark.TreasureHunt;
import com.abyssredemption.absmod.landmark.TreasureRules;
import com.abyssredemption.absmod.spirit.BladeAdvancements;
import com.abyssredemption.absmod.survey.Homecoming;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerBossEvent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.BossEvent;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

/** Shared encounter lifecycle. Admission uses live players, and a health change records contribution. */
public abstract class GuardianEncounter extends PathfinderMob implements Enemy {
    private static final Stance[] STANCES = Stance.values();
    private static final EntityDataAccessor<Integer> STANCE = SynchedEntityData.defineId(GuardianEncounter.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> PREVIOUS = SynchedEntityData.defineId(GuardianEncounter.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> LENGTH = SynchedEntityData.defineId(GuardianEncounter.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Long> START = SynchedEntityData.defineId(GuardianEncounter.class, EntityDataSerializers.LONG);
    private static final EntityDataAccessor<Float> FACING = SynchedEntityData.defineId(GuardianEncounter.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Boolean> AWAKENED = SynchedEntityData.defineId(GuardianEncounter.class, EntityDataSerializers.BOOLEAN);

    private static final EntityDataAccessor<CompoundTag> AREAS =
            SynchedEntityData.defineId(GuardianEncounter.class, EntityDataSerializers.COMPOUND_TAG);
    private List<GuardianZone> warnings = List.of();

    // PROPOSED shared limits for an altar and its active party.
    private static final double RADIUS = 32;
    private static final int TIMEOUT = 5 * 60 * 20;
    private final GuardianKind kind;
    private final ServerBossEvent bar;
    private final Set<ServerPlayer> participants = new LinkedHashSet<>();
    private final Set<UUID> contributors = new HashSet<>();
    private Vec3 anchor;
    private boolean finished;
    private SoloAttempt solo;
    DuelChallenge duel;
    private GuardianDamage.Track roleDamage;
    private TreasureHunt.Duel treasure;
    private Homecoming.Duel homecoming;
    protected Vec3 direction = Vec3.ZERO;
    protected int sequence, turn;

    protected GuardianEncounter(EntityType<? extends GuardianEncounter> type, Level level, GuardianKind kind) {
        super(type, level);
        this.kind = kind;
        var color = kind.dimension() == Level.NETHER ? BossEvent.BossBarColor.RED
                : kind.dimension() == Level.END ? BossEvent.BossBarColor.PURPLE : BossEvent.BossBarColor.PINK;
        this.bar = new ServerBossEvent(title(), color, BossEvent.BossBarOverlay.PROGRESS);
    }

    public final GuardianKind kind() { return kind; }

    private Component title() {
        var text = Component.literal(kind.rankLabel() + " · ").append(Component.translatable("entity.absmod." + kind.id()));
        if (awakened()) text.append(" · ").append(Component.translatable("guardian.absmod.awakened"));
        int left = (TIMEOUT - tickCount + 19) / 20;
        if (left <= 60) text.append(" · ").append(Component.translatable("guardian.absmod.seconds_left", left));
        return text;
    }

    @Override
    protected void defineSynchedData(SynchedEntityData.Builder data) {
        super.defineSynchedData(data);
        data.define(STANCE, Stance.IDLE.ordinal());
        data.define(PREVIOUS, Stance.IDLE.ordinal());
        data.define(LENGTH, 22);
        data.define(START, 0L);
        data.define(FACING, 0F);
        data.define(AWAKENED, false);
        data.define(AREAS, new CompoundTag());
    }

    @Override
    public void onSyncedDataUpdated(EntityDataAccessor<?> key) {
        super.onSyncedDataUpdated(key);
        if (key == AREAS && level().isClientSide) warnings = GuardianZone.decode(entityData.get(AREAS));
    }

    public final List<GuardianZone> warnings() {
        return warnings;
    }

    protected final void telegraph(List<GuardianZone> areas) {
        warnings = List.copyOf(areas);
        entityData.set(AREAS, GuardianZone.encode(warnings));
    }

    public Stance stance() { return STANCES[entityData.get(STANCE)]; }
    public Stance previousStance() { return STANCES[entityData.get(PREVIOUS)]; }
    public int stanceTicks() { return (int) Math.max(0, level().getGameTime() - entityData.get(START)); }
    public int stanceDuration() { return entityData.get(LENGTH); }
    public boolean awakened() { return entityData.get(AWAKENED); }
    public float lockedYaw() { return entityData.get(FACING); }

    public float progress(float partialTick) {
        return Mth.clamp((stanceTicks() + partialTick) / stanceDuration(), 0, 1);
    }

    @Override public boolean isPushable() { return false; }
    // NeoForge's fluid-aware overload delegates to this portable entity hook.
    @SuppressWarnings("deprecation")
    @Override public boolean isPushedByFluid() { return false; }
    @Override public boolean canBeLeashed() { return false; }
    @Override public boolean canUsePortal(boolean ignorePassengers) { return false; }
    @Override public boolean canChangeDimensions(Level from, Level to) { return false; }
    @Override protected boolean canRide(Entity vehicle) { return false; }
    @Override protected boolean canAddPassenger(Entity passenger) { return false; }
    @Override public boolean canTrample(BlockState state, BlockPos pos, float distance) { return false; }

    void prepare(Vec3 origin, ServerPlayer player) {
        setPersistenceRequired();
        anchor = origin;
        moveTo(origin.x, origin.y, origin.z, 0, 0);
        lock(player);
        face();
    }

    /** The delayed mastery claim may read this result, but cannot create a victory. */
    public final boolean confirmsTreasure(ServerPlayer player, TreasureRules.Book page) {
        return treasure != null && treasure.confirms(player, page);
    }

    public final boolean confirmsHomecoming(ServerPlayer player, UUID round) {
        return homecoming != null && homecoming.confirms(player, round);
    }

    void start(ServerPlayer player) {
        solo = new SoloAttempt(player.getUUID());
        duel = DuelChallenge.start(this, player);
        roleDamage = new GuardianDamage.Track(getHealth());
        treasure = TreasureHunt.summoned(player, this);
        homecoming = Homecoming.summoned(player, this);
        participants.add(player);
        bar.addPlayer(player);
        enter(Stance.IDLE, 22, null);
        sound(SoundEvents.AMETHYST_BLOCK_RESONATE, 1.1F);
        MoonveilSigns.bloom((ServerLevel) level(), position());
    }

    boolean conflicts(Vec3 origin, ServerPlayer player) {
        return isAlive() && (distanceToSqr(origin) < 48 * 48 || anchor != null && anchor.distanceToSqr(origin) < 48 * 48
                || participants.contains(player));
    }

    private boolean present(ServerPlayer player) {
        return !finished && anchor != null && player.level() == level() && level().dimension() == kind.dimension()
                && level().getDifficulty() != Difficulty.PEACEFUL && MoonveilRitual.survival(player)
                && player.distanceToSqr(anchor) <= RADIUS * RADIUS && !isAlliedTo(player) && !player.isAlliedTo(this);
    }

    // Use the same reachability in both directions. A high pillar or low barricade is cover, not a firing perch.
    private boolean canEngage(ServerPlayer player) {
        return present(player) && Math.abs(player.getY() - getY()) <= 2 && hasLineOfSight(player)
                && clearRay(position(), player.position());
    }

    private boolean canHit(DamageSource source, ServerPlayer attacker) {
        if (stance() == Stance.ASCEND || !canEngage(attacker)
                || source.is(DamageTypeTags.IS_FIRE) || source.is(DamageTypeTags.IS_EXPLOSION)) return false;
        // Two nearby clearings may overlap. A player can fight in only one active group at a time.
        if (!participants.contains(attacker) && !level().getEntitiesOfClass(GuardianEncounter.class,
                new AABB(attacker.blockPosition()).inflate(66),
                other -> other != this && other.isAlive() && other.participants.contains(attacker)
                        && other.present(attacker)).isEmpty()) return false;
        Entity direct = source.getDirectEntity();
        if (direct == attacker) {
            return source.is(DamageTypes.INDIRECT_MAGIC)
                    || source.is(DamageTypes.PLAYER_ATTACK) && attacker.canInteractWithEntity(this, .5);
        }
        // Vanilla archery and TaCZ both retain a real projectile and the person who fired it.
        return direct instanceof Projectile shot && shot.getOwner() == attacker && shot.level() == level();
    }

    @Override
    public boolean hurt(DamageSource source, float damage) {
        if (source.is(DamageTypes.GENERIC_KILL)) return super.hurt(source, damage);
        return damage > 0 && Float.isFinite(damage) && source.getEntity() instanceof ServerPlayer attacker
                && canHit(source, attacker) && super.hurt(source, damage);
    }

    /** Applied by the platform after armor, before committing damage, to guarantee the second act. */
    public float limitDamage(float amount) {
        if (stance() == Stance.ASCEND) return 0;
        return awakened() ? amount : Math.max(0, Math.min(amount, getHealth() - getMaxHealth() * .5F));
    }

    @Override
    protected void actuallyHurt(DamageSource source, float amount) {
        float before = getHealth();
        var track = roleDamage;
        if (track != null) track.begin(before);
        super.actuallyHurt(source, amount);
        var role = getHealth() < before ? GuardianRoleReviews.source(this, source) : GuardianDamage.Source.OTHER;
        if (track != null) track.end(getHealth(), role);
        if (getHealth() >= before || !(source.getEntity() instanceof ServerPlayer player)) return;
        if (solo != null) solo.strike(player.getUUID());
        if (duel != null) duel.hurt(player, source, before, role);
        if (participants.add(player)) bar.addPlayer(player);
        if (contributors.add(player.getUUID()) && kind.isHart()) {
            BladeAdvancements.award(player, "moonveil_call");
            if (awakened()) BladeAdvancements.award(player, "moonveil_phase");
        }
        bar.setProgress(getHealth() / getMaxHealth());
        if (!awakened() && getHealth() <= getMaxHealth() * .5F) {
            entityData.set(AWAKENED, true);
            bar.setName(title());
            sequence = 0;
            enter(Stance.ASCEND, 35, "ascend");
            sound(SoundEvents.AMETHYST_BLOCK_RESONATE, .65F);
            for (var ally : participants) {
                if (kind.isHart() && contributors.contains(ally.getUUID()) && present(ally))
                    BladeAdvancements.award(ally, "moonveil_phase");
            }
        }
    }

    @Override
    public void die(DamageSource source) {
        if (dead || finished) return;
        super.die(source);
        // Respect cancellation of the death event. No drops or quest credit for a command removal.
        if (!dead || finished || level().isClientSide) return;
        boolean victory = source.getEntity() instanceof ServerPlayer killer && contributors.contains(killer.getUUID())
                && present(killer);
        if (victory) {
            for (var player : List.copyOf(participants)) {
                if (contributors.contains(player.getUUID()) && present(player)) MoonveilRitual.reward(player, kind);
            }
            if (solo != null && !source.is(DamageTypes.GENERIC_KILL) && source.getEntity() instanceof ServerPlayer winner) {
                var result = solo.finish(winner.getUUID(), tickCount);
                if (result != null && treasure != null) treasure.won(winner);
                if (result != null && homecoming != null) homecoming.won(winner);
                GuardianReviews.record(winner, kind, result, roleDamage);
                if (result != null && duel != null) duel.won(winner);
            }
            MoonveilSigns.bloom((ServerLevel) level(), position());
            sound(SoundEvents.AMETHYST_BLOCK_RESONATE, 1.5F);
        }
        endEncounter();
    }

    /** Also invoked when chunk unloading bypasses Entity.remove. */
    public void endEncounter() {
        finished = true;
        solo = null;
        if (duel != null) duel.close();
        duel = null;
        roleDamage = null;
        bar.removeAllPlayers();
        participants.clear();
        contributors.clear();
    }

    protected final void sound(SoundEvent sound, float pitch) {
        level().playSound(null, blockPosition(), sound, SoundSource.HOSTILE, 1.2F, pitch);
    }

    protected final void enter(Stance stance, int duration, String message) {
        if (!warnings.isEmpty()) telegraph(List.of());
        entityData.set(PREVIOUS, entityData.get(STANCE));
        entityData.set(STANCE, stance.ordinal());
        entityData.set(LENGTH, duration);
        entityData.set(START, level().getGameTime());
        if (duel != null) duel.transition(previousStance(), stance);
        getNavigation().stop();
        setDeltaMovement(0, getDeltaMovement().y, 0);
        if (message != null) {
            for (var player : participants) MoonveilRitual.tell(player, kind, message);
        }
    }

    protected final void lock(ServerPlayer target) {
        direction = target.position().subtract(position()).multiply(1, 0, 1).normalize();
        if (direction.lengthSqr() < .1) direction = new Vec3(0, 0, 1);
        updateFacing();
    }

    protected final void updateFacing() {
        entityData.set(FACING, (float) Math.toDegrees(Math.atan2(-direction.x, direction.z)));
    }

    protected final void face() {
        setYRot(lockedYaw());
        setYHeadRot(lockedYaw());
        yBodyRot = lockedYaw();
    }

    protected final boolean clearStep(Vec3 step) {
        var next = getBoundingBox().move(step);
        var floor = BlockPos.containing(next.getBottomCenter().add(0, -.1, 0));
        return next.getBottomCenter().distanceToSqr(anchor) <= RADIUS * RADIUS
                && level().getWorldBorder().isWithinBounds(next) && level().isLoaded(floor)
                && !level().getBlockState(floor).getCollisionShape(level(), floor).isEmpty()
                && level().noCollision(this, next);
    }

    protected final boolean strike(ServerPlayer player, Vec3 origin, float amount) {
        if (!canEngage(player) || Math.abs(player.getY() - origin.y) > 2) return false;
        if (!origin.equals(position()) && !clearRay(origin, player.position())) return false;
        float health = player.getHealth(), shield = player.getAbsorptionAmount();
        player.hurt(damageSources().mobAttack(this), amount);
        if (solo != null) solo.retaliated(player.getUUID(), health, player.getHealth(), shield, player.getAbsorptionAmount());
        return true;
    }

    private boolean clearRay(Vec3 origin, Vec3 target) {
        return level().clip(new ClipContext(origin.add(0, .45, 0), target.add(0, .45, 0),
                ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, this)).getType() == HitResult.Type.MISS;
    }

    private String departure(ServerPlayer player) {
        if (!player.isAlive()) return "fallen";
        if (player.level() != level()) return "changed_world";
        if (anchor != null && player.distanceToSqr(anchor) > RADIUS * RADIUS) return "too_far";
        return "retreat";
    }

    private List<ServerPlayer> presentParty() {
        var roster = participants.iterator();
        while (roster.hasNext()) {
            var player = roster.next();
            if (!present(player)) {
                MoonveilRitual.tell(player, kind, departure(player));
                bar.removePlayer(player);
                if (solo != null) solo.leave(player.getUUID());
                if (duel != null) duel.close();
                roster.remove();
                contributors.remove(player.getUUID());
            }
        }
        return List.copyOf(participants);
    }

    @Override
    public void tick() {
        super.tick();
        if (!(level() instanceof ServerLevel level) || !isAlive()) return;
        var party = presentParty();
        if (party.isEmpty() || tickCount >= TIMEOUT || position().distanceToSqr(anchor) > 34 * 34) {
            for (var player : party) MoonveilRitual.tell(player, kind, tickCount >= TIMEOUT ? "expired" : "strayed");
            discard();
            return;
        }
        if (TIMEOUT - tickCount <= 1200 && tickCount % 20 == 0) bar.setName(title());
        if (isNoAi()) return;
        face();
        if (duel != null) duel.observe();
        tickCombat(level, party);
    }

    protected abstract void tickCombat(ServerLevel level, List<ServerPlayer> party);
}
