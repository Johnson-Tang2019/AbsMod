package com.abyssredemption.absmod.combat;

/** Existing server durations shared by the strike, its pose and the owner's display. */
public final class BladeTiming {
    public static final int WINDUP_TICKS = 12;
    public static final int COOLDOWN_TICKS = 160;
    public static final int COOLDOWN_SECONDS = (COOLDOWN_TICKS + 19) / 20;

    private BladeTiming() {}
}
