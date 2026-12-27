package com.abyssredemption.absmod.client.animation;

import com.abyssredemption.absmod.client.animation.BladeChoreography.Cue;
import com.abyssredemption.absmod.client.animation.BladeMotionPreset.Pose;
import com.abyssredemption.absmod.client.animation.WristTrack.Point;
import com.abyssredemption.absmod.item.BladeStage;
import com.abyssredemption.absmod.item.DarkBladeStage;
import com.abyssredemption.absmod.item.MeowBladeStage;
import com.abyssredemption.absmod.network.BladeSwingStyle;
import com.mojang.blaze3d.vertex.PoseStack;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Locale;
import java.util.Objects;
import net.minecraft.world.entity.HumanoidArm;
import org.joml.Matrix4f;
import org.joml.Vector3f;

/** CPU projection of the shipped attack samples. No world, game loop, player or synthetic attack packets. */
public final class BladeWristCheck {
    private static final long NOW = 21000;
    private static final float EPS = .0001F;
    private static final float TAN = (float) Math.tan(Math.toRadians(35));
    private static final BladeFraming CALIBRATED = new BladeFraming(-6, 10, 18, 12, true);
    private static final BladeStage[] STAGES = {MeowBladeStage.STAGE_1, MeowBladeStage.STAGE_9,
            DarkBladeStage.STAGE_1, DarkBladeStage.STAGE_8};
    private static final float[] ASPECTS = {9F / 16, 4F / 3, 16F / 9, 2.2F};
    private static final float[] ANGLES = {72, 12, 102, 24, 52, 28};
    private static final float[] FOLDS = {3.55F, 3.10F, 3.65F, 3.25F, 3.45F, 3.6F};
    private static BladeMotionPreset preset;
    private static int mirrorPairs, calibratedReturns;
    private static float maxMirror, maxProjectionError;
    private enum Start { IDLE, GUARD, DEFLECT, CHAIN, RESTART }

    private static final class Report {
        int joined, late, windows;
        double rawStep, firstStep, nextStep, maxFirst, maxNext;
        final ArrayList<Float> rawPeaks = new ArrayList<>(), joinedPeaks = new ArrayList<>();

        void add(float raw, float rawNext, float actual, float next) {
            joined++;
            rawStep += raw;
            firstStep += actual;
            nextStep += next;
            maxFirst = Math.max(maxFirst, actual);
            maxNext = Math.max(maxNext, next);
            rawPeaks.add(Math.max(raw, rawNext));
            joinedPeaks.add(Math.max(actual, next));
        }

        void verify(int fps, Start start) {
            check(joined > 0 && late > 0, "No eligible or late cases");
            check(firstStep < rawStep * .45, "First frame did not reduce the mean screen-space tip jump");
            rawPeaks.sort(Float::compare);
            joinedPeaks.sort(Float::compare);
            int p95 = (int) Math.ceil(.95 * joined) - 1;
            double before = rawPeaks.stream().mapToDouble(Float::doubleValue).average().orElseThrow();
            double after = joinedPeaks.stream().mapToDouble(Float::doubleValue).average().orElseThrow();
            check(after < before && joinedPeaks.get(p95) < rawPeaks.get(p95),
                    "Jump was only displaced onto the next displayed frame");
            System.out.printf(Locale.ROOT, "WRIST_CASE fps=%d from=%s joined=%d late=%d projections=%d meanRaw=%.6f "
                    + "meanFirst=%.6f maxFirst=%.6f meanNext=%.6f maxNext=%.6f rawPeak=%.6f newPeak=%.6f "
                    + "raw95=%.6f new95=%.6f%n", fps, start, windows, late, joined, rawStep / joined,
                    firstStep / joined, maxFirst, nextStep / joined, maxNext,
                    before, after, rawPeaks.get(p95), joinedPeaks.get(p95));
        }
    }

    private static void check(boolean pass, String message) {
        if (!pass) throw new AssertionError(message);
    }

    private static Cue cue(int clip, float interval, int rank, boolean late) {
        return BladeChoreography.cue(NOW, late ? NOW - 6 : NOW, interval,
                clip == 6 ? HeavyBladeMotion.EFFECT_ROLL : preset.roll(clip), rank,
                clip == 6 ? BladeSwingStyle.HEAVY : BladeSwingStyle.NORMAL);
    }

    /** Mirror only the established opening blend. The actual raw frames and retargeting come from the JAR. */
    private static Pose pose(int clip, Cue cue, float interval, float age, Pose previous) {
        var sample = clip == 6 ? HeavyBladeMotion.sample(age) : preset.sample(clip, age, interval);
        if (sample.weight() <= 0) return null;
        var current = BladeChoreography.retarget(sample, cue, age);
        float duration = Math.min(.85F, .31F * cue.strike());
        if (age >= duration) return current;
        float t = age / duration;
        if (previous == null) return new Pose(current.bones(), .27F + .73F * t, current.effectRoll());
        var bones = new HashMap<>(current.bones());
        bones.replaceAll((key, value) -> previous.bone(key) == null ? value : previous.bone(key).blend(value, t));
        return new Pose(bones, previous.weight() + (1 - previous.weight()) * t, current.effectRoll());
    }

    private static Matrix4f projected(Point point, HumanoidArm side, BladeStage stage, float aspect, BladeFraming view) {
        var stack = new PoseStack();
        BladeGrip.project(stack, point, side, stage, aspect, view);
        var matrix = stack.last().pose();
        check(matrix.isFinite() && matrix.determinant() > 0, "Invalid sprite winding or matrix");
        return matrix;
    }

    private static Vector3f screen(Matrix4f matrix, float x, float y, float aspect) {
        var p = new Vector3f(x, y, 0).mulPosition(matrix);
        check(p.isFinite() && p.z < 0, "Blade behind camera");
        return new Vector3f(p.x / (-p.z * TAN * aspect), p.y / (-p.z * TAN), 0);
    }

    /** Distances are measured in normalized screen coordinates. Each half dimension is one unit. */
    private static Vector3f tip(Point point, BladeStage stage, float aspect, BladeFraming view) {
        Matrix4f right = projected(point, HumanoidArm.RIGHT, stage, aspect, view);
        Matrix4f left = projected(point, HumanoidArm.LEFT, stage, aspect, view);
        float offset = BladeThirdPerson.gripOffset(stage);
        var grip = screen(right, -.28F + offset, -.28F - offset, aspect);
        var edge = screen(right, .48F, .48F, aspect);
        var oppositeGrip = screen(left, -.28F + offset, -.28F - offset, aspect).mul(-1, 1, 1);
        var oppositeEdge = screen(left, .48F, .48F, aspect).mul(-1, 1, 1);
        maxMirror = Math.max(maxMirror, Math.max(edge.distance(oppositeEdge), grip.distance(oppositeGrip)));
        check(maxMirror < EPS, "Left and right wrists disagree");
        mirrorPairs++;
        return edge;
    }

    private static void compareUnjoined(Pose pose, float equip, BladeStage stage, float aspect, BladeFraming view) {
        Point point = BladeView.aim(pose, equip);
        for (var side : HumanoidArm.values()) {
            var old = new PoseStack();
            old.translate(0, -.6F * (pose == null ? equip : equip * (1 - pose.weight())), 0);
            BladeGrip.firstPerson(old, pose, side, stage, aspect, view);
            var matrix = projected(point, side, stage, aspect, view);
            float diff = screen(matrix, .48F, .48F, aspect).distance(screen(old.last().pose(), .48F, .48F, aspect));
            maxProjectionError = Math.max(maxProjectionError, diff);
            check(matrix.equals(old.last().pose(), EPS) && diff < EPS, "Calibration, angle or lowering mismatch");
        }
    }

    /** Check all eight channels independently, including the weight of the saved carry adjustment. */
    private static void verifyMix(Point from, Point to, Point actual, double t) {
        float[] a = channels(from), b = channels(to), got = channels(actual);
        for (int i = 0; i < a.length; ++i)
            check(Math.abs(got[i] - ((1 - t) * a[i] + t * b[i])) < EPS, "Unexpected interpolation on channel " + i);
    }

    private static float[] channels(Point p) {
        return new float[]{p.x(), p.y(), p.z(), p.bearing(), p.depth(), p.bank(), p.home(), p.lowering()};
    }

    private static void exercise(Report report, int fps, Start start, int clip, float interval, int rank,
                                 boolean late, float phase) {
        var cue = cue(clip, interval, rank, late);
        double dt = 20D / fps;
        double frame = NOW + (double) phase;
        int oldClip = clip == 1 ? 5 : clip - 1;
        var old = cue(oldClip, interval, rank, false);
        float oldAge = start == Start.RESTART ? old.strike() + 4.75F : interval;
        boolean chain = start == Start.CHAIN || start == Start.RESTART;
        Pose previous = chain ? pose(oldClip, old, interval, oldAge, null) : null;
        Pose shown = switch (start) {
            case IDLE -> null;
            case GUARD -> ListeningGuardMotion.sample(1, 0);
            case DEFLECT -> ListeningGuardMotion.sample(1, 1);
            case CHAIN, RESTART -> pose(oldClip, old, interval, oldAge + phase - (float) dt, null);
        };
        Point source = BladeView.aim(shown, .08F);
        var track = new WristTrack();
        check(track.sample(frame - dt, chain ? old : null, source) == source, "Phantom history");
        float age = cue.catchUp() + phase;
        var current = pose(clip, cue, interval, age, previous);
        Point target = BladeView.aim(current, .22F);
        Point actual = track.sample(frame, cue, target);
        check(actual.equals(track.sample(frame, cue, target)), "Second hand pass moved the wrist");
        double room = cue.strike() * .5 - (frame - NOW + cue.catchUp());
        if (room < .125) {
            check(actual == target, "Late cue delayed a cut");
            report.late++;
            return;
        }
        report.windows++;
        double duration = Math.min(1.08, Math.min(.46 * cue.strike(), room));
        double t = Math.min(.25, .55 * dt / duration);
        double weight = t * t * (3 - 2 * t);
        check(weight > 0 && weight <= .15625, "Initial mix outside join window");
        verifyMix(source, target, actual, weight);
        var nextPose = pose(clip, cue, interval, age + (float) dt, previous);
        Point next = BladeView.aim(nextPose, .16F);
        Point following = track.sample(frame + dt, cue, next);
        check(following.equals(track.sample(frame + dt, cue, next)), "Duplicate pass advanced the cut");
        double u = Math.min(1, t + dt / duration);
        verifyMix(source, next, following, u * u * (3 - 2 * u));
        if (dt >= room) check(following == next, "Join consumed an extra displayed frame");
        else {
            var middle = BladeView.aim(pose(clip, cue, interval, cue.strike() * .5F, previous), .1F);
            check(track.sample(frame + room, cue, middle) == middle, "Hand lag at the real cut midpoint");
        }
        for (float aspect : ASPECTS) for (BladeStage stage : STAGES) {
            for (var view : new BladeFraming[]{BladeFraming.DEFAULT, CALIBRATED}) {
                var origin = tip(source, stage, aspect, view);
                var first = tip(actual, stage, aspect, view);
                var raw = tip(target, stage, aspect, view);
                report.add(origin.distance(raw), raw.distance(tip(next, stage, aspect, view)),
                        origin.distance(first), first.distance(tip(following, stage, aspect, view)));
            }
        }
    }

    private static void lifecycle() {
        var track = new WristTrack();
        var a = cue(1, 4, 0, false);
        var b = cue(1, 4, 0, false);
        var from = BladeView.aim(null, .2F);
        var to = BladeView.aim(ListeningGuardMotion.sample(1, 0), 0);
        check(a != b && a.equals(b), "Identity check needs separate but equal cues");
        track.sample(NOW - 1, null, from);
        Point blended = track.sample(NOW, a, to);
        check(!blended.equals(from) && !blended.equals(to), "No initial join");
        check(track.sample(NOW, b, from).equals(blended), "A new cue must start at the last displayed pose");
        check(track.sample(NOW + .1, null, from) == from, "Guard or idle carried a pending join");
        track.sample(NOW + .15, a, to);
        track.clear();
        check(track.sample(NOW + .2, b, from) == from, "Stale hand after explicit reset");
        for (double gap : new double[]{-1, 1.251, 2, Double.NaN, Double.POSITIVE_INFINITY}) {
            track.clear();
            track.sample(NOW - gap, null, from);
            check(track.sample(NOW, a, to) == to, "Stale hand after invalid clock " + gap);
        }
        track.clear();
        track.sample(NOW - 1.25, null, from);
        check(track.sample(NOW, a, to) != to, "Exact maximum gap should still join");
        for (double left : new double[]{.124, .125, .126}) {
            double time = NOW + a.strike() / 2 - left;
            track.clear();
            track.sample(time - .5, null, from);
            check((track.sample(time, a, to) == to) == (left < .125), "Minimum room " + left);
        }
        track.clear();
        track.sample(NOW - 1, null, from);
        check(track.sample(NOW - .1, a, to) == to, "Cue used before confirmation");
        // Never blend back from a hidden carry, inventory replacement or interrupted animation.
        track.clear();
        check(track.sample(NOW, b, to) == to, "First frame acquired an unseen carry");
    }

    private static void returns() {
        for (int clip = 1; clip <= 6; clip++) {
            var cue = cue(clip, 4, 0, false);
            float tail = FOLDS[clip - 1];
            var folding = pose(clip, cue, 4, cue.strike() + tail, null);
            var point = BladeView.aim(folding, 0);
            float u = (tail - 2.65F) / 4.35F;
            // The heavy downstroke already fades its clip at age four, before its wrist reaches neutral.
            float home = 1 - (1 - u * u * (3 - 2 * u)) * folding.weight();
            float expected = ANGLES[clip - 1] * (1 - home) - 7 * home;
            check(Math.abs(point.bearing() - expected) < EPS, "Return angle of clip " + clip);
            check(Math.abs(point.home() - home) < EPS, "Unexpected carry influence");
            var rest = pose(clip, cue, 4, cue.strike() + 7, null);
            var mid = pose(clip, cue, 4, cue.strike() / 2, null);
            for (float aspect : ASPECTS) for (var stage : STAGES) for (int mask = 0; mask <= 16; mask++) {
                var view = BladeFraming.DEFAULT;
                if (mask < 16) for (var control : BladeFraming.Control.values())
                    view = view.with(control, (mask & (1 << control.ordinal())) == 0 ? control.min : control.max);
                compareUnjoined(null, .08F, stage, aspect, view);
                compareUnjoined(ListeningGuardMotion.sample(.72F, .8F), .04F, stage, aspect, view);
                compareUnjoined(folding, .12F, stage, aspect, view);
                compareUnjoined(rest, 0, stage, aspect, view);
                Point homePoint = BladeView.aim(rest, 0);
                check(tip(homePoint, stage, aspect, view).distance(tip(BladeView.aim(null, 0), stage, aspect, view)) < EPS,
                        "Did not return to calibrated carry");
                Point contact = BladeView.aim(mid, 0);
                check(contact.home() == 0 && tip(contact, stage, aspect, view)
                        .distance(tip(contact, stage, aspect, BladeFraming.DEFAULT)) < EPS, "Carry leaked into contact");
                calibratedReturns++;
            }
        }
    }

    public static void main(String[] args) throws Exception {
        try (var reader = new InputStreamReader(Objects.requireNonNull(BladeWristCheck.class.getResourceAsStream(
                "/assets/absmod/animations/slashblade_baseline.json")), StandardCharsets.UTF_8)) {
            preset = BladeMotionPreset.read(reader);
        }
        lifecycle();
        returns();
        for (int fps : new int[]{20, 60}) for (var start : Start.values()) {
            var report = new Report();
            for (int clip = 1; clip <= 5; clip++) for (float interval : new float[]{1.5F, 4, 12.5F})
                for (int rank : new int[]{0, 3}) for (boolean late : new boolean[]{false, true})
                    for (float phase : new float[]{0, .15F, .35F, .55F, .75F, .95F})
                        exercise(report, fps, start, clip, interval, rank, late, phase);
            report.verify(fps, start);
        }
        System.out.printf(Locale.ROOT, "WRIST_OK mirrorPairs=%d returns=%d mirrorError=%.6f projectionError=%.6f%n",
                mirrorPairs, calibratedReturns, maxMirror, maxProjectionError);
    }
}
