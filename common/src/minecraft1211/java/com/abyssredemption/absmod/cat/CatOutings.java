package com.abyssredemption.absmod.cat;

import com.abyssredemption.absmod.landmark.Landmark;
import com.abyssredemption.absmod.landmark.LandmarkVisit;
import com.abyssredemption.absmod.spirit.BladeAdvancements;
import java.util.UUID;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.animal.Cat;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

/** A private postcard album. Only a successful brush and a later real rest can make a card. */
public final class CatOutings {
    private static final String KEY = "absmod:cat_outings";
    private static final String PENDING = "pending";
    private static final String ALBUM = "album";

    private CatOutings() {}

    static Component text(String key, Object... args) {
        return Component.translatable("outings.absmod." + key, args);
    }

    record Book(CompoundTag pending, CompoundTag album) {
        boolean waiting(Landmark site) { return pending.contains(site.getSerializedName(), Tag.TAG_LONG); }
        boolean saved(Landmark site) { return album.contains(site.getSerializedName(), Tag.TAG_LONG); }
        int size() {
            int count = 0;
            for (var site : Landmark.values()) if (saved(site)) count++;
            return count;
        }
    }

    private static Book read(ServerPlayer player, UUID cat) {
        var row = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG)
                .getCompound(KEY).getCompound(cat.toString());
        return new Book(row.getCompound(PENDING), row.getCompound(ALBUM));
    }

    private static void save(ServerPlayer player, UUID cat, Book book) {
        var root = player.getPersistentData();
        var kept = root.getCompound(Player.PERSISTED_NBT_TAG);
        var cats = kept.getCompound(KEY);
        var row = cats.getCompound(cat.toString());
        row.put(PENDING, book.pending());
        row.put(ALBUM, book.album());
        cats.put(cat.toString(), row);
        kept.put(KEY, cats);
        root.put(Player.PERSISTED_NBT_TAG, kept);
    }

    /** Do not select, recall, move, feed, or change the cat's orders. */
    public static void brushed(ServerPlayer player, Cat cat) {
        if (CatLife.nearby(player, cat.getUUID()) != cat || player.distanceToSqr(cat) > 16) return;
        var site = LandmarkVisit.together(player, cat.blockPosition()).orElse(null);
        if (site == null) return;
        var id = cat.getUUID();
        var store = CatLife.store(player);
        store.observe(player, cat);
        var book = reconcile(player, id);
        var title = Component.translatable(site.title());
        if (book.saved(site) || book.waiting(site)) {
            player.displayClientMessage(text(book.saved(site) ? "already" : "waiting", title), true);
            return;
        }
        var earlier = store.visit(player.getUUID(), id);
        long now = player.server.overworld().getGameTime();
        book.pending().putLong(site.getSerializedName(), earlier == null ? now : Math.max(now, earlier.time()));
        save(player, id, book);
        player.sendSystemMessage(text("found", cat.getDisplayName(), title));
    }

    /** An owner who was offline at arrival can also reconcile the existing rest receipt via the bell. */
    static Book reconcile(ServerPlayer player, UUID cat) {
        var book = read(player, cat);
        if (book.pending().isEmpty() || !LandmarkVisit.eligible(player)) return book;
        var store = CatLife.store(player);
        var visit = store.visit(player.getUUID(), cat);
        if (visit == null || !visit.owner().equals(player.getUUID()) || !visit.cat().equals(cat)
                || visit.spot().dimension() != Level.OVERWORLD || visit.time() > player.server.overworld().getGameTime()) {
            return book;
        }
        int added = 0;
        for (var site : Landmark.values()) {
            String id = site.getSerializedName();
            if (!book.waiting(site) || book.saved(site) || visit.time() <= book.pending().getLong(id)) continue;
            book.pending().remove(id);
            book.album().putLong(id, visit.time());
            added++;
        }
        if (added > 0) {
            save(player, cat, book);
            BladeAdvancements.award(player, "outings/first");
            if (book.size() == Landmark.values().length) BladeAdvancements.award(player, "outings/album");
            var name = CatLife.name(store.observation(player.getUUID(), cat));
            player.sendSystemMessage(text("returned", name, added, book.size(), Landmark.values().length));
        }
        return book;
    }
}
