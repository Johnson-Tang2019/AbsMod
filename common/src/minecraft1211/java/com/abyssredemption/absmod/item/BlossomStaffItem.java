package com.abyssredemption.absmod.item;

import com.abyssredemption.absmod.combat.BlossomRelay;
import com.abyssredemption.absmod.combat.BossPressure;
import com.abyssredemption.absmod.combat.TechniqueTrials;
import com.abyssredemption.absmod.growth.MasteryCombat;
import com.abyssredemption.absmod.spirit.BladeAdvancements;
import java.util.Comparator;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.TamableAnimal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;

public final class BlossomStaffItem extends Item {
    private static final TagKey<Item> STAVES = TagKey.create(Registries.ITEM, ResourceLocation.fromNamespaceAndPath("absmod", "blossom_staves"));
    private static final DustParticleOptions BLOSSOM = new DustParticleOptions(new Vector3f(1F, 0.62F, 0.79F), 0.9F);
    private static final DustParticleOptions DUSK = new DustParticleOptions(new Vector3f(0.49F, 0.18F, 0.53F), 1.1F);
    private final BlossomWeaponStage stage;

    public BlossomStaffItem(Properties properties, BlossomWeaponStage stage) {
        super(properties.durability(768));
        this.stage = stage;
    }

    public BlossomWeaponStage stage() {
        return stage;
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        var staff = player.getItemInHand(hand);
        if (player.isSpectator() || player.getCooldowns().isOnCooldown(this)) return InteractionResultHolder.fail(staff);
        if (level instanceof ServerLevel server && player instanceof ServerPlayer caster) {
            int recovery = cast(server, caster, staff) ? BossPressure.focusedRecovery(stage) : stage.spellRecovery();
            level.registryAccess().registryOrThrow(Registries.ITEM).getTagOrEmpty(STAVES)
                    .forEach(item -> player.getCooldowns().addCooldown(item.value(), recovery));
            staff.hurtAndBreak(1, player, LivingEntity.getSlotForHand(hand));
            player.awardStat(Stats.ITEM_USED.get(this));
        }
        return InteractionResultHolder.sidedSuccess(staff, level.isClientSide());
    }

    private boolean cast(ServerLevel level, ServerPlayer caster, ItemStack staff) {
        boolean focused = false;
        Vec3 start = caster.getEyePosition();
        Vec3 limit = start.add(caster.getLookAngle().scale(16 + stage.number()));
        Vec3 end = level.clip(new ClipContext(start, limit, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster)).getLocation();
        var hit = ProjectileUtil.getEntityHitResult(caster, start, end, new AABB(start, end).inflate(1),
                entity -> entity.isAlive() && entity.isPickable() && !entity.isSpectator()
                        && BossPressure.ownerOfHit(entity) instanceof LivingEntity living
                        && living.isAlive() && !living.isSpectator(),
                start.distanceToSqr(end));
        if (hit != null && BossPressure.ownerOfHit(hit.getEntity()) instanceof LivingEntity target) {
            end = hit.getLocation();
            float health = target.getHealth();
            var source = BossPressure.spell(caster, target);
            if (canHarm(caster, target) && MasteryCombat.directSpell(staff, target, source,
                    () -> hit.getEntity().hurt(source, stage.spellDamage()))
                    && target.getHealth() < health) {
                if (target instanceof Enemy) {
                    BlossomRelay.hit(caster, target, BlossomRelay.Role.STAFF);
                    TechniqueTrials.cast(caster, target);
                    BladeAdvancements.award(caster, "blossom_cast");
                }
                boolean crowd = (stage.dark() || target instanceof Enemy) && bloom(level, caster, target, hit.getEntity());
                focused = !crowd && BossPressure.applies(target);
            }
        }
        var trail = stage.dark() ? DUSK : BLOSSOM;
        Vec3 direction = end.subtract(start).normalize();
        for (double d = 0.6; d < start.distanceTo(end); d += 0.8) {
            Vec3 point = start.add(direction.scale(d));
            level.sendParticles(trail, point.x, point.y, point.z, 1, 0.025, 0.025, 0.025, 0);
        }
        ParticleOptions petals = stage.dark() ? ParticleTypes.WITCH : ParticleTypes.CHERRY_LEAVES;
        level.sendParticles(petals, end.x, end.y, end.z, 6, 0.18, 0.18, 0.18, 0);
        level.playSound(null, caster.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.PLAYERS,
                0.85F, stage.dark() ? 0.65F : 1.35F);
        return focused;
    }

    private boolean canHarm(ServerPlayer caster, LivingEntity target) {
        if (target == caster || target.isAlliedTo(caster) || caster.isAlliedTo(target)) return false;
        if (target instanceof Player player) return caster.server.isPvpAllowed() && caster.canHarmPlayer(player);
        return !(target instanceof TamableAnimal pet && pet.isOwnedBy(caster));
    }

    private boolean bloom(ServerLevel level, ServerPlayer caster, LivingEntity center, Entity contact) {
        if (!stage.dark()) slow(caster, center);
        // For multipart bosses the struck head may be several blocks away from the body.
        Vec3 origin = contact.getBoundingBox().getCenter();
        var neighbours = level.getEntitiesOfClass(LivingEntity.class, contact.getBoundingBox().inflate(2.5),
                        mob -> mob != center && mob instanceof Enemy && mob.isAlive() && canHarm(caster, mob)
                                && mob.distanceToSqr(contact) <= 6.25)
                .stream().sorted(Comparator.comparingDouble(contact::distanceToSqr))
                .filter(mob -> level.clip(new ClipContext(origin, mob.getBoundingBox().getCenter(),
                        ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, caster)).getType() == HitResult.Type.MISS)
                .limit(3).toList();
        for (var mob : neighbours) {
            if (stage.dark()) {
                if (mob.hurt(level.damageSources().indirectMagic(caster, caster), stage.spellDamage() * 0.4F))
                    level.sendParticles(DUSK, mob.getX(), mob.getY(0.5), mob.getZ(), 8, 0.25, 0.25, 0.25, 0);
            } else {
                slow(caster, mob);
            }
        }
        return !neighbours.isEmpty();
    }

    private static void slow(ServerPlayer caster, LivingEntity target) {
        if (target.isAlive() && target.addEffect(
                new MobEffectInstance(MobEffects.MOVEMENT_SLOWDOWN, 26, 0, false, true), caster)) {
            caster.serverLevel().sendParticles(BLOSSOM, target.getX(), target.getY(.15), target.getZ(),
                    8, .34, .07, .34, .012);
        }
    }

    @Override
    public int getEnchantmentValue() {
        return 1;
    }

    @Override
    public boolean isValidRepairItem(ItemStack stack, ItemStack material) {
        return material.is(Items.CHERRY_PLANKS) || super.isValidRepairItem(stack, material);
    }
}
