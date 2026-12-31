package com.abyssredemption.absmod.commission;

import static com.abyssredemption.absmod.commission.JourneyHints.text;

import com.abyssredemption.absmod.survey.CrystalSounding;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;

/** A pin may summarize the player's tones, but cannot trigger another search. */
final class SoundingHints {
    private SoundingHints() {}

    static Component hint(ServerPlayer player, String key) {
        if (player.gameMode.getGameModeForPlayer() != GameType.SURVIVAL) return text("spring_tray.mode");
        if (player.level().dimension() != Level.OVERWORLD) return text("travel.overworld");
        if (key.equals("sounding.sow")) {
            if (JourneyLog.earned(player, "sounding/cluster")) return text(key);
            key = "sounding.cluster";
        }
        if (!player.getMainHandItem().is(Items.COPPER_INGOT) || !player.getOffhandItem().is(Items.STICK))
            return text("sounding.tools");
        if (key.equals("sounding.chord")) {
            int tones = CrystalSounding.tones(player);
            if (tones > 0) return text("sounding.part", Integer.bitCount(tones),
                    Component.translatable("sounding.absmod." + ((tones & 1) == 0 ? "basalt"
                            : (tones & 2) == 0 ? "calcite" : "amethyst")));
        }
        return text(key);
    }
}
