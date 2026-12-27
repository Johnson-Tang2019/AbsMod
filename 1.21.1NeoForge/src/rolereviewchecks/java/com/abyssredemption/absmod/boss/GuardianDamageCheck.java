package com.abyssredemption.absmod.boss;

import com.abyssredemption.absmod.boss.GuardianDamage.Source;
import java.util.Locale;
import java.util.UUID;

/** Run with GuardianDamage and SoloAttempt on Java 21. No game, assets or services are required. */
public final class GuardianDamageCheck {
    private static final UUID OWNER = new UUID(1, 1);
    private static final UUID FRIEND = new UUID(1, 2);
    private static final int[] HEALTH = {96, 156, 228, 320, 420, 560, 720, 900, 1000};
    private static final Source[] TYPES = Source.values();

    private static void require(boolean result) {
        if (!result) throw new AssertionError();
    }

    private static void hit(GuardianDamage.Track track, float before, float after, Source type) {
        track.begin(before);
        track.end(after, type);
    }

    private static void verify(Source a, Source b, int health, int half) {
        var attempt = new SoloAttempt(OWNER);
        var track = new GuardianDamage.Track(health);
        float threshold = health / 2F;
        float left = (float) (threshold * (1 + half / 256.0));
        // First act, cap at half health. Do not count the blocked contact in the transition.
        if (left < health) {
            hit(track, health, left, a);
            attempt.strike(OWNER);
        }
        if (left > threshold) {
            hit(track, left, threshold, b);
            attempt.strike(OWNER);
        }
        hit(track, threshold, threshold, Source.OTHER);
        // Two bullet segments, both real, ending with an overkill clamped by the entity itself.
        hit(track, threshold, threshold - .25F, Source.GUN);
        hit(track, threshold - .25F, 0, Source.GUN);
        attempt.strike(OWNER);
        attempt.strike(OWNER);
        var result = attempt.finish(OWNER, 20);
        var damage = track.finish(result.hits());
        require(damage != null && damage.total() == health && result.hits() == (half == 0 || half == 256 ? 3 : 4));
        int sum = 0;
        for (var type : TYPES) {
            double expected = (type == a ? health - left : 0) + (type == b ? left - threshold : 0)
                    + (type == Source.GUN ? threshold : 0);
            require(damage.amount(type) == expected);
            int fraction = damage.shareTenths(type);
            require(Math.abs(fraction - expected * 1000 / health) < 1);
            if (expected == 0) require(fraction == 0);
            sum += fraction;
        }
        require(sum == 1000 && attempt.finish(OWNER, 20) == null);
    }

    public static void main(String[] args) {
        int cases = 0;
        for (int health : HEALTH) for (var a : TYPES) for (var b : TYPES) for (int half = 0; half <= 256; half++) {
            verify(a, b, health, half);
            cases++;
        }
        var discontinuity = new GuardianDamage.Track(96);
        hit(discontinuity, 96, 70, Source.BLADE);
        hit(discontinuity, 62, 0, Source.BOW);
        require(discontinuity.finish(2) == null);
        var nested = new GuardianDamage.Track(96);
        nested.begin(96);
        hit(nested, 96, 0, Source.STAFF);
        require(nested.finish(1) == null);
        nested.end(0, Source.GUN);
        require(nested.finish(2) == null);
        var partial = new GuardianDamage.Track(96);
        hit(partial, 96, 48, Source.STAFF);
        require(partial.finish(1) == null);
        var missing = new GuardianDamage.Track(96);
        hit(missing, 96, 0, Source.BOW);
        require(missing.finish(0) == null && missing.finish(2) == null);
        for (float invalid : new float[] {Float.NaN, Float.POSITIVE_INFINITY, -1, 97}) {
            var broken = new GuardianDamage.Track(96);
            hit(broken, 96, invalid, Source.OTHER);
            require(broken.finish(1) == null);
        }
        var shared = new SoloAttempt(OWNER);
        shared.strike(OWNER);
        shared.strike(FRIEND);
        shared.leave(FRIEND);
        require(shared.finish(OWNER, 40) == null);
        var withdrew = new SoloAttempt(OWNER);
        withdrew.strike(OWNER);
        withdrew.leave(OWNER);
        require(withdrew.finish(OWNER, 40) == null);
        var tie = new GuardianDamage(32, 32, 32, 0, 0);
        Locale old = Locale.getDefault();
        try {
            Locale.setDefault(Locale.GERMANY);
            require(tie.share(Source.BLADE).equals("33.4%") && tie.share(Source.BOW).equals("33.3%")
                    && tie.share(Source.STAFF).equals("33.3%") && tie.points(Source.STAFF).equals("32.0"));
        } finally {
            Locale.setDefault(old);
        }
        System.out.println("GUARDIAN_DAMAGE_OK combinations=" + cases + " guardians=" + HEALTH.length);
    }
}
