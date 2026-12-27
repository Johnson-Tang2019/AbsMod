package com.abyssredemption.absmod.commission;

import com.abyssredemption.absmod.landmark.TreasureHunt;
import com.abyssredemption.absmod.landmark.TreasureLeaf;
import com.abyssredemption.absmod.landmark.TreasureRules;
import com.abyssredemption.absmod.registry.ModItems;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;

import static com.abyssredemption.absmod.commission.JourneyHints.has;
import static com.abyssredemption.absmod.commission.JourneyHints.text;

/** Point to the currently chosen puzzle without exposing an answer or initiating a search. */
final class TreasureHints {
    private TreasureHints() {}

    static Component hint(ServerPlayer player, String key) {
        var book = TreasureHunt.snapshot(player);
        if (book == null) return text("treasure.protected");
        if (player.gameMode.getGameModeForPlayer() != GameType.SURVIVAL) return text("treasure.survival");
        int index = book.selected();
        boolean books = key.equals("treasure.volumes");
        if (book.epilogue() || books && book.mainEnding()) return text("treasure.read");
        if (index < 0 || book.phase(index) == TreasureRules.Phase.DONE) {
            if (!has(player, ModItems.FIELD_GUIDE.get()) || !has(player, Items.SPYGLASS)) return text("treasure.gear");
            if (books) {
                for (int v = 0; v < TreasureRules.VOLUMES; v++) {
                    if (book.leaves(v) == 0) return text("treasure.book", v + 1);
                }
            }
            return text("treasure.choose", book.count());
        }
        var leaf = TreasureLeaf.at(index);
        return switch (book.phase(index)) {
            case RIDDLE -> text("treasure.guess");
            case TRACE -> player.level().dimension() == Level.OVERWORLD
                    ? text("treasure.visit", leaf.label()) : text("travel.overworld");
            case ATTUNE -> text("treasure.turn");
            case HUNT -> player.level().dimension() == Level.OVERWORLD
                    ? text("treasure.duel", Component.translatable("entity.absmod." + leaf.site().guardian().id()))
                    : text("travel.overworld");
            case DONE -> text("treasure.read");
        };
    }
}
