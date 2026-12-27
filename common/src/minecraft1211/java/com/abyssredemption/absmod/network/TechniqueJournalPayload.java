package com.abyssredemption.absmod.network;

import java.util.List;
import java.util.Objects;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** One private scorecard. No player IDs, world positions, writable books, NBT or client actions. */
public record TechniqueJournalPayload(int slot, ResourceLocation dimension, boolean available, boolean gunAvailable,
                                      int passedMask, int activeMask, int remainingTicks, int knownMask, int earnedMask,
                                      Entry blade, Entry bow, Entry staff, Entry gun) implements CustomPacketPayload {
    public static final Type<TechniqueJournalPayload> TYPE = new Type<>(
            ResourceLocation.fromNamespaceAndPath("absmod", "technique_journal"));
    public static final int NONE = 0, BETTER = 1, SAME = 2, WORSE = 3;

    public record Entry(int count, int last, int best, int lastTrend, int bestTrend) {
        public static final Entry EMPTY = new Entry(0, -1, -1, NONE, NONE);

        public Entry {
            if (count < 0 || lastTrend < NONE || lastTrend > WORSE || bestTrend < NONE || bestTrend > WORSE
                    || (count == 0 && (last != -1 || best != -1 || lastTrend != NONE || bestTrend != NONE))
                    || (count > 0 && (last < 0 || best < 0)))
                throw new IllegalArgumentException("Invalid technique score");
        }

        private boolean valid(boolean timed, int threshold) {
            return count == 0 || (timed ? best <= last && last <= threshold : best >= last && last >= threshold);
        }

        private void write(RegistryFriendlyByteBuf buf) {
            buf.writeVarInt(count);
            buf.writeVarInt(last);
            buf.writeVarInt(best);
            buf.writeByte(lastTrend);
            buf.writeByte(bestTrend);
        }

        private static Entry read(RegistryFriendlyByteBuf buf) {
            return new Entry(buf.readVarInt(), buf.readVarInt(), buf.readVarInt(),
                    buf.readUnsignedByte(), buf.readUnsignedByte());
        }
    }

    public TechniqueJournalPayload {
        Objects.requireNonNull(dimension);
        if (slot < 0 || slot > 8 || (passedMask & ~15) != 0 || (activeMask & ~15) != 0
                || Integer.bitCount(activeMask) > 2 || remainingTicks < 0 || remainingTicks > 3600
                || (activeMask == 0 && remainingTicks != 0) || (knownMask & ~63) != 0
                || (earnedMask & ~knownMask) != 0 || !blade.valid(true, 60) || !bow.valid(false, 24)
                || !staff.valid(false, 3) || !gun.valid(true, 20)
                || (!available && (activeMask != 0 || blade.count != 0 || bow.count != 0
                        || staff.count != 0 || gun.count != 0)))
            throw new IllegalArgumentException("Invalid technique journal");
    }

    public List<Entry> entries() {
        return List.of(blade, bow, staff, gun);
    }

    public static final StreamCodec<RegistryFriendlyByteBuf, TechniqueJournalPayload> CODEC = StreamCodec.of(
            (buf, p) -> {
                buf.writeByte(p.slot);
                buf.writeResourceLocation(p.dimension);
                buf.writeBoolean(p.available);
                buf.writeBoolean(p.gunAvailable);
                buf.writeByte(p.passedMask);
                buf.writeByte(p.activeMask);
                buf.writeVarInt(p.remainingTicks);
                buf.writeByte(p.knownMask);
                buf.writeByte(p.earnedMask);
                p.blade.write(buf);
                p.bow.write(buf);
                p.staff.write(buf);
                p.gun.write(buf);
            }, buf -> new TechniqueJournalPayload(buf.readUnsignedByte(), buf.readResourceLocation(),
                    buf.readBoolean(), buf.readBoolean(), buf.readUnsignedByte(), buf.readUnsignedByte(),
                    buf.readVarInt(), buf.readUnsignedByte(), buf.readUnsignedByte(),
                    Entry.read(buf), Entry.read(buf), Entry.read(buf), Entry.read(buf)));

    @Override public Type<TechniqueJournalPayload> type() { return TYPE; }
}
