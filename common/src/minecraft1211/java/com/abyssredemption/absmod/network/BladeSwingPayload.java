package com.abyssredemption.absmod.network;

import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** One server-confirmed visual per authorized action, including misses. */
public record BladeSwingPayload(UUID playerId, UUID attackId, long sequence, long startedTick, float intervalTicks,
                                BladeSwingStyle style, BladeOrigin origin) implements CustomPacketPayload {
    public static final Type<BladeSwingPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("absmod", "blade_swing_v3"));
    public static final StreamCodec<RegistryFriendlyByteBuf, BladeSwingPayload> CODEC = StreamCodec.of(
            (buf, packet) -> {
                buf.writeUUID(packet.playerId());
                buf.writeUUID(packet.attackId());
                buf.writeVarLong(packet.sequence());
                buf.writeVarLong(packet.startedTick());
                buf.writeFloat(packet.intervalTicks());
                BladeSwingStyle.CODEC.encode(buf, packet.style());
                BladeOrigin.CODEC.encode(buf, packet.origin());
            }, buf -> new BladeSwingPayload(buf.readUUID(), buf.readUUID(), buf.readVarLong(), buf.readVarLong(),
                    buf.readFloat(), BladeSwingStyle.CODEC.decode(buf), BladeOrigin.CODEC.decode(buf)));

    public BladeSwingPayload forObserver() {
        return new BladeSwingPayload(playerId, attackId, sequence, startedTick, intervalTicks, style, origin.forObserver());
    }

    @Override public Type<BladeSwingPayload> type() { return TYPE; }
}
