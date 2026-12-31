package com.abyssredemption.absmod.garden;

import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;

/** Temporary fishing opportunities, never a container for actual fish. */
final class SpringCreel {
    static final int WINDOW = 5 * 60 * 20;
    static final int WARMUP = 3 * 20;
    static final int DEADLINE = 15 * 20;

    enum Heat { WARMING, READY, EXPIRED }

    static Heat heat(long start, long now) {
        if (now < start || now - start >= DEADLINE) return Heat.EXPIRED;
        return now - start < WARMUP ? Heat.WARMING : Heat.READY;
    }

    private record Catch(Item fish, BlockPos spring, long time) {
        boolean valid(long now) {
            return now >= time && now - time < WINDOW;
        }
    }

    @Nullable private Catch first;
    @Nullable private Catch cod;
    @Nullable private Catch salmon;

    /** A duplicate never prolongs the pair window. A move starts a new pair at the new spring. */
    boolean recordFish(Item fish, BlockPos spring, long now) {
        if (!eligible(fish)) return false;
        var next = new Catch(fish, spring.immutable(), now);
        if (fish == Items.COD) cod = next;
        if (fish == Items.SALMON) salmon = next;
        if (first == null || !first.valid(now) || !first.spring().equals(spring)) {
            first = next;
        } else if (first.fish() != fish) {
            first = null;
            return true;
        }
        return false;
    }

    static boolean eligible(Item fish) {
        return fish == Items.COD || fish == Items.SALMON || fish == Items.TROPICAL_FISH || fish == Items.PUFFERFISH;
    }

    @Nullable
    private Catch recent(Item fish) {
        return fish == Items.COD ? cod : fish == Items.SALMON ? salmon : null;
    }

    boolean canCook(Item fish, BlockPos spring, long now) {
        var catchInfo = recent(fish);
        return catchInfo != null && catchInfo.valid(now) && spring.equals(catchInfo.spring());
    }

    boolean canStart(Item fish, BlockPos spring, long now) {
        var chance = recent(fish);
        return chance != null && chance.valid(now) && spring.equals(chance.spring())
                && now - chance.time() < WINDOW - WARMUP;
    }

    boolean spend(Item fish, long now) {
        var catchInfo = recent(fish);
        if (catchInfo == null || !catchInfo.valid(now)) return false;
        if (fish == Items.COD) cod = null;
        else salmon = null;
        return true;
    }

    int seconds(Item fish, long now) {
        var catchInfo = recent(fish);
        return catchInfo != null && catchInfo.valid(now) ? remaining(catchInfo, now) : 0;
    }

    int pairSeconds(long now) {
        return first != null && first.valid(now) ? remaining(first, now) : 0;
    }

    private static int remaining(Catch fish, long now) {
        return (int) (WINDOW - (now - fish.time()) + 19) / 20;
    }

    boolean empty(long now) {
        return pairSeconds(now) == 0 && seconds(Items.COD, now) == 0 && seconds(Items.SALMON, now) == 0;
    }
}
