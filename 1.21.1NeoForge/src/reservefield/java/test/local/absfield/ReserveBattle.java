package test.local.absfield;

import static test.local.absfield.ReserveField.check;

import com.abyssredemption.absmod.growth.MasteryCombat;
import com.abyssredemption.absmod.growth.ReserveArts;
import com.abyssredemption.absmod.growth.WeaponMastery;
import com.abyssredemption.absmod.neoforge.growth.TemperingEvents;
import com.abyssredemption.absmod.network.CombatFeedback;
import com.abyssredemption.absmod.network.MasteryCue;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingHealEvent;

/** No health edits, synthetic kills, effect injection or cooldown writes. Only the specified heal event is vetoed. */
final class ReserveBattle {
    private final ReserveField run;
    private final Set<UUID> distinct = new HashSet<>();
    private final ArrayDeque<MasteryCue> cues = new ArrayDeque<>();
    private final ArrayDeque<CombatFeedback.Burst> bursts = new ArrayDeque<>();
    private ServerPlayer owner;
    private Mob enemy;
    private ItemStack weapon;
    private boolean veto;
    private int canceled, hits, deaths, kills, peak, wear;
    private float before, damage;
    private long ready;

    ReserveBattle(ReserveField run) {
        this.run = run;
        NeoForge.EVENT_BUS.addListener(this::heal);
        NeoForge.EVENT_BUS.addListener(this::damage);
        NeoForge.EVENT_BUS.addListener(this::died);
    }

    void observe() {
        run.act("listen", 1, mc -> {
            var original = TemperingEvents.receive;
            TemperingEvents.receive = packet -> {
                original.accept(packet);
                if (packet instanceof MasteryCue cue) cues.addLast(cue);
                if (packet instanceof CombatFeedback.Burst burst) bursts.addLast(burst);
            };
        });
    }

    private void heal(LivingHealEvent event) {
        if (!veto || event.getEntity() != owner) return;
        check(event.getAmount() == 2 && ++canceled == 1, "Unexpected healing callback");
        event.setCanceled(true);
    }

    private void damage(LivingDamageEvent.Post event) {
        if (event.getEntity() != enemy || event.getNewDamage() <= 0) return;
        check(event.getSource().getEntity() == owner && event.getSource().getDirectEntity() == owner
                && owner.getMainHandItem() == weapon && !enemy.isNoAi(), "Unexpected damage source");
        hits++;
        damage += event.getNewDamage();
    }

    private void died(LivingDeathEvent event) {
        if (event.getEntity() == enemy) check(++deaths == 1 && event.getSource().getEntity() == owner
                && event.getSource().getDirectEntity() == owner, "Wrong guard kill");
    }

    void idle() {
        run.until("natural shared cooldown", mc -> ReserveField.server(mc, p -> MasteryCombat.cooldownTicks(p) == 0));
    }

    void wound() {
        run.step("controlled cactus damage", 1, p -> {
            check(p.getHealth() == 20 && p.hurt(p.damageSources().cactus(), 2) && p.getHealth() == 18,
                    "Missing two points of real damage");
        });
    }

    void drink() {
        run.slot(5);
        run.act("drink swiftness II", 1, mc -> {
            check(mc.player.getMainHandItem().is(Items.POTION), "Missing potion");
            mc.options.keyUse.setDown(true);
            KeyMapping.click(mc.options.keyUse.getKey());
        });
        run.until("started drinking", mc -> mc.player.isUsingItem());
        run.until("finished drinking", mc -> {
            if (mc.player.isUsingItem() || !mc.player.getMainHandItem().is(Items.GLASS_BOTTLE)) return false;
            ReserveField.release(mc);
            return true;
        });
        run.step("strong speed", 2, p -> {
            var speed = p.getEffect(MobEffects.MOVEMENT_SPEED);
            check(p.getMainHandItem().is(Items.GLASS_BOTTLE) && speed != null && speed.getAmplifier() == 1
                    && speed.getDuration() > 1200, "Wrong potion or effect");
        });
    }

    private void spawn(ServerPlayer p, int slot, String label) {
        boolean blade = slot == 1;
        check(p.getInventory().selected == slot && p.onGround() && p.getOffhandItem().isEmpty()
                && p.containerMenu == p.inventoryMenu && !p.isUsingItem(), "Not ready to use original " + slot);
        owner = p;
        weapon = p.getMainHandItem();
        int carry = MasteryCombat.cooldownTicks(p);
        check(label.equals("cooldown") ? carry > 90 : carry == 0, "Unexpected prior cooldown " + carry);
        ready = carry > 0 ? p.level().getGameTime() + carry : -1;
        kills = WeaponMastery.read(weapon).kills();
        peak = ReserveArts.read(weapon).uses();
        wear = weapon.getDamageValue();
        before = p.getHealth();
        hits = deaths = canceled = 0;
        damage = 0;
        veto = label.startsWith("cancel");
        enemy = blade ? EntityType.HUSK.create(p.serverLevel()) : EntityType.ENDERMITE.create(p.serverLevel());
        enemy.moveTo(.5, 90, blade ? 3.2 : 5.5, 180, 0);
        enemy.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        // A stationary opponent cannot walk back after the first ordinary blade knockback.
        if (blade) enemy.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        enemy.setPersistenceRequired();
        check(distinct.add(enemy.getUUID()) && enemy.getHealth() == enemy.getMaxHealth()
                && enemy.getHealth() == (blade ? 20 : 8) && !enemy.isNoAi() && p.serverLevel().addFreshEntity(enemy),
                "Missing full strength opponent");
        enemy.setTarget(p);
    }

    private boolean down(ServerPlayer p) {
        check(owner == p && p.isAlive() && p.getMainHandItem() == weapon && !enemy.isNoAi(), "Lost original or opponent");
        return enemy.isDeadOrDying() && enemy.getPersistentData().getBoolean("absmod:mastery_counted");
    }

    private void validate(ServerPlayer p, String label, int active, int health) {
        boolean blade = label.equals("ember");
        int cd = MasteryCombat.cooldownTicks(p);
        var mastery = WeaponMastery.read(weapon);
        int spend = active > 0 && active != mastery.art() ? 1 : 0;
        check(down(p) && deaths == 1 && (blade ? hits >= 2 : hits == 1) && damage >= (blade ? 19.99F : 7.99F)
                && mastery.kills() == kills+1 && mastery.points() == kills+1 && mastery.rank() == 2
                && ReserveArts.read(weapon).uses() == peak-spend && canceled == (veto ? 1 : 0)
                && p.getHealth() == health, "Unexpected kill, fallback or healing " + label);
        veto = false;
        check(ready > 0 ? cd > 0 && p.level().getGameTime() + cd == ready : active == 0 ? cd == 0 : cd >= 170 && cd <= 200,
                "Bad cooldown " + label + " " + cd);
        check(blade ? weapon.getDamageValue() > wear : weapon.getDamageValue() == wear + 1, "Wear " + label);
        var speed = p.getEffect(MobEffects.MOVEMENT_SPEED);
        var shield = p.getEffect(MobEffects.DAMAGE_RESISTANCE);
        if (active == 2) check(speed != null && speed.getAmplifier() == 0 && speed.getDuration() > 65, "No reserve speed");
        else if (label.equals("dormant") || label.endsWith("dawn") || blade)
            check(speed != null && speed.getAmplifier() == 1, "Overwrote a stronger speed effect");
        else check(speed == null, "Unexpected backup speed");
        check(blade ? shield != null && shield.getAmplifier() == 0 && shield.getDuration() > 25 : shield == null,
                "Incorrect protection " + label);
        System.out.println("RESERVE_KILL " + label + " uuid=" + enemy.getUUID() + " hits=" + hits + " health="
                + (int) before + "->" + health + " main=" + mastery.art() + " actual=" + active + " paid=" + spend
                + " canceled=" + canceled + " cooldown=" + cd + " tick=" + p.level().getGameTime());
    }

    private void feedback(Minecraft mc, String label, int actual) {
        check(cues.size() == 1 && bursts.size() == 1, "Missing or repeated feedback " + label);
        var cue = cues.removeFirst();
        var burst = bursts.removeFirst();
        var current = WeaponMastery.read(mc.player.getMainHandItem());
        String aura = switch (actual) {
            case 1 -> "RISE";
            case 2 -> "TRAIL";
            case 3 -> "HALO";
            default -> "NONE";
        };
        int shown = actual == 0 ? current.art() : actual;
        check(cue.owner() == mc.player.getId() && cue.owner() == burst.owner() && cue.art() == shown
                && cue.rank() == 2 && cue.gain() == 1 && cue.points() == current.points()
                && cue.triggered() == (actual != 0) && burst.aura().name().equals(aura)
                && cue.serverTick() == burst.serverTick() && (actual == 0 || cue.cooldown() == 200),
                "Wrong actual art shown in " + label + " " + cue);
        System.out.println("RESERVE_CUE " + label + " role=" + cue.role() + " art=" + shown + " aura=" + aura
                + " tick=" + cue.serverTick() + " cooldown=" + cue.cooldown());
    }

    void encounter(String label, int slot, int actual, int health) {
        run.slot(slot);
        run.until("recover", mc -> mc.player.onGround() && !mc.player.isUsingItem()
                && !mc.player.getCooldowns().isOnCooldown(mc.player.getMainHandItem().getItem()));
        run.step("opponent " + label, 5, p -> spawn(p, slot, label));
        run.act("aim " + label, 4, mc -> {
            var target = slot == 1 ? new Vec3(.5, 91.45, 3.2) : new Vec3(.5, 90.16, 5.5);
            var delta = target.subtract(mc.player.getEyePosition());
            mc.player.setYRot((float) Math.toDegrees(Math.atan2(-delta.x, delta.z)));
            mc.player.setXRot((float) -Math.toDegrees(Math.atan2(delta.y, delta.horizontalDistance())));
        });
        run.act("attack " + label, 0, mc -> {
            if (slot == 1) {
                mc.options.keyAttack.setDown(true);
                KeyMapping.click(mc.options.keyAttack.getKey());
            } else check(mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND).consumesAction(), "No cast " + label);
        });
        run.until("defeat " + label, mc -> {
            if (!ReserveField.server(mc, this::down)) return false;
            ReserveField.release(mc);
            return true;
        });
        run.act("release", 6, ReserveField::release);
        run.step("validate " + label, 1, p -> validate(p, label, actual, health));
        run.act("packets " + label, 1, mc -> feedback(mc, label, actual));
    }

    void quiet() {
        run.act("no late feedback", 0, mc -> check(cues.isEmpty() && bursts.isEmpty(), "Late activation"));
    }
}
