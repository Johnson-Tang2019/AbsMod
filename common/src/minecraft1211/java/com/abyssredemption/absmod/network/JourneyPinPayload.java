package com.abyssredemption.absmod.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Only the owner receives this projection. There is no client-supplied text or world position. */
public record JourneyPinPayload(int page, int row, Component hint) implements CustomPacketPayload {
    public static final JourneyPinPayload EMPTY = new JourneyPinPayload(-1, -1, Component.empty());
    public static final Type<JourneyPinPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("absmod", "journey_pin"));
    public static final StreamCodec<RegistryFriendlyByteBuf, JourneyPinPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, JourneyPinPayload::page,
            ByteBufCodecs.VAR_INT, JourneyPinPayload::row,
            ComponentSerialization.STREAM_CODEC, JourneyPinPayload::hint,
            JourneyPinPayload::new);

    @Override public Type<JourneyPinPayload> type() { return TYPE; }
}
