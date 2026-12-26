import com.abyssredemption.absmod.combat.AttackInputSession;
import com.abyssredemption.absmod.combat.AttackInputTracker;
import com.abyssredemption.absmod.combat.BladeAttackScope;
import com.abyssredemption.absmod.combat.BossHitWindows;
import com.abyssredemption.absmod.combat.CombatProbeSettings;
import java.util.List;
import java.util.UUID;

/** Standalone boundary checks against classes in the shipped JAR. No game services are required. */
public final class CombatWindowTest {
    private static final UUID A = new UUID(1, 1);
    private static final UUID B = new UUID(1, 2);
    private static final UUID C = new UUID(1, 3);

    private static void check(boolean ok, String description) {
        if (!ok) throw new AssertionError(description);
    }

    private static void windows(int start) {
        var hits = new BossHitWindows();
        check(hits.select(A, start, 15, 8) == null, "never adopt a pre-existing vanilla timer");
        var first = hits.select(A, start, 0, 0);
        check(!first.local(), "ordinary first hit");
        first.damage(14);
        hits.wroteShared(first);
        first.cooldown(start, 20);
        check(!hits.select(A, start + 4, 16, 14).local(), "same player still uses vanilla difference");
        check(hits.select(B, start + 4, 20, 14) == null, "external duration change");
        check(hits.select(B, start + 4, 16, 13) == null, "external damage change");
        var second = hits.select(B, start + 4, 16, 14);
        check(second.local() && second.remaining(start + 4) == 0, "second shooter can hit");
        second.damage(16);
        second.cooldown(start + 4, 20);
        var third = hits.select(C, start + 4, 16, 14);
        check(third.local() && third.remaining(start + 4) == 0, "simultaneous third shooter");
        var repeat = hits.select(B, start + 5, 15, 14);
        check(repeat.local() && repeat.lastHurt() == 16 && repeat.remaining(start + 5) == 19,
                "same actor does not reset by switching from a bow to a staff");
        repeat.damage(19);
        var later = hits.select(B, start + 11, 9, 14);
        check(later.local() && later.remaining(start + 11) == 13 && later.lastHurt() == 19,
                "private window lasts beyond the public one");
        check(!hits.select(A, start + 11, 9, 14).local(), "first player eligible again");
        check(!hits.select(B, start + 14, 6, 14).local(), "boundary is strictly above ten ticks");
        hits.wroteShared(null);
        check(hits.select(B, start + 15, 20, 14) == null, "unrelated attack has priority");
        check(new BossHitWindows().select(C, start + 4, 16, 14) == null, "no state shared across victims");
    }

    private static void heldInput() {
        var tracker = new AttackInputTracker();
        var sword = new Object();
        tracker.tick(0, false, true, sword, 0);
        var press = tracker.tick(1, true, true, sword, 0);
        check(press != null && press.held(), "new press");
        var replacement = new Object();
        tracker.replaceWeapon(sword, replacement);
        var heartbeat = tracker.tick(1 + CombatProbeSettings.HEARTBEAT_TICKS, true, true, replacement, 0);
        check(heartbeat != null && heartbeat.held() && heartbeat.epoch() == press.epoch(), "same held epoch");
        int t = 2 + CombatProbeSettings.HEARTBEAT_TICKS;
        var stop = tracker.tick(t, true, true, replacement, 1);
        check(stop != null && !stop.held(), "slot change requires release");
        check(tracker.tick(t + 1, true, true, replacement, 1) == null, "no new attack on slot change");
        tracker.tick(t + 2, false, true, replacement, 1);
        check(tracker.tick(t + 3, true, true, replacement, 1).held(), "release and press");
        check(!tracker.tick(t + 4, true, true, sword, 1).held(), "other weapon stops session");
    }

    private static void interruptedInput() {
        var first = new Object();
        var second = new Object();
        var tracker = new AttackInputTracker();
        check(tracker.suspend() == null, "loading before first press");
        check(tracker.tick(0, true, true, first, 0) == null, "held on login");
        check(tracker.tick(1, false, true, first, 0) == null, "released after login");
        var press = tracker.tick(2, true, true, first, 0);
        check(press != null && press.held(), "entered live input");
        var stop = tracker.suspend();
        check(stop != null && !stop.held() && stop.epoch() == press.epoch()
                && stop.sequence() == press.sequence() + 1 && stop.slot() == 0, "one stop per interruption");
        int t = 3;
        for (int i = 0; i < 48; ++i)
            check(tracker.suspend() == null, "cleared bindings cannot arm or resend");
        for (var weapon : List.of(first, second)) {
            for (int i = 0; i < 48; ++i)
                check(tracker.tick(t++, true, true, weapon, 0) == null, "no automatic attack after transfer");
            check(tracker.suspend() == null, "repeated focus loss");
        }
        check(tracker.tick(t++, true, true, second, 0) == null, "held after second transfer");
        check(tracker.tick(t++, false, true, second, 0) == null, "real release");
        var fresh = tracker.tick(t, true, true, second, 0);
        check(fresh != null && fresh.held() && fresh.epoch() == press.epoch() + 1
                && fresh.sequence() == stop.sequence() + 1, "fresh attack exactly once");
    }

    private static void authoritativeStop() {
        var session = new AttackInputSession();
        check(session.accept(1, 1, true, 1), "initial press");
        check(session.accept(1, 2, true, 6), "ordinary heartbeat");
        session.stop();
        check(!session.accept(1, 3, true, 11) && !session.active(11), "weapon replacement stops the epoch");
        check(session.accept(1, 4, false, 12), "key released");
        check(session.accept(2, 5, true, 13), "new press");
        int expired = 13 + CombatProbeSettings.INPUT_TIMEOUT_TICKS;
        check(!session.active(expired) && !session.accept(2, 6, true, expired), "late heartbeat");
        check(!session.accept(1, 7, true, expired + 1), "stale epoch");
    }

    private static void multipartSweep() {
        var player = new Object();
        var head = new Object();
        var body = new Object();
        var neighbour = new Object();
        var candidates = List.of(body, neighbour);
        check(BladeAttackScope.sweepTargets(player, head, candidates) == candidates, "vanilla unaffected");
        BladeAttackScope.run(player, body, () -> {
            BladeAttackScope.enterAttack();
            try {
                check(BladeAttackScope.sweepTargets(player, head, candidates).equals(List.of(neighbour)),
                        "sweeping the same boss twice");
                check(BladeAttackScope.sweepTargets(player, body, candidates) == candidates, "direct hit");
                check(BladeAttackScope.sweepTargets(neighbour, head, candidates) == candidates, "other player");
                BladeAttackScope.enterAttack();
                try {
                    check(BladeAttackScope.sweepTargets(player, head, candidates) == candidates, "nested");
                } finally {
                    BladeAttackScope.exitAttack();
                }
            } finally {
                BladeAttackScope.exitAttack();
            }
        });
        check(BladeAttackScope.sweepTargets(player, head, candidates) == candidates, "scope cleared");
    }

    public static void main(String[] args) {
        authoritativeStop();
        multipartSweep();
        windows(10);
        windows(Integer.MAX_VALUE - 5);
        heldInput();
        interruptedInput();
        System.out.println("FIELD_UNIT_PASS overlapping=3 external=3 wrap=1 held=1 sweep=6 stop=7 interrupted=1");
    }
}
