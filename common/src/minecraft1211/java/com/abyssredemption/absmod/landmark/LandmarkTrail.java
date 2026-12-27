package com.abyssredemption.absmod.landmark;

import com.abyssredemption.absmod.registry.ModItems;
import com.abyssredemption.absmod.spirit.BladeAdvancements;
import com.mojang.brigadier.CommandDispatcher;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

/** A personal compass overlay. Only confirmed destinations are saved, never unfinished searches. */
public final class LandmarkTrail {
    private static final String ROOT = "absmod:landmark_trail";
    private static final String TEXT = "trail.absmod.";
    private static final String[] BEARINGS = {
            "ahead", "ahead_right", "right", "behind_right", "behind", "behind_left", "left", "ahead_left"
    };
    private static final int HISTORY = 4;
    private static final int FEEDBACK_TICKS = 40;
    private static final int BATCH = 96;
    private static final long BUDGET_NS = 2_000_000L;
    private record Request(Landmark site, LandmarkSearch search, int started) {}
    private final LinkedHashMap<UUID, Request> pending = new LinkedHashMap<>();
    private final Map<UUID, Integer> feedbackUntil = new HashMap<>();

    public void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        var root = Commands.literal("absmod-trail");
        for (var site : Landmark.values()) {
            root.then(Commands.literal(site.getSerializedName())
                    .executes(ctx -> start(ctx.getSource().getPlayerOrException(), site)));
        }
        root.then(Commands.literal("stop").executes(ctx -> select(ctx.getSource().getPlayerOrException(), 0)));
        dispatcher.register(root);
    }

    public int select(ServerPlayer player, int selection) {
        if (selection < 0 || selection > Landmark.values().length) return 0;
        if (selection > 0) return start(player, Landmark.values()[selection - 1]);
        cancel(player.getUUID());
        var trail = data(player, false);
        if (trail != null) {
            trail.remove("Site");
            trail.remove("Entrance");
        }
        message(player, Component.translatable(TEXT + "stopped"));
        return 1;
    }

    private static void message(ServerPlayer player, Component text) {
        player.sendSystemMessage(text);
        if (player.getChatVisibility() == net.minecraft.world.entity.player.ChatVisiblity.HIDDEN)
            player.displayClientMessage(text, true);
    }

    private static CompoundTag data(ServerPlayer player, boolean create) {
        var root = player.getPersistentData();
        if (!create && !root.contains(Player.PERSISTED_NBT_TAG, Tag.TAG_COMPOUND)) return null;
        var kept = root.getCompound(Player.PERSISTED_NBT_TAG);
        if (!create && !kept.contains(ROOT, Tag.TAG_COMPOUND)) return null;
        var trail = kept.getCompound(ROOT);
        if (create) {
            kept.put(ROOT, trail);
            root.put(Player.PERSISTED_NBT_TAG, kept);
        }
        return trail;
    }

    private static int fail(ServerPlayer player, String reason) {
        message(player, Component.translatable(TEXT + reason));
        return 0;
    }

    private int start(ServerPlayer player, Landmark site) {
        if (player.isSpectator() || !player.getMainHandItem().is(ModItems.FIELD_GUIDE.get())
                || !player.getOffhandItem().is(Items.COMPASS)) return fail(player, "hands");
        var level = player.serverLevel();
        if (!level.dimension().equals(Level.OVERWORLD)) return fail(player, "world");
        if (!player.server.getWorldData().worldGenOptions().generateStructures()) return fail(player, "disabled");
        if (pending.containsKey(player.getUUID())) return fail(player, "busy");
        Set<Long> skip = new HashSet<>();
        var previous = data(player, false);
        if (previous != null) {
            for (long pos : previous.getLongArray(site.getSerializedName())) skip.add(pos);
        }
        var search = new LandmarkSearch(level, site, player.blockPosition(), skip);
        if (search.done()) return fail(player, "disabled");
        pending.put(player.getUUID(), new Request(site, search, player.server.getTickCount()));
        message(player, Component.translatable(TEXT + "searching", Component.translatable(site.title())));
        return 1;
    }

    public void cancel(UUID player) {
        pending.remove(player);
        clearFeedback(player);
    }

    /** Yield the compass line to explicit chest probes without delaying arrival detection. */
    public void chestFeedback(ServerPlayer player) {
        feedbackUntil.put(player.getUUID(), player.server.getTickCount() + FEEDBACK_TICKS);
    }

    public void clearFeedback(UUID player) {
        feedbackUntil.remove(player);
    }

    public void clear() {
        pending.clear();
        feedbackUntil.clear();
    }

    private static void finish(ServerPlayer player, Request request) {
        var target = request.search().result();
        if (target == null) {
            fail(player, "missing");
            return;
        }
        var saved = data(player, true);
        String key = request.site().getSerializedName();
        long pos = target.entrance().asLong();
        var history = saved.getLongArray(key);
        long[] updated = new long[Math.min(HISTORY, history.length + 1)];
        updated[0] = pos;
        System.arraycopy(history, 0, updated, 1, updated.length - 1);
        saved.putLongArray(key, updated);
        saved.putString("Site", key);
        saved.putLong("Entrance", pos);
        message(player, Component.translatable(TEXT + "found", Component.translatable(request.site().title()),
                distance(player, target.entrance())));
        BladeAdvancements.award(player, "follow_the_compass");
    }

    public void tick(MinecraftServer server) {
        // A single shared time slice bounds total work when several players use their books together.
        if (!pending.isEmpty()) {
            long deadline = System.nanoTime() + BUDGET_NS;
            int idle = 0;
            for (int i = 0; i < BATCH && !pending.isEmpty() && idle < pending.size(); i++) {
                var entry = pending.pollFirstEntry();
                var request = entry.getValue();
                var player = server.getPlayerList().getPlayer(entry.getKey());
                if (player == null || player.level().dimension() != Level.OVERWORLD) continue;
                if (server.getTickCount() - request.started() > 1200) {
                    fail(player, "missing");
                    continue;
                }
                if (request.search().waiting()) idle++;
                else {
                    idle = 0;
                    request.search().step();
                }
                if (request.search().done()) finish(player, request);
                else pending.put(entry.getKey(), request);
                if (System.nanoTime() >= deadline) break;
            }
        }
        if (server.getTickCount() % 10 == 0) {
            feedbackUntil.values().removeIf(until -> server.getTickCount() - until >= 0);
            for (var player : server.getPlayerList().getPlayers()) guide(player);
        }
    }

    private static int distance(ServerPlayer player, BlockPos pos) {
        return (int) Math.round(Math.hypot(pos.getX() + 0.5 - player.getX(), pos.getZ() + 0.5 - player.getZ()));
    }

    static String bearing(double dx, double dz, float yaw) {
        double angle = Math.toDegrees(Math.atan2(-dx, dz)) - yaw;
        return BEARINGS[Math.floorMod((int) Math.floor((angle + 22.5) / 45.0), BEARINGS.length)];
    }

    private void guide(ServerPlayer player) {
        if (player.level().dimension() != Level.OVERWORLD || !player.isAlive() || player.isSpectator()
                || !player.isHolding(Items.COMPASS)) return;
        var trail = data(player, false);
        if (trail == null || !trail.contains("Entrance", Tag.TAG_LONG)) return;
        String name = trail.getString("Site");
        for (var site : Landmark.values()) {
            if (!site.getSerializedName().equals(name)) continue;
            var target = BlockPos.of(trail.getLong("Entrance"));
            int distance = distance(player, target);
            var title = Component.translatable(site.title());
            if (distance <= 28 && Math.abs(target.getY() - player.getY()) < 24) {
                var start = player.serverLevel().structureManager().getStructureWithPieceAt(player.blockPosition(),
                        holder -> holder.is(LandmarkSearch.key(site)));
                if (start.isValid() && start.getBoundingBox().isInside(target)) {
                    trail.remove("Site");
                    trail.remove("Entrance");
                    message(player, Component.translatable(TEXT + "arrived", title));
                    BladeAdvancements.award(player, "at_the_threshold");
                    return;
                }
            }
            if (feedbackUntil.containsKey(player.getUUID())) return;
            String direction = distance <= 2 ? "near" : bearing(target.getX() + 0.5 - player.getX(),
                    target.getZ() + 0.5 - player.getZ(), player.getYRot());
            player.displayClientMessage(Component.translatable(TEXT + "bearing", title,
                    Component.translatable(TEXT + direction), distance), true);
            return;
        }
    }
}
