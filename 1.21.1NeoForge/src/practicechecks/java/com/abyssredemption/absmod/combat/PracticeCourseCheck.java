package com.abyssredemption.absmod.combat;

import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/** Offline Java 21 checks of the shipped course, input tracker, session and cadence. No game or test library. */
public final class PracticeCourseCheck {
    private static int checks;
    private static final List<String> LESSONS = List.of("draw", "chain", "step");

    private PracticeCourseCheck() {}

    private static void check(boolean condition, String label) {
        checks++;
        if (!condition) throw new AssertionError(label);
    }

    /** The same trigger order as the service. Tests never issue attacks to a server or create a player. */
    private static final class Run {
        private final List<String> records = new ArrayList<>();
        private final PracticeCourse course;
        private final AttackInputTracker keys = new AttackInputTracker();
        private final AttackInputSession session = new AttackInputSession();
        private final AttackCadence cadence = new AttackCadence();
        private final Object blade = new Object();
        private final double speed;
        private long now;
        private int actions;

        Run(double speed, String... completed) {
            this.speed = speed;
            course = new PracticeCourse(0, Set.of(completed)::contains);
            tick(false);
        }

        PracticeCourse.Change tick(boolean down) {
            return tick(down, true, true);
        }

        PracticeCourse.Change tick(boolean down, boolean inputAvailable, boolean unobstructed) {
            now++;
            var input = inputAvailable ? keys.tick(now, down, true, blade, 0) : keys.suspend();
            if (input != null) {
                boolean start = input.epoch() > session.epoch();
                boolean active = session.active(now);
                boolean accepted = session.accept(input.epoch(), input.sequence(), input.held(), now);
                if (accepted && !input.held()) course.release(now, !inputAvailable || !active || start);
                if (accepted && start && input.held() && !course.press(now)) session.stop();
            }
            boolean active = session.active(now);
            var transition = course.advance(now, active, records::add);
            boolean request = active && course.wantsCut();
            if (request && !unobstructed) {
                session.stop();
                course.retry(now);
                request = false;
            }
            if (cadence.tick(now, request, speed, blade)) {
                course.cut(now);
                actions++;
            }
            check(!cadence.tick(now, true, speed, blade), "second action budget in a single tick");
            return transition;
        }

        void hold(int count) {
            int before = actions;
            for (int i = 0; actions - before < count && i < 200; i++) tick(true);
            check(actions - before == count, "incomplete hold at speed " + speed);
        }

        void finish(int count, String next, boolean last) {
            int before = actions;
            hold(count);
            check(course.prompt().equals("release"), "missing release prompt");
            for (int i = 0; i < 18; i++) tick(true);
            check(actions == before + count && session.active(now), "excess action before key-up");
            int earlier = records.size();
            tick(false);
            check(course.settling() && course.prompt().equals("settle"), "recovery missing");
            for (int i = 1; i < 30; i++) tick(false);
            check(course.settling() && records.size() == earlier, "early credit or recovery too short");
            var result = tick(false);
            check(result == (last ? PracticeCourse.Change.COMPLETE : PracticeCourse.Change.PROMPT),
                    "wrong transition after 30 ticks");
            check(!course.settling() && (last || next.equals(course.prompt())), "wrong next task");
            check(actions == before + count, "recovery spent an action");
        }
    }

    private static void allLessons(double speed) {
        var run = new Run(speed);
        run.finish(1, "chain", false);
        run.finish(5, "left", false);
        run.finish(1, "right", false);
        check(run.records.equals(LESSONS.subList(0, 2)), "left step alone finished lesson");
        check(run.course.cuts() == 1 && run.course.side() == 1, "missing right cue");
        run.finish(1, "", true);
        check(run.actions == 8 && run.records.equals(LESSONS), "wrong action or milestone count");
        for (int i = 0; i < 32; i++) run.tick(false);
        check(run.actions == 8 && run.records.size() == 3, "replayed completion on idle");
    }

    private static void interruption() {
        var run = new Run(1.6, "draw");
        run.hold(4);
        run.tick(false);
        check(run.course.cuts() == 0 && !run.course.settling(), "four cuts banked");
        for (int i = 0; i < 40; i++) run.tick(i % 2 == 0);
        check(run.records.isEmpty() && run.course.cuts() == 0, "rapid taps finished chain");
        run.hold(2);
        int before = run.actions;
        run.tick(true, true, false);
        for (int i = 0; i < 35; i++) run.tick(true);
        check(before == run.actions && run.course.cuts() == 0, "continued after obstruction");
        run.tick(false);
        run.hold(5);
        run.tick(true, false, true);
        before = run.actions;
        for (int i = 0; i < 35; i++) run.tick(true);
        check(run.records.isEmpty() && !run.course.settling() && run.actions == before,
                "focus loss counted as a release");
        run.tick(false);
        run.finish(5, "left", false);
        run.finish(1, "right", false);
        run.tick(true, true, false);
        check(run.course.cuts() == 1 && run.course.side() == 1, "right retry lost the left step");
        run.tick(false);
        run.finish(1, "", true);

        var early = new Run(6);
        early.hold(1);
        early.tick(false);
        for (int i = 0; i < 45; i++) early.tick(true);
        check(early.records.equals(List.of("draw")) && early.actions == 1,
                "press during recovery started the next lesson");
        early.tick(false);
        early.finish(5, "left", false);

        var dropped = new Run(1.6);
        dropped.hold(1);
        long epoch = dropped.session.epoch(), sequence = dropped.session.sequence();
        long deadline = dropped.now + CombatProbeSettings.INPUT_TIMEOUT_TICKS;
        check(dropped.session.active(deadline - 1) && !dropped.session.active(deadline), "heartbeat timeout");
        var result = dropped.course.advance(deadline, false, dropped.records::add);
        check(result == PracticeCourse.Change.RETRY && dropped.course.cuts() == 0, "silent completion");
        check(!dropped.session.accept(epoch, sequence + 1, true, deadline), "old hold revived");
        check(dropped.course.release(deadline + 1, false) == PracticeCourse.Change.NONE, "late stop scored");
        check(dropped.records.isEmpty(), "lost release gave a mark");
    }

    private static void movement() {
        var run = new Run(5, "draw", "chain");
        var course = run.course;
        check(course.side() == -1 && "left".equals(course.prompt()), "must start on left");
        double[] offsets = {0, .7499, .75, 1, 1.60, 1.6001};
        for (int side : new int[]{-1, 1}) {
            for (double distance : offsets) {
                boolean valid = distance >= .75 && distance <= 1.60;
                double r2 = 4 + distance * distance;
                check((course.stanceError(true, 0, 2, side * distance, r2) == null) == valid,
                        "step bound " + distance);
                check(course.stanceError(true, 0, 2, -side * distance, r2) != null, "wrong side scored");
            }
            if (side < 0) run.finish(1, "right", false);
        }
        var center = new Run(2).course;
        check(center.stanceError(true, .55, 1.3, -.65, 2.1125) == null, "near and center edge");
        check(center.stanceError(true, -.55, 2.8, 0, 2.8 * 2.8) == null, "far and level edge");
        check(center.stanceError(false, 0, 2, 0, 4) != null, "jumping");
        check(center.stanceError(true, .551, 2, 0, 4) != null, "excess elevation");
        check(center.stanceError(true, 0, 1.299, 0, 1.69) != null, "too close");
        check(center.stanceError(true, 0, -2, 0, 4) != null, "behind target");
        check(center.stanceError(true, 0, 2.8, .01, 7.8401) != null, "too far");
        check(center.stanceError(true, 0, 2, .651, 4.424) != null, "off center");
        check(PracticeCourse.inSight(9, 3, 3), "exact reach");
        check(!PracticeCourse.inSight(9.01, 3, 3), "beyond reach");
        check(!PracticeCourse.inSight(4, -2, 3), "facing away");
        check(PracticeCourse.inSight(4 + .4199 * .4199, 2, 3), "inside sight tolerance");
        check(!PracticeCourse.inSight(4 + .4201 * .4201, 2, 3), "outside sight tolerance");
    }

    private static void identity() {
        for (int mask = 0; mask < 8; mask++) {
            List<String> completed = new ArrayList<>();
            for (int i = 0; i < 3; i++) if ((mask & (1 << i)) != 0) completed.add(LESSONS.get(i));
            var course = new PracticeCourse(0, completed::contains);
            String first = LESSONS.stream().filter(id -> !completed.contains(id)).findFirst().orElse("draw");
            check(course.lesson().equals(first) && course.cuts() == 0 && !course.settling(), "resume " + mask);
        }
        var first = new Run(2);
        var second = new Run(5);
        first.finish(1, "chain", false);
        check(second.course.lesson().equals("draw") && second.records.isEmpty(), "shared progress");
        first.hold(2);
        var reopened = new PracticeCourse(10, first.records::contains);
        check(reopened.cuts() == 0 && reopened.lesson().equals("chain"), "partial chain survived reopen");
        check(reopened.advance(1810, false, first.records::add) == PracticeCourse.Change.NONE, "early timeout");
        check(reopened.advance(1811, false, first.records::add) == PracticeCourse.Change.TIMEOUT, "idle timeout");
        var keys = new AttackInputTracker();
        var sword = new Object();
        keys.tick(0, false, true, sword, 0);
        check(keys.tick(1, true, true, sword, 0).held(), "first press");
        check(!keys.tick(2, true, true, new Object(), 0).held(), "replacement in the same slot");
        check(keys.tick(3, true, true, sword, 0) == null, "old press carried across replacement");
        keys.tick(4, false, true, sword, 0);
        check(keys.tick(5, true, true, sword, 0).held(), "fresh press after replacement");
        check(!keys.tick(6, true, true, sword, 1).held(), "slot changed");
        check(!Modifier.isPublic(PracticeCourse.class.getModifiers()), "public course");
        for (var method : PracticeCourse.class.getDeclaredMethods())
            check(!Modifier.isPublic(method.getModifiers()), "public course method " + method.getName());
    }

    public static void main(String[] args) {
        double[] speeds = {1.6, 2, 2.2, 2.5, 2.8, 3.2, 3.6, 4, 5, 6, 20};
        for (double speed : speeds) allLessons(speed);
        movement();
        interruption();
        identity();
        System.out.println("PRACTICE_COURSE_OK speeds=" + speeds.length + " actionsPerRun=8 checks=" + checks);
    }
}
