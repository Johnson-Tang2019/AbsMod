package com.abyssredemption.absmod.boss;

import com.abyssredemption.absmod.boss.MoonveilHart.Stance;
import java.util.List;

/** One inner list is a combo. Every step gets its own warning, and every combo ends in a rest. */
enum GuardianTechnique {
    LEAP(Stance.GATHER, "leap"),
    DASH(Stance.GATHER, "charge"),
    PULSE(Stance.REAR, "pulse"),
    WINGS(Stance.REAR, "wings"),
    WHEEL(Stance.REAR, "wings"),
    FORK(Stance.REAR, "fork"),
    ECHO(Stance.STARFALL, "echo"),
    BREATH(Stance.REAR, "cone"),
    PINCER(Stance.REAR, "pincer"),
    STING(Stance.STARFALL, "sting"),
    RIPPLE(Stance.STARFALL, "ring"),
    WAKE(Stance.REAR, "wake"),
    RING(Stance.REAR, "ring"),
    RAILS(Stance.REAR, "rails"),
    CROSS(Stance.STARFALL, "cross"),
    ROTATE(Stance.STARFALL, "rotate"),
    MIRROR(Stance.STARFALL, "mirror");

    final Stance stance;
    final String message;

    GuardianTechnique(Stance stance, String message) {
        this.stance = stance;
        this.message = message;
    }

    static List<List<GuardianTechnique>> rotation(GuardianKind kind, boolean awakened) {
        return switch (kind) {
            case BELL_HARE -> awakened
                    ? List.of(List.of(LEAP, LEAP), List.of(PULSE))
                    : List.of(List.of(LEAP), List.of(PULSE));
            case DEW_CRANE -> awakened
                    ? List.of(List.of(DASH, WINGS), List.of(WINGS, WHEEL))
                    : List.of(List.of(DASH), List.of(WINGS));
            case SPRING_FOX -> awakened
                    ? List.of(List.of(ECHO), List.of(DASH, FORK))
                    : List.of(List.of(FORK), List.of(DASH));
            case CINDER_LION -> awakened
                    ? List.of(List.of(DASH, DASH), List.of(BREATH, DASH))
                    : List.of(List.of(DASH), List.of(BREATH));
            case MAGMA_SCORPION -> awakened
                    ? List.of(List.of(STING, RIPPLE), List.of(DASH, PINCER))
                    : List.of(List.of(PINCER), List.of(STING), List.of(DASH));
            case EMBER_PHOENIX -> awakened
                    ? List.of(List.of(PULSE, RING), List.of(DASH, WAKE))
                    : List.of(List.of(DASH, WAKE), List.of(PULSE));
            case ASTRAL_RAY -> awakened
                    ? List.of(List.of(CROSS, ROTATE), List.of(DASH, RAILS))
                    : List.of(List.of(RAILS), List.of(CROSS), List.of(DASH));
            case ECLIPSE_DRAKE -> awakened
                    ? List.of(List.of(MIRROR, RIPPLE), List.of(DASH, BREATH), List.of(PULSE, MIRROR))
                    : List.of(List.of(BREATH), List.of(MIRROR), List.of(DASH));
            case MOONVEIL_HART -> throw new IllegalArgumentException("MoonveilHart owns its combat rotation");
        };
    }
}
