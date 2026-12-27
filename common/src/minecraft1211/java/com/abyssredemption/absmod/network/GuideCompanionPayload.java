package com.abyssredemption.absmod.network;

import java.util.List;
import java.util.Objects;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.ComponentSerialization;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

/** A private, one-open snapshot. Never send inventory contents, custom names, identities or coordinates. */
public record GuideCompanionPayload(List<Row> rows) implements CustomPacketPayload {
    public static final int LIMIT = 4;
    public static final GuideCompanionPayload EMPTY = new GuideCompanionPayload(List.of());
    public static final Type<GuideCompanionPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("absmod", "guide_companion"));

    public record Row(ResourceLocation icon, int page, Component title, Component action) {
        private static final StreamCodec<RegistryFriendlyByteBuf, Row> CODEC = StreamCodec.composite(
                ResourceLocation.STREAM_CODEC, Row::icon, ByteBufCodecs.VAR_INT, Row::page,
                ComponentSerialization.STREAM_CODEC, Row::title, ComponentSerialization.STREAM_CODEC, Row::action,
                Row::new);

        public Row {
            Objects.requireNonNull(icon);
            Objects.requireNonNull(title);
            Objects.requireNonNull(action);
            if (page < 1) throw new IllegalArgumentException("Invalid guide page");
        }

        public ItemStack picture() {
            return BuiltInRegistries.ITEM.getOptional(icon).orElse(Items.PAPER).getDefaultInstance();
        }
    }

    public GuideCompanionPayload {
        rows = List.copyOf(rows);
        if (rows.size() > LIMIT) throw new IllegalArgumentException("Too many guide suggestions");
    }

    public static final StreamCodec<RegistryFriendlyByteBuf, GuideCompanionPayload> CODEC =
            Row.CODEC.apply(ByteBufCodecs.list(LIMIT)).map(GuideCompanionPayload::new, GuideCompanionPayload::rows);

    @Override public Type<GuideCompanionPayload> type() { return TYPE; }
}
