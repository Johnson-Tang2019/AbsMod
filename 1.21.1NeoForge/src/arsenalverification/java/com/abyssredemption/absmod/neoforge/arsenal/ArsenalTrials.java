package com.abyssredemption.absmod.neoforge.arsenal;

import com.abyssredemption.absmod.item.Petalweaver;
import com.abyssredemption.absmod.spirit.BladeSoulService;
import com.abyssredemption.absmod.spirit.BladeSoulStore;
import com.tacz.guns.api.item.IGun;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;

/** Unarmored targets in a disposable client world. No substitute damage calls. */
public final class ArsenalTrials {
    private static final InteractionHand MAIN = InteractionHand.MAIN_HAND;
    private static final BlockPos WALL = new BlockPos(1, 215, 6);
    private Husk center;
    private List<Husk> neighbors;
    private float hp;

    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError("Arsenal trial: " + label);
    }

    public static Husk target(ServerPlayer player, double x, double z) {
        var dummy = EntityType.HUSK.create(player.serverLevel());
        dummy.moveTo(x, 215, z, 180F, 0);
        dummy.setNoAi(true);
        dummy.setPersistenceRequired();
        dummy.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1024);
        dummy.getAttribute(Attributes.ARMOR).setBaseValue(0);
        dummy.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        dummy.setHealth(1024);
        player.serverLevel().addFreshEntity(dummy);
        return dummy;
    }

    private static ItemStack equip(ServerPlayer p, String path) {
        var stack = BuiltInRegistries.ITEM.get(Petalweaver.id(path)).getDefaultInstance();
        check(!stack.isEmpty(), "unknown " + path);
        p.setItemInHand(MAIN, stack);
        p.setYRot(0);
        p.setXRot(4);
        return stack;
    }

    private void cast(ServerPlayer p, String item) {
        var staff = equip(p, item);
        hp = center.getHealth();
        check(staff.use(p.level(), p, MAIN).getResult().consumesAction(), "staff cast");
    }

    private void shootBow(ServerPlayer p, String item, int ticks) {
        hp = center.getHealth();
        var bow = equip(p, item);
        var level = p.level();
        check(bow.use(level, p, MAIN).getResult().consumesAction(), "draw " + item);
        bow.releaseUsing(level, p, bow.getUseDuration(p)-ticks);
        p.stopUsingItem();
    }

    private float dealt() {
        return hp - center.getHealth();
    }

    public void tick(ServerPlayer p, int time) {
        var level = p.serverLevel();
        if (time == 0) {
            for (int x=-1; x<=1; x++) for (int y=215; y<=216; y++)
                level.removeBlock(new BlockPos(x,y,3), false);
            ArsenalChecks.verifyGear(p);
            p.getInventory().add(new ItemStack(Items.ARROW, 14));
            p.teleportTo(level, .5, 215, .5, Set.of(), 0, 4);
            center = target(p, .5, 6.5);
            neighbors = List.of(target(p, -1.3, 6.5), target(p, .5, 8.3),
                    target(p, -.5, 5.3), target(p, 2.5, 6.5));
            level.setBlockAndUpdate(WALL, Blocks.SMOOTH_QUARTZ.defaultBlockState());
            level.setBlockAndUpdate(WALL.above(), Blocks.SMOOTH_QUARTZ.defaultBlockState());
        }
        if (time == 6) {
            cast(p, "blossom_staff");
            check(Math.abs(dealt() - 8) < .02 && center.hasEffect(MobEffects.MOVEMENT_SLOWDOWN), "staff hit");
            check(neighbors.stream().filter(h -> h.hasEffect(MobEffects.MOVEMENT_SLOWDOWN)).count() == 3
                    && !neighbors.getLast().hasEffect(MobEffects.MOVEMENT_SLOWDOWN), "three visible slow targets");
            check(p.getCooldowns().isOnCooldown(BuiltInRegistries.ITEM.get(Petalweaver.id("dark_blossom_staff_stage_8"))),
                    "shared staff recovery");
        }
        if (time == 22) {
            neighbors.get(1).discard();
            shootBow(p, "blossom_bow", 20);
        }
        if (time == 31) {
            System.out.println("PETAL_BOW full_I=" + dealt());
            check(dealt() >= 8 && center.hasEffect(MobEffects.GLOWING)
                    && center.getEffect(MobEffects.MOVEMENT_SLOWDOWN).getAmplifier() == 1, "bow relay");
            check(ArsenalChecks.has(p, "blossom_focus") && ArsenalChecks.has(p, "blossom_relay"), "full bow progress");
            check(ArsenalChecks.has(p, "blossom_cast"), "staff progress");
        }
        if (time == 41) {
            cast(p, "dark_blossom_staff_stage_8");
            check(Math.abs(dealt() - 56) < .02 && Math.abs(neighbors.getFirst().getHealth() - 1001.6F) < .03
                    && neighbors.getLast().getHealth() == 1024, "dark burst / wall");
            System.out.println("PETAL_STAFF_PASS ordinary_I=8 dark_VIII=" + dealt() + " splash="
                    + (1024 - neighbors.getFirst().getHealth()));
            neighbors.forEach(Husk::discard);
            level.removeBlock(WALL, false);
            level.removeBlock(WALL.above(), false);
        }
        if (time == 59) shootBow(p, "blossom_bow_stage_9", 8);
        if (time == 70) {
            check(dealt() > 0 && dealt() < 10, "partial arrow " + dealt());
            System.out.println("PETAL_BOW partial_IX=" + dealt());
        }
        if (time == 80) shootBow(p, "blossom_bow_stage_9", 20);
        if (time == 88) {
            System.out.println("PETAL_BOW full_IX=" + dealt());
            check(dealt() >= 38, "full draw IX");
        }
        if (time == 103) {
            neighbors = List.of(target(p, .5, 9.5));
            shootBow(p, "dark_blossom_bow_stage_8", 20);
            check(p.getCooldowns().isOnCooldown(BuiltInRegistries.ITEM.get(Petalweaver.id("blossom_bow"))),
                    "shared dark bow recovery");
        }
        if (time == 112) {
            System.out.println("PETAL_BOW full_dark_VIII=" + dealt() + " pierce=" + (1024 - neighbors.getFirst().getHealth()));
            check(dealt() >= 61 && neighbors.getFirst().getHealth() < 1024, "dark piercing arrow");
            neighbors.forEach(Husk::discard);
        }
        if (time == 131) shootBow(p, "blossom_bow", 20);
        if (time == 147) {
            p.setHealth(12);
            cast(p, "blossom_staff_stage_9");
            System.out.println("PETAL_MEND " + dealt() + " health=" + p.getHealth());
            check(Math.abs(dealt() - 35) < .02 && p.getHealth() == 14, "mend");
            center.teleportTo(.5, 215, 2.8);
            var blade = equip(p, "meow_blade");
            BladeSoulService.initialize(BladeSoulStore.forInitialization(p.server), blade, p.getUUID());
            hp = center.getHealth();
        }
        if (time == 168 || time == 286) {
            var aim = com.abyssredemption.absmod.combat.BladeAttackExecutor.pick(p);
            check(aim instanceof net.minecraft.world.phys.EntityHitResult entity && entity.getEntity() == center,
                    "pre-swing aim " + p.getViewVector(1) + " target " + center.position());
        }
        if (time == 184) {
            System.out.println("PETAL_CUT damage=" + dealt());
            check(dealt() > 0 && ArsenalChecks.has(p, "blossom_cut"), "authorized blade damage");
        }
        if (time == 261) cast(p, "blossom_staff");
        if (time == 274) {
            var blade = equip(p, "meow_blade_stage_9");
            BladeSoulService.initialize(BladeSoulStore.forInitialization(p.server), blade, p.getUUID());
            hp = center.getHealth();
        }
        if (time == 302) {
            check(p.hasEffect(MobEffects.DAMAGE_RESISTANCE), "blade relay");
            System.out.println("PETAL_BLADE_GUARD_PASS damage=" + dealt());
            center.teleportTo(.5, 215, 8.5);
        }
        if (time == 408) {
            shootBow(p, "blossom_bow", 20);
        }
        if (time == 484) {
            check(p.hasEffect(MobEffects.MOVEMENT_SPEED), "gun relay");
            System.out.println("PETAL_RELAY_PASS guard/pin/mend/stride");
            center.discard();
        }
    }
}
