package test.local.absfield;

import static test.local.absfield.GunPracticeField.check;

import com.abyssredemption.absmod.combat.GunPractice;
import com.abyssredemption.absmod.growth.WeaponMastery;
import com.abyssredemption.absmod.item.Petalweaver;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.event.common.GunFinishReloadEvent;
import com.tacz.guns.api.event.common.GunReloadEvent;
import com.tacz.guns.api.item.IAmmo;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.builder.AmmoItemBuilder;
import com.tacz.guns.api.item.builder.GunItemBuilder;
import com.tacz.guns.api.item.gun.FireMode;
import com.tacz.guns.entity.EntityKineticBullet;
import com.tacz.guns.util.DefaultGunAttachments;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;

/** Controlled supplies and positioning only. Never synthesize shots, damage, reloads or objective callbacks. */
final class GunRange {
    private static final int Y = 205;
    private static final String TARGETS = "AAABAAA"; // One control, then A A B A A, reload and A.
    private ServerPlayer owner;
    private Husk first, second;
    private final Set<UUID> fired = new HashSet<>(), hit = new HashSet<>();
    private final ItemStack[] weapons = new ItemStack[2];
    private UUID last;
    private long lastTick = -1;
    private int parts, starts, finishes;
    private boolean invalid;

    GunRange() {
        NeoForge.EVENT_BUS.addListener(this::launch);
        NeoForge.EVENT_BUS.addListener(this::damage);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::start);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::end);
    }

    private long clock() { return owner.level().getGameTime(); }

    private void launch(EntityJoinLevelEvent event) {
        if (owner == null || event.getLevel().isClientSide() || !(event.getEntity() instanceof EntityKineticBullet bullet)
                || bullet.getOwner() != owner) return;
        last = bullet.getUUID();
        int slot = owner.getInventory().selected;
        long now = clock();
        if (!fired.add(last) || fired.size() > TARGETS.length() || slot != (fired.size() == 1 ? 1 : 0)
                || !Petalweaver.id("blossom_gun").equals(bullet.getGunId())) invalid = true;
        if (fired.size() >= 3 && fired.size() <= 6 && (now - lastTick < 8 || now - lastTick > 24)) invalid = true;
        lastTick = now;
        System.out.println("GUN_PRACTICE_ROUND " + fired.size() + " id=" + last + " slot=" + slot + " tick=" + now);
    }

    private void damage(LivingDamageEvent.Post event) {
        if (owner == null || event.getNewDamage() <= 0 || event.getEntity() != first && event.getEntity() != second) return;
        var direct = event.getSource().getDirectEntity();
        char target = event.getEntity() == first ? 'A' : 'B';
        if (!(direct instanceof EntityKineticBullet) || event.getSource().getEntity() != owner || last == null
                || !direct.getUUID().equals(last) || fired.size() > TARGETS.length()
                || TARGETS.charAt(fired.size() - 1) != target) {
            invalid = true;
            return;
        }
        hit.add(last);
        ++parts;
        System.out.printf(Locale.ROOT, "GUN_PRACTICE_HIT %s id=%s damage=%.6f tick=%d%n",
                target, last, event.getNewDamage(), clock());
    }

    private void start(GunReloadEvent event) {
        if (owner == null || event.getEntity() != owner || event.isCanceled()) return;
        ++starts;
        int selected = owner.getInventory().selected;
        if (event.getGunItemStack() != owner.getMainHandItem() || selected != (starts == 1 ? 1 : 0)
                || ammo(event.getGunItemStack()) != 3) invalid = true;
        System.out.println("GUN_PRACTICE_RELOAD start slot=" + selected + " ammo=" + ammo(event.getGunItemStack())
                + " tick=" + clock());
    }

    private void end(GunFinishReloadEvent event) {
        if (owner == null || event.getEntity() != owner) return;
        if (event.getGunItemStack() == weapons[0]) ++finishes;
        System.out.println("GUN_PRACTICE_RELOAD finish slot=" + owner.getInventory().selected
                + " ammo=" + ammo(event.getGunItemStack()) + " tick=" + clock());
    }

    private static ItemStack gun(ServerPlayer p, int ammo) {
        var id = Petalweaver.id("blossom_gun");
        return GunItemBuilder.create().setId(id).setCount(1).setAmmoCount(ammo)
                .setFireMode(FireMode.SEMI).putAllVirtualAttachment(DefaultGunAttachments.defaults(id))
                .build(p.registryAccess());
    }

    private static int ammo(ItemStack stack) {
        var gun = IGun.getIGunOrNull(stack);
        return gun == null ? -1 : gun.getCurrentAmmoCount(stack);
    }

    private static Husk target(ServerPlayer p, double x) {
        var mob = EntityType.HUSK.create(p.serverLevel());
        mob.moveTo(x, Y, 7.5, 180, 0);
        mob.getAttribute(Attributes.SCALE).setBaseValue(2.5);
        mob.getAttribute(Attributes.MAX_HEALTH).setBaseValue(100);
        mob.getAttribute(Attributes.ARMOR).setBaseValue(0);
        mob.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        mob.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        mob.setHealth(mob.getMaxHealth());
        mob.setPersistenceRequired();
        check(p.serverLevel().addFreshEntity(mob), "Missing husk");
        return mob;
    }

    void setup(ServerPlayer p) {
        owner = p;
        var level = p.serverLevel();
        for (var pos : BlockPos.betweenClosed(-11, Y - 1, -7, 11, Y - 1, 20)) {
            check(level.isEmptyBlock(pos), "Occupied test lane");
            level.setBlockAndUpdate(pos.immutable(), Blocks.CHERRY_PLANKS.defaultBlockState());
        }
        level.setDayTime(6000);
        p.teleportTo(level, .5, Y + .125, .5, Set.of(), 0, 0);
        p.resetFallDistance();
        var inventory = p.getInventory();
        inventory.clearContent();
        inventory.setItem(0, weapons[0] = gun(p, 8));
        inventory.setItem(1, weapons[1] = gun(p, 4));
        inventory.setItem(8, AmmoItemBuilder.create().setId(Petalweaver.AMMO).setCount(64).build());
        p.inventoryMenu.broadcastFullState();
        first = target(p, -1.5);
        second = target(p, 2.5);
        status("fresh", 8, 4, 64, 0);
    }

    boolean restore(ServerPlayer p) {
        var mobs = p.serverLevel().getEntitiesOfClass(Husk.class, p.getBoundingBox().inflate(20));
        if (mobs.size() < 2) return false;
        check(mobs.size() == 2, "Unexpected saved targets");
        owner = p;
        first = mobs.get(0).getX() < mobs.get(1).getX() ? mobs.get(0) : mobs.get(1);
        second = first == mobs.get(0) ? mobs.get(1) : mobs.get(0);
        weapons[0] = p.getInventory().getItem(0);
        weapons[1] = p.getInventory().getItem(1);
        status("cold", 23, 3, 43, 0);
        return true;
    }

    boolean loading(ServerPlayer p, boolean control) {
        var type = IGunOperator.fromLivingEntity(p).getDataHolder().reloadStateType;
        if (type == null || !type.isReloadingTactical()) return false;
        var info = GunPractice.snapshot(p);
        check(info.pending() && info.ammo() == 3 && info.startTicks() == 0 && info.switchTicks() == 0
                && info.loopTicks() == 0 && info.followTicks() == 0 && starts == (control ? 1 : 2), "No real tactical reload " + info);
        System.out.println("GUN_PRACTICE_TACTICAL slot=" + p.getInventory().selected + " tick=" + clock());
        return true;
    }

    boolean finished(ServerPlayer p) {
        if (finishes == 0) return false;
        check(finishes == 1 && starts == 2 && GunPractice.snapshot(p).followTicks() > 0, "No follow opportunity");
        return true;
    }

    void status(String name, int main, int spare, int reserve, int rounds) {
        var inv = owner.getInventory();
        int found = 0;
        for (var stack : inv.items) {
            var ammo = IAmmo.getIAmmoOrNull(stack);
            if (ammo != null && Petalweaver.AMMO.equals(ammo.getAmmoId(stack))) found += stack.getCount();
        }
        check(!invalid && fired.equals(hit) && fired.size() == rounds && found == reserve
                && ammo(weapons[0]) == main && ammo(weapons[1]) == spare && first.isAlive() && second.isAlive()
                && !first.isNoAi() && !second.isNoAi(), "Bad shot " + name + " bullets=" + fired.size() + "/" + hit.size()
                + " ammo=" + ammo(weapons[0]) + "," + ammo(weapons[1]) + "," + found);
        for (int i = 0; i < 2; ++i) {
            var stack = weapons[i];
            var gun = IGun.getIGunOrNull(stack);
            var rank = WeaponMastery.read(stack);
            check(stack == inv.getItem(i) && gun.getFireMode(stack) == FireMode.SEMI
                    && rank.kills() == 0 && rank.points() == 0 && rank.rank() == 0, "Changed gun or progress");
        }
        System.out.println("GUN_PRACTICE_STOCK " + name + " main=" + main + " spare=" + spare + " reserve=" + reserve
                + " rounds=" + rounds + " parts=" + parts + " a=" + first.getHealth() + " b=" + second.getHealth());
        if (name.equals("saved") || name.equals("cold")) {
            var id = weapons[0].get(WeaponMastery.COMPONENT).id();
            var other = weapons[1].get(WeaponMastery.COMPONENT).id();
            check(!id.equals(other) && (name.equals("cold") || parts > rounds && starts == 2 && finishes == 1),
                    "Missing split hit or distinct gun");
            System.out.println("GUN_PRACTICE_UUIDS " + id + " " + other + " " + first.getUUID() + " " + second.getUUID());
        }
    }
}
