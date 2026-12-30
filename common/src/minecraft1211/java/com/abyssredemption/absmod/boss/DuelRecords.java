package com.abyssredemption.absmod.boss;

import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/** Personal guardian techniques. The solo encounter owns eligibility and supplies the final time. */
public final class DuelRecords {
    private static final String ROOT = "absmod:duel_techniques";
    private static final int SCHEMA = 1;
    // Bound saved times by the full encounter, independent of each technique's current timing window.
    private static final int MAX_TICKS = 5 * 60 * 20;
    private static final Set<String> TECHNIQUES = Set.of("hart_return", "fox_reload", "hare_draw", "wing_cast");
    private static final Summary EMPTY = new Summary(0, 0, 0);

    private DuelRecords() {}

    /** Durations are ticks. A win can take zero ticks, so only wins distinguishes an empty record. */
    public record Summary(int wins, int best, int last) {
        private Summary append(int ticks) {
            int next = wins == Integer.MAX_VALUE ? wins : wins + 1;
            return new Summary(next, wins == 0 ? ticks : Math.min(best, ticks), ticks);
        }
    }

    /** Query on the server thread before displaying an empty result. A missing record is readable. */
    public static boolean readable(ServerPlayer player, String technique) {
        return read(player.getPersistentData(), technique) != null;
    }

    /** A detached view. Missing and unreadable entries never create a player record or grant credit. */
    public static Summary snapshot(ServerPlayer player, String technique) {
        var summary = read(player.getPersistentData(), technique);
        return summary == null ? EMPTY : summary;
    }

    /** Only the authoritative, single-use solo settlement calls this on the server thread. */
    @Nullable
    static Summary record(ServerPlayer player, String technique, int ticks) {
        return save(player.getPersistentData(), technique, ticks);
    }

    /** Missing means first use. Malformed, unsupported and future data must remain distinguishable. */
    @Nullable
    static Summary read(CompoundTag root, String technique) {
        if (technique == null || !TECHNIQUES.contains(technique)) return null;
        var saved = root.get(Player.PERSISTED_NBT_TAG);
        if (saved == null) return EMPTY;
        if (!(saved instanceof CompoundTag data)) return null;
        var value = data.get(ROOT);
        if (value == null) return EMPTY;
        if (!(value instanceof CompoundTag table) || !(table.get("schema") instanceof IntTag schema)
                || schema.getAsInt() != SCHEMA) return null;

        var entry = table.get(technique);
        if (entry == null) return EMPTY;
        if (!(entry instanceof CompoundTag row) || !(row.get("wins") instanceof IntTag count)
                || !(row.get("best") instanceof IntTag fastest) || !(row.get("last") instanceof IntTag recent))
            return null;
        int wins = count.getAsInt(), best = fastest.getAsInt(), last = recent.getAsInt();
        if (wins < 1 || best < 0 || last < best || last > MAX_TICKS || (wins == 1 && best != last)) return null;
        return new Summary(wins, best, last);
    }

    /** Validate the entire target path before touching it. Unknown siblings and extension fields stay intact. */
    @Nullable
    static Summary save(CompoundTag root, String technique, int ticks) {
        if (ticks < 0 || ticks > MAX_TICKS) return null;
        var before = read(root, technique);
        if (before == null) return null;

        var after = before.append(ticks);
        var data = root.getCompound(Player.PERSISTED_NBT_TAG);
        var table = data.getCompound(ROOT);
        var row = table.getCompound(technique);
        row.putInt("wins", after.wins());
        row.putInt("best", after.best());
        row.putInt("last", after.last());
        table.putInt("schema", SCHEMA);
        table.put(technique, row);
        data.put(ROOT, table);
        root.put(Player.PERSISTED_NBT_TAG, data);
        return after;
    }
}
