package com.abyssredemption.absmod.network;

import java.util.Optional;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Owner-only combat display snapshot. Fields never authorize a swing. */
public record BladeCombatStatusPayload(int slot, boolean dark, int stage, int comboStacks, boolean decaying,
                                       int windupTicks, int cooldownSeconds,
                                       Optional<BladeOrigin> windupOrigin) implements CustomPacketPayload {
    public static final BladeCombatStatusPayload EMPTY = new BladeCombatStatusPayload(-1, false, 0, 0, false, 0, 0, Optional.empty());
    public static final Type<BladeCombatStatusPayload> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("absmod", "blade_status_v2"));
    public static final StreamCodec<RegistryFriendlyByteBuf, BladeCombatStatusPayload> CODEC = StreamCodec.of(
            (buffer, status) -> {
                buffer.writeVarInt(status.slot());
                buffer.writeBoolean(status.dark());
                buffer.writeVarInt(status.stage());
                buffer.writeVarInt(status.comboStacks());
                buffer.writeBoolean(status.decaying());
                buffer.writeVarInt(status.windupTicks());
                buffer.writeVarInt(status.cooldownSeconds());
                buffer.writeOptional(status.windupOrigin(), BladeOrigin.CODEC);
            },
            buffer -> new BladeCombatStatusPayload(buffer.readVarInt(), buffer.readBoolean(), buffer.readVarInt(),
                    buffer.readVarInt(), buffer.readBoolean(), buffer.readVarInt(), buffer.readVarInt(),
                    buffer.readOptional(BladeOrigin.CODEC)));

    @Override
    public Type<BladeCombatStatusPayload> type() {
        return TYPE;
    }
}
