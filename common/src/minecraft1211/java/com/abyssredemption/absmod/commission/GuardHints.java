package com.abyssredemption.absmod.commission;

import com.abyssredemption.absmod.arena.CherryArena;
import com.abyssredemption.absmod.growth.ListeningGuard;
import com.abyssredemption.absmod.growth.MineralStep;
import com.abyssredemption.absmod.growth.MineralSteps;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

/** Keep the live response window ahead of generic equipment and cooldown advice. */
final class GuardHints {
    private GuardHints() {}

    private static Component text(String id, Object... args) {
        return JourneyHints.text("listening_guard." + id, args);
    }

    static Component hint(ServerPlayer player, String key) {
        if (player.level().dimension() == CherryArena.DIMENSION) return JourneyHints.text("travel.arena");
        var state = ListeningGuard.snapshot(player);
        if (state.answerTicks() > 0 && key.equals("listening_guard.answer"))
            return text("answer", (state.answerTicks() + 19) / 20);
        if (state.stanceTicks() > 0) return text("front");
        if (!ListeningGuard.holdsBlade(player.getMainHandItem())) return text("weapon");
        if (!player.getOffhandItem().isEmpty()) return text("empty");
        if (state.cooldownTicks() > 0) return text("wait", (state.cooldownTicks() + 19) / 20);
        if (key.equals("listening_guard.night")) {
            long time = Math.floorMod(player.level().getDayTime(), 24000);
            if (player.level().dimension() != Level.OVERWORLD || time < 13000 || time >= 23000
                    || !player.level().canSeeSky(net.minecraft.core.BlockPos.containing(player.getEyePosition())))
                return text("night");
        }
        if (!player.onGround() || player.isInWater() || player.isPassenger() || player.isShiftKeyDown()
                || player.isUsingItem()) return text("steady");
        if (key.equals("listening_guard.sidestep")) {
            var step = MineralSteps.snapshot(player);
            if (MineralStep.byId(step.mode()) == MineralStep.OFF) return text("pick");
            if (step.durationTicks() > 0) return text("guard");
            if (step.cooldownTicks() > 0) return JourneyHints.text("mineral_step.wait", (step.cooldownTicks() + 19) / 20);
            return text("step", Component.keybind("key.absmod.mineral_step"));
        }
        return text(key.equals("listening_guard.steadfast") ? "twice" : "guard");
    }
}
