package com.abyssredemption.absmod.boss;

import com.abyssredemption.absmod.boss.MoonveilHart.Stance;
import com.abyssredemption.absmod.combat.BladeAttackScope;
import com.abyssredemption.absmod.combat.GunPractice;
import com.abyssredemption.absmod.growth.MasteryCombat;
import com.abyssredemption.absmod.item.BladeRoute;
import com.abyssredemption.absmod.item.MeowBladeItem;
import com.abyssredemption.absmod.network.DuelHintPayload.Cue;
import com.abyssredemption.absmod.spirit.BladeAdvancements;
import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.WeakHashMap;
import java.util.function.BiConsumer;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;

/** One optional observer per active solo attempt. It cannot initiate a hit or settle combat rewards. */
public final class DuelChallenge {
    private static final Map<ServerPlayer, WeakReference<DuelChallenge>> ACTIVE = new WeakHashMap<>();
    private static BiConsumer<ServerPlayer, Cue> hints = (player, cue) -> {};
    private final GuardianEncounter boss;
    private final ServerPlayer owner;
    private final DuelRanged ranged;
    private final DuelWindow<ItemStack, Projectile> window = new DuelWindow<>();
    private final Map<Projectile, Grip> beforeShield = new WeakHashMap<>();
    private final String id;
    private Cue last = Cue.OFF;
    private boolean closed;
    private float lastHealth;
    private float lastAbsorption;

    private record Grip(ItemStack weapon, int slot) {
        boolean held(ServerPlayer owner) {
            return weapon == owner.getMainHandItem() && slot == owner.getInventory().selected && !weapon.isEmpty();
        }
    }

    public static void bindHints(BiConsumer<ServerPlayer, Cue> update) {
        hints = update;
    }

    public static void clear() {
        ACTIVE.clear();
    }

    private DuelChallenge(GuardianEncounter boss, ServerPlayer owner) {
        this.boss = boss;
        this.owner = owner;
        ranged = new DuelRanged(boss, owner);
        id = switch (boss.kind()) {
            case MOONVEIL_HART -> "hart_return";
            case SPRING_FOX -> "fox_reload";
            default -> ranged.id();
        };
    }

    @Nullable
    static DuelChallenge start(GuardianEncounter boss, ServerPlayer owner) {
        var challenge = new DuelChallenge(boss, owner);
        if (challenge.id.isEmpty() || !MoonveilRitual.survival(owner)) return null;
        var existing = current(owner);
        if (existing != null) existing.close();
        ACTIVE.put(owner, new WeakReference<>(challenge));
        return challenge;
    }

    @Nullable
    private static DuelChallenge current(ServerPlayer player) {
        var link = ACTIVE.get(player);
        return link == null ? null : link.get();
    }

    private boolean valid() {
        return !closed && owner.level() == boss.level() && !boss.isNoAi()
                && MoonveilRitual.survival(owner) && owner.server.getPlayerList().getPlayer(owner.getUUID()) == owner;
    }

    private int score() {
        return Math.max(window.ticks(), ranged.ticks());
    }

    private long now() {
        return boss.level().getGameTime();
    }

    private boolean sample() {
        var hand = owner.getMainHandItem();
        if (hand.isEmpty() || !valid()) {
            window.cancel();
            return false;
        }
        if (window.step() == DuelWindow.Step.STARS) {
            if (owner.getHealth() < lastHealth || owner.getAbsorptionAmount() < lastAbsorption)
                window.cancel();
            lastHealth = owner.getHealth();
            lastAbsorption = owner.getAbsorptionAmount();
        }
        return window.sample(now(), hand, owner.getInventory().selected);
    }

    /** Realm changes and disconnects invalidate even a move that is waiting for the solo win. */
    public static void departed(ServerPlayer player) {
        var challenge = current(player);
        if (challenge != null) challenge.close();
    }

    /** Called for actual health / absorption loss, even if the player heals inside this tick. */
    public static void injured(ServerPlayer player) {
        var challenge = current(player);
        if (challenge != null && challenge.window.step() == DuelWindow.Step.STARS) {
            challenge.window.cancel();
            challenge.updateHint();
        }
    }

    /** A server-side hand change between two mob ticks must still cancel a pending attempt. */
    public static void handChanged(ServerPlayer player) {
        if (!player.server.isSameThread()) return;
        var challenge = current(player);
        if (challenge != null) challenge.observe();
    }

    public static void fired(ServerPlayer player, ItemStack weapon, Projectile shot) {
        var challenge = current(player);
        if (challenge == null || !challenge.valid() || challenge.score() >= 0 || weapon != player.getMainHandItem()) return;
        if (challenge.boss.kind() == GuardianKind.SPRING_FOX && !(shot instanceof AbstractArrow)) {
            if (!challenge.boss.awakened()) {
                challenge.beforeShield.put(shot, new Grip(weapon, player.getInventory().selected));
            } else if (challenge.sample()) {
                challenge.window.fire(shot);
            }
        } else if (challenge.boss.kind() == GuardianKind.BELL_HARE) {
            challenge.ranged.fired(weapon, shot);
        }
    }

    /** Use the actual optional integration's tactical verdict, never a change in the ammo counter alone. */
    public static void reload(ServerPlayer player, ItemStack gun, int ammo, boolean begin, boolean tactical) {
        var challenge = current(player);
        if (challenge == null || challenge.boss.kind() != GuardianKind.SPRING_FOX
                || gun != player.getMainHandItem() || !challenge.sample()) return;
        if (challenge.boss.stance() != Stance.ASCEND) challenge.window.cancel();
        else if (begin) challenge.window.beginReload(ammo);
        else challenge.window.finishReload(ammo, tactical);
        challenge.updateHint();
    }

    void warning(GuardianTechnique move) {
        if (valid() && score() < 0) {
            ranged.warning(move);
            updateHint();
        }
    }

    void impact(GuardianTechnique move) {
        if (valid() && score() < 0) {
            ranged.impact(move);
            updateHint();
        }
    }

    void stars() {
        var weapon = owner.getMainHandItem();
        if (valid() && boss.kind().isHart() && boss.awakened() && weapon.getItem() instanceof MeowBladeItem blade
                && blade.stage().route() == BladeRoute.NORMAL) {
            lastHealth = owner.getHealth();
            lastAbsorption = owner.getAbsorptionAmount();
            window.stars(now(), weapon, owner.getInventory().selected);
            updateHint();
        }
    }

    void landed() {
        if (!sample()) return;
        var zones = boss.warnings();
        boolean outside = !zones.isEmpty() && zones.stream().allMatch(zone ->
                zone instanceof GuardianZone.Circle && !zone.contains(owner.position()));
        window.land(outside);
    }

    void transition(Stance previous, Stance next) {
        if (closed) return;
        if (previous == Stance.ASCEND && boss.kind() == GuardianKind.SPRING_FOX && sample()) window.vulnerable();
        if (previous == Stance.REST && boss.kind().isHart()) window.cancel();
        if (next == Stance.ASCEND) ranged.interrupt();
        updateHint();
    }

    /** Called exactly once per real health decrease, including the second part of a split gun hit. */
    void hurt(ServerPlayer attacker, DamageSource damage, float before, GuardianDamage.Source source) {
        if (attacker != owner) {
            close();
            return;
        }
        if (!valid() || score() >= 0) return;
        switch (boss.kind()) {
            case MOONVEIL_HART -> {
                if (sample()) {
                    boolean original = source == GuardianDamage.Source.BLADE
                            && BladeAttackScope.authorizedWeapon(owner, damage) == owner.getMainHandItem();
                    window.bladeDamage(original, boss.stance() == Stance.REST && boss.previousStance() == Stance.STARFALL);
                }
            }
            case SPRING_FOX -> {
                if (!boss.awakened() && boss.getHealth() <= boss.getMaxHealth() * .5F) {
                    if (source == GuardianDamage.Source.GUN && damage.getDirectEntity() instanceof Projectile shot) {
                        var grip = beforeShield.get(shot);
                        if (grip != null && grip.held(owner))
                            window.shield(now(), grip.weapon(), grip.slot(), GunPractice.snapshot(owner).ammo());
                    }
                    beforeShield.clear();
                } else if (source == GuardianDamage.Source.GUN && damage.getDirectEntity() instanceof Projectile shot
                        && sample()) window.gunDamage(shot);
            }
            default -> ranged.hurt(damage, before, MasteryCombat.directStaff(boss, damage));
        }
        updateHint();
    }

    void observe() {
        if (closed) return;
        if (!valid()) {
            close();
            return;
        }
        if (score() >= 0) return;
        if (!beforeShield.isEmpty()) beforeShield.values().removeIf(grip -> !grip.held(owner));
        ranged.tick();
        sample();
        updateHint();
    }

    private void updateHint() {
        if (closed) return;
        Cue next;
        if (score() >= 0) next = Cue.SECURED;
        else if (ranged.cue() != null) next = switch (ranged.cue()) {
            case "hare_exit" -> Cue.HARE_EXIT;
            case "hare_fire" -> Cue.HARE_FIRE;
            case "wing_enter" -> Cue.WING_ENTER;
            case "wing_aim" -> Cue.WING_AIM;
            case "wing_hold" -> Cue.WING_HOLD;
            default -> Cue.OFF;
        };
        else next = switch (window.step()) {
            case STARS -> Cue.HART_EXIT;
            case RETURN -> Cue.HART_STRIKE;
            case MAGAZINE -> Cue.FOX_RELOAD;
            case LOADING -> Cue.FOX_LOADING;
            case WAIT -> Cue.FOX_WAIT;
            case FIRE -> Cue.FOX_FIRE;
            default -> Cue.OFF;
        };
        if (next != last) {
            last = next;
            hints.accept(owner, next);
        }
    }

    void won(ServerPlayer winner) {
        if (winner != owner || score() < 0 || !valid()) return;
        var row = DuelRecords.record(owner, id, score());
        if (row == null) {
            owner.sendSystemMessage(Component.translatable("guide.absmod.duel.unreadable").withStyle(ChatFormatting.RED));
            return;
        }
        BladeAdvancements.award(owner, "duel/" + id);
        owner.sendSystemMessage(Component.translatable("duel.absmod.result",
                Component.translatable("guide.absmod.duel.title." + id), row.last(), row.best(), row.wins())
                .withStyle(ChatFormatting.LIGHT_PURPLE));
    }

    void close() {
        if (closed) return;
        closed = true;
        if (current(owner) == this) {
            ACTIVE.remove(owner);
            if (last != Cue.OFF) hints.accept(owner, Cue.OFF);
        }
        beforeShield.clear();
        window.cancel();
        ranged.interrupt();
    }
}
