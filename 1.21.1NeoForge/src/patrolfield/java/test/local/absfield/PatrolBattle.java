package test.local.absfield;

import static test.local.absfield.PatrolAudit.HOME;
import static test.local.absfield.PatrolAudit.WORLDS;
import static test.local.absfield.PatrolAudit.item;
import static test.local.absfield.PatrolField.check;

import com.abyssredemption.absmod.combat.BlossomRelay.Role;
import com.abyssredemption.absmod.growth.WeaponMastery;
import com.abyssredemption.absmod.survey.LanternPatrol;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.Vec3;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;

/** Supply targets and observe the real server combat pipeline. The harness never inflicts damage. */
final class PatrolBattle {
    record Fight(String name, int world, Role role, int x, int y, int z, int west) {
        BlockPos target() { return HOME.offset(x, y, z); }
        int slot() { return role.ordinal() + 1; }
        Vec3 shooter() {
            var origin = Vec3.atBottomCenterOf(target());
            if (west != 0) return origin.add(-west, 0, 0);
            return origin.add(0, 0, role == Role.BLADE ? -2.48 : -6);
        }
    }

    private final Set<UUID> shots = new HashSet<>();
    private ItemStack locker = ItemStack.EMPTY;
    private Fight current;
    private ServerPlayer owner;
    private Husk target;
    private int deaths, parts, kills, rounds;
    private float damage;
    private String lamp;

    PatrolBattle() {
        NeoForge.EVENT_BUS.addListener(this::damage);
        NeoForge.EVENT_BUS.addListener(this::death);
    }

    static void setup(ServerPlayer p, boolean gun, boolean journal) {
        var inventory = p.getInventory();
        check(p.getOffhandItem().isEmpty() && inventory.countItem(Items.ARROW) == 0
                && inventory.countItem(item("rose_wayfinder")) == 0, "Not a fresh player");
        for (int i = 0; i < 9; i++) {
            if (inventory.getItem(i).isEmpty()) continue;
            check(inventory.getItem(18 + i).isEmpty(), "Cannot stow starter item");
            inventory.setItem(18 + i, inventory.removeItemNoUpdate(i));
        }
        int slot = 0;
        for (String name : List.of("rose_wayfinder", "meow_blade", "blossom_bow", "blossom_staff"))
            inventory.setItem(slot++, item(name).getDefaultInstance());
        if (gun) inventory.setItem(4, PatrolGun.create(p));
        inventory.setItem(6, new ItemStack(Items.CHARCOAL));
        if (journal) inventory.setItem(7, item("field_guide").getDefaultInstance());
        inventory.setItem(8, new ItemStack(Items.ARROW, 12));
        p.setItemSlot(EquipmentSlot.OFFHAND, item("cherry_blossom_lantern").getDefaultInstance());
        p.inventoryMenu.broadcastFullState();
        System.out.println("PATROL_SETUP controlled=true tier=1 rank=0 hp=1 arrows=12 gun=" + gun);
    }

    static void camp(ServerPlayer p, int world, int east) {
        var pos = HOME.east(east);
        station(p, world, Vec3.atBottomCenterOf(pos), pos, false);
    }

    static void position(ServerPlayer p, Fight test) {
        station(p, test.world(), test.shooter(), test.target(), test.west() != 0);
    }

    /** These pads are high above terrain in a newly-created test world. Never replace a non-air block. */
    private static void station(ServerPlayer p, int world, Vec3 feet, BlockPos aim, boolean faceEast) {
        var level = p.server.getLevel(WORLDS.get(world));
        var a = BlockPos.containing(feet);
        int y = a.getY() - 1;
        for (var cell : BlockPos.betweenClosed(Math.min(a.getX(), aim.getX()) - 2, y, Math.min(a.getZ(), aim.getZ()) - 2,
                Math.max(a.getX(), aim.getX()) + 2, y, Math.max(a.getZ(), aim.getZ()) + 2)) {
            if (level.getBlockState(cell).is(Blocks.CHERRY_PLANKS)) continue;
            check(level.isEmptyBlock(cell) && level.setBlockAndUpdate(cell.immutable(), Blocks.CHERRY_PLANKS.defaultBlockState()),
                    "Obstructed test platform " + cell);
        }
        p.teleportTo(level, feet.x, feet.y + .125, feet.z, Set.of(), faceEast ? -90 : 0, faceEast ? -2 : 0);
        p.setDeltaMovement(Vec3.ZERO);
        p.resetFallDistance();
    }

    private static int distance(BlockPos pos) {
        int x = pos.getX() - HOME.getX(), z = pos.getZ() - HOME.getZ();
        return x * x + z * z;
    }

    void spawn(ServerPlayer p, Fight test, boolean calibration) {
        check(current == null && locker.isEmpty() && p.level().dimension() == WORLDS.get(test.world())
                && p.blockPosition().equals(BlockPos.containing(test.shooter())) && p.onGround()
                && p.getInventory().selected == test.slot() && WeaponMastery.supports(p.getMainHandItem())
                && !p.getCooldowns().isOnCooldown(p.getMainHandItem().getItem()), "Unexpected station " + test);
        if (calibration) {
            check(p.getOffhandItem().is(item("vein_lens")), "Missing trial lens");
            lamp = "unused";
        } else {
            if (test.name().equals("unlit")) {
                locker = p.getOffhandItem();
                check(locker.is(item("cherry_blossom_lantern")), "Missing control lamp");
                p.setItemSlot(EquipmentSlot.OFFHAND, ItemStack.EMPTY);
                p.inventoryMenu.broadcastFullState();
            }
            lamp = !locker.isEmpty() ? "none" : p.getOffhandItem().is(item("cherry_blossom_lantern")) ? "held" : "bag";
            var route = LanternPatrol.snapshot(p);
            check(route.active() && route.hasLantern() == locker.isEmpty()
                    && route.tooFar() == (distance(p.blockPosition()) > 6400), "Invalid starting patrol " + route);
            if (lamp.equals("bag")) check(p.getInventory().getItem(5).is(item("cherry_blossom_lantern")), "Missing stored lamp");
        }
        current = test;
        owner = p;
        shots.clear();
        deaths = parts = 0;
        damage = 0;
        kills = WeaponMastery.read(p.getMainHandItem()).kills();
        if (test.role() == Role.GUN) rounds = PatrolGun.rounds(p.getMainHandItem());
        var cell = test.target();
        target = EntityType.HUSK.create(p.serverLevel());
        target.moveTo(cell.getX() + .5, cell.getY(), cell.getZ() + .5, 180, 0);
        target.setPersistenceRequired();
        target.setNoAi(test.name().equals("dummy"));
        target.getAttribute(Attributes.ARMOR).setBaseValue(0);
        target.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        target.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        if (test.role() == Role.BOW || test.role() == Role.GUN) target.getAttribute(Attributes.SCALE).setBaseValue(1.65);
        target.setHealth(1);
        check(p.serverLevel().addFreshEntity(target), "Could not spawn controlled husk");
    }

    int targetId() { return target.getId(); }

    private void damage(LivingDamageEvent.Post event) {
        if (event.getEntity() != target || event.getNewDamage() <= 0) return;
        var hit = event.getSource();
        check(hit.getEntity() == owner && owner.getInventory().selected == current.slot(), "Wrong damage owner");
        if (hit.getDirectEntity() instanceof Projectile shot) {
            check(shot.getOwner() == owner && (current.role() == Role.BOW && shot instanceof AbstractArrow
                    && shot.getPersistentData().getBoolean("absmod:full_draw")
                    || current.role() == Role.GUN && PatrolGun.bullet(shot)), "Wrong projectile or partial draw");
            shots.add(shot.getUUID());
        } else {
            check(hit.getDirectEntity() == owner && (current.role() == Role.BLADE || current.role() == Role.STAFF),
                    "Wrong direct source");
        }
        ++parts;
        damage += event.getNewDamage();
    }

    private void death(LivingDeathEvent event) {
        if (event.getEntity() != target) return;
        check(event.getSource().getEntity() == owner && current.target().equals(target.blockPosition())
                && owner.blockPosition().equals(BlockPos.containing(current.shooter())), "Death position or attacker changed");
        ++deaths;
    }

    void verify(ServerPlayer p) {
        var t = current;
        var weapon = p.getMainHandItem();
        boolean valid = !t.name().equals("dummy");
        int after = WeaponMastery.read(weapon).kills();
        check(p == owner && p.getInventory().selected == t.slot() && target.isDeadOrDying() && deaths == 1
                && parts >= 1 && damage > 0 && target.isNoAi() != valid
                && shots.size() == (t.role() == Role.BOW || t.role() == Role.GUN ? 1 : 0)
                && target.getPersistentData().getBoolean("absmod:mastery_counted") == valid
                && after == kills + (valid ? 1 : 0) && WeaponMastery.read(weapon).points() == after,
                "Expected one real fatal hit " + t + " deaths=" + deaths + " damage=" + damage + " points=" + after);
        if (t.role() == Role.GUN) {
            int left = PatrolGun.rounds(weapon);
            check(rounds > 0 && left == rounds - 1, "Wrong ammo use " + rounds + " -> " + left);
            System.out.println("PATROL_AMMO before=" + rounds + " after=" + left);
        }
        if (!locker.isEmpty()) {
            check(p.getOffhandItem().isEmpty() && !LanternPatrol.snapshot(p).hasLantern(), "Unexpected second lamp");
            p.setItemSlot(EquipmentSlot.OFFHAND, locker);
            locker = ItemStack.EMPTY;
            p.inventoryMenu.broadcastFullState();
        }
        System.out.println("PATROL_HIT " + t.name() + " role=" + t.role() + " victim=" + t.x() + "," + t.y() + "," + t.z()
                + " range2=" + distance(t.target()) + " shooter2=" + distance(p.blockPosition()) + " lamp=" + lamp
                + " ai=" + valid + " deaths=" + deaths + " damage=" + damage + " parts=" + parts + " shots=" + shots.size()
                + " mastery=" + kills + "->" + after);
        target = null;
        current = null;
    }
}
