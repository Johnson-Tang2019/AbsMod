package com.abyssredemption.absmod.network;

import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** A hotbar switch can leave remote equipment byte-for-byte identical. Stop only the old action. */
public record BladeReleasePayload(UUID playerId, UUID attackId) implements CustomPacketPayload {
    public static final Type<BladeReleasePayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("absmod", "blade_release"));
    public static final StreamCodec<RegistryFriendlyByteBuf, BladeReleasePayload> CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, BladeReleasePayload::playerId,
            UUIDUtil.STREAM_CODEC, BladeReleasePayload::attackId, BladeReleasePayload::new);

    @Override public Type<BladeReleasePayload> type() { return TYPE; }
}
