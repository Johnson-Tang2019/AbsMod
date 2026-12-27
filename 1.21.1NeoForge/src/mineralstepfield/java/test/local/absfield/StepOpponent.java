package test.local.absfield;

import static test.local.absfield.MineralStepField.check;

import com.abyssredemption.absmod.growth.MineralSteps;
import com.abyssredemption.absmod.growth.WeaponMastery;
import com.abyssredemption.absmod.item.Petalweaver;
import com.tacz.guns.api.client.gameplay.IClientPlayerGunOperator;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.builder.GunItemBuilder;
import com.tacz.guns.api.item.gun.FireMode;
import com.tacz.guns.entity.EntityKineticBullet;
import com.tacz.guns.util.DefaultGunAttachments;
import net.minecraft.client.KeyMapping;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.EntityHitResult;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;

/** Standard survival damage against one stationary, AI-enabled, one-health husk at a time. */
final class StepOpponent {
    private final MineralStepField run;
    private ServerPlayer owner;
    private Husk victim;
    private int slot, kills, parts, deaths, left, ammo;
    private float damage;

    StepOpponent(MineralStepField run) {
        this.run = run;
        NeoForge.EVENT_BUS.addListener(this::hurt);
        NeoForge.EVENT_BUS.addListener(this::death);
    }

    static ItemStack gun(ServerPlayer p) {
        var id = Petalweaver.id("blossom_gun");
        return GunItemBuilder.create().setId(id).setCount(1).setAmmoCount(16)
                .setFireMode(FireMode.SEMI).putAllVirtualAttachment(DefaultGunAttachments.defaults(id))
                .build(p.registryAccess());
    }

    private static int rounds(ItemStack gun) { return IGun.getIGunOrNull(gun).getCurrentAmmoCount(gun); }

    private void spawn(ServerPlayer p, int selected) {
        check(victim == null && p.getInventory().selected == selected && p.onGround()
                && Math.abs(p.getYRot()) < .1 && p.getMainHandItem().has(WeaponMastery.COMPONENT), "Bad attack start");
        owner = p;
        slot = selected;
        kills = WeaponMastery.read(p.getMainHandItem()).kills();
        if (slot == 4) ammo = rounds(p.getMainHandItem());
        parts = deaths = left = 0;
        damage = 0;
        var at = p.position().add(0, 0, slot <= 1 ? 2.36 : 5.4);
        victim = EntityType.HUSK.create(p.serverLevel());
        victim.moveTo(at.x, at.y, at.z, 180, 0);
        victim.setPersistenceRequired();
        victim.getAttribute(Attributes.ARMOR).setBaseValue(0);
        victim.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        victim.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        if (slot == 2 || slot == 4) victim.getAttribute(Attributes.SCALE).setBaseValue(1.65);
        victim.setHealth(1);
        check(!victim.isNoAi() && p.serverLevel().noCollision(victim) && p.serverLevel().addFreshEntity(victim),
                "Invalid controlled target");
    }

    private void hurt(LivingDamageEvent.Post event) {
        if (event.getEntity() != victim || event.getNewDamage() <= 0) return;
        var source = event.getSource();
        check(owner.getInventory().selected == slot && source.getEntity() == owner, "Wrong attacker");
        var direct = source.getDirectEntity();
        boolean valid = switch (slot) {
            case 2 -> direct instanceof AbstractArrow shot && shot.getOwner() == owner
                    && shot.getPersistentData().getBoolean("absmod:full_draw");
            case 4 -> direct instanceof EntityKineticBullet bullet && bullet.getOwner() == owner;
            default -> direct == owner;
        };
        check(valid, "Unexpected direct hit at slot " + slot);
        parts++;
        damage += event.getNewDamage();
    }

    private void death(LivingDeathEvent event) {
        if (event.getEntity() != victim) return;
        check(event.getSource().getEntity() == owner && !victim.isNoAi(), "Invalid death");
        left = MineralSteps.snapshot(owner).durationTicks();
        deaths++;
    }

    private void verify(ServerPlayer p, String label, boolean pursuit) {
        var stats = WeaponMastery.read(p.getMainHandItem());
        int window = MineralSteps.snapshot(p).durationTicks();
        check(p == owner && p.getInventory().selected == slot && victim.isDeadOrDying() && deaths == 1
                && parts >= 1 && damage > 0 && victim.getPersistentData().getBoolean("absmod:mastery_counted")
                && stats.kills() == kills + 1 && stats.points() == stats.kills(), "Wrong kill " + label + " " + stats);
        check(pursuit ? left > 0 && (slot == 0 ? window > 0 : window == 0) : left == 0 && window == 0,
                "Wrong pursuit " + label + " remaining " + left + " -> " + window);
        if (slot == 4) check(rounds(p.getMainHandItem()) == ammo - 1, "Expected one TaCZ round");
        System.out.println("STEP_HIT " + label + " slot=" + slot + " deaths=" + deaths + " parts=" + parts
                + " damage=" + damage + " points=" + kills + "->" + stats.points() + " before=" + left + " after=" + window);
        victim = null;
    }

    void fight(String label, int selected, boolean pursuit) {
        run.until("land " + label, mc -> mc.player.onGround() && mc.player.getDeltaMovement().horizontalDistance() < .02);
        run.step("spawn " + label, 3, p -> spawn(p, selected));
        run.until("aim " + label, mc -> mc.level.getEntity(victim.getId()) != null && (selected > 1
                || mc.hitResult instanceof EntityHitResult hit && hit.getEntity().getId() == victim.getId()));
        if (selected == 4) {
            run.until("TaCZ fire", mc -> IClientPlayerGunOperator.fromLocalPlayer(mc.player).shoot().name().equals("SUCCESS"));
        } else {
            run.act("attack " + label, selected == 2 ? 23 : 2, mc -> {
                if (selected <= 1) mc.options.keyAttack.setDown(true);
                else {
                    if (selected == 2) mc.options.keyUse.setDown(true);
                    KeyMapping.click(mc.options.keyUse.getKey());
                }
            });
        }
        run.act("release " + label, 9, mc -> {
            if (selected == 2) check(mc.player.getTicksUsingItem() >= 20, "Expected a full draw");
            MineralStepField.release(mc);
        });
        run.step("real kill " + label, 1, p -> verify(p, label, pursuit));
    }
}
