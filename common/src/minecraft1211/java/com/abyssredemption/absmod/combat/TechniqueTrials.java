package com.abyssredemption.absmod.combat;

import com.abyssredemption.absmod.arena.CherryArena;
import com.abyssredemption.absmod.combat.BlossomRelay.Role;
import com.abyssredemption.absmod.expedition.Expedition;
import com.abyssredemption.absmod.garden.TrialGuard;
import com.abyssredemption.absmod.spirit.BladeAdvancements;
import com.abyssredemption.absmod.spirit.BladeSoulComponents;
import com.abyssredemption.absmod.spirit.BladeSoulReference;
import java.lang.ref.WeakReference;
import java.util.ArrayDeque;
import java.util.EnumMap;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.WeakHashMap;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

/** Four optional personal challenges. Only the original accepted hits feed these short-lived attempts. */
public final class TechniqueTrials {
    private static final int CUT_WINDOW = 60;
    private static final int RANGE = RangedRules.FAR;
    private static final int STEP_WINDOW = RangedRules.FOLD_WINDOW;
    private static final int STEP = RangedRules.STEP;
    private static final int BURST_WINDOW = 20;
    private static final int BULLETS = 4;
    private static final int MAX_SHOTS = 256;
    // The longest diagonal between two valid horizontal world positions is below 85 million blocks.
    private static final int MAX_DISTANCE = RangedRules.MAX_DISTANCE;
    private static final Map<Role, ResourceLocation> TRIALS = new EnumMap<>(Role.class);
    private static final Map<ServerPlayer, Attempt> ATTEMPTS = new WeakHashMap<>();

    static {
        for (var role : Role.values()) TRIALS.put(role, ResourceLocation.fromNamespaceAndPath(
                "absmod", "progression/technique/" + role.name().toLowerCase(Locale.ROOT)));
    }

    private TechniqueTrials() {}

    // Values must not retain the player, the projectile or the world through a map key.
    private static final class Attempt {
        final WeakReference<ServerPlayer> owner;
        final ResourceKey<Level> dimension;
        final LinkedHashMap<UUID, Shot> shots = new LinkedHashMap<>();
        final ArrayDeque<Long> hits = new ArrayDeque<>(BULLETS);
        Step step;
        UUID target, gun;

        Attempt(ServerPlayer player) {
            owner = new WeakReference<>(player);
            dimension = player.level().dimension();
        }

        boolean current(ServerPlayer player) {
            return owner.get() == player && dimension == player.level().dimension();
        }
    }

    private static Attempt session(ServerPlayer player) {
        var attempt = ATTEMPTS.get(player);
        if (attempt == null || !attempt.current(player)) {
            attempt = new Attempt(player);
            ATTEMPTS.put(player, attempt);
        }
        return attempt;
    }

    private record Shot(WeakReference<Projectile> projectile, Role role, UUID weapon, Vec3 launch,
                        RangedPractice.Release practice, GunRules.Bullet round) {}
    record Step(long tick, Vec3 start, Vec3 forward) {
        double side(Vec3 position) {
            var move = position.subtract(start);
            return RangedRules.side(move.x, move.z, forward.x, forward.z);
        }
    }

    public static void clear(ServerPlayer player) {
        ATTEMPTS.remove(player);
        TechniqueRecords.clear(player);
        RangedPractice.forget(player);
        GunPractice.forget(player);
    }

    static boolean participant(ServerPlayer player) {
        return Expedition.eligible(player) && player.connection.isAcceptingMessages() && !player.isRemoved()
                && !player.isChangingDimension()
                && player.level().dimension() != CherryArena.DIMENSION
                && player.server.getPlayerList().getPlayer(player.getUUID()) == player;
    }

    private static boolean opponent(ServerPlayer player, Entity target) {
        return target instanceof LivingEntity enemy && enemy instanceof Enemy && enemy.level() == player.level()
                && !(enemy instanceof Player) && !(enemy instanceof TrialGuard)
                && !(enemy instanceof Mob mob && mob.isNoAi())
                && !(enemy instanceof TamableAnimal pet && pet.isTame()) && !enemy.getTags().contains("absmod:training")
                && !player.isAlliedTo(enemy) && !enemy.isAlliedTo(player)
                && (!Expedition.isTarget(enemy) || Expedition.identify(enemy) != null);
    }

    private static boolean enabled(ServerPlayer player, Role role) {
        var advancement = player.server.getAdvancements().get(TRIALS.get(role));
        return advancement != null && advancement.value().criteria().size() == 1
                && advancement.value().criteria().containsKey("complete");
    }

    static boolean passed(ServerPlayer player, Role role) {
        var advancement = player.server.getAdvancements().get(TRIALS.get(role));
        return advancement != null && player.getAdvancements().getOrStartProgress(advancement).isDone();
    }

    static boolean validResult(Role role, int result) {
        return switch (role) {
            case BLADE -> result >= 0 && result <= CUT_WINDOW;
            case BOW -> result >= RANGE && result <= MAX_DISTANCE;
            case STAFF -> result >= STEP && result <= MAX_DISTANCE;
            case GUN -> result >= 0 && result <= BURST_WINDOW;
        };
    }

    private static void finish(ServerPlayer player, Role role, int result) {
        if (!validResult(role, result)) return;
        if (!passed(player, role)) firstPass(player, role, result);
        TechniqueRecords.record(player, role, result);
    }

    private static void firstPass(ServerPlayer player, Role role, int result) {
        var advancement = player.server.getAdvancements().get(TRIALS.get(role));
        if (advancement == null || !player.getAdvancements().award(advancement, "complete")) return;
        int count = 0;
        for (var key : TRIALS.values()) {
            var trial = player.server.getAdvancements().get(key);
            if (trial != null && player.getAdvancements().getOrStartProgress(trial).isDone()) count++;
        }
        if (count >= 3) BladeAdvancements.award(player, "technique/complete");
        // One private line on the first success only. Never overwrite the action bar or create a second HUD.
        var detail = Component.translatable("technique.absmod." + role.name().toLowerCase(Locale.ROOT), result);
        player.sendSystemMessage(Component.translatable("technique.absmod.result", count, detail)
                .withStyle(ChatFormatting.LIGHT_PURPLE));
    }

    /** The existing blade session owns this value, so even a switch away and back clears a partial chain. */
    record Cuts(ItemStack blade, int slot, BladeSoulReference soul, Attempt session,
                long sequence, long previous, long last) {
        boolean valid(ServerPlayer player, long now) {
            return now >= last && now - last <= CUT_WINDOW && player.getMainHandItem() == blade
                    && player.getInventory().selected == slot && session == ATTEMPTS.get(player)
                    && session.current(player) && player.isAlive() && !player.isSpectator()
                    && !player.isCreative() && Objects.equals(soul, blade.get(BladeSoulComponents.REFERENCE));
        }
    }

    static Cuts cut(ServerPlayer player, Entity target, Cuts cuts, long sequence, long now) {
        if (!participant(player) || !enabled(player, Role.BLADE) || !opponent(player, target)) return null;
        if (cuts != null && sequence <= cuts.sequence) return cuts;
        long previous = -1;
        if (cuts != null && sequence == cuts.sequence + 1 && cuts.valid(player, now)) {
            if (cuts.previous >= 0 && now - cuts.previous <= CUT_WINDOW) {
                finish(player, Role.BLADE, (int) (now - cuts.previous));
                return null;
            }
            previous = cuts.last;
        }
        var item = player.getMainHandItem();
        return new Cuts(item, player.getInventory().selected, item.get(BladeSoulComponents.REFERENCE),
                session(player), sequence, previous, now);
    }

    public static void cast(ServerPlayer player, LivingEntity enemy) {
        if (!participant(player) || !enabled(player, Role.STAFF) || !opponent(player, enemy)) return;
        var attempt = session(player);
        var prior = attempt.step;
        long now = player.level().getGameTime();
        if (prior != null && now > prior.tick && now - prior.tick <= STEP_WINDOW) {
            double signed = prior.side(player.position());
            double side = Math.abs(signed);
            if (side >= STEP) {
                attempt.step = null;
                finish(player, Role.STAFF, (int) side);
                RangedPractice.folded(player, prior, signed);
                return;
            }
        }
        // Project displacement onto the first cast's horizontal right axis. Turning in place cannot supply a step.
        var look = player.getLookAngle();
        attempt.step = new Step(now, player.position(), new Vec3(look.x, 0, look.z).normalize());
        RangedPractice.anchor(player, attempt.step);
    }

    /** Reuse the server's verified shooter and weapon identity. Nothing is written to the weapon or world. */
    public static void launched(ServerPlayer player, Projectile projectile, Role role, UUID weapon) {
        if ((role != Role.BOW && role != Role.GUN) || weapon == null || !participant(player)
                || projectile.getOwner() != player || projectile.level() != player.level() || !enabled(player, role)) return;
        var attempt = session(player);
        var id = projectile.getUUID();
        if (attempt.shots.containsKey(id)) return;
        if (role == Role.GUN && !weapon.equals(attempt.gun)) {
            // Starting another gun invalidates the old burst, even if a slow bullet arrives after switching back.
            attempt.shots.values().removeIf(shot -> shot.role == Role.GUN);
            attempt.hits.clear();
            attempt.target = null;
            attempt.gun = weapon;
        }
        if (attempt.shots.size() >= MAX_SHOTS) attempt.shots.pollFirstEntry();
        attempt.shots.put(id, new Shot(new WeakReference<>(projectile), role, weapon, player.position(),
                role == Role.BOW ? RangedPractice.released(player) : null,
                role == Role.GUN ? GunPractice.fired(player, weapon) : null));
    }

    public static void impact(ServerPlayer player, Projectile projectile, LivingEntity enemy, Role role) {
        // Consume the first accepted hit only, including piercing arrows and TaCZ's normal + armor bypass stages.
        var attempt = ATTEMPTS.get(player);
        if (attempt == null || !attempt.current(player)) return;
        var shot = attempt.shots.remove(projectile.getUUID());
        if (shot == null || shot.projectile.get() != projectile || shot.role != role
                || projectile.getOwner() != player || projectile.level() != player.level()
                || !participant(player) || !enabled(player, role) || !opponent(player, enemy)) return;
        if (role == Role.BOW) {
            double range = enemy.position().subtract(shot.launch).horizontalDistance();
            if (range >= RANGE) finish(player, role, (int) range);
            RangedPractice.hit(player, shot.practice(), range);
            return;
        }
        if (role != Role.GUN || !shot.weapon.equals(attempt.gun)) return;
        GunPractice.hit(player, shot.round(), enemy.getUUID());
        if (!enemy.getUUID().equals(attempt.target)) {
            attempt.target = enemy.getUUID();
            attempt.hits.clear();
        }
        long now = player.level().getGameTime();
        while (!attempt.hits.isEmpty() && now - attempt.hits.getFirst() > BURST_WINDOW) attempt.hits.removeFirst();
        attempt.hits.addLast(now);
        if (attempt.hits.size() == BULLETS) {
            int elapsed = (int) (now - attempt.hits.getFirst());
            attempt.hits.clear();
            finish(player, role, elapsed);
        }
    }
}
