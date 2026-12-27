package test.local.absfield;

import static test.local.absfield.GuardField.check;
import static test.local.absfield.GuardLedger.ready;
import static test.local.absfield.GuardLedger.time;

import com.abyssredemption.absmod.growth.ListeningGuard;
import com.abyssredemption.absmod.growth.MineralSteps;
import com.abyssredemption.absmod.growth.WeaponMastery;
import java.util.Locale;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.entity.projectile.Arrow;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStartedEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/** Time real husk melee and one physical arrow against the deadline written by actual item use. */
final class GuardStrike {
    enum Case {
        HOLD(0, 0, -1), REAR(0, -1, 3), SIDE(1, 0, 3), PROJECTILE(0, 1, 2), LATE(0, 1, 6),
        SWITCH(0, 1, 5), DECOY(0, 1, 4), NIGHT(0, 1, 5), AGAIN(0, 1, 4);
        final int x, z, tick;
        Case(int x, int z, int tick) { this.x = x; this.z = z; this.tick = tick; }
        boolean valid() { return this == SWITCH || this == DECOY || this == NIGHT || this == AGAIN; }
    }

    private ServerPlayer owner;
    private Case plan;
    private Husk foe, victim;
    private Arrow arrow;
    private long start, previous, observed, lastNight;
    private int uses, strikes, hits, deaths, kills;
    private DamageSource source;
    private float before, health, gold;
    private boolean spent;
    private volatile Throwable failure;

    GuardStrike() {
        NeoForge.EVENT_BUS.addListener(this::observedUse);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::tick);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, this::beforeDamage);
        NeoForge.EVENT_BUS.addListener(this::afterDamage);
        NeoForge.EVENT_BUS.addListener(this::death);
    }

    private static Husk husk(ServerPlayer p, double x, double z) {
        var level = p.serverLevel();
        var mob = EntityType.HUSK.create(level);
        mob.moveTo(p.getX() + x, p.getY(), p.getZ() + z, 180, 0);
        mob.setPersistenceRequired();
        mob.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        mob.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        mob.setHealth(1);
        check(!mob.isNoAi() && !mob.getTags().contains("absmod:training")
                && level.noCollision(mob) && level.addFreshEntity(mob), "Invalid opponent");
        mob.setTarget(p);
        return mob;
    }

    void start(ServerPlayer p, Case scenario) {
        check(plan == null && victim == null && foe == null && p.onGround() && p.getOffhandItem().isEmpty()
                && p.getInventory().selected == 0 && Math.abs(p.getYRot()) < .05
                && p.invulnerableTime == 0 && p.isAlive() && time(p) >= ready(p), "Unready " + scenario);
        plan = scenario;
        owner = p;
        previous = ready(p);
        observed = start = -1;
        uses = hits = strikes = 0;
        before = 0;
        source = null;
        arrow = null;
        spent = false;
        if (scenario != Case.HOLD) foe = husk(p, scenario.x * 2.36, scenario.z * 2.36);
    }

    private void observedUse(PlayerInteractEvent.RightClickItem event) {
        if (event.getEntity() != owner || plan == null || event.getHand() != InteractionHand.MAIN_HAND) return;
        if (++uses == 1) observed = time(owner);
    }

    private void tick(PlayerTickEvent.Post event) {
        if (plan == null || event.getEntity() != owner || failure != null) return;
        try {
            var p = owner;
            var state = ListeningGuard.snapshot(p);
            if (ready(p) == previous) return;
            if (start < 0) {
                start = ready(p) - 40;
                check(observed >= 0 && start >= observed && start <= observed + 3
                        && time(p) - start <= 2, "No preceding vanilla use " + plan);
                System.out.println("GUARD_RAISE " + plan + " vanilla=" + observed + " start=" + start
                        + " deadline=" + ready(p) + " previous=" + previous);
            }
            long age = time(p) - start;
            check(ready(p) == start + 40 && state.cooldownTicks() == Math.max(0, 40 - age), "Rearmed " + plan);
            if (hits == 0) check(state.stanceTicks() == Math.max(0, 6 - age), "Wrong window " + plan + " " + age);
            if (spent || plan == Case.HOLD || age < plan.tick) return;
            check(age == plan.tick && foe.isAlive() && !foe.isNoAi() && p.hasLineOfSight(foe), "Late contact " + plan);
            spent = true;
            if (plan == Case.PROJECTILE) {
                arrow = new Arrow(p.serverLevel(), foe, Items.ARROW.getDefaultInstance(), null);
                arrow.setPos(foe.getX(), p.getY() + 1.2, foe.getZ());
                arrow.shoot(0, 0, -2.0, 2.0F, 0);
                check(p.serverLevel().addFreshEntity(arrow), "Arrow spawn failed");
                return;
            }
            // Move into legal melee reach only for this attack. Keep autonomous AI away on all other ticks.
            var from = foe.position();
            foe.moveTo(p.getX() + plan.x, p.getY(), p.getZ() + plan.z, 180, 0);
            check(foe.isWithinMeleeAttackRange(p) && foe.doHurtTarget(p), "Husk failed to attack " + plan);
            foe.moveTo(from.x, from.y, from.z, 180, 0);
        } catch (Throwable error) {
            failure = error;
        }
    }

    private void beforeDamage(LivingDamageEvent.Pre event) {
        if (event.getEntity() != owner || failure != null) return;
        try {
            var p = owner;
            check(plan != null && spent && ++strikes == 1 && before == 0 && p.isAlive(), "Extra damage " + plan);
            source = event.getSource();
            boolean shot = plan == Case.PROJECTILE;
            check(source.getEntity() == foe && (shot ? source.getDirectEntity() == arrow && source.is(DamageTypes.ARROW)
                    : source.getDirectEntity() == foe && source.is(DamageTypes.MOB_ATTACK)), "Different damage source");
            long age = time(p) - start;
            check((shot ? age >= plan.tick && age <= 5 : age == plan.tick)
                    && ListeningGuard.snapshot(p).stanceTicks() == Math.max(0, 6 - age), "Mistimed hit " + plan + " " + age);
            before = event.getNewDamage();
            health = p.getHealth();
            gold = p.getAbsorptionAmount();
        } catch (Throwable error) {
            failure = error;
        }
    }

    private void afterDamage(LivingDamageEvent.Post event) {
        if (event.getEntity() != owner || failure != null) return;
        try {
            var p = owner;
            float lost = health - p.getHealth(), absorbed = gold - p.getAbsorptionAmount();
            float dealt = event.getNewDamage() + event.getReduction(DamageContainer.Reduction.ABSORPTION);
            check(++hits == 1 && event.getSource() == source && before > 0 && p.isAlive()
                    && Math.abs(dealt - before * (plan.valid() ? .55 : 1)) < .00001
                    && Math.abs(lost + absorbed - dealt) < .00001, "Unexpected real damage " + plan);
            int stepAge = -1;
            if (plan == Case.NIGHT) {
                stepAge = 120 - MineralSteps.snapshot(p).cooldownTicks();
                check(stepAge >= 6 && stepAge <= 59, "Outside step link " + stepAge);
                lastNight = time(p);
            }
            if (plan == Case.AGAIN) check(time(p) > lastNight && time(p) - lastNight <= 200, "Too late for streak");
            System.out.printf(Locale.ROOT, "GUARD_DAMAGE %s age=%d raw=%.4f dealt=%.4f health=%.4f absorption=%.4f"
                    + " stepAge=%d now=%d kind=%s%n", plan, time(p) - start, before, dealt, lost, absorbed, stepAge, time(p),
                    arrow == null ? "melee" : "arrow");
        } catch (Throwable error) {
            failure = error;
        }
    }

    void healthy() {
        if (failure != null) throw new AssertionError("Combat observation failed", failure);
    }

    void finish(ServerPlayer p) {
        healthy();
        var current = ListeningGuard.snapshot(p);
        check(start >= 0 && ready(p) == start + 40 && p == owner && current.stanceTicks() == 0, "Wrong end " + plan);
        if (plan == Case.HOLD) {
            check(uses >= 2 && hits == 0 && time(p) - start > 40 && current.cooldownTicks() == 0, "Hold not exercised");
        } else {
            check(uses == 1 && hits == 1 && strikes == 1 && spent && foe.isAlive() && foe.getHealth() == 1
                    && (current.answerTicks() > 0) == plan.valid(), "Missed hit or unintended counter " + plan + " " + current);
        }
        System.out.println("GUARD_END " + plan + " vanilla=" + uses + " age=" + (time(p) - start)
                + " hits=" + hits + " answer=" + current.answerTicks());
        plan = null;
    }

    void clear() {
        if (foe != null && foe.isAlive()) foe.discard();
        foe = null;
    }

    void target(ServerPlayer p, boolean original) {
        owner = p;
        if (original) {
            check(foe != null && foe.isAlive(), "No original attacker");
            victim = foe;
        } else {
            if (foe != null) foe.moveTo(p.getX() + 5, p.getY(), p.getZ(), 0, 0);
            victim = husk(p, 0, 2.36);
        }
        check(p.getInventory().selected == 0 && victim.isAlive(), "Wrong attacker or weapon");
        kills = WeaponMastery.read(p.getMainHandItem()).kills();
        deaths = 0;
    }

    int targetId() { return victim.getId(); }

    void retire() {
        healthy();
        check(plan == null && victim == null && foe == null, "Overlapping encounters");
        owner = null;
    }

    private void death(LivingDeathEvent event) {
        if (event.getEntity() != victim || failure != null) return;
        if (event.getSource().getEntity() != owner || event.getSource().getDirectEntity() != owner || victim.isNoAi()) {
            failure = new AssertionError("Unexpected credited kill");
        }
        deaths++;
    }

    void verifyKill(ServerPlayer p, String label) {
        healthy();
        var stats = WeaponMastery.read(p.getMainHandItem());
        check(victim.isDeadOrDying() && deaths == 1 && victim.getPersistentData().getBoolean("absmod:mastery_counted")
                && stats.kills() == kills + 1 && stats.points() == stats.kills(), "Invalid kill " + label);
        System.out.println("GUARD_KILL " + label + " original=" + (foe == victim) + " before=" + kills
                + " after=" + stats.points() + " answer=" + ListeningGuard.snapshot(p).answerTicks());
        victim = null;
    }
}

/** Optional natural approach and cold restart. Neither test writes a deadline or advances the world clock. */
final class GuardReload {
    private ServerPlayer owner;
    private Husk enemy;
    private long input = -1, observed = -1, damaged = -1, loaded, deadline;
    private float health, incoming, lost;
    private boolean direct;
    private ListeningGuard.Snapshot login;
    private final boolean restore = Boolean.getBoolean("absmod.guardRestore");
    private boolean thawed;

    GuardReload() {
        var bus = NeoForge.EVENT_BUS;
        if (restore) {
            // Exclude launch and world-loading time from the 40-tick measurement.
            bus.addListener((ServerStartedEvent event) -> event.getServer().tickRateManager().setFrozen(true));
            bus.addListener(this::joined);
        } else if (Boolean.getBoolean("absmod.guardApproach")) {
            bus.addListener(this::used);
            bus.addListener(EventPriority.HIGHEST, this::before);
            bus.addListener(this::after);
        }
    }

    void spawn(ServerPlayer player) {
        owner = player;
        var level = player.serverLevel();
        enemy = EntityType.HUSK.create(level);
        enemy.moveTo(player.getX(), player.getY(), player.getZ() + 6, 180, 0);
        check(player.getInventory().selected == 0 && player.getOffhandItem().isEmpty()
                && player.getAbsorptionAmount() == 0 && player.invulnerableTime == 0 && player.onGround()
                && !enemy.isNoAi() && enemy.getHealth() == enemy.getMaxHealth()
                && enemy.getTarget() == null && level.noCollision(enemy) && level.addFreshEntity(enemy), "Wild spawn");
        System.out.printf(Locale.ROOT, "GUARD_AI spawned=%.2f speed=%.3f hp=%.1f knockback=%.1f%n",
                enemy.distanceTo(player), enemy.getAttributeValue(Attributes.MOVEMENT_SPEED), enemy.getHealth(),
                player.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE));
    }

    boolean near(ServerPlayer p) {
        check(owner == p && damaged < 0 && enemy.isAlive(), "Missed the approach");
        if (enemy.distanceTo(p) <= 3) {
            System.out.printf(Locale.ROOT, "GUARD_RANGE tick=%d distance=%.3f%n", time(p), enemy.distanceTo(p));
        }
        if (enemy.distanceTo(p) > 1.58) return false;
        check(enemy.getTarget() == p && enemy.hasLineOfSight(p), "Husk did not acquire player");
        input = time(p);
        System.out.printf(Locale.ROOT, "GUARD_APPROACH tap=%d range=%.3f%n", input, enemy.distanceTo(p));
        return true;
    }

    private void used(PlayerInteractEvent.RightClickItem event) {
        if (event.getEntity() == owner && event.getHand() == InteractionHand.MAIN_HAND) observed = time(owner);
    }

    private void before(LivingDamageEvent.Pre event) {
        if (event.getEntity() == owner) {
            incoming = event.getNewDamage();
            health = owner.getHealth();
        }
    }

    private void after(LivingDamageEvent.Post event) {
        if (event.getEntity() != owner) return;
        var source = event.getSource();
        damaged = time(owner);
        deadline = ready(owner);
        lost = health - owner.getHealth();
        direct = source.is(DamageTypes.MOB_ATTACK) && source.getEntity() == enemy && source.getDirectEntity() == enemy;
        System.out.printf(Locale.ROOT, "GUARD_CONTACT tap=%d observed=%d deadline=%d tick=%d raw=%.4f lost=%.4f direct=%s%n",
                input, observed, deadline, damaged, incoming, lost, direct);
    }

    boolean struck(ServerPlayer p) {
        if (damaged < 0) return false;
        long raised = deadline - 40;
        check(owner == p && enemy.isAlive() && !enemy.isNoAi() && enemy.getHealth() == enemy.getMaxHealth()
                && input <= observed && observed <= raised && raised - observed <= 3 && damaged >= raised
                && damaged - raised < 6 && direct && incoming > 0 && Math.abs(lost - .55 * incoming) < .0001
                && ListeningGuard.snapshot(p).answerTicks() > 0, "Natural attack fell outside stance");
        p.server.tickRateManager().setFrozen(true);
        return true;
    }

    void frozen(ServerPlayer p) {
        var s = ListeningGuard.snapshot(p);
        check(p.server.tickRateManager().isFrozen() && s.answerTicks() > 0 && s.cooldownTicks() > 0
                && s.cooldownTicks() + time(p) == deadline && ready(p) == deadline, "No active state on save");
        System.out.println("GUARD_SAVE time=" + time(p) + " deadline=" + deadline + " cd=" + s.cooldownTicks()
                + " answer=" + s.answerTicks());
    }

    private void joined(PlayerEvent.PlayerLoggedInEvent event) {
        if (!(event.getEntity() instanceof ServerPlayer p)) return;
        owner = p;
        loaded = time(p);
        deadline = ready(p);
        login = ListeningGuard.snapshot(p);
        System.out.println("GUARD_LOGIN time=" + loaded + " deadline=" + deadline + " cd=" + login.cooldownTicks()
                + " answer=" + login.answerTicks() + " stance=" + login.stanceTicks());
    }

    void inspect(ServerPlayer p, int client) {
        check(owner == p && login != null && login.cooldownTicks() > 0 && login.cooldownTicks() + loaded == deadline
                && login.stanceTicks() == 0 && login.answerTicks() == 0 && p.server.tickRateManager().isFrozen(),
                "Unexpected restored guard " + login);
        var s = ListeningGuard.snapshot(p);
        check(s.cooldownTicks() == deadline - time(p) && s.answerTicks() == 0 && s.stanceTicks() == 0,
                "Replayed guard opportunity");
        // Remove only this fixture's attacker after observing the restored state, before starting the world clock.
        var mobs = p.serverLevel().getEntitiesOfClass(Husk.class, p.getBoundingBox().inflate(8));
        check(mobs.size() == 1 && mobs.getFirst().isAlive(), "Missing restored attacker");
        mobs.getFirst().discard();
        p.server.tickRateManager().setFrozen(false);
        thawed = true;
        System.out.println("GUARD_THAW time=" + time(p) + " cd=" + s.cooldownTicks() + " hud=" + client);
    }

    boolean cooled(ServerPlayer p) {
        var s = ListeningGuard.snapshot(p);
        check(thawed && !p.server.tickRateManager().isFrozen() && ready(p) == deadline
                && s.cooldownTicks() == Math.max(0, deadline - time(p)) && s.answerTicks() == 0
                && s.stanceTicks() == 0, "Restored clock changed");
        if (s.cooldownTicks() > 0) return false;
        System.out.println("GUARD_COOLED time=" + time(p) + " deadline=" + deadline);
        return true;
    }
}
