package com.abyssredemption.absmod.commission;

import com.abyssredemption.absmod.commission.Commission.Route;
import com.abyssredemption.absmod.expedition.Expedition;
import com.abyssredemption.absmod.spirit.BladeAdvancements;
import java.util.List;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/** One player, three independent schedules. Keep counters and inventory in the same player save. */
public final class CommissionLedger {
    private static final String ROOT = "absmod_commissions";
    private static final String POINTS = "HuntPoints";
    private static final String STARTED = "Started";
    public static final int WAIT_TICKS = 12_000;
    public static final int VETERAN = 12;

    public enum Result { READY, SUCCESS, MISSING, SPACE, WAIT, STALE, SURVIVAL }

    private CommissionLedger() {}

    private static CompoundTag read(ServerPlayer player) {
        return player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getCompound(ROOT);
    }

    private static void write(ServerPlayer player, CompoundTag board) {
        var data = player.getPersistentData();
        var saved = data.getCompound(Player.PERSISTED_NBT_TAG);
        saved.put(ROOT, board);
        data.put(Player.PERSISTED_NBT_TAG, saved);
    }

    static void open(ServerPlayer player) {
        if (!Expedition.eligible(player)) return;
        var board = read(player);
        if (!board.getBoolean(STARTED)) {
            board.putBoolean(STARTED, true);
            write(player, board);
        }
        award(player, "open");
    }

    private static void award(ServerPlayer player, String path) {
        BladeAdvancements.award(player, "commissions/" + path);
    }

    private static long now(ServerPlayer player) { return player.server.overworld().getGameTime(); }

    static int completed(ServerPlayer player, Route route) {
        return Math.max(0, read(player).getInt(route.key()));
    }

    static int remaining(ServerPlayer player, Route route) {
        return (int) Math.clamp(read(player).getLong(route.key() + "_ready") - now(player), 0L, WAIT_TICKS);
    }

    static int progress(ServerPlayer player) {
        return Math.max(0, read(player).getInt(POINTS));
    }

    /** Called only after a unique, eligible weapon has actually received its mastery credit. */
    public static void onDefeat(ServerPlayer player, int points, boolean triggered) {
        if (points <= 0 || !Expedition.eligible(player)) return;
        var board = read(player);
        if (!board.getBoolean(STARTED) || remaining(player, Route.HUNT) != 0) return;
        int index = Commission.index(Route.HUNT, completed(player, Route.HUNT));
        var order = Commission.at(Route.HUNT, index);
        int old = progress(player);
        if (old >= order.target()) return;
        int current = Math.min(order.target(), old + points + (triggered ? 1 : 0));
        board.putInt(POINTS, current);
        write(player, board);
        if (current == order.target()) {
            player.sendSystemMessage(net.minecraft.network.chat.Component.translatable(
                    "commission.absmod.hunt_done").withStyle(net.minecraft.ChatFormatting.LIGHT_PURPLE));
        }
    }

    public static int available(Inventory inventory, Commission.Bundle bundle) {
        int count = 0;
        var expected = bundle.stack();
        for (var stack : inventory.items)
            if (ItemStack.isSameItemSameComponents(stack, expected)) count += stack.getCount();
        return count;
    }

    /** Only ordinary, unmodified supplies are eligible. Simulate the entire exchange before taking anything. */
    private static Result prepare(List<ItemStack> slots, Commission order, boolean second) {
        for (var cost : order.supplies()) {
            int remaining = cost.amount();
            var expected = cost.stack();
            for (int i = 0; i < slots.size() && remaining > 0; ++i) {
                var stack = slots.get(i);
                if (!ItemStack.isSameItemSameComponents(stack, expected)) continue;
                int used = Math.min(remaining, stack.getCount());
                slots.set(i, stack.copyWithCount(stack.getCount() - used));
                remaining -= used;
            }
            if (remaining != 0) return Result.MISSING;
        }
        var reward = order.reward(second).stack();
        for (int i = 0; i < slots.size() && !reward.isEmpty(); ++i) {
            var stack = slots.get(i);
            if (!ItemStack.isSameItemSameComponents(stack, reward)) continue;
            int moved = Math.min(reward.getCount(), Math.max(0, stack.getMaxStackSize() - stack.getCount()));
            if (moved == 0) continue;
            slots.set(i, stack.copyWithCount(stack.getCount() + moved));
            reward.shrink(moved);
        }
        for (int i = 0; i < slots.size() && !reward.isEmpty(); ++i) {
            if (slots.get(i).isEmpty()) slots.set(i, reward.split(reward.getMaxStackSize()));
        }
        return reward.isEmpty() ? Result.READY : Result.SPACE;
    }

    static Result exchange(ServerPlayer player, Route route, int offered, boolean second) {
        if (!Expedition.eligible(player)) return Result.SURVIVAL;
        var board = read(player);
        int count = completed(player, route);
        if (!board.getBoolean(STARTED) || count == Integer.MAX_VALUE
                || Commission.index(route, count) != offered) return Result.STALE;
        if (remaining(player, route) > 0) return Result.WAIT;
        var order = Commission.at(route, offered);
        if (route == Route.HUNT && progress(player) < order.target()) return Result.MISSING;
        var inventory = player.getInventory();
        // Never mutate a live stack during the preview, including unrelated soul-bound equipment.
        var planned = new java.util.ArrayList<>(inventory.items);
        var result = prepare(planned, order, second);
        if (result != Result.READY) return result;
        for (int i = 0; i < planned.size(); ++i)
            if (planned.get(i) != inventory.items.get(i)) inventory.setItem(i, planned.get(i));
        board.putInt(route.key(), count + 1);
        board.putLong(route.key() + "_ready", now(player) + WAIT_TICKS);
        if (route == Route.HUNT) board.remove(POINTS);
        write(player, board);
        inventory.setChanged();
        award(player, route.key());
        long total = 0;
        for (var branch : Route.values()) {
            int n = completed(player, branch);
            if (n == 0) return Result.SUCCESS;
            total += n;
        }
        award(player, "round");
        if (total >= VETERAN) award(player, "veteran");
        return Result.SUCCESS;
    }
}
