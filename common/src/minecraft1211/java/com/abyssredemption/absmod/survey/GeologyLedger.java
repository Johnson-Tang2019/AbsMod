package com.abyssredemption.absmod.survey;

import com.abyssredemption.absmod.survey.GeologyNotes.Entry;
import com.abyssredemption.absmod.survey.GeologyNotes.Ore;
import java.util.EnumMap;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.player.Player;

/** Strict, bounded version-one rows. Unknown keys or types protect the entire original notebook. */
final class GeologyLedger {
    static final String KEY = "absmod:geology";
    private static final int FORMAT = 1;
    private static final Set<String> NUMBERS = Set.of("count", "lowest", "highest", "last",
            "plain", "silk", "fortune", "echoes");

    private GeologyLedger() {}

    @Nullable
    static GeologyNotes read(CompoundTag root) {
        if (!root.contains(Player.PERSISTED_NBT_TAG)) return GeologyNotes.EMPTY;
        if (!root.contains(Player.PERSISTED_NBT_TAG, Tag.TAG_COMPOUND)) return null;
        var saved = root.getCompound(Player.PERSISTED_NBT_TAG);
        if (!saved.contains(KEY)) return GeologyNotes.EMPTY;
        if (!saved.contains(KEY, Tag.TAG_COMPOUND)) return null;
        var book = saved.getCompound(KEY);
        if (!book.contains("version", Tag.TAG_INT) || book.getInt("version") != FORMAT) return null;
        var entries = new EnumMap<Ore, Entry>(Ore.class);
        for (var ore : Ore.values()) {
            String key = ore.key();
            if (!book.contains(key)) continue;
            if (!book.contains(key, Tag.TAG_COMPOUND)) return null;
            var data = book.getCompound(key);
            if (data.size() != NUMBERS.size() + 1 || !data.contains("biome", Tag.TAG_STRING)) return null;
            for (var number : NUMBERS) if (!data.contains(number, Tag.TAG_INT)) return null;
            try {
                entries.put(ore, new Entry(data.getInt("count"), data.getInt("lowest"), data.getInt("highest"),
                        data.getInt("last"), data.getString("biome"), data.getInt("plain"),
                        data.getInt("silk"), data.getInt("fortune"), data.getInt("echoes")));
            } catch (IllegalArgumentException invalid) {
                return null;
            }
        }
        return entries.isEmpty() || book.size() != entries.size() + 1 ? null : new GeologyNotes(entries);
    }

    static boolean save(CompoundTag root, GeologyNotes expected, GeologyNotes next) {
        if (expected == null || next == null || next.found() == 0 || !expected.equals(read(root))) return false;
        var book = new CompoundTag();
        book.putInt("version", FORMAT);
        next.entries().forEach((ore, entry) -> {
            var data = new CompoundTag();
            data.putInt("count", entry.count());
            data.putInt("lowest", entry.lowest());
            data.putInt("highest", entry.highest());
            data.putInt("last", entry.last());
            data.putString("biome", entry.biome());
            data.putInt("plain", entry.plain());
            data.putInt("silk", entry.silk());
            data.putInt("fortune", entry.fortune());
            data.putInt("echoes", entry.echoes());
            book.put(ore.key(), data);
        });
        var saved = root.getCompound(Player.PERSISTED_NBT_TAG);
        saved.put(KEY, book);
        root.put(Player.PERSISTED_NBT_TAG, saved);
        return true;
    }
}
