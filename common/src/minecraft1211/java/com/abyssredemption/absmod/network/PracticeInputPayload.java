package com.abyssredemption.absmod.network;

import java.util.Optional;
import java.util.UUID;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Practice input never falls through into combat. An absent intent aborts even an idle session. */
public record PracticeInputPayload(UUID session, Optional<AttackIntentPayload> intent, boolean interrupted)
        implements CustomPacketPayload {
    public static final Type<PracticeInputPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("absmod", "practice_input"));
    public static final StreamCodec<RegistryFriendlyByteBuf, PracticeInputPayload> CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, PracticeInputPayload::session,
            AttackIntentPayload.CODEC.apply(ByteBufCodecs::optional), PracticeInputPayload::intent,
            ByteBufCodecs.BOOL, PracticeInputPayload::interrupted,
            PracticeInputPayload::new);

    @Override public Type<PracticeInputPayload> type() { return TYPE; }
}
