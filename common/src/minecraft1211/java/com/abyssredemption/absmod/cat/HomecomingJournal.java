package com.abyssredemption.absmod.cat;

import com.abyssredemption.absmod.cat.CatJournalMenu.Control;
import com.abyssredemption.absmod.cat.CatJournalMenu.Row;
import com.abyssredemption.absmod.item.FieldGuideItem;
import com.abyssredemption.absmod.survey.Homecoming;
import com.abyssredemption.absmod.survey.Homecoming.Snapshot;
import com.abyssredemption.absmod.item.Petalweaver;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;

/** The opal opens a private, read-only snapshot. No UUID or other player's inventory is sent. */
public final class HomecomingJournal {
    private HomecomingJournal() {}

    public static boolean matches(Player player, InteractionHand hand) {
        return hand == InteractionHand.MAIN_HAND && !player.isShiftKeyDown()
                && player.getMainHandItem().getItem() instanceof FieldGuideItem
                && BuiltInRegistries.ITEM.getKey(player.getOffhandItem().getItem()).equals(Petalweaver.id("dawn_opal"));
    }

    private static Component text(String key, Object... args) {
        return Component.translatable("homecoming.absmod.ui." + key, args);
    }

    private static Component location(ServerPlayer player, Snapshot trip) {
        if (trip.stage() == 0 || trip.role() == null) return text("none");
        int slot = Homecoming.slot(player);
        var where = switch (slot) {
            case -2 -> text("duplicate");
            case -1 -> text(trip.stage() == 2 ? "stored" : "missing");
            case 40 -> text("offhand");
            default -> Homecoming.inventoryLabel(slot);
        };
        return text("location", text("role." + trip.role().name().toLowerCase(Locale.ROOT)), where);
    }

    public static void open(ServerPlayer player) {
        if (!player.isAlive() || player.isSpectator() || !matches(player, InteractionHand.MAIN_HAND)) return;
        var trip = Homecoming.snapshot(player);
        if (!trip.available()) {
            CatJournalMenu.show(player, text("title"), text("unavailable"), List.of(), List.of());
            return;
        }
        var rows = new ArrayList<Row>();
        for (int step = 0; step < 3; ++step) {
            String note = step < trip.stage() ? "done" : step == trip.stage() ? "now" : "later";
            rows.add(new Row(text("stop." + step), text(note + "." + step), null));
        }
        rows.add(new Row(text("weapon"), location(player, trip), null));
        var result = trip.completions() == 0 ? text("empty")
                : text("times", Homecoming.seconds(trip.lastTicks()), Homecoming.seconds(trip.bestTicks()));
        rows.add(new Row(text("records"), result, null));
        var summary = text("stage." + trip.stage(), trip.completions(), Homecoming.seconds(trip.elapsedTicks()));
        CatJournalMenu.show(player, text("title"), summary, rows,
                List.of(new Control(text("refresh"), () -> open(player))));
    }
}
