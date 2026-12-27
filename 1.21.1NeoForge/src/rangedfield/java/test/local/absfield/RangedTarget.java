package test.local.absfield;

import static test.local.absfield.RangedField.check;

import com.abyssredemption.absmod.combat.RangedPractice;
import java.util.Locale;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;

/** The same AI-enabled, stationary, high-health husk receives the whole exercise. Observe real damage. */
final class RangedTarget {
    static final int Y = 205;
    static final BlockPos CHEST = new BlockPos(0, Y, -3);
    private static final BlockPos WALL = new BlockPos(0, Y + 1, 4);
    private static final String[] WEAPONS = {"blossom_bow", "blossom_staff", "dark_blossom_bow", "dark_blossom_staff"};
    private Husk target, other;
    private ServerPlayer owner;
    private AbstractArrow arrow;
    private String label;
    private Vec3 origin;
    private int hits, otherHits, launches;
    private float before;
    private double distance;
    private boolean bad;
    private int wear, ammo;

    RangedTarget() {
        NeoForge.EVENT_BUS.addListener(this::launched);
        NeoForge.EVENT_BUS.addListener(this::damage);
    }

    private void launched(EntityJoinLevelEvent e) {
        if (owner == null || e.getLevel().isClientSide() || !(e.getEntity() instanceof AbstractArrow fired)
                || fired.getOwner() != owner) return;
        origin = owner.position();
        launches++;
        arrow = fired;
        System.out.println("RANGED_SHOT " + label + " uuid=" + fired.getUUID() + " full="
                + fired.getPersistentData().getBoolean("absmod:full_draw") + " pierce=" + fired.getPierceLevel());
    }

    private void damage(LivingDamageEvent.Post event) {
        if (target == null || event.getEntity() != target && event.getEntity() != other || event.getNewDamage() <= 0) return;
        boolean main = event.getEntity() == target;
        if (event.getSource().getEntity() != owner) bad = true;
        if (main) hits++;
        else otherHits++;
        boolean shot = event.getSource().getDirectEntity() instanceof AbstractArrow;
        if (shot && event.getSource().getDirectEntity() != arrow) bad = true;
        var pos = event.getEntity().position();
        double launch = shot ? pos.subtract(origin).horizontalDistance() : 0;
        double now = pos.subtract(owner.position()).horizontalDistance();
        if (main && shot) distance = launch;
        System.out.printf(Locale.ROOT, "RANGED_DAMAGE %s main=%s arrow=%s origin=%.4f actual=%.4f damage=%.4f tick=%d%n",
                label, main, shot, launch, now, event.getNewDamage(), owner.level().getGameTime());
    }

    private static Husk living(ServerPlayer p, double x, double z, boolean dummy) {
        var target = EntityType.HUSK.create(p.serverLevel());
        target.moveTo(x, Y, z, 180, 0);
        target.getAttribute(Attributes.SCALE).setBaseValue(2.2);
        target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(600);
        target.getAttribute(Attributes.ARMOR).setBaseValue(0);
        target.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        target.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        target.setHealth(target.getMaxHealth());
        target.setPersistenceRequired();
        if (dummy) target.setNoAi(true);
        check(p.serverLevel().addFreshEntity(target), "Missing husk");
        return target;
    }

    static void move(ServerPlayer p, double z) {
        p.teleportTo(p.serverLevel(), .5, Y + .125, z, Set.of(), 0, 0);
        p.setDeltaMovement(Vec3.ZERO);
        p.resetFallDistance();
    }

    void setup(ServerPlayer p) {
        owner = p;
        var level = p.serverLevel();
        for (var cell : BlockPos.betweenClosed(-16, Y - 1, -7, 16, Y - 1, 35)) {
            check(level.isEmptyBlock(cell), "Occupied test ground");
            level.setBlockAndUpdate(cell.immutable(), Blocks.CHERRY_PLANKS.defaultBlockState());
        }
        level.setBlockAndUpdate(CHEST, Blocks.CHEST.defaultBlockState());
        level.setDayTime(6000);
        move(p, .5);
        var bag = p.getInventory();
        bag.clearContent();
        for (int i = 0; i < WEAPONS.length; ++i)
            bag.setItem(i, BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("absmod", WEAPONS[i]))
                    .orElseThrow().getDefaultInstance());
        bag.setItem(8, new ItemStack(Items.ARROW, 16));
        p.inventoryMenu.broadcastFullState();
        target = living(p, .5, 8.5, false);
        identity();
    }

    boolean restored(ServerPlayer p) {
        var mobs = p.serverLevel().getEntitiesOfClass(Husk.class, p.getBoundingBox().inflate(38));
        if (mobs.isEmpty()) return false;
        check(mobs.size() == 1 && mobs.getFirst().isAlive(), "Wrong restored husk");
        owner = p;
        target = mobs.getFirst();
        identity();
        cleared(p);
        return true;
    }

    private void identity() {
        check(target.isAlive() && !target.isNoAi() && !target.getTags().contains("absmod:training"), "Invalid husk");
        System.out.println("RANGED_TARGET " + target.getUUID() + " health=" + target.getHealth());
    }

    static void cleared(ServerPlayer p) {
        check(RangedPractice.snapshot(p, RangedPractice.BOW).equals(RangedPractice.Snapshot.EMPTY)
                && RangedPractice.snapshot(p, RangedPractice.STAFF).equals(RangedPractice.Snapshot.EMPTY),
                "Transient challenge survived interruption");
    }

    void begin(ServerPlayer p, String label, int range) {
        check(p == owner && target.isAlive() && !target.isNoAi() && !bad, "Invalid last hit");
        this.label = label;
        hits = otherHits = launches = 0;
        before = target.getHealth();
        wear = p.getMainHandItem().getDamageValue();
        ammo = p.getInventory().countItem(Items.ARROW);
        arrow = null;
        distance = -1;
        if (range > 0) target.moveTo(.5, Y, range + .5, 180, 0);
        if (label.equals("pierce")) other = living(p, .5, 14.5, false);
        if (label.equals("wall")) p.serverLevel().setBlockAndUpdate(WALL, Blocks.GLASS.defaultBlockState());
        if (label.equals("splash")) {
            target.moveTo(2.5, Y, 10.5, 180, 0);
            other = living(p, .5, 10.5, true);
        }
    }

    boolean transit(ServerPlayer p) {
        if (arrow == null || arrow.getZ() < 8) return false;
        check(arrow.isAlive() && arrow.getZ() < 23 && hits == 0, "Not in flight");
        System.out.println("RANGED_TRANSIT z=" + arrow.getZ());
        move(p, 6.5);
        return true;
    }

    void finish(ServerPlayer p, int range, boolean full) {
        boolean bow = range > 0;
        check(owner == p && !bad && launches == (bow ? 1 : 0) && hits == (label.equals("wall") ? 0 : 1)
                && otherHits == (other != null ? 1 : 0) && target.isAlive() && !target.isNoAi()
                && (hits == 0 ? target.getHealth() == before : target.getHealth() < before)
                && p.getMainHandItem().getDamageValue() == wear + 1
                && p.getInventory().countItem(Items.ARROW) == ammo - launches,
                "Bad " + label + " launches=" + launches + " damage events=" + hits + "/" + otherHits);
        if (bow) {
            check(arrow != null && arrow.getPersistentData().getBoolean("absmod:full_draw") == full
                    && Math.abs(distance - range) < .0001, "Wrong shot " + label + " " + distance);
        } else if (label.equals("wall")) {
            check(p.serverLevel().removeBlock(WALL, false), "Missing wall");
        }
        if (other != null) {
            check(other.isAlive(), "Killed secondary");
            other.discard();
            other = null;
        }
        System.out.println("RANGED_ACTION " + label + " range=" + range + " contacts=" + hits + " secondary=" + otherHits);
    }

    void relocate() { target.moveTo(.5, Y, 10.5, 180, 0); }
}
