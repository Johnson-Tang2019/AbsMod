package com.abyssredemption.absmod.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** A one-way record of a confirmed defeat. Clients never submit progress, target, damage or buffs. */
public record MasteryCue(int owner, double x, double y, double z, int rank, int art, int gain,
                         int points, int cooldown, long serverTick, boolean dark, boolean triggered) implements CustomPacketPayload {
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
                buf.writeVarLong(event.serverTick());
                buf.writeBoolean(event.dark());
                buf.writeBoolean(event.triggered());
            }, buf -> new MasteryCue(buf.readVarInt(), buf.readDouble(), buf.readDouble(), buf.readDouble(),
                    buf.readUnsignedByte(), buf.readUnsignedByte(), buf.readVarInt(), buf.readVarInt(),
                    buf.readVarInt(), buf.readVarLong(), buf.readBoolean(), buf.readBoolean()));

    /** Never lengthen a server countdown if the local world clock trails the sender. */
    public int secondsLeft(long now, int localAge) {
        int elapsed = Math.max(localAge, Math.clamp(now - serverTick, 0, cooldown));
        return (Math.max(0, cooldown - elapsed) + 19) / 20;
    }

    @Override public Type<MasteryCue> type() { return TYPE; }
}
