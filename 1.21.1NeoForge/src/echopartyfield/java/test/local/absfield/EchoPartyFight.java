package test.local.absfield;

import static test.local.absfield.EchoPartyTrial.*;

import com.abyssredemption.absmod.boss.GuardianDamage;
import com.abyssredemption.absmod.boss.GuardianEncounter;
import com.abyssredemption.absmod.boss.GuardianReviews;
import com.abyssredemption.absmod.boss.GuardianRoleReviews;
import com.abyssredemption.absmod.boss.NetherEchoes;
import com.abyssredemption.absmod.combat.BossPressure;
import java.io.IOException;
import java.util.Set;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/** Observe one interrupted solo attempt and three clean ownership tests. Never inject damage or awards. */
final class EchoPartyFight {
    private ServerPlayer a, b;
    private GuardianEncounter target;
    private Step step;
    private float hp;
    private boolean done, left, half;
    private int hits, assists, uses, deaths;

    void listen(IEventBus bus) {
        bus.addListener(this::spawn);
        bus.addListener(this::hit);
        bus.addListener(this::death);
        bus.addListener(this::ritual);
    }

    private static void equip(ServerPlayer p) {
        p.setItemSlot(EquipmentSlot.HEAD, new ItemStack(Items.NETHERITE_HELMET));
        p.setItemSlot(EquipmentSlot.CHEST, new ItemStack(Items.NETHERITE_CHESTPLATE));
        p.setItemSlot(EquipmentSlot.LEGS, new ItemStack(Items.NETHERITE_LEGGINGS));
        p.setItemSlot(EquipmentSlot.FEET, new ItemStack(Items.NETHERITE_BOOTS));
        p.getInventory().setItem(1, new ItemStack(item("blossom_staff_stage_9")));
        p.removeAllEffects();
        p.setHealth(p.getMaxHealth());
        p.getFoodData().setFoodLevel(20);
        p.getFoodData().setSaturation(5);
        p.getFoodData().setExhaustion(0);
    }

    void prepare(Step battle, ServerPlayer owner, ServerPlayer other) {
        check(target == null || target.isRemoved() && done, "Prior guardian active");
        step = battle;
        a = owner;
        b = other;
        left = done = half = false;
        assists = hits = uses = 0;
        target = null;
        var world = a.server.getLevel(Level.NETHER);
        if (battle == Step.ASSIST) {
            for (int dx = -34; dx <= 34; ++dx) for (int dz = -34; dz <= 34; ++dz) {
                world.setBlock(ALTAR.offset(dx, 0, dz), (dx % 5 == 0 && dz % 5 == 0 ? Blocks.SEA_LANTERN
                        : Blocks.POLISHED_BLACKSTONE_BRICKS).defaultBlockState(), 2);
            }
            a.getInventory().setItem(0, new ItemStack(item("cherry_crystal"), 5));
            equip(b);
            b.teleportTo(world, 6.5, 160.125, .5, Set.of(), 90, 0);
            b.inventoryMenu.broadcastFullState();
        }
        check(a.getInventory().getItem(0).getCount() == 5 - deaths && a.getOffhandItem().isEmpty(),
                "Incorrect previous ritual cost");
        world.setBlockAndUpdate(ALTAR, step.kind().altar().defaultBlockState());
        equip(a);
        a.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(step.kind().offering()));
        a.teleportTo(world, .5, 160.125, 3.3, Set.of(), 180, 0);
        a.setDeltaMovement(Vec3.ZERO);
        a.fallDistance = 0;
        a.inventoryMenu.broadcastFullState();
    }

    private void ritual(PlayerInteractEvent.RightClickBlock e) {
        if (step != null && e.getEntity() == a && e.getPos().equals(ALTAR)
                && e.getHand() == InteractionHand.MAIN_HAND && a.isShiftKeyDown()) {
            check(++uses == 1 && a.getMainHandItem().is(item("cherry_crystal"))
                    && a.getMainHandItem().getCount() == 5 - deaths
                    && a.getOffhandItem().is(step.kind().offering()), "Wrong summon");
        }
    }

    private void spawn(EntityJoinLevelEvent e) {
        if (!(e.getEntity() instanceof GuardianEncounter boss) || step == null) return;
        check(target == null && uses == 1 && boss.kind() == step.kind() && boss.getHealth() == step.kind().health()
                && boss.getMaxHealth() == boss.getHealth() && !boss.isNoAi() && !boss.awakened()
                && boss.level().dimension() == Level.NETHER && boss.position().distanceToSqr(CENTER) < .001,
                "Invalid initial guardian");
        target = boss;
        hp = boss.getHealth();
        System.out.println("PAIR_START step=" + step + " target=" + boss.getUUID() + " hp=" + hp
                + " tick=" + a.server.getTickCount() + " crystals=" + a.getMainHandItem().getCount());
    }

    private void hit(LivingDamageEvent.Post e) {
        if (e.getEntity() != target || target.getHealth() == hp) return;
        var src = e.getSource();
        var p = src.getEntity();
        check((p == a || p == b && step == Step.ASSIST && !left) && hp > target.getHealth()
                && src.getDirectEntity() == p && src.is(DamageTypes.INDIRECT_MAGIC)
                && p.getUUID().equals(BossPressure.rangedOwner(target, src))
                && ((ServerPlayer) p).getMainHandItem().is(item("blossom_staff_stage_9")), "Not a player spell");
        if (p == a) hits++;
        else assists++;
        System.out.println("PAIR_HIT step=" + step + " player=" + p.getScoreboardName()
                + " before=" + hp + " after=" + target.getHealth() + " tick=" + a.server.getTickCount());
        hp = target.getHealth();
        if (hp == step.kind().health() / 2) half = true;
    }

    private void death(LivingDeathEvent e) {
        if (e.getEntity() != target) return;
        check(e.getSource().getEntity() == a && hits > 0 && hp == 0 && half && target.awakened()
                && !done && (step != Step.ASSIST || left && assists == 1), "Bad victory");
        done = true;
        deaths++;
        System.out.println("PAIR_KILL step=" + step + " target=" + target.getUUID() + " hits=" + hits
                + " assists=" + assists + " tick=" + a.server.getTickCount() + " ticks=" + target.tickCount);
    }

    void update() throws IOException {
        if (step == Step.ASSIST && assists == 1 && !left) {
            check(a.isAlive() && b.isAlive() && hp > 0 && b.level().dimension() == Level.NETHER, "Late assist");
            b.teleportTo(b.server.overworld(), -3.5, 90.125, .5, Set.of(), 0, 0);
            left = true;
            mark(step, "withdrawn");
            System.out.println("PAIR_LEFT step=" + step + " tick=" + a.server.getTickCount() + " hp=" + hp);
        }
        if (target == null || done) return;
        check(target.isAlive() && !target.isNoAi() && a.isAlive() && b.isAlive()
                && a.level() == target.level() && a.position().distanceToSqr(CENTER) < 32 * 32
                && !a.getAbilities().invulnerable && NetherEchoes.snapshot(b).mask() == 0,
                "Encounter interrupted");
    }

    boolean verify() {
        if (!done || !target.isRemoved()) return false;
        boolean interrupted = step == Step.ASSIST;
        var type = step.kind();
        var summary = GuardianReviews.snapshot(a, type);
        var damage = GuardianRoleReviews.snapshot(a, type);
        check(b.level().dimension() == Level.OVERWORLD && a.getOffhandItem().isEmpty()
                && a.getInventory().countItem(item("cherry_crystal")) == 5 - deaths
                && a.getInventory().countItem(item(type.trophy())) == (step == Step.LION ? 2 : 1)
                && GuardianReviews.snapshot(b, type).wins() == 0 && GuardianRoleReviews.snapshot(b, type) == null
                && summary.wins() == (interrupted ? 0 : 1)
                && (interrupted ? damage == null : damage != null && damage.amount(GuardianDamage.Source.STAFF)
                == type.health() && summary.hits() == hits), "Shared or incorrect record " + summary);
        return true;
    }
}
