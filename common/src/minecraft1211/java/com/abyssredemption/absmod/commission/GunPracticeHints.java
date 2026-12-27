package com.abyssredemption.absmod.commission;

import com.abyssredemption.absmod.combat.GunPractice;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;

import static com.abyssredemption.absmod.commission.JourneyHints.text;

/** Report only the owner's confirmed events, never a target name, location, or line of sight. */
final class GunPracticeHints {
    private GunPracticeHints() {}

    static Component hint(ServerPlayer player, String key) {
        var state = GunPractice.snapshot(player);
        if (!state.available()) return text("trial.optional");
        if (state.ammo() < 0) return text("hold.gun");
        if (state.pending()) return guide("wait");
        if (state.ammo() == 0) return guide("empty");
        return switch (key) {
            case "gun_practice.tempo" -> guide("tempo");
            case "gun_practice.switch" -> state.switchTicks() > 0
                    ? guide("switch", seconds(state.switchTicks())) : guide("first");
            case "gun_practice.loop" -> state.loopTicks() > 0
                    ? guide("loop", seconds(state.loopTicks())) : guide("two");
            case "gun_practice.follow" -> state.followTicks() > 0
                    ? guide("follow", seconds(state.followTicks())) : reload(state);
            case "gun_practice.reserve" -> state.ammo() > 3 ? guide("low", state.ammo()) : reload(state);
            default -> reload(state);
        };
    }

    private static Component reload(GunPractice.Snapshot state) {
        if (state.startTicks() > 0) return guide("reload", seconds(state.startTicks()));
        return guide(state.ammo() == 1 ? "empty" : "before");
    }

    private static int seconds(int ticks) { return (ticks + 19) / 20; }

    private static Component guide(String key, Object... values) {
        return text("gun_practice." + key, values);
    }
}
