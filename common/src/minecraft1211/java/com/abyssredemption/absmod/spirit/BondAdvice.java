package com.abyssredemption.absmod.spirit;

/**
 * A short-lived resonance preview. Each field fits a signed menu data slot.
 * No soul ID, target IDs, inventory data or advice are stored on an item.
 */
public record BondAdvice(int flags, int followTicks, int combatHits, int secondsLeft) {
    public enum Step { HIDDEN, MANIFEST, UNKNOWN, TALK, GIFT, BATH, WALK, HUNT, PREPARE, REST }

    static final BondAdvice NONE = new BondAdvice(0, 0, 0, 0);
    static final BondAdvice FIRST = new BondAdvice(-1, 0, 0, 0);
    static final BondAdvice UNKNOWN = new BondAdvice(-2, 0, 0, 0);
    private static final int DAILY = 1, TALK = 2, GIFT = 4, BATH = 8, COD = 16, PEACEFUL = 32;
    private static final int LATE_WALK = 64, LATE_BATH = 128, LOCKED = 256, REWOUND = 512;
    private static final int DAY = 24000, WALK = 6000, HITS = 10, BATH_TICKS = 100;

    /** The caller supplies the route's actual next-stage requirement, or zero at maximum stage. */
    static boolean needed(boolean complete, boolean trialBlocked, int tenths, int required) {
        return !complete && !trialBlocked && tenths >= 0 && tenths < required * 10;
    }

    /** Use only an owner-checked dailyStatus entry, after its calendar and rollback policy. */
    static BondAdvice daily(long now, long recordedDay, boolean cycle, boolean peaceful, boolean cod,
            boolean talked, boolean gifted, boolean bathed, int follow, int walking, int combat, int hits) {
        int flags = DAILY | (talked ? TALK : 0) | (gifted ? GIFT : 0) | (bathed ? BATH : 0)
                | (peaceful ? PEACEFUL : 0) | (cod ? COD : 0);
        if (!cycle) flags |= LOCKED;
        if (recordedDay > now / DAY) flags |= REWOUND;

        int seconds = 0;
        if ((flags & (LOCKED | REWOUND)) == 0) {
            int ticks = DAY - Math.floorMod(now, DAY);
            seconds = (ticks + 19) / 20;
            // A sword must manifest again. The first ten-tick sample only establishes the owner's position.
            if (ticks < WALK - walking + 10) flags |= LATE_WALK;
            if (ticks < BATH_TICKS) flags |= LATE_BATH;
        }
        return new BondAdvice(flags, follow * WALK + walking, combat * HITS + hits, seconds);
    }

    private boolean has(int mask) { return flags > 0 && (flags & mask) != 0; }
    public boolean available() { return flags > 0; }
    public boolean talked() { return has(TALK); }
    public boolean gifted() { return has(GIFT); }
    public boolean bathed() { return has(BATH); }
    public boolean locked() { return has(LOCKED); }
    public boolean rewound() { return has(REWOUND); }
    public int follow() { return followTicks / WALK; }
    public int combat() { return combatHits / HITS; }
    public int walkingSeconds() { return (WALK - followTicks % WALK + 19) / 20; }
    public int uniqueTargets() { return HITS - combatHits % HITS; }
    public boolean shortWalk() { return has(LATE_WALK) && follow() < BladeAffection.DAILY_FOLLOW_LIMIT; }
    public boolean shortBath() { return has(LATE_BATH) && !bathed(); }

    public Step step() {
        if (flags == 0) return Step.HIDDEN;
        if (flags == FIRST.flags) return Step.MANIFEST;
        if (!available()) return Step.UNKNOWN;
        if (!talked()) return Step.TALK;
        if (!gifted() && has(COD)) return Step.GIFT;
        if (!bathed() && !has(LATE_BATH)) return Step.BATH;
        if (!gifted()) return Step.GIFT;
        if (follow() < BladeAffection.DAILY_FOLLOW_LIMIT && !shortWalk()) return Step.WALK;
        if (!has(PEACEFUL) && combat() < BladeAffection.DAILY_COMBAT_LIMIT) return Step.HUNT;
        return shortWalk() || !bathed() ? Step.PREPARE : Step.REST;
    }
}
