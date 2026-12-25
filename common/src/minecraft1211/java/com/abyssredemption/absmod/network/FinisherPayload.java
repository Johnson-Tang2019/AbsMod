package com.abyssredemption.absmod.network;

import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.phys.Vec3;

public record FinisherPayload(UUID player, Vec3 target) implements CustomPacketPayload {
    public static final Type<FinisherPayload> TYPE = new Type<>(ResourceLocation.parse("absmod:duel_finisher"));
    public static final StreamCodec<RegistryFriendlyByteBuf, FinisherPayload> CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, FinisherPayload::player, StreamCodec.of((buffer, point) -> buffer.writeVec3(point), RegistryFriendlyByteBuf::readVec3), FinisherPayload::target, FinisherPayload::new);
    @Override public Type<FinisherPayload> type() { return TYPE; }
}
