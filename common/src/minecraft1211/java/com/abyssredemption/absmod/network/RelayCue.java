package com.abyssredemption.absmod.network;

import com.abyssredemption.absmod.combat.BlossomRelay.Role;
import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.resources.ResourceLocation;

/** Only the attacker receives the opportunity to follow up on this exact target. */
public record RelayCue(int owner, ResourceLocation dimension, long serverTick, int target, UUID targetId,
                       Role role, boolean recovering) implements CombatFeedback {
    public static final Type<RelayCue> TYPE = new Type<>(ResourceLocation.fromNamespaceAndPath("absmod", "relay_cue"));
    public static final StreamCodec<RegistryFriendlyByteBuf, RelayCue> CODEC = StreamCodec.of(
            (buf, cue) -> {
                buf.writeVarInt(cue.owner);
                buf.writeResourceLocation(cue.dimension);
                buf.writeVarLong(cue.serverTick);
                buf.writeVarInt(cue.target);
                buf.writeUUID(cue.targetId);
                buf.writeEnum(cue.role);
                buf.writeBoolean(cue.recovering);
            }, buf -> new RelayCue(buf.readVarInt(), buf.readResourceLocation(), buf.readVarLong(),
                    buf.readVarInt(), buf.readUUID(), buf.readEnum(Role.class), buf.readBoolean()));

    @Override public Type<RelayCue> type() { return TYPE; }
}
