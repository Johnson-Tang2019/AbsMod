package test.local.absfield;

import static test.local.absfield.NaturalProof.item;
import static test.local.absfield.NaturalTrekField.check;

import com.abyssredemption.absmod.combat.BlossomRelay.Role;
import com.abyssredemption.absmod.growth.WeaponMastery;
import com.abyssredemption.absmod.survey.FieldTemper;
import java.util.UUID;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.level.GameType;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;

/** One disposable natural-survey run. The controller alone drives the player's inputs. */
final class NaturalOpponent {
    private static ServerPlayer owner;
    private static UUID weapon;
    private static Husk enemy;
    private static int hits, deaths;
    private static float damage;
    private static boolean reported;

    private NaturalOpponent() {}

    static void equip(ServerPlayer p) {
        var bag = p.getInventory();
        check(owner == null && bag.getItem(3).isEmpty() && bag.getItem(4).isEmpty(), "Occupied trial slots");
        var blade = item("meow_blade").getDefaultInstance();
        check(WeaponMastery.imprint(blade, 1, 1), "Cannot prepare rank I blade");
        weapon = blade.get(WeaponMastery.COMPONENT).id();
        owner = p;
        bag.setItem(3, item("field_guide").getDefaultInstance());
        bag.setItem(4, blade);
        p.inventoryMenu.broadcastFullState();
    }

    private static WeaponMastery.Progress progress(ServerPlayer p) {
        var blade = p.getMainHandItem();
        var record = blade.get(WeaponMastery.COMPONENT);
        check(p == owner && p.isAlive() && p.gameMode.getGameModeForPlayer() == GameType.SURVIVAL
                && p.level() == p.server.overworld() && p.getInventory().selected == 4
                && blade.is(item("meow_blade")) && record != null && weapon.equals(record.id())
                && record.progress().rank() == 1 && record.progress().art() == 1
                && p.getOffhandItem().is(item(NaturalProof.LENS)), "Wrong trial participant or weapon");
        return record.progress();
    }

    static void spawn(ServerPlayer p, SurveyTunnel route) {
        var level = p.serverLevel();
        var state = FieldTemper.snapshot(p);
        var initial = progress(p);
        check(enemy == null && initial.kills() == 0 && initial.points() == 0
                && state != null && state.ore() == FieldTemper.Ore.OPAL && state.phase() == FieldTemper.Phase.DEFEAT
                && state.inRange() && state.holdingWeapon() && state.holdingLens()
                && level.isEmptyBlock(route.target()) && p.onGround() && p.getDirection() == route.outward()
                && route.distance(p.position()) > .45 && route.distance(p.position()) < 1.55,
                "Expected a sampled opal and the outward-facing player beside it");
        check(level.getDifficulty() != Difficulty.PEACEFUL, "Use a non-peaceful survey copy for combat");
        var feet = p.position().add(Vec3.atLowerCornerOf(route.outward().getNormal()).scale(2.5));
        enemy = EntityType.HUSK.create(level);
        check(enemy != null, "No husk");
        enemy.moveTo(feet.x, feet.y, feet.z, route.outward().getOpposite().toYRot(), 0);
        check(!enemy.isBaby() && !enemy.isNoAi() && enemy.getHealth() == 20 && enemy.getMaxHealth() == 20
                && level.noCollision(enemy) && enemy.getMainHandItem().isEmpty() && enemy.getOffhandItem().isEmpty(),
                "Expected a full-health adult husk in open tunnel space");
        for (var armor : enemy.getArmorSlots()) check(armor.isEmpty(), "Equipped husk");
        NeoForge.EVENT_BUS.addListener(NaturalOpponent::hurt);
        NeoForge.EVENT_BUS.addListener(NaturalOpponent::died);
        check(level.addFreshEntity(enemy), "Could not add tunnel opponent");
        enemy.setTarget(p);
        check(enemy.getTarget() == p && enemy.hasLineOfSight(p), "Husk cannot pursue the surveyor");
    }

    private static void hurt(LivingDamageEvent.Post event) {
        if (event.getEntity() != enemy || event.getNewDamage() <= 0) return;
        check(!enemy.isNoAi() && event.getSource().getEntity() == owner && event.getSource().getDirectEntity() == owner,
                "Unexpected damage to the tunnel opponent");
        progress(owner);
        hits++;
        damage += event.getNewDamage();
    }

    private static void died(LivingDeathEvent event) {
        if (event.getEntity() != enemy) return;
        check(++deaths == 1 && event.getSource().getEntity() == owner && event.getSource().getDirectEntity() == owner,
                "Unexpected tunnel death");
    }

    static boolean won(ServerPlayer p) {
        if (reported) return p == owner;
        var stats = progress(p);
        var state = FieldTemper.snapshot(p);
        check(enemy != null && !enemy.isNoAi() && state != null && state.ore() == FieldTemper.Ore.OPAL
                && state.holdingWeapon() && state.holdingLens(), "Lost natural trial");
        if (!enemy.isDeadOrDying()) {
            check(enemy.isAlive() && deaths == 0 && stats.kills() == 0 && stats.points() == 0
                    && state.phase() == FieldTemper.Phase.DEFEAT, "Premature credit or despawn");
            return false;
        }
        // Mastery commits after the death listeners return, potentially in the next server tick.
        if (!enemy.getPersistentData().getBoolean("absmod:mastery_counted")) return false;
        check(deaths == 1 && hits >= 2 && damage >= 19.99F && stats.kills() == 1 && stats.points() == 1
                && state.phase() == FieldTemper.Phase.RETURN && state.role() == Role.BLADE,
                "Expected a direct blade kill, exactly one mastery point and a return objective");
        reported = true;
        System.out.println("NATURAL_TRIAL_OPPONENT type=husk ai=true health=20 armor=none hits=" + hits
                + " damage=" + damage + " deaths=1 mastery=0->1 points=0->1 phase=RETURN role=BLADE");
        return true;
    }
}
