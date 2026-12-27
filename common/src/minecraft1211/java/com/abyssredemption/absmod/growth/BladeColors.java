package com.abyssredemption.absmod.growth;

import java.util.Objects;
import java.util.function.BiConsumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;

/** Personal cosmetic preference. No weapon, geode, advancement, effect or team data is written here. */
public final class BladeColors {
    private static final String KEY = "absmod:blade_color";
    private static final ResourceLocation[] GOALS = {
            goal("dawn"), goal("ember"), goal("star"), goal("aurora")
    };
    private static BiConsumer<ServerPlayer, BladeColor> changed = (owner, color) -> {};

    private BladeColors() {}

    private static ResourceLocation goal(String name) {
        return ResourceLocation.fromNamespaceAndPath("absmod", "progression/survey/" + name);
    }

    /** Platform code sends only the effective color to the selecting owner on explicit changes. */
    public static void bindChanged(BiConsumer<ServerPlayer, BladeColor> listener) {
        changed = Objects.requireNonNull(listener);
    }

    static void notifyChanged(ServerPlayer owner, BladeColor choice) {
        changed.accept(owner, choice);
    }

    private static int requires(BladeColor choice) {
        return switch (choice) {
            case ORIGINAL -> 0;
            case DAWN -> 1;
            case EMBER -> 2;
            case TIDE -> 4;
            case AURORA -> 15;
        };
    }

    /** Lower four bits describe known definitions. Upper four describe completed personal criteria. */
    private static int progress(ServerPlayer player, int requested) {
        int flags = 0;
        for (int i = 0; i < GOALS.length; ++i) {
            int bit = 1 << i;
            if ((requested & bit) == 0) continue;
            var holder = player.server.getAdvancements().get(GOALS[i]);
            if (holder == null || holder.value().criteria().size() != 1 || !holder.value().criteria().containsKey("complete"))
                continue;
            flags |= bit;
            if (player.getAdvancements().getOrStartProgress(holder).isDone()) flags |= bit << 4;
        }
        return flags;
    }

    private static boolean valid(CompoundTag data) {
        if (!data.contains(Player.PERSISTED_NBT_TAG)) return true;
        if (!data.contains(Player.PERSISTED_NBT_TAG, Tag.TAG_COMPOUND)) return false;
        var saved = data.getCompound(Player.PERSISTED_NBT_TAG);
        return !saved.contains(KEY) || saved.contains(KEY, Tag.TAG_STRING);
    }

    /** Use the original appearance when a definition or criterion is unavailable. Keep the preference intact. */
    public static BladeColor selected(ServerPlayer player) {
        var saved = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        var preference = BladeColor.byKey(saved.getString(KEY));
        int needed = requires(preference);
        if (needed == 0) return BladeColor.ORIGINAL;
        return (progress(player, needed) >>> 4) == needed ? preference : BladeColor.ORIGINAL;
    }

    /** The menu gets a single atomic short. Unknown strings never leave the owner's saved data. */
    static record Palette(int bits) {
        static final int FALLBACK = 1 << 13, READ_ONLY = 1 << 14;

        boolean available(BladeColor color) { return (bits & (1 << color.id())) != 0; }
        boolean unlocked(BladeColor color) { return (bits & (1 << (color.id() + 5))) != 0; }
        BladeColor selected() { return BladeColor.byId((bits >>> 10) & 7); }
        boolean fallback() { return (bits & FALLBACK) != 0; }
        boolean writable() { return (bits & READ_ONLY) == 0; }
        boolean canSelect(BladeColor color) {
            return writable() && unlocked(color) && (color != selected() || fallback());
        }
    }

    static Palette resolve(int flags, String key, boolean writable) {
        int known = flags & 15;
        int earned = known & (flags >>> 4);
        int bits = writable ? 0 : Palette.READ_ONLY;
        for (var candidate : BladeColor.values()) {
            int required = requires(candidate);
            if ((known & required) == required) bits |= 1 << candidate.id();
            if ((earned & required) == required) bits |= 1 << (candidate.id() + 5);
        }
        var preference = BladeColor.byKey(key);
        if (!writable || !preference.key().equals(key) || (earned & requires(preference)) != requires(preference)) {
            bits |= Palette.FALLBACK;
        } else {
            bits |= preference.id() << 10;
        }
        return new Palette(bits);
    }

    static Palette palette(ServerPlayer player) {
        var data = player.getPersistentData();
        var saved = data.getCompound(Player.PERSISTED_NBT_TAG);
        String key = saved.contains(KEY) ? saved.getString(KEY) : BladeColor.ORIGINAL.key();
        return resolve(progress(player, 15), key, valid(data));
    }

    /** Only the menu owner can explicitly replace the preference. Recheck unlocks at the time of the click. */
    static boolean choose(ServerPlayer player, Palette shown, BladeColor color) {
        if (!shown.canSelect(color) || !shown.equals(palette(player))) return false;
        var data = player.getPersistentData();
        var saved = data.getCompound(Player.PERSISTED_NBT_TAG);
        if (color == BladeColor.ORIGINAL) saved.remove(KEY);
        else saved.putString(KEY, color.key());
        data.put(Player.PERSISTED_NBT_TAG, saved);
        return true;
    }
}
