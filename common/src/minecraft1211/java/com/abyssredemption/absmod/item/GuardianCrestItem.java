package com.abyssredemption.absmod.item;

import com.abyssredemption.absmod.boss.GuardianJournal;
import com.abyssredemption.absmod.boss.GuardianKind;
import com.abyssredemption.absmod.landmark.LandmarkEchoes;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;

/** Reusable trophies. All eight crests use one player cooldown. The Moonveil Heart keeps its own. */
public final class GuardianCrestItem extends Item {
    private final GuardianKind kind;
    private final Blessing blessing;

    private record Blessing(Holder<MobEffect> effect, int seconds, int amplifier) {}

    public GuardianCrestItem(Properties properties, GuardianKind kind) {
        super(properties.stacksTo(1).rarity(Rarity.RARE));
        this.kind = kind;
        // PROPOSED durations and amplifiers for the first survival balance pass.
        blessing = switch (kind) {
            case BELL_HARE -> new Blessing(MobEffects.JUMP, 12, 1);
            case DEW_CRANE -> new Blessing(MobEffects.SLOW_FALLING, 15, 0);
            case SPRING_FOX -> new Blessing(MobEffects.WATER_BREATHING, 24, 0);
            case CINDER_LION -> new Blessing(MobEffects.FIRE_RESISTANCE, 20, 0);
            case MAGMA_SCORPION -> new Blessing(MobEffects.DIG_SPEED, 16, 1);
            case EMBER_PHOENIX -> new Blessing(MobEffects.REGENERATION, 6, 1);
            case ASTRAL_RAY -> new Blessing(MobEffects.MOVEMENT_SPEED, 12, 1);
            case ECLIPSE_DRAKE -> new Blessing(MobEffects.DAMAGE_RESISTANCE, 8, 1);
            case MOONVEIL_HART -> throw new IllegalArgumentException("The hart awards a Moonveil Heart");
        };
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        var stack = player.getItemInHand(hand);
        if (!player.isAlive() || player.isSpectator() || player.getCooldowns().isOnCooldown(this))
            return InteractionResultHolder.fail(stack);
        if (player instanceof ServerPlayer owner) {
            var active = owner.getEffect(blessing.effect);
            if (active != null && active.getAmplifier() >= blessing.amplifier) {
                owner.displayClientMessage(Component.translatable("guardian.absmod.effect_active"), true);
                return InteractionResultHolder.fail(stack);
            }
            var effect = new MobEffectInstance(blessing.effect, blessing.seconds * 20, blessing.amplifier, false, false, true);
            if (!owner.addEffect(effect)) return InteractionResultHolder.fail(stack);
            int ticks = GuardianJournal.complete(owner) ? 480 : 600;
            for (var other : GuardianKind.values()) {
                if (other.isHart()) continue;
                var key = ResourceLocation.fromNamespaceAndPath("absmod", other.trophy());
                BuiltInRegistries.ITEM.getOptional(key).ifPresent(item -> owner.getCooldowns().addCooldown(item, ticks));
            }
            owner.awardStat(Stats.ITEM_USED.get(this));
            var world = owner.serverLevel();
            world.playSound(null, owner.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME,
                    SoundSource.PLAYERS, .8F, .8F + kind.tier() * .08F);
            world.sendParticles(ParticleTypes.CHERRY_LEAVES, owner.getX(), owner.getY(.23),
                    owner.getZ(), 8, .53, .08, .53, .012);
            LandmarkEchoes.onBlessing(owner, kind);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("guardian.absmod.crest_effect",
                Component.translatable(blessing.effect.value().getDescriptionId()),
                blessing.amplifier == 1 ? "II" : "I", blessing.seconds).withStyle(ChatFormatting.LIGHT_PURPLE));
        lines.add(Component.translatable("guardian.absmod.crest_cooldown").withStyle(ChatFormatting.GRAY));
    }
}
