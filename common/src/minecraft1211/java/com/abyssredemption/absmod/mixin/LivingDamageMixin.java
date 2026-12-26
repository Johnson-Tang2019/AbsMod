package com.abyssredemption.absmod.mixin;

import com.abyssredemption.absmod.combat.BladeAttackScope;
import com.abyssredemption.absmod.combat.BossHitWindows;
import com.abyssredemption.absmod.combat.BossPressure;
import com.llamalad7.mixinextras.injector.wrapmethod.WrapMethod;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import org.objectweb.asm.Opcodes;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

/** Keep authorized blade hits and overlapping boss shots from clearing another player's cooldown. */
@Mixin(LivingEntity.class)
public abstract class LivingDamageMixin {
    @Shadow protected float lastHurt;
    @Unique private boolean absmod$primaryDamage;
    @Unique private BossHitWindows absmod$bossHits;
    @Unique private BossHitWindows.Window absmod$shot;
    @Unique private float absmod$nestedLoss;
    @Unique private int absmod$damageDepth;

    @WrapMethod(method = "hurt")
    private boolean absmod$damageScope(DamageSource source, float damage, Operation<Boolean> original) {
        boolean previous = absmod$primaryDamage;
        var previousShot = absmod$shot;
        absmod$shot = null;
        absmod$damageDepth++;
        float parentNestedLoss = absmod$nestedLoss;
        absmod$nestedLoss = 0;
        var entity = (LivingEntity) (Object) this;
        float before = entity.getHealth() + entity.getAbsorptionAmount();
        absmod$primaryDamage = BladeAttackScope.claimPrimary(this, source);
        try {
            if (!absmod$primaryDamage && absmod$damageDepth == 1) {
                var shooter = BossPressure.rangedOwner(entity, source);
                if (shooter != null) {
                    if (absmod$bossHits == null) absmod$bossHits = new BossHitWindows();
                    absmod$shot = absmod$bossHits.select(shooter, entity.tickCount, entity.invulnerableTime, lastHurt);
                }
            }
            boolean accepted = original.call(source, damage);
            if (absmod$primaryDamage) {
                float loss = before - entity.getHealth() - entity.getAbsorptionAmount() - absmod$nestedLoss;
                BladeAttackScope.recordPrimaryLoss(this, source, accepted, loss);
            }
            return accepted;
        } finally {
            absmod$damageDepth--;
            absmod$nestedLoss = absmod$damageDepth == 0 ? 0
                    : parentNestedLoss + Math.max(0, before - entity.getHealth() - entity.getAbsorptionAmount());
            absmod$primaryDamage = previous;
            absmod$shot = previousShot;
        }
    }

    @Redirect(method = "hurt", at = @At(value = "FIELD", target = "Lnet/minecraft/world/entity/LivingEntity;invulnerableTime:I", opcode = Opcodes.GETFIELD))
    private int absmod$readCooldown(LivingEntity entity) {
        if (absmod$primaryDamage) return 0;
        return absmod$shot != null && absmod$shot.local() ? absmod$shot.remaining(entity.tickCount) : entity.invulnerableTime;
    }

    @Redirect(method = "hurt", at = @At(value = "FIELD", target = "Lnet/minecraft/world/entity/LivingEntity;invulnerableTime:I", opcode = Opcodes.PUTFIELD))
    private void absmod$writeCooldown(LivingEntity entity, int value) {
        if (absmod$primaryDamage) return;
        if (absmod$shot != null) {
            absmod$shot.cooldown(entity.tickCount, value);
            if (absmod$shot.local()) return;
        }
        entity.invulnerableTime = value;
    }

    @Redirect(method = "hurt", at = @At(value = "FIELD", target = "Lnet/minecraft/world/entity/LivingEntity;lastHurt:F", opcode = Opcodes.PUTFIELD))
    private void absmod$writeLastHurt(LivingEntity entity, float value) {
        if (absmod$primaryDamage) return;
        if (absmod$shot != null) {
            absmod$shot.damage(value);
            if (absmod$shot.local()) return;
        }
        if (absmod$bossHits != null) absmod$bossHits.wroteShared(absmod$shot);
        lastHurt = value;
    }

    @Redirect(method = "hurt", at = @At(value = "FIELD", target = "Lnet/minecraft/world/entity/LivingEntity;lastHurt:F", opcode = Opcodes.GETFIELD))
    private float absmod$readLastHurt(LivingEntity entity) {
        return absmod$shot != null && absmod$shot.local() ? absmod$shot.lastHurt() : lastHurt;
    }
}
