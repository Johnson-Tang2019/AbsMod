package com.abyssredemption.absmod.item;

import com.abyssredemption.absmod.boss.GuardianKind;
import com.abyssredemption.absmod.landmark.LandmarkEchoes;
import com.abyssredemption.absmod.spirit.BladeAdvancements;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.stats.Stats;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.level.Level;
import org.joml.Vector3f;

/** A reusable defensive reward. Cooldown is per player and shared by all copies of the item. */
public final class MoonveilHeartItem extends Item {
    private static final int DURATION = 160;
    private static final int COOLDOWN = 600;
    private static final DustParticleOptions ROSE =
            new DustParticleOptions(new Vector3f(1.0F, .68F, .84F), .92F);

    public MoonveilHeartItem(Properties properties) {
        super(properties.stacksTo(1).rarity(Rarity.RARE));
    }

    @Override
    public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        var stack = player.getItemInHand(hand);
        if (!player.isAlive() || player.isSpectator() || player.getCooldowns().isOnCooldown(this))
            return InteractionResultHolder.fail(stack);
        if (player.hasEffect(MobEffects.ABSORPTION)) {
            if (player instanceof ServerPlayer)
                player.displayClientMessage(Component.translatable("moonveil.absmod.shield_active"), true);
            return InteractionResultHolder.fail(stack);
        }
        if (player instanceof ServerPlayer owner) {
            if (!owner.addEffect(new MobEffectInstance(MobEffects.ABSORPTION, DURATION, 1, false, false, true)))
                return InteractionResultHolder.fail(stack);
            owner.getCooldowns().addCooldown(this, COOLDOWN);
            owner.awardStat(Stats.ITEM_USED.get(this));
            BladeAdvancements.award(owner, "moonveil_blessing");
            var world = owner.serverLevel();
            world.playSound(null, owner.blockPosition(), SoundEvents.AMETHYST_BLOCK_CHIME,
                    SoundSource.PLAYERS, .9F, 1.15F);
            for (int i = 0; i < 18; i++) {
                double angle = Math.PI * i / 9;
                double height = .55 + .24 * Math.cos(2 * angle);
                world.sendParticles(ROSE, owner.getX() + .84 * Math.cos(angle), owner.getY() + height,
                        owner.getZ() + .84 * Math.sin(angle), 1, .025, .035, .025, 0);
            }
            world.sendParticles(ParticleTypes.CHERRY_LEAVES, owner.getX(), owner.getY(.24),
                    owner.getZ(), 7, .55, .08, .55, .012);
            LandmarkEchoes.onBlessing(owner, GuardianKind.MOONVEIL_HART);
        }
        return InteractionResultHolder.sidedSuccess(stack, level.isClientSide());
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable("moonveil.absmod.heart_tip").withStyle(ChatFormatting.LIGHT_PURPLE));
    }
}
