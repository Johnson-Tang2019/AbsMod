package com.abyssredemption.absmod.landmark;

import com.abyssredemption.absmod.landmark.TreasureRules.Book;
import java.util.HashMap;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/** Six leaves occupy four masks. Unreadable and future rows remain untouched. */
final class TreasureLedger {
    private static final String KEY = "absmod:treasure_hunt";
    private TreasureLedger() {}

    @Nullable
    static Book read(ServerPlayer player) {
        var data = player.getPersistentData();
        if (data.contains(Player.PERSISTED_NBT_TAG) && !data.contains(Player.PERSISTED_NBT_TAG, Tag.TAG_COMPOUND)) {
            return null;
        }
        var kept = data.getCompound(Player.PERSISTED_NBT_TAG);
        if (!kept.contains(KEY)) return TreasureRules.EMPTY;
        if (!kept.contains(KEY, Tag.TAG_COMPOUND)) return null;
        var row = kept.getCompound(KEY);
        if (!row.getAllKeys().equals(TreasureRules.FIELDS)) return null;
        var fields = new HashMap<String, Integer>();
        for (var key : TreasureRules.FIELDS) {
            if (!row.contains(key, Tag.TAG_INT)) return null;
            fields.put(key, row.getInt(key));
        }
        return TreasureRules.restore(fields);
    }

    static boolean replace(ServerPlayer player, Book shown, Book next) {
        if (shown == null || !next.valid() || next.revision() <= shown.revision() || !shown.equals(read(player))) {
            return false;
        }
        var data = player.getPersistentData();
        var kept = data.getCompound(Player.PERSISTED_NBT_TAG);
        var row = new CompoundTag();
        row.putInt("version", 1);
        row.putInt("selected", next.selected());
        row.putInt("riddles", next.riddles());
        row.putInt("traces", next.traces());
        row.putInt("attuned", next.attuned());
        row.putInt("cleared", next.cleared());
        row.putInt("revision", next.revision());
        kept.put(KEY, row);
        data.put(Player.PERSISTED_NBT_TAG, kept);
        return true;
    }
}
