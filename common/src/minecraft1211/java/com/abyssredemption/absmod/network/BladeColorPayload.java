package com.abyssredemption.absmod.network;

import com.abyssredemption.absmod.growth.BladeColor;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Server to owner only. No player ID, stored preference, item or unlock data leaves the server. */
public record BladeColorPayload(BladeColor color) implements CustomPacketPayload {
    public static final Type<BladeColorPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("absmod", "blade_color"));
    public static final StreamCodec<RegistryFriendlyByteBuf, BladeColorPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, packet -> packet.color().id(), id -> new BladeColorPayload(BladeColor.byId(id)));

    @Override public Type<BladeColorPayload> type() { return TYPE; }
}
