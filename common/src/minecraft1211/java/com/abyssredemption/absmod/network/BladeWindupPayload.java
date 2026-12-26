package com.abyssredemption.absmod.network;

import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Observer-only anticipation. Zero remaining releases a pose, never a hit or a trail. */
public record BladeWindupPayload(UUID playerId, BladeOrigin origin, long tick, int remaining)
        implements CustomPacketPayload {
    public static final Type<BladeWindupPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("absmod", "blade_windup_v2"));
    public static final StreamCodec<RegistryFriendlyByteBuf, BladeWindupPayload> CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, BladeWindupPayload::playerId,
            BladeOrigin.CODEC, BladeWindupPayload::origin,
            ByteBufCodecs.VAR_LONG, BladeWindupPayload::tick,
            ByteBufCodecs.VAR_INT, BladeWindupPayload::remaining, BladeWindupPayload::new);

    @Override public Type<BladeWindupPayload> type() { return TYPE; }
}
