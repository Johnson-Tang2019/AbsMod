package com.abyssredemption.absmod.growth;

/** Exercises the production selection, timing and motion rules without a game process. */
public final class MineralStepCheck {
    private MineralStepCheck() {}

    private static void require(boolean ok, String reason) {
        if (!ok) throw new AssertionError(reason);
    }

    private static void near(double value, double expected) {
        require(Math.abs(value - expected) < 1e-8, "actual=" + value + " expected=" + expected);
    }

    private static void selection() {
        for (int known = 0; known < 8; known++) {
            for (int earned = 0; earned < 8; earned++) {
                for (var saved : MineralStep.values()) {
                    int flags = known | earned << 4;
                    var state = MineralStepRules.resolve(flags, saved.key(), true);
                    int required = saved == MineralStep.OFF ? 0 : 1 << (saved.id() - 1);
                    boolean active = (known & earned & required) == required;
                    require(state.selected() == (active ? saved : MineralStep.OFF), "selected style");
                    require(state.fallback() != active && state.writable(), "missing criterion fallback");
                    require(state.bits() >= 0 && state.bits() <= Short.MAX_VALUE, "data slot overflow");
                    for (var candidate : MineralStep.values()) {
                        int mask = candidate == MineralStep.OFF ? 0 : 1 << (candidate.id() - 1);
                        boolean unlocked = (known & earned & mask) == mask;
                        require(state.available(candidate) == ((known & mask) == mask), "missing definition");
                        require(state.unlocked(candidate) == unlocked, "earned status");
                        require(state.canSelect(candidate) == (unlocked && candidate != saved), "repeat or locked");
                    }
                }
            }
        }
        for (var bad : new MineralStepRules.Palette[] {
                MineralStepRules.resolve(0x77, "newer_version", true),
                MineralStepRules.resolve(0x77, "dawn", false)}) {
            require(!bad.writable() && bad.fallback() && bad.selected() == MineralStep.OFF, "read-only");
            for (var mode : MineralStep.values()) require(!bad.canSelect(mode), "protected data editable");
        }
        require(MineralStep.byId(4) == MineralStep.OFF && MineralStep.byId(-1) == MineralStep.OFF, "bad ID");
        for (var mode : MineralStep.values()) require(MineralStep.byId(mode.id()) == mode, "round trip");
    }

    private static void timing() {
        long start = 3_000_000_000L;
        long ready = start + 120;
        for (int elapsed = 0; elapsed <= 130; elapsed++) {
            require(MineralStepRules.cooldown(ready, start + elapsed) == Math.max(0, 120 - elapsed), "clock");
            require(MineralStepRules.window(start, start + elapsed) == Math.max(0, 60 - elapsed), "window");
        }
        require(MineralStepRules.cooldown(Long.MAX_VALUE, start) == 120, "unbounded future deadline");
        require(MineralStepRules.cooldown(0, start) == 0, "old save");
        require(MineralStepRules.window(start, start - 1) == 0, "rolled-back pursuit");
        require(MineralStepRules.EFFECT_TICKS == 40, "temporary effect");
    }

    private static void movement() {
        for (var mode : MineralStep.values()) {
            for (int f = -2; f <= 2; f++) for (int s = -2; s <= 2; s++) {
                for (int yaw : new int[] {-450, -90, 0, 37, 90, 180, 270, 360, 720}) {
                    var motion = MineralStepRules.motion(mode, f, s, yaw);
                    if (Math.abs(f) > 1 || Math.abs(s) > 1 || mode == MineralStep.OFF) {
                        require(motion == null, "bad axis or disabled");
                        continue;
                    }
                    double speed = mode == MineralStep.DAWN ? .78 : mode == MineralStep.EMBER ? .68
                            : f == 0 && s == 0 ? 0 : .30;
                    near(Math.hypot(motion.x(), motion.z()), speed);
                    near(motion.lift(), mode == MineralStep.TIDE ? .53 : 0);
                    if (mode == MineralStep.EMBER) {
                        var same = MineralStepRules.motion(mode, s != 0 ? 0 : -1, s, yaw);
                        near(motion.x(), same.x());
                        near(motion.z(), same.z());
                    }
                }
            }
        }
        near(MineralStepRules.motion(MineralStep.DAWN, 0, 0, 0).z(), .78);
        near(MineralStepRules.motion(MineralStep.DAWN, 0, 1, 0).x(), .78);
        near(MineralStepRules.motion(MineralStep.DAWN, 1, 0, 90).x(), -.78);
        near(MineralStepRules.motion(MineralStep.EMBER, 1, 0, 0).z(), -.68);
        near(MineralStepRules.motion(MineralStep.EMBER, 1, -1, 90).z(), -.68);
        near(MineralStepRules.motion(MineralStep.TIDE, 0, -1, 0).x(), -.30);
        require(MineralStepRules.motion(MineralStep.TIDE, Integer.MIN_VALUE, 0, 0) == null, "minimum input");
        require(MineralStepRules.motion(MineralStep.DAWN, 0, 1, Float.NaN) == null, "bad yaw");
        require(MineralStepRules.motion(MineralStep.EMBER, 0, 0, Float.POSITIVE_INFINITY) == null, "infinite yaw");
    }

    public static void main(String[] args) {
        selection();
        timing();
        movement();
        System.out.println("MINERAL_STEP_RULES_OK states=256 vectors=900 cooldown=120 pursuit=60 effect=40");
    }
}
