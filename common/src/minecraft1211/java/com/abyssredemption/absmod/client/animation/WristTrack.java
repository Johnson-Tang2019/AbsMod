package com.abyssredemption.absmod.client.animation;

import com.abyssredemption.absmod.client.animation.BladeChoreography.Cue;
import javax.annotation.Nullable;

/** One visual seam between two rendered wrists. No pose queue, packet clock changes or entity references. */
final class WristTrack {
    private static final double MAX_GAP = 1.25;
    private static final double MAX_JOIN = 1.08;
    private static final double MIN_ROOM = .125;

    /** Keep the unwrapped angles, calibration influence and vanilla equip offset of the actual presentation. */
    record Point(float x, float y, float z, float bearing, float depth, float bank, float home, float lowering) {
        Point mix(Point next, float t) {
            if (t <= 0) return this;
            if (t >= 1) return next;
            return new Point(x + (next.x - x) * t, y + (next.y - y) * t, z + (next.z - z) * t,
                    bearing + (next.bearing - bearing) * t, depth + (next.depth - depth) * t,
                    bank + (next.bank - bank) * t, home + (next.home - home) * t,
                    lowering + (next.lowering - lowering) * t);
        }
    }

    private Cue active;
    private Point last;
    private Point origin;
    private double previous;
    private double start;
    private double end;

    void clear() {
        last = origin = null;
        active = null;
    }

    /**
     * A cue is created once per accepted attack. Compare by identity even when two confirmations in one
     * tick have identical timing. The trail and the moving destination always use the original clipped age.
     */
    Point sample(double frame, @Nullable Cue cue, Point target) {
        if (!Double.isFinite(frame)) {
            clear();
            return target;
        }
        double gap = frame - previous;
        if (last != null && (gap < 0 || gap > MAX_GAP)) clear();
        if (cue != active) {
            active = cue;
            origin = null;
            if (last != null && cue != null && frame >= cue.received()) {
                double room = cue.strike() * .5 - (frame - cue.received() + cue.catchUp());
                if (room >= MIN_ROOM) {
                    // Lead by part of the most recent render interval so even a 20 Hz first frame starts
                    // moving. Never let a late packet push the hand past the center of the real cut.
                    double duration = Math.min(MAX_JOIN, Math.min(.46 * cue.strike(), room));
                    double lead = Math.min(.25 * duration, gap * .55);
                    start = frame - lead;
                    end = frame + (duration - lead);
                    origin = last;
                }
            }
        }
        previous = frame;
        if (frame >= end) origin = null;
        if (origin != null && end > start) {
            float t = (float) ((frame - start) / (end - start));
            target = origin.mix(target, t * t * (3 - 2 * t));
        }
        last = target;
        return target;
    }
}
