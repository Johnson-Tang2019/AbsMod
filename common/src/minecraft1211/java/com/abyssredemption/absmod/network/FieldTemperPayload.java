package com.abyssredemption.absmod.network;

import com.abyssredemption.absmod.combat.BlossomRelay.Role;
import com.abyssredemption.absmod.survey.FieldTemper;
import com.abyssredemption.absmod.survey.FieldTemper.Snapshot;
import javax.annotation.Nullable;
import net.minecraft.core.Direction;
import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/** One-way projection for the challenger. A null snapshot ends the display without implying success. */
public record FieldTemperPayload(int owner, ResourceLocation dimension, long serverTick,
                                 @Nullable Snapshot snapshot) implements CustomPacketPayload {
    public static final Type<FieldTemperPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("absmod", "field_temper"));
    public static final StreamCodec<RegistryFriendlyByteBuf, FieldTemperPayload> CODEC = StreamCodec.of(
            (buf, message) -> {
                buf.writeVarInt(message.owner);
                buf.writeResourceLocation(message.dimension);
                buf.writeVarLong(message.serverTick);
                buf.writeNullable(message.snapshot, FieldTemperPayload::writeSnapshot);
            }, buf -> new FieldTemperPayload(buf.readVarInt(), buf.readResourceLocation(), buf.readVarLong(),
                    buf.readNullable(FieldTemperPayload::readSnapshot)));

    public static FieldTemperPayload of(ServerPlayer player, @Nullable Snapshot snapshot) {
        return new FieldTemperPayload(player.getId(), player.level().dimension().location(),
                player.level().getGameTime(), snapshot);
    }

    private static void writeSnapshot(FriendlyByteBuf buf, Snapshot state) {
        buf.writeEnum(state.phase());
        buf.writeEnum(state.ore());
        buf.writeNullable(state.role(), FriendlyByteBuf::writeEnum);
        buf.writeVarInt(state.remainingTicks());
        buf.writeVarInt(state.distance() + 1);
        buf.writeNullable(state.direction(), FriendlyByteBuf::writeEnum);
        buf.writeBoolean(state.inRange());
        buf.writeBoolean(state.holdingWeapon());
        buf.writeBoolean(state.holdingLens());
        buf.writeByte(state.settleTicks());
    }

    private static Snapshot readSnapshot(FriendlyByteBuf buf) {
        return new Snapshot(buf.readEnum(FieldTemper.Phase.class), buf.readEnum(FieldTemper.Ore.class),
                buf.readNullable(in -> in.readEnum(Role.class)), buf.readVarInt(), buf.readVarInt() - 1,
                buf.readNullable(in -> in.readEnum(Direction.class)), buf.readBoolean(), buf.readBoolean(),
                buf.readBoolean(), buf.readUnsignedByte());
    }

    @Override public Type<FieldTemperPayload> type() { return TYPE; }
}
