package com.abyssredemption.absmod.boss;

import com.abyssredemption.absmod.combat.BossPressure;
import com.abyssredemption.absmod.growth.MasteryCombat;
import com.abyssredemption.absmod.growth.WeaponMastery;
import com.abyssredemption.absmod.item.BlossomBowItem;
import com.abyssredemption.absmod.item.BlossomStaffItem;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;

/** One server-side observer per summoner and encounter. No damage, persistence or rewards. */
final class DuelRanged {
    private final GuardianEncounter boss;
    private final ServerPlayer owner;
    private Window<ItemStack, AbstractArrow> window;
    private int result = -1;

    DuelRanged(GuardianEncounter boss, ServerPlayer owner) {
        this.boss = boss;
        this.owner = owner;
    }

    String id() {
        return switch (boss.kind()) {
            case BELL_HARE -> "hare_draw";
            case DEW_CRANE -> "wing_cast";
            default -> "";
        };
    }

    int ticks() {
        return result;
    }

    @Nullable
    String cue() {
        return window == null ? null : window.cue();
    }

    void interrupt() {
        window = null;
    }

    private boolean current() {
        return owner.level() == boss.level() && MoonveilRitual.survival(owner) && !boss.isNoAi()
                && owner.server.getPlayerList().getPlayer(owner.getUUID()) == owner;
    }

    /** Called after telegraph publishes the actual frozen server footprints. */
    void warning(GuardianTechnique move) {
        if (result >= 0) return;
        boolean pulse = boss.kind() == GuardianKind.BELL_HARE && move == GuardianTechnique.PULSE;
        boolean wings = boss.kind() == GuardianKind.DEW_CRANE && move == GuardianTechnique.WINGS;
        if (!pulse && !wings) {
            // An awakened hare may telegraph its next leap 37 ticks after the pulse.
            if (window != null && !window.armed()) interrupt();
            return;
        }
        interrupt();
        if (!current()) return;
        var held = owner.getMainHandItem();
        if (pulse && held.getItem() instanceof BlossomBowItem bow && !bow.stage().dark()
                || wings && held.getItem() instanceof BlossomStaffItem staff && !staff.stage().dark()) {
            window = new Window<>(move, boss.warnings(), boss.level().getGameTime(), boss.stanceDuration(),
                    held, owner.getInventory().selected);
            tick();
        }
    }

    private boolean sample() {
        if (window == null) return false;
        var held = owner.getMainHandItem();
        var mastery = held.get(WeaponMastery.COMPONENT);
        if (!current() || held.isEmpty() || !window.observe(boss.level().getGameTime(), owner.position(),
                held, owner.getInventory().selected, mastery == null ? null : mastery.id())) {
            interrupt();
            return false;
        }
        return true;
    }

    void tick() {
        sample();
    }

    /** Called at the actual impact, before the stance transition clears the warning. */
    void impact(GuardianTechnique move) {
        if (!sample() || window.move != move || window.armed()) return;
        result = window.impact(owner.position());
        if (!window.armed()) interrupt();
    }

    private boolean fullDraw(AbstractArrow arrow) {
        return MasteryCombat.boundProjectile(owner, arrow) && arrow.getPersistentData().getBoolean("absmod:full_draw")
                && !arrow.getPersistentData().getBoolean("absmod:dark_full_draw");
    }

    /** MasteryCombat.fired provides the launch edge, even for a previously unidentified new bow. */
    void fired(ItemStack bow, Projectile shot) {
        if (sample() && shot instanceof AbstractArrow arrow && fullDraw(arrow)) window.fire(bow, arrow);
    }

    /** Observe actual health loss before the encounter changes its awakened flag. */
    void hurt(DamageSource source, float before, @Nullable ItemStack directStaff) {
        float after = boss.getHealth();
        if (window == null || !Float.isFinite(before) || !Float.isFinite(after) || after >= before) return;
        if (!boss.awakened() && after <= boss.getMaxHealth() * .5F) {
            interrupt();
            return;
        }
        if (!sample() || source.getEntity() != owner) return;
        if (source.getDirectEntity() instanceof AbstractArrow arrow && fullDraw(arrow)) {
            result = window.hit(arrow);
            if (result >= 0) interrupt();
        } else if (source.getDirectEntity() == owner && source.is(DamageTypes.INDIRECT_MAGIC)
                && directStaff != null && owner.getUUID().equals(BossPressure.rangedOwner(boss, source))) {
            window.cast(directStaff, owner.position());
        }
    }

    /** The same rules run with real stack and projectile references or inert identities in offline checks. */
    static final class Window<W, A> {
        private static final int RETURN_TICKS = 40;
        private final GuardianTechnique move;
        private final List<GuardianZone> zones;
        private final long start;
        private final int duration;
        private final W original;
        private final int slot;
        private final Set<A> launched = Collections.newSetFromMap(new IdentityHashMap<>());
        private UUID identity;
        private boolean entered;
        private int cast = -1;
        private long landing = -1;
        private long now;

        Window(GuardianTechnique move, List<GuardianZone> zones, long start, int duration, W original, int slot) {
            this.move = move;
            this.zones = List.copyOf(zones);
            this.start = this.now = start;
            this.duration = duration;
            this.original = original;
            this.slot = slot;
        }

        boolean armed() {
            return landing >= 0;
        }

        private boolean colored(Vec3 feet) {
            for (var zone : zones) if (zone.contains(feet)) return true;
            return false;
        }

        private boolean gap(Vec3 feet) {
            var wing = (GuardianZone.Lane) zones.getFirst();
            var delta = feet.subtract(wing.origin());
            var axis = wing.axis();
            double forward = delta.dot(axis);
            double side = delta.x * axis.z - delta.z * axis.x;
            return forward > 0 && forward <= 3 && Math.abs(side) < 1.2 && !colored(feet);
        }

        /** A false result aborts this window. The caller must not revive it after a hand swap. */
        boolean observe(long time, Vec3 feet, W held, int selected, @Nullable UUID id) {
            if (start < 0 || time < now || held != original || selected != slot || identity != null && !identity.equals(id)
                    || !Double.isFinite(feet.x) || !Double.isFinite(feet.y) || !Double.isFinite(feet.z)) return false;
            now = time;
            identity = id;
            if (armed()) return now - landing <= RETURN_TICKS;
            if (now - start > duration) return false;
            boolean pulse = move == GuardianTechnique.PULSE && zones.size() == 1
                    && zones.getFirst() instanceof GuardianZone.Circle;
            boolean wings = move == GuardianTechnique.WINGS && zones.size() == 2
                    && zones.getFirst() instanceof GuardianZone.Lane && zones.getLast() instanceof GuardianZone.Lane;
            if (!pulse && !wings) return false;
            if (colored(feet)) entered = true;
            return true;
        }

        int impact(Vec3 feet) {
            if (!entered || now - start != duration) return -1;
            if (move == GuardianTechnique.WINGS) return gap(feet) ? cast : -1;
            if (!colored(feet)) landing = now;
            return -1;
        }

        void fire(W bow, A arrow) {
            if (armed() && bow == original && identity != null) launched.add(arrow);
        }

        int hit(A arrow) {
            return armed() && launched.remove(arrow) ? (int) (now - landing) : -1;
        }

        void cast(W staff, Vec3 feet) {
            if (move == GuardianTechnique.WINGS && staff == original && entered && cast < 0 && gap(feet))
                cast = (int) (now - start);
        }

        @Nullable
        String cue() {
            if (armed()) return "hare_fire";
            if (move == GuardianTechnique.PULSE) return entered ? "hare_exit" : null;
            if (!entered) return "wing_enter";
            return cast >= 0 ? "wing_hold" : "wing_aim";
        }
    }
}
