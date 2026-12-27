package com.abyssredemption.absmod.network;

import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** One-way presentation messages. Only Burst may be sent to observers. */
public interface CombatFeedback extends CustomPacketPayload {
    int owner();
    ResourceLocation dimension();
    long serverTick();

    /** Values are visual choices, never a copy of the player's progression or cooldown. */
    record Burst(int owner, ResourceLocation dimension, long serverTick, double x, double y, double z,
                 boolean dark, boolean twin, Aura aura) implements CombatFeedback {
        public enum Aura { NONE, RISE, TRAIL, HALO }

        public static final Type<Burst> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("absmod", "mastery_burst"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Burst> CODEC = StreamCodec.of(
                (buf, event) -> {
                    buf.writeVarInt(event.owner);
                    buf.writeResourceLocation(event.dimension);
                    buf.writeVarLong(event.serverTick);
                    buf.writeDouble(event.x);
                    buf.writeDouble(event.y);
                    buf.writeDouble(event.z);
                    buf.writeBoolean(event.dark);
                    buf.writeBoolean(event.twin);
                    buf.writeEnum(event.aura);
                }, buf -> new Burst(buf.readVarInt(), buf.readResourceLocation(), buf.readVarLong(),
                        buf.readDouble(), buf.readDouble(), buf.readDouble(), buf.readBoolean(), buf.readBoolean(),
                        buf.readEnum(Aura.class)));

        @Override public Type<Burst> type() { return TYPE; }
    }

    /** A synchronization, not a defeat. Joining a world can never replay an old hit or trigger particles. */
    record Recovery(int owner, ResourceLocation dimension, long serverTick, int ticks) implements CombatFeedback {
        public static final Type<Recovery> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("absmod", "art_recovery"));
        public static final StreamCodec<RegistryFriendlyByteBuf, Recovery> CODEC = StreamCodec.of(
                (buf, event) -> {
                    buf.writeVarInt(event.owner);
                    buf.writeResourceLocation(event.dimension);
                    buf.writeVarLong(event.serverTick);
                    buf.writeVarInt(event.ticks);
                }, buf -> new Recovery(buf.readVarInt(), buf.readResourceLocation(), buf.readVarLong(), buf.readVarInt()));

        @Override public Type<Recovery> type() { return TYPE; }
    }
}
