package com.abyssredemption.absmod.boss;

import java.util.Locale;

/** Five disjoint buckets of observed HP loss. Never infer attack counts from projectiles or damage callbacks. */
public record GuardianDamage(double blade, double bow, double staff, double gun, double other) {
    public enum Source { BLADE, BOW, STAFF, GUN, OTHER }
    private static final Source[] SOURCES = Source.values();

    public double amount(Source source) {
        return switch (source) {
            case BLADE -> blade;
            case BOW -> bow;
            case STAFF -> staff;
            case GUN -> gun;
            case OTHER -> other;
        };
    }

    public double total() {
        return blade + bow + staff + gun + other;
    }

    boolean complete(float health) {
        if (!Float.isFinite(health) || health <= 0) return false;
        for (var source : SOURCES) {
            double value = amount(source);
            if (!Double.isFinite(value) || value < 0 || value > health) return false;
        }
        // The operands are entity floats promoted to double before subtracting.
        return Math.abs(total() - health) <= Math.ulp((double) health) * 32;
    }

    /** Largest remainders, in tenths of a percent. Stable ties keep the visible total at 100.0%. */
    public int shareTenths(Source source) {
        double total = total();
        if (!Double.isFinite(total) || total <= 0) return 0;
        int[] tenths = new int[SOURCES.length];
        double[] remainders = new double[SOURCES.length];
        int left = 1000;
        for (int i = 0; i < SOURCES.length; i++) {
            double exact = amount(SOURCES[i]) * 1000 / total;
            tenths[i] = (int) exact;
            remainders[i] = exact - tenths[i];
            left -= tenths[i];
        }
        for (int seat = 0; seat < left && seat < SOURCES.length; seat++) {
            int largest = 0;
            for (int i = 1; i < SOURCES.length; i++) {
                if (remainders[i] > remainders[largest]) largest = i;
            }
            tenths[largest]++;
            remainders[largest] = -1;
        }
        return tenths[source.ordinal()];
    }

    public String points(Source source) {
        double value = amount(source);
        return value > 0 && value < .05 ? "<0.1" : String.format(Locale.ROOT, "%.1f", value);
    }

    public String share(Source source) {
        int value = shareTenths(source);
        return value / 10 + "." + value % 10 + "%";
    }

    /** Bounded encounter-local observation. Any missing, overlapping or discontinuous health sample fails closed. */
    static final class Track {
        private final double[] losses = new double[SOURCES.length];
        private final float initial;
        private float previous;
        private boolean open, invalid;
        private int hits;

        Track(float initial) {
            this.initial = previous = initial;
        }

        void begin(float before) {
            if (open || previous != before) invalid = true;
            open = true;
        }

        void end(float after, Source source) {
            if (!open || !Float.isFinite(after) || after < 0 || after > previous) invalid = true;
            open = false;
            if (invalid || previous == after) return;
            if (hits == Integer.MAX_VALUE) {
                invalid = true;
                return;
            }
            // Count only depletion of remaining health, including the final capped blow.
            losses[source.ordinal()] += (double) previous - after;
            previous = after;
            hits++;
        }

        GuardianDamage finish(int observedHits) {
            if (open || invalid || previous != 0 || hits == 0 || hits != observedHits) return null;
            var result = new GuardianDamage(losses[0], losses[1], losses[2], losses[3], losses[4]);
            return result.complete(initial) ? result : null;
        }
    }
}
