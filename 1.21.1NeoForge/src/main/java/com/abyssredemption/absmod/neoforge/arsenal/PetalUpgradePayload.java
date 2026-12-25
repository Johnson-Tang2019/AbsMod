package com.abyssredemption.absmod.neoforge.arsenal;

import com.abyssredemption.absmod.item.Petalweaver;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** A request describes the displayed source, never the desired stats, cost or resulting item. */
public record PetalUpgradePayload(int menu, int slot, ResourceLocation source, boolean convert)
        implements CustomPacketPayload {
    public static final Type<PetalUpgradePayload> TYPE = new Type<>(Petalweaver.id("petal_upgrade"));
    public static final StreamCodec<RegistryFriendlyByteBuf, PetalUpgradePayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, PetalUpgradePayload::menu,
            ByteBufCodecs.VAR_INT, PetalUpgradePayload::slot,
            ResourceLocation.STREAM_CODEC, PetalUpgradePayload::source,
            ByteBufCodecs.BOOL, PetalUpgradePayload::convert,
            PetalUpgradePayload::new);

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
