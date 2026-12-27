package com.abyssredemption.absmod.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Only keyboard direction crosses the wire. Never accept a position, force, form or weapon from the client. */
public record MineralStepIntent(ResourceLocation dimension, int forward, int strafe) implements CustomPacketPayload {
    public static final Type<MineralStepIntent> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("absmod", "mineral_step_intent"));
    public static final StreamCodec<RegistryFriendlyByteBuf, MineralStepIntent> CODEC = StreamCodec.of(
            (buf, input) -> {
                buf.writeResourceLocation(input.dimension);
                buf.writeByte(input.forward);
                buf.writeByte(input.strafe);
            }, buf -> new MineralStepIntent(buf.readResourceLocation(), buf.readByte(), buf.readByte()));

    public boolean valid() {
        return forward >= -1 && forward <= 1 && strafe >= -1 && strafe <= 1;
    }

    @Override public Type<MineralStepIntent> type() { return TYPE; }
}
