package com.abyssredemption.absmod.commission;

import com.abyssredemption.absmod.network.JourneyPinPayload;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.IntStream;
import net.minecraft.nbt.Tag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/** One stable advancement ID per owner. Never serialize GUI ordinals, translated text or a party ID. */
public final class JourneyPins {
    private static final String KEY = "absmod:journey_pin";
    private static final int SET = 128, CLEAR = 256, ROWS = 6;
    private static final List<JourneyLog.Entry> ENTRIES = JourneyLog.PAGES.stream().flatMap(List::stream).toList();
    private static final Map<String, Integer> INDICES = IntStream.range(0, ENTRIES.size()).boxed()
            .collect(Collectors.toUnmodifiableMap(i -> ENTRIES.get(i).advancement().toString(), i -> i));

    private JourneyPins() {}

    static int action(int page, int row, boolean clear) {
        if (page < 0 || page >= JourneyLog.PAGES.size() || row < 0 || row >= JourneyLog.PAGES.get(page).size()) return -1;
        return (clear ? CLEAR : SET) + page * ROWS + row;
    }

    static boolean change(ServerPlayer player, int button) {
        boolean clear = button >= CLEAR;
        int ordinal = button - (clear ? CLEAR : SET);
        if (ordinal < 0 || ordinal >= ENTRIES.size()) return false;
        var entry = ENTRIES.get(ordinal);
        if (clear) {
            if (index(player) != ordinal) return false;
            forget(player);
            return true;
        }
        if (JourneyLog.status(player, entry.advancement()) != JourneyLog.Status.OPEN) return false;
        var data = player.getPersistentData();
        var saved = data.getCompound(Player.PERSISTED_NBT_TAG);
        saved.putString(KEY, entry.advancement().toString());
        data.put(Player.PERSISTED_NBT_TAG, saved);
        return true;
    }

    private static void forget(ServerPlayer player) {
        player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).remove(KEY);
    }

    /** Read-only for future observers. Missing datapack entries remain dormant without losing their ID. */
    public static int index(ServerPlayer player) {
        var tag = player.getPersistentData();
        if (!tag.contains(Player.PERSISTED_NBT_TAG, Tag.TAG_COMPOUND)) return -1;
        return INDICES.getOrDefault(tag.getCompound(Player.PERSISTED_NBT_TAG).getString(KEY), -1);
    }

    /** Runs on the logical server for the owner only. Completion clears the bookmark without any awards. */
    public static JourneyPinPayload refresh(ServerPlayer player) {
        int ordinal = index(player);
        if (ordinal < 0) return JourneyPinPayload.EMPTY;
        var entry = ENTRIES.get(ordinal);
        var status = JourneyLog.status(player, entry.advancement());
        if (status == JourneyLog.Status.EARNED) forget(player);
        if (status != JourneyLog.Status.OPEN) return JourneyPinPayload.EMPTY;
        return new JourneyPinPayload(ordinal / ROWS, ordinal % ROWS, JourneyHints.hint(player, entry));
    }
}
