package com.abyssredemption.absmod.block;

import java.util.IdentityHashMap;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;

/** PROPOSED server-clock window. Neither a player name nor equality of two brushes grants a ticket. */
final class PollinationRules<P, T> {
    static final int TICKS = 60 * 20;
    static final int RANGE = 8;
    enum Step { COLLECT, POLLINATE, CANCEL, NEED_BUD, ALREADY, RIPE, TOO_FAR }

    record Pollen<T>(BlockPos source, T brush, int slot, long started) {
        boolean active(T held, int currentSlot, long now) {
            return brush == held && slot == currentSlot && now >= started && now - started <= TICKS;
        }
    }

    private final Map<P, Pollen<T>> pending = new IdentityHashMap<>();

    @Nullable Pollen<T> get(P owner) {
        return pending.get(owner);
    }

    void collect(P owner, T brush, int slot, long now, BlockPos source) {
        pending.put(owner, new Pollen<>(source.immutable(), brush, slot, now));
    }

    void clear(P owner) {
        pending.remove(owner);
    }

    void clear() {
        pending.clear();
    }

    void removeBranch(BlockPos pos) {
        pending.values().removeIf(entry -> entry.source().equals(pos));
    }

    void unload(int chunkX, int chunkZ) {
        pending.values().removeIf(entry -> entry.source().getX() >> 4 == chunkX && entry.source().getZ() >> 4 == chunkZ);
    }

    /** Preview only. The caller spends pollen and durability after the world accepts the new state. */
    static Step choose(@Nullable BlockPos source, BlockPos target, int age, boolean pollinated) {
        if (target.equals(source)) return Step.CANCEL;
        if (age == 3) return Step.RIPE;
        if (pollinated) return Step.ALREADY;
        if (source == null) return age == 0 ? Step.COLLECT : Step.NEED_BUD;
        return source.distSqr(target) <= RANGE * RANGE ? Step.POLLINATE : Step.TOO_FAR;
    }

    static boolean replaces(int age, boolean pollinated, int nextAge, boolean nextPollinated) {
        return nextAge < age || pollinated != nextPollinated;
    }
}
