package com.abyssredemption.absmod.growth;

/** No world or network dependency. Numbers are the proposed solo prototype. */
final class MineralStepRules {
    static final int COOLDOWN_TICKS = 120, FOLLOW_UP_TICKS = 60, EFFECT_TICKS = 40;

    private MineralStepRules() {}

    static int required(MineralStep mode) {
        return mode == MineralStep.OFF ? 0 : 1 << (mode.id() - 1);
    }

    /** A single non-negative short keeps owned styles and current selection atomic. */
    record Palette(int bits) {
        private static final int FALLBACK = 1 << 10, READ_ONLY = 1 << 11;
        boolean available(MineralStep mode) { return (bits & (1 << mode.id())) != 0; }
        boolean unlocked(MineralStep mode) { return (bits & (1 << (mode.id() + 4))) != 0; }
        MineralStep selected() { return MineralStep.byId((bits >>> 8) & 3); }
        boolean fallback() { return (bits & FALLBACK) != 0; }
        boolean writable() { return (bits & READ_ONLY) == 0; }
        boolean canSelect(MineralStep mode) {
            return writable() && unlocked(mode) && (mode != selected() || fallback());
        }
    }

    /** Unknown saved formats stay readable by future versions. Missing criteria only suspend the selection. */
    static Palette resolve(int flags, String key, boolean writable) {
        int known = flags & 7;
        int earned = known & (flags >>> 4);
        var preference = MineralStep.byKey(key);
        int bits = 1 | (known << 1) | (1 << 4) | (earned << 5);
        if (!writable || !preference.key().equals(key))
            bits |= Palette.READ_ONLY | Palette.FALLBACK;
        else if ((earned & required(preference)) != required(preference))
            bits |= Palette.FALLBACK;
        else bits |= preference.id() << 8;
        return new Palette(bits);
    }

    static int cooldown(long ready, long now) {
        return ready <= now ? 0 : (int) Math.min(ready - now, COOLDOWN_TICKS);
    }

    static int window(long start, long now) {
        return now < start || now - start >= FOLLOW_UP_TICKS ? 0 : FOLLOW_UP_TICKS - (int) (now - start);
    }

    record Motion(double x, double lift, double z) {}

    /** Positive input means forward/left. Use horizontal yaw only, never client coordinates or pitch. */
    static Motion motion(MineralStep mode, int forward, int strafe, float yaw) {
        if (forward < -1 || forward > 1 || strafe < -1 || strafe > 1 || !Float.isFinite(yaw)
                || mode == MineralStep.OFF) return null;
        if (mode == MineralStep.DAWN && forward == 0 && strafe == 0) forward = 1;
        if (mode == MineralStep.EMBER) forward = strafe == 0 ? -1 : 0;
        double speed = switch (mode) {
            case DAWN -> .78;
            case EMBER -> .68;
            case TIDE -> .30;
            case OFF -> 0;
        };
        double scale = speed / Math.max(1, Math.hypot(forward, strafe));
        double angle = Math.toRadians(yaw % 360);
        double sin = Math.sin(angle), cos = Math.cos(angle);
        return new Motion((strafe * cos - forward * sin) * scale, mode == MineralStep.TIDE ? .53 : 0,
                (forward * cos + strafe * sin) * scale);
    }
}
