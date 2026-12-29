package com.abyssredemption.absmod.commission;

import static com.abyssredemption.absmod.commission.JourneyHints.text;

import com.abyssredemption.absmod.spirit.Picnic;
import com.abyssredemption.absmod.survey.Homecoming;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.Level;

/** A pinned stamp never starts a trip. Follow the live trip even on an encore. */
final class HomecomingHints {
    private HomecomingHints() {}

    static Component hint(ServerPlayer player, String key) {
        var trip = Homecoming.snapshot(player);
        if (!trip.available()) return text("homecoming.protected");
        if (player.gameMode.getGameModeForPlayer() != net.minecraft.world.level.GameType.SURVIVAL) return text("homecoming.survival");
        if (player.level().dimension() != Level.OVERWORLD) return text("travel.overworld");
        if (trip.stage() == 2) {
            if (Picnic.needsNewInvitation(player)) return text("homecoming.reinvite");
            return PicnicHints.hint(player, key.equals("homecoming.wish") ? "picnic.wish" : "picnic.share");
        }
        if (trip.stage() == 1) {
            int slot = Homecoming.slot(player);
            if (slot == -2) return text("homecoming.duplicate");
            if (slot < 0) return text("homecoming.missing");
            if (slot == 40) return text("homecoming.equip");
            if (slot != player.getInventory().selected) return text("homecoming.slot", Homecoming.inventoryLabel(slot));
            return text("homecoming.win");
        }
        if (!Homecoming.ready(player, player.getOffhandItem())) return text("homecoming.prepare");
        return text(key.equals("homecoming.deep") ? "homecoming.deep" : "homecoming.mine");
    }
}
