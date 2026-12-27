package com.abyssredemption.absmod.growth;

import com.abyssredemption.absmod.arena.CherryArena;
import com.abyssredemption.absmod.combat.BladeAttackExecutor;
import com.abyssredemption.absmod.combat.BladePractice;
import com.abyssredemption.absmod.combat.BlossomRelay.Role;
import com.abyssredemption.absmod.combat.BossPressure;
import com.abyssredemption.absmod.expedition.Expedition;
import com.abyssredemption.absmod.garden.TrialGuard;
import com.abyssredemption.absmod.mixin.GuardDamageAccessor;
import com.abyssredemption.absmod.spirit.BladeAdvancements;
import com.abyssredemption.absmod.spirit.BladeSoulComponents;
import com.abyssredemption.absmod.spirit.BladeSoulReference;
import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.BiConsumer;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;

/** A short defensive stance. No shield state, forced use, outgoing attack, counter or attack-clock adjustment. */
public final class ListeningGuard {
    public static final int STANCE_TICKS = GuardRules.STANCE_TICKS;
    public static final int COOLDOWN_TICKS = GuardRules.COOLDOWN_TICKS;
    public static final int ANSWER_TICKS = GuardRules.ANSWER_TICKS;
    private static final String DEADLINE = "absmod:listening_guard_ready";
    private static final TagKey<EntityType<?>> BOSSES =
            TagKey.create(Registries.ENTITY_TYPE, ResourceLocation.fromNamespaceAndPath("c", "bosses"));
    private static final TagKey<EntityType<?>> SPECIAL =
            TagKey.create(Registries.ENTITY_TYPE, ResourceLocation.fromNamespaceAndPath("absmod", "heavy_stun_immune"));
    private static final Map<ServerPlayer, Use> OBSERVED = new WeakHashMap<>();
    private static final Map<ServerPlayer, Use> STEPPED = new WeakHashMap<>();
    private static final Map<ServerPlayer, Use> LAST_DEFLECTION = new WeakHashMap<>();
    private static final Map<ServerPlayer, Attempt> ACTIVE = new WeakHashMap<>();
    private static final Map<ServerPlayer, Long> NOTICES = new WeakHashMap<>();
    private static Predicate<ServerPlayer> attacking = player -> true;
    private static BiConsumer<ServerPlayer, Snapshot> updates = (player, state) -> {};

    private ListeningGuard() {}

    /** Event codes: 0 calibration/exit, 1 stance, 2 confirmed deflection, 3 original attacker defeated. */
    public record Snapshot(int stanceTicks, int cooldownTicks, int answerTicks, int event) {}

    public static void bindCombat(Predicate<ServerPlayer> predicate) {
        attacking = Objects.requireNonNull(predicate);
    }

    public static void bindUpdates(BiConsumer<ServerPlayer, Snapshot> listener) {
        updates = Objects.requireNonNull(listener);
    }

    private record Use(long time, ResourceKey<Level> realm, int slot, ItemStack blade,
                       UUID id, @Nullable BladeSoulReference soul) {
        boolean same(ServerPlayer player) {
            var stack = player.getMainHandItem();
            var mastery = stack.get(WeaponMastery.COMPONENT);
            return player.level().dimension() == realm && player.getInventory().selected == slot && stack == blade
                    && mastery != null && id.equals(mastery.id())
                    && Objects.equals(soul, stack.get(BladeSoulComponents.REFERENCE));
        }
    }

    private record Pending(Object frame, DamageSource source, Mob attacker, long time, float before,
                           float health, float absorption) {}

    private static final class Attempt {
        final Use use;
        final long raised;
        Pending pending;
        WeakReference<Mob> attacker;
        long deflected;
        long captured = -1;

        Attempt(Use use, long raised) {
            this.use = use;
            this.raised = raised;
        }

        int stance(long now) { return attacker == null ? GuardRules.remaining(raised, now, STANCE_TICKS) : 0; }
        int answer(long now) { return attacker == null ? 0 : GuardRules.remaining(deflected, now, ANSWER_TICKS); }
    }

    public static boolean holdsBlade(ItemStack blade) {
        return BladePractice.normalSword(blade) && MineralSteps.holdsWeapon(blade);
    }

    private static boolean participant(ServerPlayer player) {
        return player.server.isSameThread() && Expedition.eligible(player) && !player.isRemoved()
                && player.connection.isAcceptingMessages() && !player.isChangingDimension()
                && player.server.getPlayerList().getPlayer(player.getUUID()) == player
                && player.level().dimension() != CherryArena.DIMENSION;
    }

    private static boolean canRaise(ServerPlayer player) {
        return participant(player) && player.getOffhandItem().isEmpty() && MineralSteps.grounded(player)
                && !MineralSteps.busy(player) && !attacking.test(player)
                && !player.getCooldowns().isOnCooldown(player.getMainHandItem().getItem())
                && MineralSteps.cooldown(player) <= MineralSteps.COOLDOWN_TICKS - STANCE_TICKS;
    }

    private static boolean enemy(ServerPlayer player, Mob mob) {
        return mob instanceof Enemy && mob.isAlive() && !mob.isRemoved() && mob.level() == player.level()
                && !mob.isNoAi() && !mob.getTags().contains("absmod:training")
                && !(mob instanceof TrialGuard) && !(mob instanceof EnderDragon) && !(mob instanceof WitherBoss)
                && !(mob instanceof OwnableEntity owned && owned.getOwnerUUID() != null)
                && !mob.getType().is(BOSSES) && !mob.getType().is(SPECIAL) && !BossPressure.applies(mob)
                && !mob.isAlliedTo(player) && !player.isAlliedTo(mob);
    }

    private static boolean aimedAtAirOrEnemy(ServerPlayer player) {
        var hit = BladeAttackExecutor.pick(player);
        if (hit instanceof EntityHitResult entity)
            return entity.getEntity() instanceof Mob mob && enemy(player, mob);
        return hit.getType() == HitResult.Type.MISS
                && player.pick(player.blockInteractionRange(), 1, false).getType() == HitResult.Type.MISS;
    }

    private static Use held(ServerPlayer player, ItemStack blade) {
        return new Use(MineralSteps.now(player), player.level().dimension(), player.getInventory().selected,
                blade, blade.get(WeaponMastery.COMPONENT).id(), blade.get(BladeSoulComponents.REFERENCE));
    }

    /** Stepping releases an unspent stance. A successful deflection can still be answered after moving. */
    static void stepped(ServerPlayer player, ItemStack weapon) {
        cancel(player);
        if (holdsBlade(weapon)) STEPPED.put(player, held(player, weapon));
        else STEPPED.remove(player);
    }

    /** Observe the vanilla item-use fallback only. Never claim, synthesize or cancel the interaction. */
    public static void observeUse(ServerPlayer player) {
        OBSERVED.remove(player);
        var blade = player.getMainHandItem();
        if (!holdsBlade(blade) || !player.getOffhandItem().isEmpty() || player.isShiftKeyDown()
                || !participant(player) || !aimedAtAirOrEnemy(player)) return;
        OBSERVED.put(player, held(player, blade));
    }

    private static boolean writable(ServerPlayer player) {
        var root = player.getPersistentData();
        if (!root.contains(Player.PERSISTED_NBT_TAG)) return true;
        if (!root.contains(Player.PERSISTED_NBT_TAG, Tag.TAG_COMPOUND)) return false;
        var saved = root.getCompound(Player.PERSISTED_NBT_TAG);
        return !saved.contains(DEADLINE) || saved.contains(DEADLINE, Tag.TAG_LONG) && saved.getLong(DEADLINE) >= 0;
    }

    private static int cooldown(ServerPlayer player) {
        long ready = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getLong(DEADLINE);
        long now = MineralSteps.now(player);
        return ready <= now ? 0 : (int) Math.min(ready - now, COOLDOWN_TICKS);
    }

    private static boolean decline(ServerPlayer player, String reason) {
        long now = MineralSteps.now(player);
        if (now >= NOTICES.getOrDefault(player, 0L)) {
            NOTICES.put(player, now + 20);
            player.displayClientMessage(Component.translatable("listening_guard.absmod.reject." + reason), true);
            publish(player, 0);
        }
        return false;
    }

    /** Consume exactly one observed vanilla use, after the server has applied the vanilla look packet. */
    public static boolean use(ServerPlayer player, int slot) {
        var use = OBSERVED.remove(player);
        if (use == null || !participant(player) || !use.same(player)
                || !GuardRules.acceptsUse(use.time, MineralSteps.now(player), slot, use.slot)
                || !player.getOffhandItem().isEmpty() || player.isShiftKeyDown() || !aimedAtAirOrEnemy(player)) return false;
        if (!writable(player)) return decline(player, "protected");
        if (cooldown(player) > 0) return decline(player, "wait");
        if (!canRaise(player)) return decline(player, "busy");
        if (!holdsBlade(use.blade) || !MineralSteps.original(player, use.blade)) return decline(player, "weapon");
        long now = MineralSteps.now(player);
        var root = player.getPersistentData();
        var saved = root.getCompound(Player.PERSISTED_NBT_TAG);
        saved.putLong(DEADLINE, now + COOLDOWN_TICKS);
        root.put(Player.PERSISTED_NBT_TAG, saved);
        var previous = ACTIVE.put(player, new Attempt(use, now));
        if (previous != null && previous.attacker == null) LAST_DEFLECTION.remove(player);
        BladeAdvancements.award(player, "listening_guard/ready");
        publish(player, 1);
        return true;
    }

    private static Object frame(ServerPlayer player) {
        var frames = ((GuardDamageAccessor) player).absmod$damageFrames();
        return frames.empty() ? null : frames.peek();
    }

    private static boolean validStance(ServerPlayer player, Attempt attempt) {
        return attempt.use.same(player) && canRaise(player) && holdsBlade(attempt.use.blade)
                && MineralSteps.original(player, attempt.use.blade);
    }

    /** At Pre, after armor and resistance and before absorption. Never intercept a cancelled or blocked hit. */
    public static float reduce(ServerPlayer player, DamageSource source, float damage) {
        var attempt = ACTIVE.get(player);
        if (attempt == null || attempt.pending != null || attempt.stance(MineralSteps.now(player)) == 0
                || !Float.isFinite(damage) || damage <= 0) return damage;
        if (!validStance(player, attempt)) {
            cancel(player);
            return damage;
        }
        if (!source.is(DamageTypes.MOB_ATTACK) || source.is(DamageTypeTags.BYPASSES_SHIELD)
                || source.is(DamageTypeTags.BYPASSES_INVULNERABILITY) || source.is(DamageTypeTags.IS_PROJECTILE)
                || source.is(DamageTypeTags.IS_EXPLOSION) || !(source.getEntity() instanceof Mob mob)
                || source.getDirectEntity() != mob || !enemy(player, mob)
                || !GuardRules.frontal(player.getYRot(), mob.getX() - player.getX(), mob.getY() - player.getY(),
                        mob.getZ() - player.getZ()) || !player.hasLineOfSight(mob)) return damage;
        var frame = frame(player);
        float result = GuardRules.reduce(damage);
        if (frame == null || result >= damage) return damage;
        attempt.pending = new Pending(frame, source, mob, MineralSteps.now(player), damage, player.getHealth(),
                player.getAbsorptionAmount());
        return result;
    }

    /** The very same damage frame must cause a real loss, including a loss covered wholly by absorption. */
    public static void confirm(ServerPlayer player, DamageSource source, float health, float absorbed) {
        var attempt = ACTIVE.get(player);
        if (attempt == null || attempt.pending == null) return;
        var hit = attempt.pending;
        long now = MineralSteps.now(player);
        if (!GuardRules.matches(hit.frame, frame(player), hit.source, source, hit.time, now)) return;
        attempt.pending = null;
        if (!GuardRules.applied(hit.before, health, absorbed, player.getHealth() < hit.health,
                player.getAbsorptionAmount() < hit.absorption) || !player.isAlive() || !attempt.use.same(player)) return;
        attempt.attacker = new WeakReference<>(hit.attacker);
        attempt.deflected = now;
        var step = STEPPED.get(player);
        var previous = LAST_DEFLECTION.put(player, held(player, attempt.use.blade));
        boolean night = player.level().dimension() == Level.OVERWORLD && GuardRules.night(player.level().getDayTime())
                && player.level().canSeeSky(BlockPos.containing(player.getEyePosition()));
        boolean sidestep = step != null && step.same(player) && GuardRules.sidestep(step.time, now);
        boolean consecutive = previous != null && previous.same(player) && GuardRules.consecutive(previous.time, now);
        BladeAdvancements.award(player, "listening_guard/deflect");
        if (night) BladeAdvancements.award(player, "listening_guard/night");
        if (sidestep) BladeAdvancements.award(player, "listening_guard/sidestep");
        if (consecutive) BladeAdvancements.award(player, "listening_guard/steadfast");
        publish(player, 2);
    }

    @Nullable
    static Credit capture(ServerPlayer player, LivingEntity target, Role role, @Nullable UUID id, ItemStack original) {
        var attempt = ACTIVE.get(player);
        if (attempt == null || attempt.answer(MineralSteps.now(player)) == 0 || role != Role.BLADE
                || attempt.attacker.get() != target || attempt.use.blade != original || !attempt.use.id.equals(id)
                || !attempt.use.same(player) || !participant(player)) return null;
        attempt.captured = MineralSteps.now(player);
        return new Credit(attempt);
    }

    /** The existing mastery claim has already checked cancellation, target, reward and unique inventory ownership. */
    static final class Credit {
        private final Attempt attempt;
        private Credit(Attempt attempt) { this.attempt = attempt; }

        void commit(ServerPlayer player, LivingEntity target, ItemStack weapon) {
            if (ACTIVE.get(player) != attempt || attempt.attacker.get() != target || attempt.use.blade != weapon
                    || !attempt.use.same(player) || !participant(player)
                    || MineralSteps.now(player) - attempt.deflected > ANSWER_TICKS
                    || !MineralSteps.original(player, weapon)) return;
            ACTIVE.remove(player);
            BladeAdvancements.award(player, "listening_guard/answer");
            publish(player, 3);
        }
    }

    public static Snapshot snapshot(ServerPlayer player) {
        var attempt = ACTIVE.get(player);
        long now = MineralSteps.now(player);
        return new Snapshot(attempt == null ? 0 : attempt.stance(now), cooldown(player),
                attempt == null ? 0 : attempt.answer(now), 0);
    }

    private static void publish(ServerPlayer player, int event) {
        var current = snapshot(player);
        updates.accept(player, new Snapshot(current.stanceTicks(), current.cooldownTicks(), current.answerTicks(), event));
    }

    /** Cancelling the stance never erases its cooldown or a confirmed answer opportunity. */
    public static void cancel(ServerPlayer player) {
        OBSERVED.remove(player);
        var attempt = ACTIVE.get(player);
        if (attempt != null && attempt.attacker == null) {
            ACTIVE.remove(player);
            LAST_DEFLECTION.remove(player);
            publish(player, 0);
        }
    }

    private static void expire(ServerPlayer player, Map<ServerPlayer, Use> marks, int lifetime) {
        var mark = marks.get(player);
        if (mark != null && (!mark.same(player) || !participant(player)
                || GuardRules.remaining(mark.time, MineralSteps.now(player), lifetime) == 0)) marks.remove(player);
    }

    public static void tick(ServerPlayer player) {
        expire(player, OBSERVED, 4);
        expire(player, STEPPED, MineralSteps.FOLLOW_UP_TICKS);
        expire(player, LAST_DEFLECTION, GuardRules.STREAK_TICKS + 1);
        var attempt = ACTIVE.get(player);
        if (attempt == null) return;
        long now = MineralSteps.now(player);
        if (attempt.attacker == null) {
            if (attempt.stance(now) == 0 || !validStance(player, attempt)
                    || attempt.pending != null && attempt.pending.time != now) cancel(player);
            return;
        }
        var target = attempt.attacker.get();
        // Keep the final captured death eligible through the deferred mastery commit, never for a new hit.
        if (!participant(player) || !attempt.use.same(player) || now < attempt.deflected
                || now - attempt.deflected > ANSWER_TICKS || target == null || player.level() != target.level()
                || (target.isDeadOrDying() || target.isRemoved())
                        && (attempt.captured < 0 || now - attempt.captured > 1)) {
            ACTIVE.remove(player);
            publish(player, 0);
        }
    }

    public static void forget(ServerPlayer player) {
        OBSERVED.remove(player);
        STEPPED.remove(player);
        LAST_DEFLECTION.remove(player);
        ACTIVE.remove(player);
        NOTICES.remove(player);
    }

    public static void clear() {
        OBSERVED.clear();
        STEPPED.clear();
        LAST_DEFLECTION.clear();
        ACTIVE.clear();
        NOTICES.clear();
    }
}
