package com.abyssredemption.absmod.client.animation;

import com.abyssredemption.absmod.client.animation.BladeMotionPreset.Pose;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.math.Axis;

/** Local carry offsets in hundredths of the hand viewport's half extents, degrees and tip crop. */
public record BladeFraming(int outward, int lift, int tilt, int crop, boolean showIdle) {
    public static final BladeFraming DEFAULT = new BladeFraming(0, 0, 0, 0, true);
    private static final float HALF_FOV = (float) Math.tan(Math.toRadians(35));

    public enum Control {
        OUTWARD("outward", -12, 18), LIFT("lift", -12, 15), TILT("tilt", -20, 24), CROP("crop", 0, 40);

        public final String key;
        public final int min, max;

        Control(String key, int min, int max) {
            this.key = key;
            this.min = min;
            this.max = max;
        }

        private void validate(int value) {
            if (value < min || value > max) throw new IllegalArgumentException(key);
        }
    }

    public BladeFraming {
        Control.OUTWARD.validate(outward);
        Control.LIFT.validate(lift);
        Control.TILT.validate(tilt);
        Control.CROP.validate(crop);
    }

    public int get(Control control) {
        return switch (control) {
            case OUTWARD -> outward;
            case LIFT -> lift;
            case TILT -> tilt;
            case CROP -> crop;
        };
    }

    public BladeFraming with(Control control, int value) {
        return switch (control) {
            case OUTWARD -> new BladeFraming(value, lift, tilt, crop, showIdle);
            case LIFT -> new BladeFraming(outward, value, tilt, crop, showIdle);
            case TILT -> new BladeFraming(outward, lift, value, crop, showIdle);
            case CROP -> new BladeFraming(outward, lift, tilt, value, showIdle);
        };
    }

    public BladeFraming toggleIdle() {
        return new BladeFraming(outward, lift, tilt, crop, !showIdle);
    }

    /** The camera has returned to carry before the source clip's much longer tail finishes. */
    public static float influence(Pose pose) {
        if (pose == null) return 1;
        if (pose.bone("grip") == null) return 0;
        var blend = pose.bone(BladeView.CARRY_BLEND);
        float home = blend == null ? 0 : Math.clamp(blend.position().x, 0F, 1F);
        return 1 - (1 - home) * Math.clamp(pose.weight(), 0F, 1F);
    }

    /** Apply after automatic depth correction. Keep the angle and zoom centered on the sprite's handle. */
    void apply(PoseStack stack, float influence, float hand, float aspect, float distance) {
        if (influence <= 0 || outward == 0 && lift == 0 && tilt == 0 && crop == 0) return;
        float unit = distance * HALF_FOV * influence / 100;
        stack.translate(hand * outward * unit * Math.clamp(aspect, .55F, 2.2F), lift * unit, 0);
        if (tilt != 0) stack.mulPose(Axis.ZP.rotationDegrees(hand * tilt * influence));
        if (crop != 0) {
            float zoom = 1 / (1 - crop * .01F * influence);
            stack.scale(zoom, zoom, zoom);
        }
    }
}
