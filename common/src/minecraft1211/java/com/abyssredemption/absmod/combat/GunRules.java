package com.abyssredemption.absmod.combat;

import java.util.UUID;

/** PROPOSED timings in server ticks. No references to TaCZ, the game, or a particular player. */
final class GunRules {
    static final int TEMPO_MIN = 8, TEMPO_MAX = 24, SWITCH_WINDOW = 40, LOOP_WINDOW = 80;
    static final int START_WINDOW = 100, FOLLOW_WINDOW = 60, LOW_AMMO = 3;
    static final int FLIGHT_LIMIT = 40, RELOAD_LIMIT = 200;
    static final int TEMPO = 1, SWITCH = 2, LOOP = 4, RELOAD = 8, FOLLOW = 16, RESERVE = 32;

    private GunRules() {}

    private static boolean within(long start, long now, int limit) {
        return start >= 0 && now >= start && now - start <= limit;
    }

    private static int remaining(long start, long now, int limit) {
        return within(start, now, limit) ? limit - (int) (now - start) : 0;
    }

    /** One credential for one shot tick. A piercing or split round can never be spent twice. */
    static final class Bullet {
        private final Object magazine;
        private final long fired;
        private final long index;
        private boolean spent;

        private Bullet(Object magazine, long fired, long index) {
            this.magazine = magazine;
            this.fired = fired;
            this.index = index;
        }
    }

    private record Hit(UUID target, long index, long fired, long at) {}

    static final class Run {
        private Object magazine = new Object();
        private Bullet latest;
        private Hit previous, last;
        private long start = -1, finished = -1;
        private int reserve;
        private boolean witnessed;

        Bullet shoot(long now) {
            if (now < 0 || latest != null && now < latest.fired) return null;
            if (latest != null && now == latest.fired) return latest;
            // A new shot before a genuine completion cancels the pending reload proof.
            start = -1;
            latest = new Bullet(magazine, now, latest == null ? 1 : latest.index + 1);
            return latest;
        }

        int hit(Bullet bullet, UUID target, long now) {
            if (bullet == null || bullet.spent || bullet.magazine != magazine) return 0;
            bullet.spent = true;
            if (target == null || !within(bullet.fired, now, FLIGHT_LIMIT)
                    || last != null && (now <= last.at || bullet.index <= last.index)) return 0;

            int score = 0;
            if (last != null && target.equals(last.target)) {
                if (last.index + 1 == bullet.index && within(last.fired, bullet.fired, TEMPO_MAX)
                        && bullet.fired - last.fired >= TEMPO_MIN) score |= TEMPO;
            } else if (last != null) {
                if (within(last.at, now, SWITCH_WINDOW)) score |= SWITCH;
                if (previous != null && target.equals(previous.target)
                        && within(previous.at, now, LOOP_WINDOW)) score |= LOOP;
            }
            if (bullet.fired > finished && within(finished, now, FOLLOW_WINDOW)) {
                score |= FOLLOW;
                finished = -1;
            }
            previous = last;
            last = new Hit(target, bullet.index, bullet.fired, now);
            return score;
        }

        /** Revoke the old magazine before the new one can award anything, even on an empty reload. */
        void begin(long now, int ammo) {
            start = ammo > 0 && last != null && within(last.at, now, START_WINDOW) ? now : -1;
            reserve = ammo;
            witnessed = false;
            finished = -1;
            magazine = new Object();
            latest = null;
            previous = last = null;
        }

        void observe(long now, boolean tactical) {
            if (start < 0) return;
            if (!within(start, now, RELOAD_LIMIT)) start = -1;
            else if (tactical) witnessed = true;
            else if (witnessed || now > start) start = -1;
        }

        int finish(long now, int ammo) {
            boolean valid = witnessed && now > start && within(start, now, RELOAD_LIMIT)
                    && reserve > 0 && ammo > reserve;
            start = -1;
            witnessed = false;
            if (!valid) return 0;
            finished = now;
            return RELOAD | (reserve <= LOW_AMMO ? RESERVE : 0);
        }

        boolean pending(long now) { return within(start, now, RELOAD_LIMIT); }
        int switchTicks(long now) { return last == null ? 0 : remaining(last.at, now, SWITCH_WINDOW); }
        int loopTicks(long now) {
            return previous == null || previous.target.equals(last.target)
                    ? 0 : remaining(previous.at, now, LOOP_WINDOW);
        }
        int startTicks(long now) { return last == null ? 0 : remaining(last.at, now, START_WINDOW); }
        int followTicks(long now) { return remaining(finished, now, FOLLOW_WINDOW); }
    }
}
