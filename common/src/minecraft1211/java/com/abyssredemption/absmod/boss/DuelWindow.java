package com.abyssredemption.absmod.boss;

import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.Set;

/** Per-encounter timing. Only server-confirmed transitions can advance a window. */
final class DuelWindow<W, P> {
    enum Step { IDLE, STARS, RETURN, MAGAZINE, LOADING, WAIT, FIRE, COMPLETE }

    private Step step = Step.IDLE;
    private final Set<P> shots = Collections.newSetFromMap(new IdentityHashMap<>());
    private W original;
    private int slot, reserve;
    private long opened, now;
    private int ticks = -1;

    int ticks() { return ticks; }
    Step step() { return step; }

    void cancel() {
        if (step != Step.COMPLETE) step = Step.IDLE;
        shots.clear();
        original = null;
    }

    boolean sample(long tick, W weapon, int selected) {
        if (step == Step.IDLE || step == Step.COMPLETE) return false;
        if (tick < now || original != weapon || slot != selected || step == Step.FIRE && tick - opened > 40) {
            cancel();
            return false;
        }
        now = tick;
        return true;
    }

    private void start(long tick, W weapon, int selected, Step next) {
        if (step == Step.COMPLETE) return;
        cancel();
        if (tick < 0 || weapon == null || selected < 0 || selected > 8) return;
        original = weapon;
        slot = selected;
        now = opened = tick;
        step = next;
    }

    void stars(long tick, W weapon, int selected) {
        start(tick, weapon, selected, Step.STARS);
    }

    void land(boolean outside) {
        if (step != Step.STARS) return;
        if (!outside) {
            cancel();
            return;
        }
        opened = now;
        step = Step.RETURN;
    }

    void bladeDamage(boolean primary, boolean resting) {
        if (step == Step.STARS) cancel();
        else if (step == Step.RETURN && primary && resting) complete();
    }

    void shield(long tick, W weapon, int selected, int ammo) {
        if (ammo > 0) start(tick, weapon, selected, Step.MAGAZINE);
    }

    void beginReload(int ammo) {
        if (step != Step.MAGAZINE || ammo < 1) {
            cancel();
            return;
        }
        step = Step.LOADING;
        reserve = ammo;
        opened = now;
    }

    void finishReload(int ammo, boolean tactical) {
        if (step != Step.LOADING || !tactical || ammo <= reserve || now <= opened) {
            cancel();
            return;
        }
        step = Step.WAIT;
    }

    void vulnerable() {
        if (step != Step.WAIT) {
            cancel();
            return;
        }
        step = Step.FIRE;
        opened = now;
    }

    void fire(P shot) {
        if (step == Step.FIRE && shot != null) shots.add(shot);
    }

    void gunDamage(P shot) {
        if (step == Step.FIRE && shots.remove(shot)) complete();
    }

    private void complete() {
        ticks = (int) (now - opened);
        step = Step.COMPLETE;
        cancel();
    }
}
