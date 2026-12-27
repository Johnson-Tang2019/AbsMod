package com.abyssredemption.absmod.network;

import com.abyssredemption.absmod.combat.RangedPractice.Snapshot;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/** Measurements after a confirmed hit. Never sends a target, a position or an aim vector. */
public record RangedPracticePayload(int owner, ResourceLocation dimension, Snapshot snapshot)
        implements CustomPacketPayload {
    public static final Type<RangedPracticePayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("absmod", "ranged_practice"));
    public static final StreamCodec<RegistryFriendlyByteBuf, RangedPracticePayload> CODEC = StreamCodec.of(
            (buf, packet) -> {
                buf.writeVarInt(packet.owner);
                buf.writeResourceLocation(packet.dimension);
                var sample = packet.snapshot;
                buf.writeByte(sample.role());
                buf.writeVarInt(sample.amount());
                buf.writeVarInt(sample.ticks());
                buf.writeByte(sample.mask());
                buf.writeVarInt(sample.extraTicks());
            }, buf -> new RangedPracticePayload(buf.readVarInt(), buf.readResourceLocation(),
                    new Snapshot(buf.readUnsignedByte(), buf.readVarInt(), buf.readVarInt(),
                            buf.readUnsignedByte(), buf.readVarInt())));

    public static RangedPracticePayload of(ServerPlayer player, Snapshot snapshot) {
        return new RangedPracticePayload(player.getId(), player.level().dimension().location(), snapshot);
    }

    @Override public Type<RangedPracticePayload> type() { return TYPE; }
}
