package com.abyssredemption.absmod.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** A one-way record of a confirmed defeat. Clients never submit progress, target, damage or buffs. */
public record MasteryCue(int owner, double x, double y, double z, int rank, int art, int gain,
                         int points, int cooldown, boolean dark, boolean triggered) implements CustomPacketPayload {
    public static final Type<MasteryCue> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("absmod", "mastery_cue"));
    public static final StreamCodec<RegistryFriendlyByteBuf, MasteryCue> CODEC = StreamCodec.of(
            (buf, event) -> {
                buf.writeVarInt(event.owner());
                buf.writeDouble(event.x());
                buf.writeDouble(event.y());
                buf.writeDouble(event.z());
                buf.writeByte(event.rank());
                buf.writeByte(event.art());
                buf.writeVarInt(event.gain());
                buf.writeVarInt(event.points());
                buf.writeVarInt(event.cooldown());
                buf.writeBoolean(event.dark());
                buf.writeBoolean(event.triggered());
            }, buf -> new MasteryCue(buf.readVarInt(), buf.readDouble(), buf.readDouble(), buf.readDouble(),
                    buf.readUnsignedByte(), buf.readUnsignedByte(), buf.readVarInt(), buf.readVarInt(),
                    buf.readVarInt(), buf.readBoolean(), buf.readBoolean()));

    @Override public Type<MasteryCue> type() { return TYPE; }
}
