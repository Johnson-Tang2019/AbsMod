package com.abyssredemption.absmod.network;

import com.abyssredemption.absmod.growth.ListeningGuard.Snapshot;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/** The owning client renders the pose only on a positive acknowledgement. */
public record GuardPayload(int owner, ResourceLocation dimension, Snapshot snapshot) implements CustomPacketPayload {
    public static final Type<GuardPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("absmod", "guard_state"));
    public static final StreamCodec<RegistryFriendlyByteBuf, GuardPayload> CODEC = StreamCodec.of(
            (buf, packet) -> {
                buf.writeVarInt(packet.owner);
                buf.writeResourceLocation(packet.dimension);
                var state = packet.snapshot;
                buf.writeVarInt(state.stanceTicks());
                buf.writeVarInt(state.cooldownTicks());
                buf.writeVarInt(state.answerTicks());
                buf.writeByte(state.event());
            }, buf -> new GuardPayload(buf.readVarInt(), buf.readResourceLocation(),
                    new Snapshot(buf.readVarInt(), buf.readVarInt(), buf.readVarInt(), buf.readUnsignedByte())));

    public static GuardPayload of(ServerPlayer player, Snapshot state) {
        return new GuardPayload(player.getId(), player.level().dimension().location(), state);
    }

    @Override public Type<GuardPayload> type() { return TYPE; }
}
