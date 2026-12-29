package test.local.absfield;

import static test.local.absfield.PicnicField.check;
import static test.local.absfield.PicnicField.server;
import static test.local.absfield.RangedHomecoming.ALTAR;
import static test.local.absfield.RangedHomecoming.DARK;
import static test.local.absfield.RangedHomecoming.move;

import com.abyssredemption.absmod.boss.GuardianDamage.Source;
import com.abyssredemption.absmod.boss.GuardianEncounter;
import com.abyssredemption.absmod.boss.GuardianKind;
import com.abyssredemption.absmod.boss.GuardianReviews;
import com.abyssredemption.absmod.boss.GuardianRewards;
import com.abyssredemption.absmod.boss.GuardianRoleReviews;
import com.abyssredemption.absmod.boss.MoonveilHart.Stance;
import com.abyssredemption.absmod.boss.MoonveilRitual;
import com.abyssredemption.absmod.combat.BlossomRelay.Role;
import com.abyssredemption.absmod.growth.MasteryCombat;
import com.abyssredemption.absmod.growth.WeaponMastery;
import com.abyssredemption.absmod.survey.Homecoming;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

/** Count the original server's observed HP changes separately from client actions and projectiles. */
final class RangedBattle {
    private final Set<UUID> fired = new HashSet<>();
    private ServerPlayer player;
    private GuardianEncounter boss;
    private GuardianKind kind;
    private Role role;
    private UUID original;
    private float remaining;
    private int summons, hits, deaths, initialAmmo, crystals, previousWins;
    private int age, lastMove, lastUse;

    RangedBattle() {
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(EventPriority.LOWEST, true, PlayerInteractEvent.RightClickBlock.class, e -> {
            if (e.getEntity() == player && e.getHand() == InteractionHand.MAIN_HAND && e.getPos().equals(ALTAR)
                    && player.isShiftKeyDown()) summons++;
        });
        bus.addListener(this::spawn);
        bus.addListener(this::damage);
        bus.addListener(this::death);
    }

    void prepare(ServerPlayer shooter, Role path, UUID weapon, GuardianKind guardian) {
        check(boss == null || boss.isRemoved(), "Previous guardian remains");
        player = shooter;
        boss = null;
        kind = guardian;
        role = path;
        original = weapon;
        fired.clear();
        remaining = kind.health();
        summons = hits = deaths = age = lastMove = lastUse = 0;
        initialAmmo = ammo();
        crystals = player.getMainHandItem().getCount();
        previousWins = GuardianReviews.snapshot(player, kind).wins();
        check(MoonveilRitual.isCrystal(player.getMainHandItem()) && player.getOffhandItem().is(kind.offering())
                && player.serverLevel().getBlockState(ALTAR).is(kind.altar()), "Wrong ritual");
    }

    void rejected(ServerPlayer p) {
        long time = p.serverLevel().getDayTime() % 24000;
        check(player == p && kind.isHart() && time < 13000 && summons == 1 && boss == null
                && MoonveilRitual.isCrystal(p.getMainHandItem()) && p.getMainHandItem().getCount() == crystals
                && p.getOffhandItem().is(kind.offering()) && p.getOffhandItem().getCount() == 1
                && Homecoming.snapshot(p).stage() == 1 && original.equals(Homecoming.snapshot(p).weapon())
                && GuardianReviews.snapshot(p, kind).wins() == 0, "Unexpected daytime ritual result");
        System.out.println("TRANGE_REJECT kind=" + kind.id() + " time=" + time + " crystals=" + crystals
                + " offerings=1 weapon=" + original + " tick=" + p.level().getGameTime());
        summons = 0;
    }

    private int ammo() {
        return switch (role) {
            case BOW -> player.getInventory().countItem(Items.ARROW);
            case STAFF -> player.getInventory().getItem(Homecoming.slot(player)).getDamageValue();
            case GUN -> RoleGun.rounds(player.getInventory().getItem(Homecoming.slot(player)));
            default -> throw new AssertionError("Unexpected weapon");
        };
    }

    private void spawn(EntityJoinLevelEvent event) {
        if (player == null || event.getLevel().isClientSide()) return;
        if (event.getEntity() instanceof GuardianEncounter guardian) {
            check(boss == null && guardian.kind() == kind && guardian.isAlive()
                    && !guardian.isNoAi() && !guardian.awakened() && guardian.getMaxHealth() == kind.health()
                    && guardian.getHealth() == remaining && Homecoming.snapshot(player).stage() == 1,
                    "Unexpected guardian");
            boss = guardian;
            System.out.println("TRANGE_SUMMON role=" + role + " target=" + boss.getUUID()
                    + " kind=" + kind.id() + " time=" + (player.serverLevel().getDayTime() % 24000)
                    + " hp=" + remaining + " tick=" + player.level().getGameTime());
        } else if (event.getEntity() instanceof Projectile shot && shot.getOwner() == player) {
            check(boss != null && (role == Role.BOW && shot instanceof AbstractArrow
                    || role == Role.GUN && RoleGun.bullet(shot)) && fired.add(shot.getUUID()), "Unexpected shot");
            if (shot instanceof AbstractArrow arrow) {
                check(arrow.getPersistentData().getBoolean("absmod:dark_full_draw") == DARK
                        && (!DARK || arrow.getPierceLevel() >= 1), "Bow route or piercing mismatch");
            }
            System.out.println("TRANGE_SHOT role=" + role + " projectile=" + shot.getUUID() + " type="
                    + shot.getClass().getSimpleName() + " tick=" + player.level().getGameTime());
        }
    }

    private UUID source(DamageSource source) {
        var item = player.getMainHandItem().get(WeaponMastery.COMPONENT);
        check(source.getEntity() == player && item != null && original.equals(item.id()), "Wrong shooter or weapon");
        var direct = source.getDirectEntity();
        if (role == Role.STAFF) {
            check(direct == player && source.is(DamageTypes.INDIRECT_MAGIC), "Staff did not hit directly");
        } else {
            check(direct instanceof Projectile shot && fired.contains(shot.getUUID())
                    && MasteryCombat.boundProjectile(player, shot)
                    && shot.getPersistentData().getUUID("absmod:mastery_weapon").equals(original)
                    && shot.getPersistentData().getBoolean("absmod:full_draw") == (role == Role.BOW),
                    "Unbound arrow, short draw or foreign bullet");
        }
        return direct.getUUID();
    }

    private void damage(LivingDamageEvent.Post event) {
        if (event.getEntity() != boss || boss.getHealth() == remaining) return;
        float after = boss.getHealth();
        check(boss.getHealth() >= 0 && after < remaining && !boss.isNoAi(), "Discontinuous HP");
        System.out.println("TRANGE_HIT role=" + role + " seq=" + ++hits + " direct=" + source(event.getSource())
                + " before=" + (double) remaining + " after=" + (double) after + " tick=" + player.level().getGameTime());
        remaining = after;
    }

    private void death(LivingDeathEvent event) {
        if (event.getEntity() != boss) return;
        check(++deaths == 1 && remaining == 0 && hits >= 2 && boss.awakened(), "Missing second phase");
        System.out.println("TRANGE_KILL role=" + role + " direct=" + source(event.getSource())
                + " owner=" + player.getUUID() + " weapon=" + original + " target=" + boss.getUUID()
                + " tick=" + player.level().getGameTime());
    }

    boolean present(ServerPlayer p) {
        if (boss == null) return false;
        check(player == p && summons == 1 && p.getOffhandItem().isEmpty()
                && p.getMainHandItem().getCount() == crystals - 1, "Expected one accepted ritual");
        return true;
    }

    boolean firstHit(Minecraft mc) {
        if (server(mc, p -> hits > 0)) return true;
        check(!fight(mc), "Guardian disappeared before the first hit");
        return false;
    }

    boolean ascension(Minecraft mc) {
        if (server(mc, p -> {
            if (!boss.awakened()) return false;
            check(boss.isAlive() && boss.stance() == Stance.ASCEND && remaining == kind.health() / 2
                    && boss.getHealth() == remaining, "Missed second phase");
            System.out.println("TRANGE_PHASE role=" + role + " kind=" + kind.id() + " target=" + boss.getUUID()
                    + " hp=" + remaining + " tick=" + p.level().getGameTime());
            return true;
        })) return true;
        check(!fight(mc), "Guardian disappeared before ascension");
        return false;
    }

    /** The lane follows the previous role-review fixture. Only move the shooter, never the guardian. */
    boolean fight(Minecraft mc) {
        ++age;
        Vec3[] point = {null};
        boolean over = server(mc, p -> {
            check(p == player && p.isAlive() && p.getMainHandItem().has(WeaponMastery.COMPONENT)
                    && original.equals(p.getMainHandItem().get(WeaponMastery.COMPONENT).id()), "Weapon changed");
            if (!boss.isAlive()) return true;
            if (boss.stance() == Stance.CHARGE || boss.stance() == Stance.ASCEND) return false;
            var spot = boss.getBoundingBox().getCenter();
            double range = p.position().subtract(spot).horizontalDistance();
            if (range < 1.65 || range > 2.85) {
                if (age - lastMove > 5) {
                    move(p, spot.x, spot.z + (spot.z > .5 ? -2.35 : 2.35));
                    lastMove = age;
                }
            } else point[0] = spot;
            return false;
        });
        if (over) {
            PicnicField.release(mc);
            return true;
        }
        if (point[0] == null) return false;
        RangedHomecoming.aim(mc, point[0].add(0, role == Role.BOW ? .12 : 0, 0));
        if (age < (role == Role.GUN ? 48 : 10) || age - lastMove < 4
                || !(mc.hitResult instanceof EntityHitResult hit) || !hit.getEntity().getUUID().equals(boss.getUUID()))
            return false;
        var held = mc.player.getMainHandItem();
        switch (role) {
            case BOW -> {
                if (!mc.player.isUsingItem()) {
                    if (age - lastUse < 6 || mc.player.getCooldowns().isOnCooldown(held.getItem())) return false;
                    mc.options.keyUse.setDown(true);
                    check(mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND).consumesAction(), "Draw failed");
                    lastUse = age;
                } else if (mc.player.getTicksUsingItem() >= 24) {
                    System.out.println("TRANGE_DRAW ticks=" + mc.player.getTicksUsingItem());
                    mc.options.keyUse.setDown(false);
                    mc.gameMode.releaseUsingItem(mc.player);
                    lastUse = age;
                }
            }
            case STAFF -> {
                if (age - lastUse < 13 || mc.player.getCooldowns().isOnCooldown(held.getItem())) return false;
                mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND);
                lastUse = age;
            }
            case GUN -> {
                if (age - lastUse < 10) return false;
                RoleGun.fire(mc);
                lastUse = age;
            }
            default -> throw new AssertionError("Unexpected role");
        }
        return false;
    }

    void verify(ServerPlayer p, int round) {
        var stats = GuardianReviews.snapshot(p, kind);
        var report = GuardianRoleReviews.snapshot(p, kind);
        var progress = WeaponMastery.read(p.getMainHandItem());
        check(previousWins == (DARK ? 0 : round) && deaths == 1 && stats.wins() == previousWins + 1
                && GuardianRewards.pending(p, kind) == 0
                && p.getInventory().countItem(PicnicTable.item(kind.trophy()).getItem()) == stats.wins()
                && stats.hits() == hits && report != null
                && report.total() == kind.health() && report.amount(Source.valueOf(role.name())) == kind.health()
                && progress.kills() == 1 && progress.points() == 5 && progress.rank() == 1,
                "Solo, attribution or mastery mismatch " + stats + " " + report + " " + progress);
        int cost = role == Role.STAFF ? ammo() - initialAmmo : initialAmmo - ammo();
        check(role == Role.STAFF ? cost >= hits && fired.isEmpty() : cost == fired.size() && cost > 0,
                "Wrong ammunition or wear " + cost + " projectiles=" + fired.size());
        System.out.println("TRANGE_WIN role=" + role + " hits=" + hits + " cost=" + cost
                + " shots=" + fired.size() + " hp=" + report.total() + " points=" + progress.points()
                + " ticks=" + stats.last() + " tick=" + p.level().getGameTime());
    }
}
