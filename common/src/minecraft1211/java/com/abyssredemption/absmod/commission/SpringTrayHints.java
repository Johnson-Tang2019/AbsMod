package com.abyssredemption.absmod.commission;

import static com.abyssredemption.absmod.commission.JourneyHints.text;

import com.abyssredemption.absmod.garden.SpringCrystalTray;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

/** Read the tray in reach only. No block searches or simulated interactions. */
final class SpringTrayHints {
    private SpringTrayHints() {}

    static Component hint(ServerPlayer player, String key) {
        if (player.gameMode.getGameModeForPlayer() != GameType.SURVIVAL) return text("spring_tray.mode");
        if (player.level().dimension() != Level.OVERWORLD) return text("travel.overworld");
        if (player.pick(player.blockInteractionRange(), 1, false) instanceof BlockHitResult hit
                && hit.getType() == HitResult.Type.BLOCK && player.level().hasChunkAt(hit.getBlockPos())) {
            var state = player.level().getBlockState(hit.getBlockPos());
            if (state.getBlock() instanceof SpringCrystalTray) {
                return text("spring_tray." + step(key, state.getValue(SpringCrystalTray.AGE),
                        state.getValue(SpringCrystalTray.TINTED), state.getValue(SpringCrystalTray.NOTES)));
            }
        }
        return text(key);
    }

    static String step(String key, int age, boolean tinted, int notes) {
        if (age == 0) return "seed";
        if (age < 3) return "wait";
        if (key.equals("spring_tray.harvest") && tinted) return "purple";
        if (!tinted && (key.equals("spring_tray.tint") || key.equals("spring_tray.harmony")
                || key.equals("spring_tray.blossom"))) return "tint";
        if (notes < 3 && (key.equals("spring_tray.harmony") || key.equals("spring_tray.chime"))) return "chime";
        return "collect";
    }
}
