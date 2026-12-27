package com.abyssredemption.absmod.network;

import java.util.List;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** One private, bounded response. No player IDs, positions, stacks, stored NBT or executable text. */
public record PatrolJournalPayload(int current, int slot, Realm overworld, Realm nether, Realm end)
        implements CustomPacketPayload {
    public static final int UNAVAILABLE = 0, IDLE = 1, ACTIVE = 2;
    public static final int EMPTY = 0, BLADE = 1, BOW = 2, STAFF = 3, GUN = 4;
    public static final Type<PatrolJournalPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("absmod", "patrol_journal"));

    public record Realm(int state, int distance, int north, int east, int south, int west) {
        private static final StreamCodec<RegistryFriendlyByteBuf, Realm> CODEC = StreamCodec.composite(
                ByteBufCodecs.VAR_INT, Realm::state, ByteBufCodecs.VAR_INT, Realm::distance,
                ByteBufCodecs.VAR_INT, Realm::north, ByteBufCodecs.VAR_INT, Realm::east,
                ByteBufCodecs.VAR_INT, Realm::south, ByteBufCodecs.VAR_INT, Realm::west, Realm::new);

        public Realm {
            int marks = 0;
            for (int role : new int[]{north, east, south, west}) {
                if (role < EMPTY || role > GUN) throw new IllegalArgumentException("Invalid patrol role");
                if (role != EMPTY) ++marks;
            }
            if (state < UNAVAILABLE || state > ACTIVE || marks > 3 || distance < -1
                    || (state != ACTIVE && (distance != -1 || marks > 0)))
                throw new IllegalArgumentException("Invalid patrol record");
        }

        public List<Integer> directions() {
            return List.of(north, east, south, west);
        }

        public int count() {
            return (int) directions().stream().filter(role -> role != EMPTY).count();
        }
    }

    public static final StreamCodec<RegistryFriendlyByteBuf, PatrolJournalPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, PatrolJournalPayload::current,
            ByteBufCodecs.VAR_INT, PatrolJournalPayload::slot,
            Realm.CODEC, PatrolJournalPayload::overworld,
            Realm.CODEC, PatrolJournalPayload::nether,
            Realm.CODEC, PatrolJournalPayload::end,
            PatrolJournalPayload::new);

    public PatrolJournalPayload {
        if (current < 0 || current > 3 || slot < 0 || slot >= 9)
            throw new IllegalArgumentException("Invalid patrol context");
        var data = List.of(overworld, nether, end);
        for (int i = 0; i < data.size(); ++i) {
            var realm = data.get(i);
            if ((realm.distance() >= 0) != (i == current && realm.state() == ACTIVE))
                throw new IllegalArgumentException("Invalid patrol distance");
        }
    }

    @Override public Type<PatrolJournalPayload> type() { return TYPE; }
}
