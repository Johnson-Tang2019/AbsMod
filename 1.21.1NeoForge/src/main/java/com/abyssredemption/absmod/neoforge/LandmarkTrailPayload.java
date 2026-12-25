package com.abyssredemption.absmod.neoforge;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Only a site selector crosses the wire. The server chooses the actual structure and entrance. */
public record LandmarkTrailPayload(int selection) implements CustomPacketPayload {
    public static final Type<LandmarkTrailPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("absmod", "landmark_trail"));
    public static final StreamCodec<RegistryFriendlyByteBuf, LandmarkTrailPayload> CODEC =
            StreamCodec.composite(ByteBufCodecs.VAR_INT, LandmarkTrailPayload::selection, LandmarkTrailPayload::new);

    @Override
    public Type<LandmarkTrailPayload> type() {
        return TYPE;
    }
}
