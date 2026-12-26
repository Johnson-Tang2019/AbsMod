package com.abyssredemption.absmod.network;

import com.abyssredemption.absmod.growth.WeaponMastery;
import com.abyssredemption.absmod.item.MeowBladeItem;
import com.abyssredemption.absmod.spirit.BladeSoulComponents;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Player;

/** Visual identity sampled before the strike spends durability. Never bind or write to a weapon here. */
public record BladeOrigin(ResourceLocation dimension, int slot, int stage, int rank,
                          Optional<UUID> soul, Optional<UUID> weapon) {
    public static final StreamCodec<FriendlyByteBuf, BladeOrigin> CODEC = StreamCodec.composite(
            ResourceLocation.STREAM_CODEC, BladeOrigin::dimension,
            ByteBufCodecs.VAR_INT, BladeOrigin::slot,
            ByteBufCodecs.VAR_INT, BladeOrigin::stage,
            ByteBufCodecs.VAR_INT, BladeOrigin::rank,
            ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC), BladeOrigin::soul,
            ByteBufCodecs.optional(UUIDUtil.STREAM_CODEC), BladeOrigin::weapon, BladeOrigin::new);

    public static BladeOrigin capture(Player player) {
        var stack = player.getMainHandItem();
        if (!(stack.getItem() instanceof MeowBladeItem blade)) throw new IllegalArgumentException("Expected a blade");
        var soul = stack.get(BladeSoulComponents.REFERENCE);
        var history = stack.get(WeaponMastery.COMPONENT);
        return new BladeOrigin(player.level().dimension().location(), player.getInventory().selected,
                blade.stage().number(), history == null ? 0 : history.progress().rank(),
                soul == null ? Optional.empty() : Optional.of(soul.soulId()),
                history == null ? Optional.empty() : Optional.of(history.id()));
    }

    public BladeOrigin forObserver() {
        return new BladeOrigin(dimension, -1, stage, rank, soul, weapon);
    }

    /** Remote hotbar indices are not synchronized. The owner checks the selected slot as well as the stack. */
    public boolean matches(Player player, boolean owner) {
        if ((owner ? slot < 0 || slot > 8 || slot != player.getInventory().selected : slot != -1)
                || !dimension.equals(player.level().dimension().location())) return false;
        var stack = player.getMainHandItem();
        if (!(stack.getItem() instanceof MeowBladeItem blade) || stage != blade.stage().number()) return false;
        var reference = stack.get(BladeSoulComponents.REFERENCE);
        var history = stack.get(WeaponMastery.COMPONENT);
        return (reference == null ? soul.isEmpty() : reference.soulId().equals(soul.orElse(null)))
                && (history == null ? weapon.isEmpty() && rank == 0
                    : history.id().equals(weapon.orElse(null)) && rank == history.progress().rank());
    }
}
