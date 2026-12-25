package com.abyssredemption.absmod.combat;

import com.abyssredemption.absmod.boss.GuardianEncounter;
import com.abyssredemption.absmod.expedition.Expedition;
import com.abyssredemption.absmod.item.BladeRoute;
import com.abyssredemption.absmod.item.BladeStage;
import com.abyssredemption.absmod.item.BlossomWeaponStage;
import com.abyssredemption.absmod.item.MeowBladeItem;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.projectile.AbstractArrow;

/** PROPOSED raid profile. TaCZ's sustained output is the reference and never needs an extra hit. */
public final class BossPressure {
    private static final float[] BLADE = {1F, .94F, .94F, .91F, .84F, .77F, .73F, .71F, .56F};
    private static final float[] DARK_BLADE = {1F, 1F, 1F, 1F, 1F, 1F, .98F, .96F};
    private static final int[] FOCUSED = {19, 19, 19, 18, 18, 17, 17, 17, 17};

    private BossPressure() {}

    public static boolean applies(LivingEntity target) {
        return target instanceof GuardianEncounter || Expedition.isTarget(target);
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
