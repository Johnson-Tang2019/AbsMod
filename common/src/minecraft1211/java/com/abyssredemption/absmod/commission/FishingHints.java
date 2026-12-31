package com.abyssredemption.absmod.commission;

import static com.abyssredemption.absmod.commission.JourneyHints.text;

import com.abyssredemption.absmod.garden.SpringFishing;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;

/** A fishing pin reports the player's live opportunities without extending their timers. */
final class FishingHints {
    private FishingHints() {}

    static Component hint(ServerPlayer player, String key) {
        if (player.gameMode.getGameModeForPlayer() != GameType.SURVIVAL) return text("spring_tray.mode");
        if (player.level().dimension() != Level.OVERWORLD) return text("travel.overworld");
        int cod = SpringFishing.remaining(player, Items.COD);
        int salmon = SpringFishing.remaining(player, Items.SALMON);
        if (key.equals("spring_fishing.gift") && cod > 0) return text("spring_fishing.share", cod);
        if (key.equals("spring_fishing.steam") && Math.max(cod, salmon) > 0) {
            boolean useCod = salmon == 0 || cod > 0 && player.getOffhandItem().is(Items.COD);
            return text(useCod ? "spring_fishing.cod" : "spring_fishing.salmon", useCod ? cod : salmon);
        }
        if (!player.getMainHandItem().is(Items.FISHING_ROD)) return text("spring_fishing.rod");
        int remaining = SpringFishing.pairSeconds(player);
        if (key.equals("spring_fishing.pair") && remaining > 0) return text("spring_fishing.another", remaining);
        return text(key);
    }
}
