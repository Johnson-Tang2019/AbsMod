package com.abyssredemption.absmod.combat;

import java.util.function.Consumer;
import java.util.function.Predicate;

/** The lesson clock and geometry have no connection to a world, a player inventory or a damage source. */
final class PracticeCourse {
    enum Change { NONE, PROMPT, RETRY, COMPLETE, TIMEOUT }

    private static final String[] LESSONS = {"draw", "chain", "step"};
    private static final int IDLE_TIMEOUT = 20 * 90;
    // The current longest clip has six strike ticks and 72 recovery intervals at three samples per tick.
    private static final int RECOVERY = 30;

    private int index;
    private int cuts;
    private boolean rightStep;
    private boolean holding;
    private long settlingUntil;
    private long touched;

    PracticeCourse(long tick, Predicate<String> completed) {
        touched = tick;
        // A complete personal set starts a replay. Partial runs resume at the first missing criterion.
        for (int i = 0; i < LESSONS.length; i++) {
            if (!completed.test(LESSONS[i])) {
                index = i;
                break;
            }
        }
    }

    String lesson() { return LESSONS[index]; }
    int cuts() { return cuts; }
    boolean settling() { return settlingUntil != 0; }
    boolean wantsCut() { return holding && cuts < goal(); }
    int side() { return index == 2 ? (rightStep ? 1 : -1) : 0; }

    private int goal() { return index == 1 ? 5 : index == 2 && rightStep ? 2 : 1; }

    boolean press(long tick) {
        if (settling()) return false;
        holding = true;
        touched = tick;
        return true;
    }

    // The caller has already spent this player's normal cadence slot and checked an unobstructed miss.
    void cut(long tick) {
        if (!wantsCut()) return;
        cuts++;
        touched = tick;
    }

    Change release(long tick, boolean interrupted) {
        if (!holding) return Change.NONE;
        if (interrupted || cuts < goal()) return retry(tick);
        holding = false;
        settlingUntil = tick + RECOVERY;
        touched = tick;
        return Change.PROMPT;
    }

    Change retry(long tick) {
        holding = false;
        cuts = rightStep ? 1 : 0;
        touched = tick;
        return Change.RETRY;
    }

    Change advance(long tick, boolean active, Consumer<String> record) {
        if (tick - touched > IDLE_TIMEOUT) return Change.TIMEOUT;
        if (holding && !active) return retry(tick);
        if (!settling() || tick < settlingUntil) return Change.NONE;
        settlingUntil = 0;
        if (index == 2 && !rightStep) {
            rightStep = true;
        } else {
            record.accept(lesson());
            if (index == LESSONS.length - 1) return Change.COMPLETE;
            index++;
            cuts = 0;
        }
        return Change.PROMPT;
    }

    String prompt() {
        if (settling()) return "settle";
        if (cuts == goal()) return "release";
        return side() == 0 ? lesson() : side() > 0 ? "right" : "left";
    }

    String stanceError(boolean grounded, double height, double along, double lateral, double horizontalSquared) {
        if (!grounded || Math.abs(height) > .55 || along < 1.3 || horizontalSquared > 2.8 * 2.8)
            return "distance";
        if (side() == 0) return Math.abs(lateral) > .65 ? "center" : null;
        double displacement = lateral * side();
        return displacement < .75 || displacement > 1.60 ? (side() < 0 ? "left" : "right") : null;
    }

    static boolean inSight(double squaredDistance, double forward, double reach) {
        return forward > 0 && squaredDistance <= reach * reach
                && squaredDistance - forward * forward <= .42 * .42;
    }
}
