package com.abyssredemption.absmod.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** A right-click must have been observed by the server. No target, aim, damage or time comes from here. */
public record GuardIntent(ResourceLocation dimension, int slot) implements CustomPacketPayload {
    public static final int CANCEL = -1;
    public static final Type<GuardIntent> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("absmod", "guard_intent"));
    public static final StreamCodec<RegistryFriendlyByteBuf, GuardIntent> CODEC = StreamCodec.of(
            (buf, input) -> {
                buf.writeResourceLocation(input.dimension);
                buf.writeByte(input.slot);
            }, buf -> new GuardIntent(buf.readResourceLocation(), buf.readByte()));

    @Override public Type<GuardIntent> type() { return TYPE; }
}
