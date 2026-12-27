package com.abyssredemption.absmod.network;

import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.UUIDUtil;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Owner-only acknowledgement. A close for an old session cannot dismiss its successor. */
public record PracticeSessionPayload(UUID session, BlockPos anchor, int slot, boolean open)
        implements CustomPacketPayload {
    public static final UUID REJECTED = new UUID(0, 0);

    public static final Type<PracticeSessionPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("absmod", "blade_practice"));
    public static final StreamCodec<RegistryFriendlyByteBuf, PracticeSessionPayload> CODEC = StreamCodec.composite(
            UUIDUtil.STREAM_CODEC, PracticeSessionPayload::session,
            BlockPos.STREAM_CODEC, PracticeSessionPayload::anchor,
            ByteBufCodecs.VAR_INT, PracticeSessionPayload::slot,
            ByteBufCodecs.BOOL, PracticeSessionPayload::open,
            PracticeSessionPayload::new);

    @Override public Type<PracticeSessionPayload> type() { return TYPE; }
}
