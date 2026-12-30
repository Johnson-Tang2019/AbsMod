package com.abyssredemption.absmod.network;

import java.util.Locale;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;

/** One private, short-lived instruction. No enemy coordinates or client input. */
public record DuelHintPayload(int owner, ResourceLocation dimension, Cue cue) implements CustomPacketPayload {
    public enum Cue {
        OFF, HARE_EXIT, HARE_FIRE, WING_ENTER, WING_AIM, WING_HOLD,
        FOX_RELOAD, FOX_LOADING, FOX_WAIT, FOX_FIRE, HART_EXIT, HART_STRIKE, SECURED;

        public String key() {
            return "hud.absmod.duel." + name().toLowerCase(Locale.ROOT);
        }
    }

    public static final Type<DuelHintPayload> TYPE =
            new Type<>(ResourceLocation.fromNamespaceAndPath("absmod", "duel_hint"));
    public static final StreamCodec<RegistryFriendlyByteBuf, DuelHintPayload> CODEC = StreamCodec.of(
            (buf, packet) -> {
                buf.writeVarInt(packet.owner);
                buf.writeResourceLocation(packet.dimension);
                buf.writeEnum(packet.cue);
            }, buf -> new DuelHintPayload(buf.readVarInt(), buf.readResourceLocation(), buf.readEnum(Cue.class)));

    public static DuelHintPayload of(ServerPlayer player, Cue cue) {
        return new DuelHintPayload(player.getId(), player.level().dimension().location(), cue);
    }

    @Override public Type<DuelHintPayload> type() { return TYPE; }
}
