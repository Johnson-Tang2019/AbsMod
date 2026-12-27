package com.abyssredemption.absmod.network;

import com.abyssredemption.absmod.combat.BlossomRelay.Role;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;

/** Sent only to the wielder. A projectile can finish a target after the wielder switches weapons. */
public record MasteryCue(int owner, ResourceLocation dimension, Role role, int rank, int art, int gain,
                         int points, int cooldown, long serverTick, boolean dark, boolean triggered) implements CombatFeedback {
    public static final Type<MasteryCue> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("absmod", "mastery_cue"));
    public static final StreamCodec<RegistryFriendlyByteBuf, MasteryCue> CODEC = StreamCodec.of(
            (buf, event) -> {
                buf.writeVarInt(event.owner());
                buf.writeResourceLocation(event.dimension());
                buf.writeEnum(event.role());
                buf.writeByte(event.rank());
                buf.writeByte(event.art());
                buf.writeVarInt(event.gain());
                buf.writeVarInt(event.points());
                buf.writeVarInt(event.cooldown());
                buf.writeVarLong(event.serverTick());
                buf.writeBoolean(event.dark());
                buf.writeBoolean(event.triggered());
            }, buf -> new MasteryCue(buf.readVarInt(), buf.readResourceLocation(), buf.readEnum(Role.class),
                    buf.readUnsignedByte(), buf.readUnsignedByte(), buf.readVarInt(), buf.readVarInt(),
                    buf.readVarInt(), buf.readVarLong(), buf.readBoolean(), buf.readBoolean()));

    /** Never lengthen a server countdown if the local world clock trails the sender. */
    public int secondsLeft(long now, int localAge) {
        int elapsed = Math.max(localAge, Math.clamp(now - serverTick, 0, cooldown));
        return (Math.max(0, cooldown - elapsed) + 19) / 20;
    }

    @Override public Type<MasteryCue> type() { return TYPE; }
}
