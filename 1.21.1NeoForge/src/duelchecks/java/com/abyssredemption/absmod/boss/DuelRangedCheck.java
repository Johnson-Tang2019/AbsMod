package com.abyssredemption.absmod.boss;

import com.abyssredemption.absmod.boss.DuelRanged.Window;
import java.util.List;
import java.util.UUID;
import net.minecraft.world.phys.Vec3;

import static com.abyssredemption.absmod.boss.GuardianTechnique.PULSE;
import static com.abyssredemption.absmod.boss.GuardianTechnique.WHEEL;
import static com.abyssredemption.absmod.boss.GuardianTechnique.WINGS;

/** Uses the server's actual warning shapes, with inert identities for items and arrows. */
public final class DuelRangedCheck {
    private record Token(int value) {}
    private static final Token HELD = new Token(1);
    private static final Token SHOT = new Token(2);
    private static final UUID ID = new UUID(7, 31);
    private static final Vec3 CENTER = new Vec3(0, 70, 0);
    private static final Vec3 EDGE = CENTER.add(3.25, 0, 0);
    private static final Vec3 OUTSIDE = CENTER.add(Math.nextUp(3.25), 0, 0);
    private static final Vec3 FORWARD = new Vec3(0, 0, 1);
    private static final Vec3 GAP = CENTER.add(0, 0, 2);
    private static final Vec3 WING = CENTER.add(2, 0, 2);
    private static final int START = 100;
    private static final int PULSE_END = START + 35;
    private static final int WINGS_END = START + 34;
    private static final int SLOT = 4;

    private static void check(boolean condition, String label) {
        if (!condition) throw new AssertionError(label);
    }

    private static Window<Token, Token> pulse() {
        return new Window<>(PULSE, List.of(new GuardianZone.Circle(CENTER, 0, 3.25)), START, 35, HELD, SLOT);
    }

    private static List<GuardianZone> wings(Vec3 axis) {
        var start = CENTER.subtract(axis.scale(2));
        var offset = new Vec3(-axis.z, 0, axis.x).scale(4.1);
        return List.of(new GuardianZone.Lane(CENTER, start.add(offset), axis, 5, 2.9),
                new GuardianZone.Lane(CENTER, start.subtract(offset), axis, 5, 2.9));
    }

    private static Window<Token, Token> crane() {
        return new Window<>(WINGS, wings(FORWARD), START, 34, HELD, SLOT);
    }

    private static void observe(Window<Token, Token> trial, long time, Vec3 feet, UUID id) {
        check(trial.observe(time, feet, HELD, SLOT, id), "lost active window at " + time);
    }

    private static Window<Token, Token> land() {
        var trial = pulse();
        observe(trial, START, EDGE, null);
        check("hare_exit".equals(trial.cue()), "pulse includes edge");
        observe(trial, PULSE_END, OUTSIDE, null);
        check(trial.impact(OUTSIDE) == -1 && trial.armed(), "arm at landing only");
        check("hare_fire".equals(trial.cue()), "draw cue");
        return trial;
    }

    private static int arrowTimes() {
        int pairs = 0;
        for (int release = 0; release <= 40; release++) {
            for (int hit = release; hit <= 40; hit++) {
                var trial = land();
                observe(trial, PULSE_END + release, OUTSIDE, ID);
                trial.fire(HELD, SHOT);
                observe(trial, PULSE_END + hit, OUTSIDE, ID);
                check(trial.hit(SHOT) == hit && trial.hit(SHOT) == -1, "release and hit");
                pairs++;
            }
            var late = land();
            observe(late, PULSE_END + release, OUTSIDE, ID);
            late.fire(HELD, SHOT);
            check(!late.observe(PULSE_END + 41, OUTSIDE, HELD, SLOT, ID), "late hit");
        }
        check(!land().observe(PULSE_END + 41, OUTSIDE, HELD, SLOT, ID), "late release");
        return pairs;
    }

    private static void arrows() {
        var distant = pulse();
        observe(distant, START, OUTSIDE, ID);
        check(distant.cue() == null, "no warning before entering");
        observe(distant, PULSE_END, OUTSIDE, ID);
        check(distant.impact(OUTSIDE) == -1 && !distant.armed(), "always outside");
        var still = pulse();
        observe(still, START, CENTER, ID);
        observe(still, START + 1, OUTSIDE, ID);
        observe(still, PULSE_END, EDGE, ID);
        check(still.impact(EDGE) == -1 && !still.armed(), "back inside at impact");

        var trial = pulse();
        observe(trial, START, OUTSIDE, null);
        observe(trial, START + 2, EDGE, null);
        observe(trial, PULSE_END, OUTSIDE, ID);
        trial.fire(HELD, SHOT);
        trial.impact(OUTSIDE);
        check(trial.hit(SHOT) == -1, "launched before impact in same tick");
        trial.fire(new Token(1), SHOT);
        check(trial.hit(SHOT) == -1, "different bow of identical value");
        trial.fire(HELD, SHOT);
        check(trial.hit(new Token(2)) == -1, "different arrow of identical value");
        observe(trial, PULSE_END + 40, OUTSIDE, ID);
        check(trial.hit(SHOT) == 40, "inclusive final tick");
        var unidentified = land();
        unidentified.fire(HELD, SHOT);
        check(unidentified.hit(SHOT) == -1, "missing launch identity");
    }

    private static void interruptions() {
        for (var trial : List.of(pulse(), crane(), land())) {
            int now = trial.armed() ? PULSE_END : START;
            observe(trial, now, WING, ID);
            check(!trial.observe(now, WING, new Token(1), SLOT, ID), "replaced original");
            check(!trial.observe(now, WING, HELD, SLOT + 1, ID), "same object in another slot");
            check(!trial.observe(now, WING, HELD, SLOT, new UUID(7, 32)), "identity changed");
            check(!trial.observe(now, WING, HELD, SLOT, null), "identity lost");
            check(!trial.observe(now - 1, WING, HELD, SLOT, ID), "clock reversed");
            check(!trial.observe(now, new Vec3(Double.NaN, 70, 0), HELD, SLOT, ID), "non-finite");
        }
        var early = pulse();
        observe(early, START, EDGE, ID);
        observe(early, PULSE_END - 1, OUTSIDE, ID);
        check(early.impact(OUTSIDE) == -1 && !early.armed(), "early impact");
        check(!pulse().observe(PULSE_END + 1, OUTSIDE, HELD, SLOT, ID), "missed landing");
        var wheel = new Window<Token, Token>(WHEEL, wings(FORWARD), START, 30, HELD, SLOT);
        check(!wheel.observe(START, WING, HELD, SLOT, null), "rotated follow-up");
        var wrong = new Window<Token, Token>(PULSE, wings(FORWARD), START, 31, HELD, SLOT);
        check(!wrong.observe(START, WING, HELD, SLOT, null), "wrong footprint");
    }

    private static int cast(Vec3 from, Vec3 target, Vec3 end) {
        var trial = crane();
        observe(trial, START, from, null);
        observe(trial, START + 3, target, null);
        trial.cast(HELD, target);
        observe(trial, WINGS_END, end, null);
        return trial.impact(end);
    }

    private static void laneEdges() {
        check(cast(GAP, GAP, GAP) == -1, "never stepped on the colored wing");
        check(cast(CENTER.add(4, 0, -2), GAP, GAP) == 3, "start edge of wing");
        check(cast(CENTER.add(4, 0, -2.01), GAP, GAP) == -1, "behind the wing");
        check(cast(CENTER.add(4, 0, 3.01), GAP, GAP) == -1, "beyond wing");
        check(cast(CENTER.add(7.01, 0, 1), GAP, GAP) == -1, "beside wing");
        check(cast(WING, CENTER, GAP) == -1, "zero forward distance");
        check(cast(WING, CENTER.add(0, 0, -1), GAP) == -1, "behind the guardian");
        check(cast(WING, CENTER.add(0, 0, 3), GAP) == 3, "front edge");
        check(cast(WING, GAP, CENTER.add(0, 0, Math.nextUp(3.0))) == -1, "too far at impact");
        for (int side : new int[] {-1, 1}) {
            var boundary = GAP.add(side * 1.2, 0, 0);
            var inside = GAP.add(side * 1.19, 0, 0);
            check(cast(WING, boundary, GAP) == -1, "boundary is not in the gap");
            check(cast(WING, inside, inside) == 3, "near wing edge");
            check(cast(WING, GAP, boundary) == -1, "lost gap at impact");
        }
    }

    private static int rotated() {
        int cases = 0;
        for (int degree = 0; degree < 360; degree++) {
            double radians = Math.toRadians(degree);
            var axis = new Vec3(Math.sin(radians), 0, Math.cos(radians));
            var side = new Vec3(-axis.z, 0, axis.x);
            var center = CENTER.add(axis.scale(2));
            for (int sign : new int[] {-1, 1}) {
                var trial = new Window<Token, Token>(WINGS, wings(axis), START, 30, HELD, SLOT);
                observe(trial, START, center, null);
                check("wing_enter".equals(trial.cue()), "enter cue");
                observe(trial, START + 1, center.add(side.scale(sign * 2)), null);
                check("wing_aim".equals(trial.cue()), "aim cue");
                observe(trial, START + 5, center, null);
                trial.cast(new Token(1), center);
                check("wing_aim".equals(trial.cue()), "different staff");
                trial.cast(HELD, center);
                check("wing_hold".equals(trial.cue()), "hold cue");
                observe(trial, START + 29, center, null);
                trial.cast(HELD, center);
                observe(trial, START + 30, center, null);
                check(trial.impact(center) == 5, "first qualifying cast");
                cases++;
            }
        }
        return cases;
    }

    /** A world can be older than an int timer. Include both pre- and post-awakening durations. */
    private static int clocks() {
        int checks = 0;
        for (long start : new long[] {0, Integer.MAX_VALUE - 15L, 1L << 43, Long.MAX_VALUE - 75L}) {
            for (int duration : new int[] {31, 35}) {
                long landed = start + duration;
                var circle = new GuardianZone.Circle(CENTER, 0, 3.25);
                var first = new Window<Token, Token>(PULSE, List.of(circle), start, duration, HELD, SLOT);
                var second = new Window<Token, Token>(PULSE, List.of(circle), start, duration, HELD, SLOT);
                var otherArrow = new Token(2);
                for (var trial : List.of(first, second)) {
                    observe(trial, start, EDGE, null);
                    observe(trial, landed, OUTSIDE, null);
                    check(trial.impact(OUTSIDE) == -1 && trial.armed(), "pulse clock");
                    observe(trial, landed + 37, OUTSIDE, ID);
                }
                first.fire(HELD, SHOT);
                second.fire(HELD, otherArrow);
                check(first.hit(otherArrow) == -1 && second.hit(SHOT) == -1, "arrows crossed windows");
                check(second.hit(otherArrow) == 37, "other window lost its release");
                observe(first, landed + 40, OUTSIDE, ID);
                check(first.hit(SHOT) == 40, "old-world arrow clock");
                check(!first.observe(landed + 41, OUTSIDE, HELD, SLOT, ID), "late or wrapped arrow clock");
                checks++;
            }
            for (int duration : new int[] {30, 34}) {
                for (int offset = 0; offset <= duration; offset++) {
                    var trial = new Window<Token, Token>(WINGS, wings(FORWARD), start, duration, HELD, SLOT);
                    observe(trial, start, GAP, null);
                    trial.cast(HELD, GAP);
                    check("wing_enter".equals(trial.cue()), "cast before stepping into a wing");
                    observe(trial, start, WING, null);
                    observe(trial, start + offset, GAP, null);
                    trial.cast(HELD, GAP);
                    observe(trial, start + duration, GAP, null);
                    trial.cast(HELD, GAP);
                    check(trial.impact(GAP) == offset, "old-world first cast " + offset);
                    checks++;
                }
            }
        }
        return checks;
    }

    public static void main(String[] args) {
        arrows();
        interruptions();
        laneEdges();
        System.out.println("DUEL_RANGED_OK releaseHitPairs=" + arrowTimes() + " wingRotations=" + rotated()
                + " clockCases=" + clocks());
    }
}
