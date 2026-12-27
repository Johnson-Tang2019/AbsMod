package test.local.absfield;

import static test.local.absfield.ReserveField.check;

import com.abyssredemption.absmod.growth.MasteryCombat;
import com.abyssredemption.absmod.growth.ReserveArts;
import com.abyssredemption.absmod.growth.WeaponMastery;
import com.abyssredemption.absmod.neoforge.growth.TemperingEvents;
import com.abyssredemption.absmod.network.MasteryCue;
import java.util.ArrayDeque;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;

/** Pre-grade both originals. The real menus pay for each reserve and ordinary projectile deaths spend them. */
final class RangedReserveRoute {
    private final ReserveField run;
    private final UUID[] ids = new UUID[3];
    private final ArrayDeque<MasteryCue> cues = new ArrayDeque<>();
    private ServerPlayer owner;
    private Mob victim;
    private Projectile launched;
    private int slot, deaths;
    private long killTick, deadline;
    private ItemStack weapon;

    RangedReserveRoute(ReserveField run) {
        this.run = run;
        NeoForge.EVENT_BUS.addListener(this::join);
        NeoForge.EVENT_BUS.addListener(this::death);
    }

    private void join(EntityJoinLevelEvent event) {
        if (owner == null || !(event.getEntity() instanceof Projectile shot) || shot.getOwner() != owner) return;
        check(launched == null && (slot == 1 ? shot instanceof AbstractArrow : RoleGun.bullet(shot)), "Wrong launch");
        launched = shot;
        System.out.println("RANGED_SHOT slot=" + slot + " projectile=" + shot.getUUID()
                + " type=" + shot.getClass().getSimpleName() + " tick=" + owner.level().getGameTime());
    }

    private void death(LivingDeathEvent event) {
        if (event.getEntity() != victim) return;
        check(++deaths == 1 && launched != null && event.getSource().getEntity() == owner
                && event.getSource().getDirectEntity() == launched && owner.getMainHandItem() == weapon
                && MasteryCombat.boundProjectile(owner, launched), "Not the original projectile");
        var receipt = launched.getPersistentData();
        check(receipt.getUUID("absmod:mastery_weapon").equals(ids[slot])
                && receipt.getBoolean("absmod:full_draw") == (slot == 1), "Unbound shot");
        killTick = owner.level().getGameTime();
        System.out.println("RANGED_KILL slot=" + slot + " player=" + owner.getUUID() + " weapon=" + ids[slot]
                + " projectile=" + launched.getUUID() + " full=" + receipt.getBoolean("absmod:full_draw")
                + " target=" + victim.getUUID() + " tick=" + killTick);
    }

    private void setup(ServerPlayer p) {
        owner = p;
        var level = p.serverLevel();
        for (var pos : BlockPos.betweenClosed(-8, 89, -7, 8, 89, 11))
            level.setBlockAndUpdate(pos, Blocks.SMOOTH_QUARTZ.defaultBlockState());
        p.teleportTo(level, .5, 90.125, .5, Set.of(), 0, 0);
        var bag = p.getInventory();
        bag.clearContent();
        bag.selected = 0;
        bag.setItem(0, ReserveChecks.item("resonance_heart", 1));
        bag.setItem(1, ReserveChecks.item("blossom_bow_stage_9", 1));
        bag.setItem(2, RoleGun.supply(p));
        bag.setItem(9, new ItemStack(Items.ARROW, 4));
        for (int i = 1; i <= 2; i++) {
            var stack = bag.getItem(i);
            check(WeaponMastery.imprint(stack, 2, 1), "Cannot imprint " + i);
            ids[i] = stack.get(WeaponMastery.COMPONENT).id();
            check(ReserveArts.read(stack).uses() == 0, "Existing reserve");
            bag.setItem(9+i, new ItemStack(ReserveArts.material(i+1)));
        }
        check(!ids[1].equals(ids[2]) && RoleGun.rounds(bag.getItem(2)) == 40, "Wrong supply");
        p.inventoryMenu.broadcastFullState();
        System.out.println("RANGED_START owner=" + p.getUUID() + " bow=" + ids[1] + " gun=" + ids[2]);
    }

    private void state(ServerPlayer p, int done) {
        var bag = p.getInventory();
        for (int i = 1; i <= 2; i++) {
            var stack = bag.getItem(i);
            var record = WeaponMastery.read(stack);
            var backup = ReserveArts.read(stack);
            int wins = i <= done ? 1 : 0;
            check(stack.get(WeaponMastery.COMPONENT).id().equals(ids[i]) && record.rank() == 2 && record.art() == 1
                    && record.points() == wins && record.kills() == wins && backup.valid()
                    && backup.art() == i+1 && backup.uses() == 6-wins && ReserveArts.available(bag, i+1) == 0,
                    "Wrong record " + i + " " + record + " " + backup);
        }
        int arrows = bag.countItem(Items.ARROW), rounds = RoleGun.rounds(bag.getItem(2));
        check(arrows == (done == 0 ? 4 : 3) && rounds == (done < 2 ? 40 : 39), "Ammo mismatch");
        System.out.println("RANGED_STATE done=" + done + " arrows=" + arrows + " rounds=" + rounds
                + " bow=" + WeaponMastery.read(bag.getItem(1)).points() + ":" + ReserveArts.read(bag.getItem(1)).uses()
                + " gun=" + WeaponMastery.read(bag.getItem(2)).points() + ":" + ReserveArts.read(bag.getItem(2)).uses());
    }

    private void spawn(ServerPlayer p, int index) {
        slot = index;
        check(owner == p && p.getInventory().selected == slot && p.onGround() && p.getHealth() == 20
                && MasteryCombat.cooldownTicks(p) == 0 && !p.hasEffect(MobEffects.MOVEMENT_SPEED)
                && !p.hasEffect(MobEffects.DAMAGE_RESISTANCE), "Not ready");
        weapon = p.getMainHandItem();
        launched = null;
        deaths = 0;
        victim = EntityType.ENDERMITE.create(p.serverLevel());
        victim.moveTo(.5, 90, 3.8, 180, 0);
        victim.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        victim.setPersistenceRequired();
        check(!victim.isNoAi() && victim.getHealth() == 8 && victim.getMaxHealth() == 8
                && p.serverLevel().addFreshEntity(victim), "No live enemy");
        victim.setTarget(p);
        System.out.println("RANGED_TARGET slot=" + slot + " id=" + victim.getUUID() + " hp=" + victim.getHealth()
                + " tick=" + p.level().getGameTime());
    }

    private void validate(ServerPlayer p) {
        state(p, slot);
        var effect = p.getEffect(slot == 1 ? MobEffects.MOVEMENT_SPEED : MobEffects.DAMAGE_RESISTANCE);
        int left = MasteryCombat.cooldownTicks(p);
        long now = p.level().getGameTime();
        deadline = now + left;
        check(deaths == 1 && p.getHealth() == 20 && p.getMainHandItem() == weapon && effect != null
                && effect.getAmplifier() == 0 && effect.getDuration() > 25 && left > 165 && deadline == killTick + 200,
                "Effect or deadline mismatch " + deadline + " " + killTick + " effect=" + effect);
        System.out.println("RANGED_ACTIVE slot=" + slot + " art=" + (slot+1) + " duration=" + effect.getDuration()
                + " tick=" + now + " left=" + left + " deadline=" + deadline);
    }

    private void fight(int index) {
        boolean bow = index == 1;
        String label = bow ? "bow" : "gun";
        run.slot(index);
        run.step("opponent " + label, bow ? 8 : 48, p -> spawn(p, index));
        run.act("aim", 5, mc -> {
            var aim = new Vec3(.5, bow ? 90.22 : 90.18, 3.8).subtract(mc.player.getEyePosition());
            mc.player.setYRot((float) Math.toDegrees(Math.atan2(-aim.x, aim.z)));
            mc.player.setXRot((float) -Math.toDegrees(Math.atan2(aim.y, aim.horizontalDistance())));
        });
        if (bow) {
            run.act("start draw", 0, mc -> {
                mc.options.keyUse.setDown(true);
                check(mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND).consumesAction(), "Cannot draw");
            });
            run.until("full draw", mc -> mc.player.isUsingItem() && mc.player.getTicksUsingItem() >= 22);
        }
        run.photo(label + "-ready");
        run.act("release", 0, mc -> {
            if (bow) {
                check(mc.player.getTicksUsingItem() >= 22, "Short draw");
                System.out.println("RANGED_DRAW ticks=" + mc.player.getTicksUsingItem());
                mc.options.keyUse.setDown(false);
                mc.gameMode.releaseUsingItem(mc.player);
            } else RoleGun.fire(mc);
        });
        run.act("wait for projectile", 7, mc -> {});
        run.step("verify defeat", 1, p -> {
            check(victim.isDeadOrDying() && victim.getPersistentData().getBoolean("absmod:mastery_counted"),
                    "No valid defeat hp=" + victim.getHealth() + " launched=" + launched);
            validate(p);
        });
        run.act("verify cue", 0, mc -> {
            check(cues.size() == 1, "Expected one mastery cue");
            var cue = cues.removeFirst();
            check(cue.triggered() && cue.owner() == mc.player.getId() && cue.rank() == 2 && cue.art() == index + 1
                    && cue.role().name().equals(bow ? "BOW" : "GUN") && cue.points() == 1 && cue.gain() == 1
                    && cue.cooldown() == 200 && cue.serverTick() == killTick, "Wrong cue " + cue);
            System.out.println("RANGED_CUE role=" + cue.role() + " art=" + cue.art() + " tick=" + cue.serverTick()
                    + " cooldown=" + cue.cooldown());
        });
        run.photo(label + "-active");
    }

    void schedule(boolean reopen) {
        check(!reopen, "Only fresh profiles are supported");
        run.act("watch", 0, mc -> {
            var original = TemperingEvents.receive;
            TemperingEvents.receive = packet -> {
                original.accept(packet);
                if (packet instanceof MasteryCue cue) cues.addLast(cue);
            };
        });
        run.step("equip", 16, this::setup);
        run.until("ground", mc -> mc.player.onGround());
        var menu = new ReserveMenus(run);
        menu.install(1, 2, "bow");
        menu.install(2, 3, "gun");
        run.step("installed", 1, p -> state(p, 0));
        fight(1);
        run.until("natural recovery", mc -> ReserveField.server(mc, p -> {
            long now = p.level().getGameTime();
            check(MasteryCombat.cooldownTicks(p) == Math.max(deadline-now, 0), "Clock drift");
            return now >= deadline;
        }));
        fight(2);
        run.act("late feedback", 5, mc -> check(cues.isEmpty(), "Duplicate cue"));
    }
}
