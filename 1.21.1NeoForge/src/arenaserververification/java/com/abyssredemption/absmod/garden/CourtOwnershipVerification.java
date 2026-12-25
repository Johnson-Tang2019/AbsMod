package com.abyssredemption.absmod.garden;

import com.mojang.authlib.GameProfile;
import java.util.UUID;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.neoforge.common.util.FakePlayerFactory;

/** Two independent server identities, without requiring a client or DaoMod on the test server. */
public final class CourtOwnershipVerification {
    private CourtOwnershipVerification() {}

    public static void verify(ServerLevel level) {
        var first = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "FirstDuelist"));
        var second = FakePlayerFactory.get(level, new GameProfile(UUID.randomUUID(), "SecondDuelist"));
        first.moveTo(.5, 70, 26.5);
        second.moveTo(1.5, 70, 26.5);
        var left = new TrialGuard(TrialGuard.type(), level);
        var right = new TrialGuard(TrialGuard.type(), level);
        left.moveTo(.5, 70, 25.5);
        right.moveTo(1.5, 70, 25.5);
        left.challenge(first, false);
        right.challenge(second, true);
        var sources = level.damageSources();
        float hp = left.getHealth();
        if (left.hurt(sources.playerAttack(second), 4) || right.hurt(sources.playerAttack(first), 4)
                || left.getHealth() != hp || left.getTarget() != first || right.getTarget() != second) {
            throw new AssertionError("Cross-duel attack");
        }
        if (!left.hurt(sources.playerAttack(first), 4) || !right.hurt(sources.playerAttack(second), 4)
                || left.getHealth() >= hp || left.advanced() || !right.advanced()) {
            throw new AssertionError("Personal melee hit");
        }
        if (second.hurt(sources.mobAttack(left), 3)) throw new AssertionError("Guard hit a spectator");
        System.out.println("COURT_TWO_IDENTITIES_PASS");
    }
}
