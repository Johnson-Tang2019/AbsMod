package test.local.absfield;

import java.util.Arrays;

/** Expected states are fixture observations. Only the three copied-save paths run without a seeded record. */
enum EchoCase {
    ABSENT(0, 0, "incomplete"),
    CORRUPT(0, 0, "invalid"),
    SATURATED(7, Integer.MAX_VALUE, "stale"),
    PARTIAL(3, 0, "incomplete"),
    ADVENTURE(7, 0, "unavailable"),
    NAMED_INGOT(7, 0, "hands"),
    MISSING(7, 0, "materials"),
    RENAMED_AMETHYST(7, 0, "materials"),
    MODIFIED_AMETHYST(7, 0, "materials"),
    NO_SPACE(7, 0, "full"),
    NAMED_ECHO(7, 0, "full"),
    STACK_LIMIT(7, 0, "full"),
    CANCEL(7, 0, "success"),
    BOOK_REPLACED(7, 0, "success"),
    GOLD_REPLACED(7, 0, "success"),
    SLOT_MOVED(7, 0, "success"),
    AMETHYST_REMOVED(7, 0, "success"),
    BAG_FILLED(7, 0, "success"),
    NEW_ROUND(7, 0, "success"),
    MERGE(7, 0, "success"),
    SECOND(7, 1, "success"),
    SPENT(0, 2, "incomplete"),
    LEGACY(0, 0, "incomplete"),
    RELAY(7, 0, "success"),
    REOPEN(0, 1, "incomplete");

    final int mask;
    final int rounds;
    final String status;

    EchoCase(int mask, int rounds, String status) {
        this.mask = mask;
        this.rounds = rounds;
        this.status = status;
    }

    static EchoCase[] suite(String mode) {
        return mode.equals("boundary") ? Arrays.copyOf(values(), LEGACY.ordinal()) : new EchoCase[]{valueOf(mode)};
    }

    boolean seeded() {
        return ordinal() < LEGACY.ordinal();
    }

    boolean pay() {
        return this == MERGE || this == SECOND || this == RELAY;
    }

    boolean changeHands() {
        return this == SLOT_MOVED || this == GOLD_REPLACED || this == BOOK_REPLACED;
    }

    boolean changeTerms() {
        return this == AMETHYST_REMOVED || this == BAG_FILLED || this == NEW_ROUND;
    }

    String status(boolean changed) {
        if (changed && this == AMETHYST_REMOVED) return "materials";
        if (changed && this == BAG_FILLED) return "full";
        return status;
    }

    int rounds(boolean changed) {
        return changed && this == NEW_ROUND ? 1 : rounds;
    }

    int[] tour() {
        if (this == CANCEL) {
            return new int[]{0, 0, 1, 0, 2, 0, 3, 0, 4, 0, 5, 0,
                    1, 2, 1, 3, 1, 4, 1, 5, 1, 2, 3, 2, 4, 2, 5, 2,
                    3, 4, 3, 5, 3, 4, 5, 4, 0, 5, 0};
        }
        if (!seeded() || this == MERGE || this == SPENT) return new int[]{0, 0, 1, 2, 3, 4, 0, 5};
        return new int[]{0, 5};
    }
}
