package com.abyssredemption.absmod.boss;

import java.util.UUID;

/** Run against SoloAttempt with a plain Java 21 classpath. No game or player data is needed. */
public final class SoloAttemptCheck {
    private static final UUID OWNER = new UUID(1, 2);
    private static final UUID ALLY = new UUID(2, 3);

    private static void require(boolean valid) {
        if (!valid) throw new AssertionError();
    }

    public static void main(String[] args) {
        var untouched = new SoloAttempt(OWNER);
        require(untouched.finish(OWNER, 3) == null);

        var left = new SoloAttempt(OWNER);
        left.strike(OWNER);
        left.leave(OWNER);
        left.strike(OWNER);
        require(left.finish(OWNER, 1) == null);

        var foreign = new SoloAttempt(OWNER);
        foreign.strike(OWNER);
        require(foreign.finish(ALLY, 3) == null);
        require(foreign.finish(OWNER, 3) == null);

        for (int joined = 0; joined < 5; joined++) {
            var assisted = new SoloAttempt(OWNER);
            for (int i = 0; i < 5; i++) {
                assisted.strike(i == joined ? ALLY : OWNER);
                if (i == joined) assisted.leave(ALLY);
            }
            assisted.strike(OWNER);
            require(assisted.finish(OWNER, 20) == null);
        }

        var solo = new SoloAttempt(OWNER);
        solo.strike(OWNER);
        solo.retaliated(ALLY, 20, 12, 1, 0);
        solo.retaliated(OWNER, 20, 20, 4, 4);
        solo.retaliated(OWNER, 20, 20, 4, 3);
        solo.retaliated(OWNER, 20, 19, 3, 0);
        solo.strike(OWNER);
        solo.retaliated(OWNER, 19, 18, 0, 0);
        require(new SoloAttempt.Result(86, 2, 3).equals(solo.finish(OWNER, 86)));
        require(solo.finish(OWNER, 87) == null);

        var fresh = new SoloAttempt(OWNER);
        fresh.strike(OWNER);
        fresh.retaliated(OWNER, 10, 10, 0, 0);
        require(new SoloAttempt.Result(1, 1, 0).equals(fresh.finish(OWNER, 0)));
        System.out.println("SOLO_ATTEMPT_PASS withdrawn=1 assisted=5 losses=3 clean=1 repeated=0");
    }
}
