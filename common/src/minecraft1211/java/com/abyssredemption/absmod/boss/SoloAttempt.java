package com.abyssredemption.absmod.boss;

import java.util.UUID;

/** Only direct, observed changes to the two combatants count. No authority over combat or rewards. */
final class SoloAttempt {
    private final UUID summoner;
    private boolean open = true;
    private int hits, losses;

    SoloAttempt(UUID summoner) {
        this.summoner = summoner;
    }

    void strike(UUID attacker) {
        // Never recover solo eligibility when a second contributor withdraws later.
        if (!summoner.equals(attacker)) open = false;
        else if (open) hits++;
    }

    void leave(UUID player) {
        if (summoner.equals(player)) open = false;
    }

    void retaliated(UUID player, float healthBefore, float healthAfter, float shieldBefore, float shieldAfter) {
        if (open && summoner.equals(player) && (healthAfter < healthBefore || shieldAfter < shieldBefore)) losses++;
    }

    Result finish(UUID winner, int ticks) {
        if (!open) return null;
        open = false;
        if (!summoner.equals(winner) || hits == 0) return null;
        return new Result(Math.max(1, ticks), hits, losses);
    }

    record Result(int ticks, int hits, int losses) {}
}
