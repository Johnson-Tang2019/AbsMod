package com.abyssredemption.absmod.growth;

import com.abyssredemption.absmod.combat.BlossomRelay.Role;
import com.abyssredemption.absmod.spirit.BladeAdvancements;
import java.lang.ref.WeakReference;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** Transient proof of a step preceding an existing mastery claim. Never records a defeat on its own. */
final class StepPursuit {
    private static final Map<ServerPlayer, Attempt> ACTIVE = new WeakHashMap<>();

    private StepPursuit() {}

    private static final class Attempt {
        final long start;
        final MineralStep mode;
        final ResourceKey<Level> realm;
        final UUID weapon;
        final WeaponPaths.Path path;
        final LinkedHashMap<UUID, WeakReference<Projectile>> shots = new LinkedHashMap<>();

        Attempt(ServerPlayer player, ItemStack item, MineralStep mode) {
            this.start = MineralSteps.now(player);
            this.mode = mode;
            realm = player.level().dimension();
            weapon = item.get(WeaponMastery.COMPONENT).id();
            path = WeaponPaths.identify(item);
        }

        boolean matches(ItemStack item) {
            var record = item.get(WeaponMastery.COMPONENT);
            return record != null && weapon.equals(record.id()) && path.equals(WeaponPaths.identify(item));
        }
    }

    static void start(ServerPlayer player, ItemStack weapon, MineralStep mode) {
        ACTIVE.put(player, new Attempt(player, weapon, mode));
    }

    static int remaining(ServerPlayer player, MineralStep mode) {
        var run = ACTIVE.get(player);
        if (run == null || run.realm != player.level().dimension() || run.mode != mode) return 0;
        return MineralStepRules.window(run.start, MineralSteps.now(player));
    }

    static void tick(ServerPlayer player) {
        var run = ACTIVE.get(player);
        if (run == null) return;
        long elapsed = MineralSteps.now(player) - run.start;
        if (!player.isAlive() || player.isChangingDimension() || player.level().dimension() != run.realm) {
            forget(player);
            return;
        }
        // A valid last-tick death can have its non-cancelled mastery claim settled on the following tick.
        if (elapsed > MineralSteps.FOLLOW_UP_TICKS || elapsed < 0) {
            forget(player);
        } else if (elapsed > 0 && elapsed % 20 == 0) {
            if (MineralSteps.selected(player) != run.mode) forget(player);
            MineralSteps.refresh(player);
        }
    }

    static void forget(ServerPlayer player) { ACTIVE.remove(player); }
    static void clear() { ACTIVE.clear(); }

    static void launched(ServerPlayer player, Projectile shot, ItemStack weapon, Role role, UUID id) {
        var run = ACTIVE.get(player);
        if (run == null || run.path.role() != role || !run.weapon.equals(id)
                || remaining(player, run.mode) == 0 || !run.matches(weapon)) return;
        // Only shots that already passed MasteryCombat.fired are eligible. Never modify projectile NBT.
        if (run.shots.size() >= 256) run.shots.pollFirstEntry();
        run.shots.put(shot.getUUID(), new WeakReference<>(shot));
    }

    @Nullable
    static Credit capture(ServerPlayer player, LivingEntity victim, Role role, @Nullable UUID id,
                          ItemStack original, @Nullable Projectile shot) {
        var run = ACTIVE.get(player);
        if (run == null || !run.weapon.equals(id) || run.path.role() != role || remaining(player, run.mode) == 0
                || player.level() != victim.level() || MineralSteps.selected(player) != run.mode) return null;
        if (shot == null) {
            if (role != Role.BLADE && role != Role.STAFF || !run.matches(original)) return null;
        } else {
            var fired = run.shots.get(shot.getUUID());
            if (fired == null || fired.get() != shot || shot.level() != player.level()) return null;
        }
        return new Credit(run, victim);
    }

    static final class Credit {
        private final Attempt run;
        private final LivingEntity target;

        private Credit(Attempt run, LivingEntity target) {
            this.run = run;
            this.target = target;
        }

        void commit(ServerPlayer player, LivingEntity victim, ItemStack item) {
            if (ACTIVE.get(player) != run || victim != target || !player.isAlive() || player.isChangingDimension()
                    || player.level().dimension() != run.realm || MineralSteps.selected(player) != run.mode
                    || MineralSteps.now(player) - run.start > MineralSteps.FOLLOW_UP_TICKS
                    || !run.matches(item) || !MineralSteps.original(player, item)) return;
            forget(player);
            BladeAdvancements.award(player, "mineral_step/follow_up");
            MineralSteps.refresh(player);
        }
    }
}
