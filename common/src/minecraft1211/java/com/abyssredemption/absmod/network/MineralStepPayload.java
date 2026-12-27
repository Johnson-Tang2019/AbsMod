package com.abyssredemption.absmod.network;

import com.abyssredemption.absmod.growth.MineralSteps.Snapshot;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/** A private display sample. Only a live activation, never a restored state, starts a visual accent. */
public record MineralStepPayload(int owner, ResourceLocation dimension, Snapshot snapshot) implements CustomPacketPayload {
    public static final Type<MineralStepPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("absmod", "mineral_step_state"));
    public static final StreamCodec<RegistryFriendlyByteBuf, MineralStepPayload> CODEC = StreamCodec.of(
            (buf, sample) -> {
                buf.writeVarInt(sample.owner);
                buf.writeResourceLocation(sample.dimension);
                var state = sample.snapshot;
                buf.writeByte(state.mode());
                buf.writeVarInt(state.cooldownTicks());
                buf.writeVarInt(state.durationTicks());
                buf.writeBoolean(state.activated());
            }, buf -> new MineralStepPayload(buf.readVarInt(), buf.readResourceLocation(),
                    new Snapshot(buf.readUnsignedByte(), buf.readVarInt(), buf.readVarInt(), buf.readBoolean())));

    public static MineralStepPayload of(ServerPlayer player, Snapshot state) {
        return new MineralStepPayload(player.getId(), player.level().dimension().location(), state);
    }

    @Override public Type<MineralStepPayload> type() { return TYPE; }
}
