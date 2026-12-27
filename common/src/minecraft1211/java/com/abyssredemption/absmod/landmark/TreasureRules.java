package com.abyssredemption.absmod.landmark;

import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Each bit is a single leaf, in pairs by volume. These indexes are part of the save format. */
public final class TreasureRules {
    public static final int VOLUMES = 3;
    public static final int LEAVES = VOLUMES * 2;
    public static final int ALL = (1 << LEAVES) - 1;
    public static final Book EMPTY = new Book(-1, 0, 0, 0, 0, 0);

    static final Set<String> FIELDS = Set.of("version", "selected", "riddles", "traces", "attuned",
            "cleared", "revision");

    private TreasureRules() {}

    /** Distinguish an absent journal from an unknown or damaged nonempty row. */
    static Book restore(Map<String, Integer> fields) {
        if (!FIELDS.equals(fields.keySet()) || fields.values().stream().anyMatch(Objects::isNull)
                || fields.get("version") != 1) return null;
        var row = new Book(fields.get("selected"), fields.get("riddles"), fields.get("traces"),
                fields.get("attuned"), fields.get("cleared"), fields.get("revision"));
        return row.valid() ? row : null;
    }

    static boolean sameDuel(Book summoned, Book current, boolean wonSolo, boolean samePlayer) {
        return samePlayer && wonSolo && summoned != null && summoned.equals(current) && summoned.valid()
                && leaf(summoned.selected()) && summoned.phase(summoned.selected()) == Phase.HUNT;
    }

    public enum Phase { RIDDLE, TRACE, ATTUNE, HUNT, DONE }

    public static boolean leaf(int index) { return index >= 0 && index < LEAVES; }
    private static int bit(int index) {
        if (!leaf(index)) throw new IllegalArgumentException("leaf");
        return 1 << index;
    }

    /** Read the inscription across a circular list of three minerals. Both end points wrap. */
    public static int turn(int origin, int direction) {
        if (origin < 0 || origin >= 3 || direction != -1 && direction != 1) {
            throw new IllegalArgumentException("inscription");
        }
        return Math.floorMod(origin + direction, 3);
    }

    public record Book(int selected, int riddles, int traces, int attuned, int cleared, int revision) {
        public boolean valid() {
            if (selected == -1) return equals(EMPTY);
            if (!leaf(selected)) return false;
            int visits = Integer.bitCount(riddles | bit(selected));
            int actions = Integer.bitCount(riddles) + Integer.bitCount(traces)
                    + Integer.bitCount(attuned) + Integer.bitCount(cleared);
            return revision >= visits + actions && (riddles & ~ALL) == 0 && (traces & ~riddles) == 0
                    && (attuned & ~traces) == 0 && (cleared & ~attuned) == 0;
        }

        public Phase phase(int index) {
            int bit = bit(index);
            if ((riddles & bit) == 0) return Phase.RIDDLE;
            if ((traces & bit) == 0) return Phase.TRACE;
            if ((attuned & bit) == 0) return Phase.ATTUNE;
            return (cleared & bit) == 0 ? Phase.HUNT : Phase.DONE;
        }

        public int leaves(int volume) {
            if (volume < 0 || volume >= VOLUMES) throw new IllegalArgumentException("volume");
            return Integer.bitCount(cleared & (3 << (volume * 2)));
        }

        public int volumes() {
            int count = 0;
            for (int i = 0; i < VOLUMES; i++) if (leaves(i) > 0) count++;
            return count;
        }

        public int count() { return Integer.bitCount(cleared); }
        public boolean mainEnding() { return volumes() == VOLUMES; }
        public boolean epilogue() { return cleared == ALL; }

        public Book select(int index) {
            if (!leaf(index) || selected == index || !valid() || phase(index) == Phase.DONE
                    || revision == Integer.MAX_VALUE) return this;
            return new Book(index, riddles, traces, attuned, cleared, revision + 1);
        }

        /** At most one transition, and only from a matching, unexpired view or fight. */
        Book advance(int index, Phase expected, Book shown) {
            if (!Objects.equals(this, shown) || !valid() || !leaf(index) || selected != index
                    || phase(index) != expected || revision == Integer.MAX_VALUE) return this;
            int bit = bit(index);
            return switch (expected) {
                case RIDDLE -> new Book(index, riddles | bit, traces, attuned, cleared, revision + 1);
                case TRACE -> new Book(index, riddles, traces | bit, attuned, cleared, revision + 1);
                case ATTUNE -> new Book(index, riddles, traces, attuned | bit, cleared, revision + 1);
                case HUNT -> new Book(index, riddles, traces, attuned, cleared | bit, revision + 1);
                case DONE -> this;
            };
        }
    }
}
