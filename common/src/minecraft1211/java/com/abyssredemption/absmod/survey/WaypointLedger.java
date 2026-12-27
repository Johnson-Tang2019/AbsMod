package com.abyssredemption.absmod.survey;

import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

/** Markers belong to the person and dimension. Warmup and cooldown never live on tradeable items. */
final class WaypointLedger {
    private static final String KEY = "absmod:waypoints";
    private static final String READY = "shuttle_ready";
    private static final String PEACE = "peace_after";
    private static final String STOPS = "stops";

    private WaypointLedger() {}

    static long now(ServerPlayer player) {
        return player.server.overworld().getGameTime();
    }

    private static String here(ServerPlayer player) {
        return player.level().dimension().location().toString();
    }

    private static CompoundTag read(ServerPlayer player) {
        return player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getCompound(KEY);
    }

    private static void save(ServerPlayer player, CompoundTag ledger) {
        var data = player.getPersistentData();
        var kept = data.getCompound(Player.PERSISTED_NBT_TAG);
        kept.put(KEY, ledger);
        data.put(Player.PERSISTED_NBT_TAG, kept);
    }

    @Nullable
    static BlockPos marked(ServerPlayer player) {
        return marked(player, player.level().dimension());
    }

    /** A ledger-only lookup for personal records. Never access the destination level or its chunks. */
    @Nullable
    static BlockPos marked(ServerPlayer player, ResourceKey<Level> realm) {
        var stops = read(player).getCompound(STOPS);
        String dimension = realm.location().toString();
        return stops.contains(dimension, Tag.TAG_LONG) ? BlockPos.of(stops.getLong(dimension)) : null;
    }

    static void mark(ServerPlayer player, BlockPos feet) {
        var ledger = read(player);
        var stops = ledger.getCompound(STOPS);
        stops.putLong(here(player), feet.asLong());
        ledger.put(STOPS, stops);
        save(player, ledger);
    }

    static void lock(ServerPlayer player, int ticks) {
        var ledger = read(player);
        ledger.putLong(READY, now(player) + ticks);
        save(player, ledger);
    }

    static long remaining(ServerPlayer player) {
        return Math.max(0, read(player).getLong(READY) - now(player));
    }

    static void combat(ServerPlayer player) {
        var ledger = read(player);
        ledger.putLong(PEACE, now(player) + 300);
        save(player, ledger);
    }

    static boolean fighting(ServerPlayer player) {
        return player.hurtTime > 0 || read(player).getLong(PEACE) > now(player);
    }
}
