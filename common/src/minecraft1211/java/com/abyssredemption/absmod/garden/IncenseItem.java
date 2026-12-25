package com.abyssredemption.absmod.garden;

import com.abyssredemption.absmod.spirit.BladeAdvancements;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.*;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public final class IncenseItem extends Item {
    private final Holder<MobEffect> effect;

    public IncenseItem(Holder<MobEffect> effect, Properties properties) {
        super(properties.stacksTo(16));
        this.effect = effect;
    }

    @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        var held = player.getItemInHand(hand);
        if (level instanceof ServerLevel server && player instanceof ServerPlayer user) {
            spread(server, user.position(), 3, 600);
            user.setItemInHand(hand, consume(held, user));
            user.getCooldowns().addCooldown(this, 20);
            BladeAdvancements.award(user, "light_incense");
        }
        return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide);
    }

    static ItemStack consume(ItemStack stack, ServerPlayer player) {
        return player.hasInfiniteMaterials() ? stack :
                ItemUtils.createFilledResult(stack, player, new ItemStack(Items.GLASS_BOTTLE));
    }

    void spread(ServerLevel level, Vec3 center, int radius, int duration) {
        for (var player : level.players()) {
            if (player.isSpectator() || player.distanceToSqr(center) > radius * radius) continue;
            boolean newlyScented = !player.hasEffect(effect);
            if (player.addEffect(new MobEffectInstance(effect, duration, 0, false, false, true)) && newlyScented) {
                player.displayClientMessage(Component.translatable("garden.absmod.scent", getDescription(),
                        Component.translatable(effect.value().getDescriptionId()), radius), true);
            }
        }
        level.sendParticles(ParticleTypes.CHERRY_LEAVES, center.x, center.y + .7, center.z, 5, .32, .2, .32, .01);
    }
}
