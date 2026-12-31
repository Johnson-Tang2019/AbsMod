package com.abyssredemption.absmod.commission;

import static com.abyssredemption.absmod.commission.JourneyHints.text;

import com.abyssredemption.absmod.garden.SpringFishing;
import com.abyssredemption.absmod.garden.SpringSupper;

import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;

/** Show the next action for the actual fish being served and the recipes still missing. */
final class SupperHints {
    private SupperHints() {}

    static Component hint(ServerPlayer p, String key) {
        if (p.gameMode.getGameModeForPlayer() != GameType.SURVIVAL) return text("spring_tray.mode");
        if (p.level().dimension() != Level.OVERWORLD) return text("travel.overworld");
        var status = SpringSupper.status(p);
        if (status == null) {
            if (SpringFishing.remaining(p, Items.COD) > 0
                    || SpringFishing.remaining(p, Items.SALMON) > 0)
                return FishingHints.hint(p, "spring_fishing.steam");
            return text("spring_supper.catch");
        }
        if (!status.drink()) {
            if (key.equals("spring_supper.lantern") || key.equals("spring_supper.cat"))
                return text(key);
            return text(
                    status.cod() ? "spring_supper.cod" : "spring_supper.salmon", status.seconds());
        }
        if (key.equals("spring_supper.menu")) {
            int flags = SpringSupper.combinations(p) >>> (status.cod() ? 0 : 2);
            if ((flags & 1) == 0) return text("spring_supper.tea", status.seconds());
            if ((flags & 2) == 0) return text("spring_supper.cordial", status.seconds());
            return text(status.cod() ? "spring_supper.next_salmon" : "spring_supper.next_cod");
        }
        if (key.equals("spring_supper.cat")) {
            if (!status.cat()) return text("spring_supper.retry");
            if (!status.seated()) return text("spring_supper.seat");
        }
        if (key.equals("spring_supper.lantern")) {
            if (!status.sameNight()) return text("spring_supper.retry_lamp");
            if (!status.near()) return text("spring_supper.return");
            if (!status.light()) return text("spring_supper.equip");
        }
        if (key.equals("spring_supper.tea") || key.equals("spring_supper.cordial"))
            return text(key, status.seconds());
        return text("spring_supper.drink", status.seconds());
    }
}
