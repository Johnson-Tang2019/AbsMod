package com.abyssredemption.absmod.growth;

import com.abyssredemption.absmod.boss.DuelChallenge;
import com.abyssredemption.absmod.boss.GuardianEncounter;
import com.abyssredemption.absmod.combat.BladeAttackScope;
import com.abyssredemption.absmod.combat.BlossomRelay.Role;
import com.abyssredemption.absmod.combat.TechniqueTrials;
import com.abyssredemption.absmod.expedition.Expedition;
import com.abyssredemption.absmod.garden.TrialGuard;
import com.abyssredemption.absmod.survey.FieldTemper;
import com.abyssredemption.absmod.survey.LanternPatrol;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;
import java.util.UUID;
import java.util.function.BooleanSupplier;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.enderdragon.phases.EnderDragonPhase;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;

/** A confirmed kill belongs to the original weapon, even if its owner changes hands during flight. */
public final class MasteryCombat {
    private static final String FIRED_BY = "absmod:mastery_shooter";
    private static final String FIRED_FROM = "absmod:mastery_weapon";
    private static final String COUNTED = "absmod:mastery_counted";
    private static final String READY = "absmod:mastery_ready";
    public static final int COOLDOWN = 200;
    private static final ThreadLocal<Spell> DIRECT = new ThreadLocal<>();
    private static final Set<ServerPlayer> ACTIVATING = Collections.newSetFromMap(new IdentityHashMap<>());

    private record Spell(ItemStack weapon, LivingEntity target, DamageSource source) {}

    private MasteryCombat() {}

    /** Bind the actual projectile once. Arrow.getWeaponItem() is only a copy in vanilla. */
    public static void fired(ServerPlayer player, ItemStack weapon, Projectile shot) {
        if (!Expedition.eligible(player) || shot.getOwner() != player || shot.level() != player.level()
                || player.getMainHandItem() != weapon && player.getOffhandItem() != weapon) return;
        var role = WeaponMastery.role(weapon);
        if (shot instanceof AbstractArrow ? role != Role.BOW || !shot.getPersistentData().getBoolean("absmod:full_draw")
                : role != Role.GUN) return;
        var data = shot.getPersistentData();
        if (data.contains(FIRED_FROM)) return;
        var id = WeaponMastery.identify(weapon);
        data.putUUID(FIRED_FROM, id);
        data.putUUID(FIRED_BY, player.getUUID());
        DuelChallenge.fired(player, weapon, shot);
        TechniqueTrials.launched(player, shot, role, id);
        FieldTemper.launched(player, shot, weapon, role, id);
        StepPursuit.launched(player, shot, weapon, role, id);
    }

    /** Read an existing launch receipt without identifying an item, claiming a kill or consuming a shot. */
    public static boolean boundProjectile(ServerPlayer owner, Projectile shot) {
        if (shot.getOwner() != owner || shot.level() != owner.level()) return false;
        var data = shot.getPersistentData();
        return data.hasUUID(FIRED_FROM) && data.hasUUID(FIRED_BY)
                && data.getUUID(FIRED_BY).equals(owner.getUUID());
    }

    /** Scope only the direct staff hit, never its splash, retaliation or particle effects. */
    public static boolean directSpell(ItemStack staff, LivingEntity target, DamageSource source, BooleanSupplier cast) {
        var previous = DIRECT.get();
        DIRECT.set(new Spell(staff, target, source));
        try {
            return cast.getAsBoolean();
        } finally {
            if (previous == null) DIRECT.remove();
            else DIRECT.set(previous);
        }
    }

    /** The direct cast is scoped to the exact victim and damage event. Never identify or upgrade a stack here. */
    @Nullable
    public static ItemStack directStaff(LivingEntity target, DamageSource source) {
        var spell = DIRECT.get();
        return spell != null && spell.target == target && spell.source == source ? spell.weapon : null;
    }

    private static int points(ServerPlayer player, LivingEntity target) {
        if (player.level() != target.level() || target instanceof Player || target instanceof TrialGuard
                || target instanceof TamableAnimal pet && pet.isTame()
                || target instanceof Mob mob && mob.isNoAi()
                || target.isAlliedTo(player) || player.isAlliedTo(target) || target.getTags().contains("absmod:training")
                || target.getPersistentData().getBoolean(COUNTED)) return 0;
        // The Twilight Lich and its illusions share an entity type. Never fall through to the ordinary enemy case.
        if (Expedition.isTarget(target)) return Expedition.identify(target) == null ? 0 : 5;
        if (target instanceof GuardianEncounter || target instanceof WitherBoss || target instanceof EnderDragon) return 5;
        return target instanceof Enemy ? 1 : 0;
    }

    public static Claim capture(ServerPlayer player, LivingEntity victim, DamageSource source, boolean authorizedBlade) {
        if (!Expedition.eligible(player) || !victim.isDeadOrDying() || source.getEntity() != player) return null;
        int reward = points(player, victim);
        if (reward == 0) return null;
        if (source.getDirectEntity() instanceof Projectile shot) {
            var data = shot.getPersistentData();
            if (shot.getOwner() != player || !data.hasUUID(FIRED_FROM) || !data.hasUUID(FIRED_BY)
                    || !data.getUUID(FIRED_BY).equals(player.getUUID())) return null;
            Role role = shot instanceof AbstractArrow ? Role.BOW : Role.GUN;
            return claim(player, victim, role, data.getUUID(FIRED_FROM), ItemStack.EMPTY, reward, shot);
        }
        if (source.getDirectEntity() != player) return null;
        var spell = DIRECT.get();
        boolean direct = spell != null && spell.target == victim && spell.source == source;
        if (!direct && !authorizedBlade) return null;
        Object original = direct ? spell.weapon : BladeAttackScope.authorizedWeapon(player, source);
        if (!(original instanceof ItemStack item)) return null;
        var role = direct ? Role.STAFF : Role.BLADE;
        if (WeaponMastery.role(item) != role) return null;
        var record = item.get(WeaponMastery.COMPONENT);
        return claim(player, victim, role, record == null ? null : record.id(), item, reward, null);
    }

    private static Claim claim(ServerPlayer player, LivingEntity victim, Role role, @Nullable UUID id,
                               ItemStack original, int reward, @Nullable Projectile shot) {
        return new Claim(player, victim, role, id, original, reward,
                LanternPatrol.capture(player, victim.blockPosition(), role),
                FieldTemper.capture(player, victim, role, id, original, shot),
                StepPursuit.capture(player, victim, role, id, original, shot),
                ListeningGuard.capture(player, victim, role, id, original));
    }

    /** The platform completes this after every other death listener has had a chance to cancel. */
    public record Claim(ServerPlayer player, LivingEntity victim, Role role, UUID id, ItemStack original, int reward,
                        @Nullable LanternPatrol.Credit patrol, @Nullable FieldTemper.Credit field,
                        @Nullable StepPursuit.Credit step, @Nullable ListeningGuard.Credit guard) {
        public Claim(ServerPlayer player, LivingEntity victim, Role role, UUID id, ItemStack original, int reward,
                     @Nullable LanternPatrol.Credit patrol, @Nullable FieldTemper.Credit field,
                     @Nullable StepPursuit.Credit step) {
            this(player, victim, role, id, original, reward, patrol, field, step, null);
        }

        public Claim(ServerPlayer player, LivingEntity victim, Role role, UUID id, ItemStack original, int reward,
                     @Nullable LanternPatrol.Credit patrol, @Nullable FieldTemper.Credit field) {
            this(player, victim, role, id, original, reward, patrol, field, null);
        }

        public Claim(ServerPlayer player, LivingEntity victim, Role role, UUID id, ItemStack original, int reward,
                     @Nullable LanternPatrol.Credit patrol) {
            this(player, victim, role, id, original, reward, patrol, null);
        }

        public Claim(ServerPlayer player, LivingEntity victim, Role role, UUID id, ItemStack original, int reward) {
            this(player, victim, role, id, original, reward, LanternPatrol.capture(player, victim.blockPosition(), role));
        }

        private ItemStack resolve() {
            ItemStack match = ItemStack.EMPTY;
            var inventory = player.getInventory();
            for (int i = 0; i < inventory.getContainerSize(); i++) {
                var item = inventory.getItem(i);
                var record = item.get(WeaponMastery.COMPONENT);
                if (id == null ? item != original : record == null || !id.equals(record.id())) continue;
                if (!match.isEmpty() || WeaponMastery.role(item) != role) return ItemStack.EMPTY;
                match = item;
            }
            return match;
        }

        public void commit(WeaponMastery.OnDefeat feedback) {
            // A dragon killed in flight temporarily returns to 1 HP on its way to the exit portal.
            boolean flyingDeath = victim instanceof EnderDragon dragon
                    && dragon.getPhaseManager().getCurrentPhase().getPhase() == EnderDragonPhase.DYING;
            if (!victim.isDeadOrDying() && !flyingDeath || victim.getPersistentData().getBoolean(COUNTED)
                    || player.server.getPlayerList().getPlayer(player.getUUID()) != player
                    || !Expedition.eligible(player) || player.level() != victim.level()) return;
            var weapon = resolve();
            if (weapon.isEmpty()) return;
            victim.getPersistentData().putBoolean(COUNTED, true);
            var next = WeaponMastery.read(weapon).defeated(reward);
            WeaponMastery.write(weapon, next);
            int activatedArt = activate(player, weapon, next);
            boolean triggered = activatedArt != 0;
            // The charge and kill count must reach a held blade in the same slot update.
            player.getInventory().setChanged();
            player.inventoryMenu.broadcastChanges();
            if (triggered && activatedArt != next.art()) ReserveArts.record(player, activatedArt);
            com.abyssredemption.absmod.commission.CommissionLedger.onDefeat(player, reward, triggered);
            if (patrol != null) patrol.commit();
            if (field != null) field.commit(player, victim, weapon);
            if (step != null) step.commit(player, victim, weapon);
            if (guard != null) guard.commit(player, victim, weapon);
            if (victim instanceof GuardianEncounter guardian && MineralSteps.original(player, weapon)) {
                com.abyssredemption.absmod.landmark.TreasureHunt.settle(player, guardian);
                com.abyssredemption.absmod.survey.Homecoming.settle(player, guardian, weapon);
            }
            if (feedback instanceof WeaponMastery.ArtFeedback detailed)
                detailed.acceptArt(player, victim, weapon, reward, activatedArt);
            else feedback.accept(player, victim, weapon, reward, triggered);
        }
    }

    public static int cooldownTicks(ServerPlayer player) {
        var saved = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        return (int) Math.clamp(saved.getLong(READY) - player.server.overworld().getGameTime(), 0L, COOLDOWN);
    }

    /** Only a missing or expired long is ready. Unknown data must not spend charges or be repaired implicitly. */
    static boolean artReady(CompoundTag root, long now) {
        if (!root.contains(Player.PERSISTED_NBT_TAG)) return true;
        if (!root.contains(Player.PERSISTED_NBT_TAG, Tag.TAG_COMPOUND)) return false;
        var saved = root.getCompound(Player.PERSISTED_NBT_TAG);
        if (!saved.contains(READY)) return true;
        if (!saved.contains(READY, Tag.TAG_LONG)) return false;
        long due = saved.getLong(READY);
        return due >= 0 && due <= now;
    }

    static void startCooldown(CompoundTag root, long now) {
        if (!artReady(root, now)) return; // A callback may have replaced this data or started a longer cooldown.
        var saved = root.getCompound(Player.PERSISTED_NBT_TAG);
        saved.putLong(READY, now + COOLDOWN);
        root.put(Player.PERSISTED_NBT_TAG, saved);
    }

    /** An attempted primary is final, even if a mod refuses its effect. A fallback may only replace a known no-op. */
    private static int activate(ServerPlayer player, ItemStack weapon, WeaponMastery.Progress progress) {
        int rank = progress.rank();
        int primary = progress.art();
        if (rank <= 0 || primary == 0 || !artReady(player.getPersistentData(), player.server.overworld().getGameTime())
                || !ACTIVATING.add(player)) return 0;
        try {
            int actual = primary;
            if (useful(player, primary, rank)) {
                if (!apply(player, primary, rank)) return 0;
            } else {
                var slot = ReserveArts.read(weapon);
                int reserve = ReserveArts.fallback(slot, rank, primary);
                if (reserve == 0 || !useful(player, reserve, rank)
                        || !ReserveArts.attempt(player, weapon, slot, () -> apply(player, reserve, rank))) return 0;
                actual = reserve;
            }
            startCooldown(player.getPersistentData(), player.server.overworld().getGameTime());
            return actual;
        } finally {
            ACTIVATING.remove(player);
        }
    }

    private static int duration(int art, int rank) {
        return 20 * (art == 2 ? rank * 2 + 1 : rank + 1);
    }

    private static boolean useful(ServerPlayer player, int art, int rank) {
        if (art == 1) return player.getHealth() < player.getMaxHealth();
        var previous = player.getEffect(art == 2 ? MobEffects.MOVEMENT_SPEED : MobEffects.DAMAGE_RESISTANCE);
        return previous == null || previous.getAmplifier() == 0 && !previous.isInfiniteDuration()
                && previous.getDuration() < duration(art, rank);
    }

    private static boolean apply(ServerPlayer player, int art, int rank) {
        if (art == 1) {
            float before = player.getHealth();
            player.heal(rank);
            return player.getHealth() > before;
        }
        var effect = art == 2 ? MobEffects.MOVEMENT_SPEED : MobEffects.DAMAGE_RESISTANCE;
        return player.addEffect(new MobEffectInstance(effect, duration(art, rank), 0, false, false));
    }
}
