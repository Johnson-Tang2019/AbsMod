package com.abyssredemption.absmod.combat;

import java.util.HashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Virtualize only a known full-draw or staff hit that overlaps another player's hit.
 * The first shot still opens the ordinary window. A second shooter cannot extend it,
 * erase the first shot's history or stack full damage by rapidly swapping weapons.
 */
public final class BossHitWindows {
    private final Map<UUID, Window> shooters = new HashMap<>();
    private Window shared;

    public Window select(UUID shooter, int age, int remaining, float lastHurt) {
        boolean busy = remaining > 10;
        if (busy && (shared == null || shared.remaining(age) != remaining || shared.lastHurt != lastHurt)) {
            // Vanilla, another mod, or the boss itself controls this window.
            return null;
        }
        shooters.values().removeIf(entry -> entry.remaining(age) <= 10);
        Window own = shooters.computeIfAbsent(shooter, ignored -> new Window(age));
        own.local = own != shared && (busy || own.remaining(age) > 10);
        return own;
    }

    /** Called on a real write to the shared damage history, including vanilla hits. */
    public void wroteShared(Window owner) {
        shared = owner;
    }

    public static final class Window {
        private int until;
        private boolean local;
        private float lastHurt;

        private Window(int age) {
            until = age;
        }

        public boolean local() { return local; }
        public int remaining(int age) { return Math.max(0, until - age); }
        public float lastHurt() { return lastHurt; }
        public void damage(float amount) { lastHurt = amount; }
        public void cooldown(int age, int duration) { until = age + duration; }
    }
}
