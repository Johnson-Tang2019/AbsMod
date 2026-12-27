package com.abyssredemption.absmod.spirit;

import java.util.Set;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/** Fixed-size entries, no serialized invitations, player names, item snapshots or positions. */
final class PicnicLedger {
    private static final String KEY = "absmod:picnics";
    private static final int MAX_SOULS = 256;
    private static final Set<String> FIELDS = Set.of("combinations", "wished", "paired", "camp", "moon", "latest");

    private PicnicLedger() {}

    @Nullable
    static Picnic.History read(ServerPlayer owner, UUID soul) {
        var root = owner.getPersistentData();
        if (root.contains(Player.PERSISTED_NBT_TAG) && !root.contains(Player.PERSISTED_NBT_TAG, Tag.TAG_COMPOUND)) return null;
        var saved = root.getCompound(Player.PERSISTED_NBT_TAG);
        if (saved.contains(KEY) && !saved.contains(KEY, Tag.TAG_COMPOUND)) return null;
        var album = saved.getCompound(KEY);
        String id = soul.toString();
        if (!album.contains(id)) return album.size() >= MAX_SOULS ? null : Picnic.History.EMPTY;
        if (!album.contains(id, Tag.TAG_COMPOUND)) return null;
        var row = album.getCompound(id);
        if (!row.getAllKeys().equals(FIELDS)) return null;
        for (var key : FIELDS) if (!row.contains(key, Tag.TAG_INT)) return null;
        var history = new Picnic.History(row.getInt("combinations"), row.getInt("wished"), row.getInt("paired"),
                row.getInt("camp"), row.getInt("moon"), row.getInt("latest"));
        return PicnicRules.valid(history.combinations(), history.wished(), history.paired(), history.camp(),
                history.moon(), history.latest()) ? history : null;
    }

    static void save(ServerPlayer owner, UUID soul, Picnic.History history) {
        var root = owner.getPersistentData();
        var saved = root.getCompound(Player.PERSISTED_NBT_TAG);
        var album = saved.getCompound(KEY);
        var row = new CompoundTag();
        row.putInt("combinations", history.combinations());
        row.putInt("wished", history.wished());
        row.putInt("paired", history.paired());
        row.putInt("camp", history.camp());
        row.putInt("moon", history.moon());
        row.putInt("latest", history.latest());
        album.put(soul.toString(), row);
        saved.put(KEY, album);
        root.put(Player.PERSISTED_NBT_TAG, saved);
    }
}
