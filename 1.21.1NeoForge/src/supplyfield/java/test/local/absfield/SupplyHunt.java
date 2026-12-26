package test.local.absfield;

import static test.local.absfield.SupplyGather.check;

import com.abyssredemption.absmod.growth.MasteryCombat;
import com.abyssredemption.absmod.growth.WeaponMastery;
import java.util.Comparator;
import net.minecraft.commands.arguments.EntityAnchorArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobSpawnType;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.monster.Spider;
import net.minecraft.world.entity.monster.Zombie;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

/** Play only a copy of a spent-time supply run. All mobs must have a natural spawn reason and intact AI. */
final class SupplyHunt {
    private enum Step { SCOUT, ATTACK, CREDIT, RECOVER, PAY, CLOSE, FINISH }
    private final ServerPlayer p;
    private final ServerLevel level;
    private final HuntCharges kit;
    private final BlockPos home;
    private final long start;
    private long now, until, killedAt;
    private Mob target;
    private Step step = Step.SCOUT;
    private int kills, casts, triggered, beforeCooldown;
    private float beforeHealth;
    private Vec3 drop;
    private boolean captured;
    private final int[] byRank = new int[4];

    SupplyHunt(ServerPlayer player, int art) {
        p = player;
        level = p.serverLevel();
        kit = new HuntCharges(p, art);
        home = p.blockPosition();
        now = start = level.getGameTime();
        var spawn = level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING);
        check(!spawn.get() && p.gameMode.isSurvival() && p.isAlive() && level.getGameRules().getBoolean(GameRules.RULE_DOMOBLOOT),
                "Unexpected start");
        spawn.set(true, p.server);
        // Only advance the daylight clock for night spawns. Do not advance combat or cooldown time.
        long prior = level.getDayTime();
        level.setDayTime(prior - Math.floorMod(prior, 24000L) + 14000L);
        System.out.println("HUNT_START seed=" + level.getSeed() + " player=" + p.getUUID()
                + " natural=" + spawn.get() + " tick=" + now + " prior=" + prior + " dusk=" + level.getDayTime()
                + " xp=" + p.totalExperience + " hp=" + p.getHealth() + " level=" + p.experienceLevel + " art=" + art + " wear=0");
    }

    String tick() {
        if (now >= level.getGameTime()) return null;
        now = level.getGameTime();
        check(p.isAlive() && p.gameMode.isSurvival() && now - start < 18000, "Hunt failed at " + kills + " " + step);
        if (now < until) return null;
        if (level.getDayTime() % 24000 > 22400) {
            level.setDayTime(level.getDayTime() / 24000 * 24000 + 38000);
            System.out.println("HUNT_NIGHT tick=" + now + " dusk=" + level.getDayTime());
        }
        switch (step) {
            case SCOUT -> scout();
            case ATTACK -> { return cast(); }
            case CREDIT -> { return credit(); }
            case RECOVER -> collect();
            case PAY -> {
                kit.pay(kills, now - start);
                until = now + 12;
                step = Step.CLOSE;
            }
            case CLOSE -> {
                kit.close();
                step = Step.SCOUT;
                return "paid-" + kit.rank();
            }
            case FINISH -> {
                check(kit.rank() == 3 && p.getMainHandItem() == kit.staff && kit.staff.getDamageValue() == casts,
                        "Invalid final equipment");
                System.out.println("HUNT_FINISH id=" + kit.verify(kills) + " kills=" + kills + " ticks=" + (now - start)
                        + " casts=" + casts + " procs=" + triggered + " level=" + p.experienceLevel
                        + " first=" + byRank[1] + " second=" + byRank[2] + " third=" + byRank[3] + " hp=" + p.getHealth());
                return "end";
            }
        }
        return null;
    }

    private boolean suitable(Mob mob) {
        return mob.isAlive() && mob.getHealth() == mob.getMaxHealth() && mob.getSpawnType() == MobSpawnType.NATURAL
                && !mob.isNoAi() && !mob.isBaby() && !mob.isOnFire() && !mob.isInWaterOrBubble()
                && !mob.isPassenger() && !mob.isVehicle() && !mob.isInvisible()
                && (mob instanceof Zombie || mob instanceof Spider || mob instanceof Creeper);
    }

    private void scout() {
        var nearby = level.getEntitiesOfClass(Mob.class, new AABB(home).inflate(89), this::suitable);
        nearby.sort(Comparator.comparingDouble(m -> Math.abs(m.blockPosition().getY() - home.getY())));
        for (var mob : nearby) {
            var pos = HuntVantage.find(p, mob);
            if (pos == null) continue;
            target = mob;
            kit.hands.travel(pos, mob.getBoundingBox().getCenter());
            step = Step.ATTACK;
            until = now + 7;
            System.out.println("HUNT_TRACK entity=" + mob.getUUID() + " type=" + BuiltInRegistries.ENTITY_TYPE.getKey(mob.getType())
                    + " reason=" + mob.getSpawnType() + " hp=" + mob.getHealth() + " max=" + mob.getMaxHealth()
                    + " ai=" + !mob.isNoAi() + " tick=" + now + " feet=" + pos.toShortString());
            return;
        }
        if (p.blockPosition().distSqr(home) > 225) kit.hands.travel(home, Vec3.atCenterOf(home.north(2)));
        until = now + 15;
        if ((now - start) % 300 < 16) System.out.println("HUNT_WAIT nearby=" + nearby.size() + " kills=" + kills);
    }

    private String cast() {
        check(target.isAlive() && !target.isNoAi() && target.getSpawnType() == MobSpawnType.NATURAL, "Lost target");
        if (p.getCooldowns().isOnCooldown(kit.staff.getItem())) return null;
        // Reposition for cover or an approaching enemy. Never move the enemy.
        p.lookAt(EntityAnchorArgument.Anchor.EYES, target.getBoundingBox().getCenter());
        if (p.distanceTo(target) > 15.5 || p.distanceTo(target) < 7.0 || !HuntVantage.aimedAt(p, target)) {
            var next = HuntVantage.find(p, target);
            if (next == null) {
                System.out.println("HUNT_LOST entity=" + target.getUUID() + " hp=" + target.getHealth());
                step = Step.SCOUT;
                return null;
            }
            kit.hands.travel(next, target.getBoundingBox().getCenter());
            until = now + 3;
            return null;
        }
        beforeHealth = p.getHealth();
        beforeCooldown = MasteryCombat.cooldownTicks(p);
        float old = target.getHealth();
        check(p.getMainHandItem() == kit.staff && p.gameMode.useItem(p, level, kit.staff,
                InteractionHand.MAIN_HAND).consumesAction(), "Staff unavailable");
        ++casts;
        check(kit.staff.getDamageValue() == casts, "Unexpected wear");
        System.out.println("HUNT_CAST entity=" + target.getUUID() + " tick=" + now + " hp=" + target.getHealth()
                + " prev=" + old + " distance=" + p.distanceTo(target) + " wear=" + casts + " health=" + p.getHealth());
        if (target.isDeadOrDying()) {
            step = Step.CREDIT;
            killedAt = now;
            drop = target.position();
        } else if (!captured && old > target.getHealth()) {
            captured = true;
            return "first-hit";
        }
        return null;
    }

    private String credit() {
        if (WeaponMastery.read(kit.staff).kills() <= kills && now - killedAt < 6) return null;
        ++kills;
        var id = kit.verify(kills);
        int cooldown = MasteryCombat.cooldownTicks(p);
        boolean proc = beforeCooldown == 0 && cooldown > 0;
        int duration = 0;
        if (proc) {
            ++triggered;
            byRank[kit.rank()]++;
            check(kit.rank() > 0 && cooldown >= 200 - (now - killedAt), "Unjustified cooldown");
            if (kit.art == 1) {
                check(beforeHealth < p.getMaxHealth() && p.getHealth() > beforeHealth, "No healing");
            } else {
                var effect = p.getEffect(kit.art == 2 ? MobEffects.MOVEMENT_SPEED : MobEffects.DAMAGE_RESISTANCE);
                int initial = 20 * (kit.art == 2 ? 2 * kit.rank() + 1 : kit.rank() + 1);
                check(effect != null && effect.getAmplifier() == 0 && effect.getDuration() <= initial
                        && effect.getDuration() >= initial - (now - killedAt), "Timed effect mismatch");
                duration = effect.getDuration();
            }
        } else if (kit.rank() > 0 && kit.art != 1) {
            check(beforeCooldown > 0, "Effect missing");
        }
        System.out.println("HUNT_KILL num=" + kills + " entity=" + target.getUUID() + " id=" + id
                + " rank=" + kit.rank() + " tick=" + killedAt + " logged=" + now + " before=" + beforeCooldown
                + " after=" + cooldown + " triggered=" + proc + " duration=" + duration
                + " prior=" + beforeHealth + " hp=" + p.getHealth() + " level=" + p.experienceLevel);
        step = Step.RECOVER;
        until = killedAt + 21;
        if (proc && byRank[kit.rank()] == 1) return "active-" + kit.rank();
        if (kit.due(kills)) return "ready-" + (kit.rank() + 1);
        return null;
    }

    private void collect() {
        // Only orbs dropped near the contact are collected. No grants and no bypass of the pickup cooldown.
        if (now < killedAt + 34) {
            if (p.takeXpDelay > 0) return;
            for (var orb : level.getEntitiesOfClass(ExperienceOrb.class, new AABB(drop, drop).inflate(4.0))) {
                if (!orb.isAlive()) continue;
                int before = p.totalExperience;
                orb.playerTouch(p);
                if (p.totalExperience > before) {
                    System.out.println("HUNT_XP kill=" + kills + " amount=" + (p.totalExperience - before)
                            + " tick=" + now + " level=" + p.experienceLevel);
                    return;
                }
            }
            if (now < killedAt + 26) return;
        }
        if (kit.due(kills)) {
            kit.hands.travel(home, Vec3.atCenterOf(home.above(7)));
            kit.open();
            step = Step.PAY;
            until = now + 12;
        } else if (kills >= 33) {
            step = Step.FINISH;
            until = now + 15;
        } else step = Step.SCOUT;
    }
}
