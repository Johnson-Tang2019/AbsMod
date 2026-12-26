package com.abyssredemption.absmod.combat;

import com.abyssredemption.absmod.boss.GuardianEncounter;
import com.abyssredemption.absmod.expedition.Expedition;
import com.abyssredemption.absmod.item.BladeRoute;
import com.abyssredemption.absmod.item.BladeStage;
import com.abyssredemption.absmod.item.BlossomWeaponStage;
import com.abyssredemption.absmod.item.MeowBladeItem;
import java.util.UUID;
import java.util.function.UnaryOperator;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;

/** PROPOSED raid profile. TaCZ's sustained output is the reference and never needs an extra hit. */
public final class BossPressure {
    private static final float[] BLADE = {1F, .94F, .94F, .91F, .84F, .77F, .73F, .71F, .56F};
    private static final float[] DARK_BLADE = {1F, 1F, 1F, 1F, 1F, 1F, .98F, .96F};
    private static final int[] FOCUSED = {19, 19, 19, 18, 18, 17, 17, 17, 17};

    private static UnaryOperator<Entity> parent = UnaryOperator.identity();

    private BossPressure() {}

    public static void bindMultipartParent(UnaryOperator<Entity> resolver) {
        parent = java.util.Objects.requireNonNull(resolver);
    }

    /** Attribute a hit to the living boss, but always send the attack to the part under the crosshair. */
    public static Entity ownerOfHit(Entity hit) {
        if (hit instanceof LivingEntity) return hit;
        Entity body = parent.apply(hit);
        return body instanceof LivingEntity living && body.level() == hit.level() && applies(living) ? body : hit;
    }

    public static boolean applies(LivingEntity target) {
        return target instanceof GuardianEncounter || Expedition.isTarget(target);
    }

    /** Keep the ordinary damage type, caster and source. Splash and unrelated magic are excluded. */
    private static final class StaffHit extends DamageSource {
        StaffHit(DamageSource source, ServerPlayer player) {
            super(source.typeHolder(), player, player);
        }
    }

    public static DamageSource spell(ServerPlayer caster, LivingEntity target) {
        DamageSource source = caster.damageSources().indirectMagic(caster, caster);
        return applies(target) ? new StaffHit(source, caster) : source;
    }

    public static UUID rangedOwner(LivingEntity target, DamageSource source) {
        if (!(source.getEntity() instanceof ServerPlayer player) || player.level() != target.level()) return null;
        if ((source instanceof StaffHit || source.getDirectEntity() instanceof AbstractArrow arrow
                && arrow.getOwner() == player && arrow.getPersistentData().getBoolean("absmod:full_draw"))
                && applies(target)) return player.getUUID();
        return null;
    }

    public static float bladeFactor(BladeStage stage, int stacks) {
        int n = Math.clamp(stacks, 0, stage.maxComboStacks());
        float scale = (stage.route() == BladeRoute.DARK ? DARK_BLADE : BLADE)[stage.number() - 1];
        // Compress the damage component of a combo from 3% to 1% per stack. Do not change the action clock.
        return scale * (1F + .01F * n) / (1F + .03F * n);
    }

    public static float incoming(LivingEntity target, DamageSource source, float damage) {
        if (damage <= 0 || !(source.getEntity() instanceof ServerPlayer player)) return damage;
        if (source.getDirectEntity() == player && source.is(DamageTypes.PLAYER_ATTACK)
                && player.getMainHandItem().getItem() instanceof MeowBladeItem blade
                && BladeAttackScope.primaryHit(player, target, source) && applies(target)) {
            return damage * bladeFactor(blade.stage(), BladeComboAttributes.activeStacks(player, blade.stage()));
        }
        if (source.getDirectEntity() instanceof AbstractArrow arrow && arrow.getOwner() == player
                && arrow.getPersistentData().getBoolean("absmod:dark_full_draw") && applies(target)) {
            return damage * 1.12F;
        }
        return damage;
    }

    public static int focusedRecovery(BlossomWeaponStage stage) {
        return stage.dark() ? 22 : FOCUSED[stage.number() - 1];
    }
}
