package com.abyssredemption.absmod.boss;

import java.util.ArrayList;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.IntTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;

/** Personal Nether seals. Only an accepted solo victory can add a seal to the current round. */
public final class NetherEchoes {
    private static final String ROOT = "absmod:nether_echoes";
    private static final int SCHEMA = 1;
    private static final int COMPLETE = 7;
    private static final int AMETHYST = 4;
    private static final ResourceLocation GUIDE = ResourceLocation.fromNamespaceAndPath("absmod", "field_guide");
    private static final ResourceLocation INGOT = ResourceLocation.fromNamespaceAndPath("absmod", "rose_gold_ingot");
    private static final Snapshot EMPTY = new Snapshot(true, 0, 0);
    private static final Snapshot UNREADABLE = new Snapshot(false, 0, 0);

    private NetherEchoes() {}

    public record Snapshot(boolean valid, int mask, int rounds) {}

    public enum Outcome { SUCCESS, UNAVAILABLE, INVALID, STALE, INCOMPLETE, HANDS, MATERIALS, FULL }

    /** Reading an old save must not create a record or import unrelated guardian statistics. */
    public static Snapshot snapshot(ServerPlayer player) {
        if (player == null || !player.server.isSameThread()) return UNREADABLE;
        return read(player.getPersistentData());
    }

    static Snapshot read(CompoundTag root) {
        var saved = root.get(Player.PERSISTED_NBT_TAG);
        if (saved == null) return EMPTY;
        if (!(saved instanceof CompoundTag data)) return UNREADABLE;
        var value = data.get(ROOT);
        if (value == null) return EMPTY;
        if (!(value instanceof CompoundTag table) || !(table.get("schema") instanceof IntTag schema)
                || schema.getAsInt() != SCHEMA || !(table.get("mask") instanceof IntTag mask)
                || !(table.get("rounds") instanceof IntTag rounds)) return UNREADABLE;
        int seals = mask.getAsInt(), count = rounds.getAsInt();
        return seals < 0 || seals > COMPLETE || count < 0 ? UNREADABLE : new Snapshot(true, seals, count);
    }

    /** Only called on a validated path. Preserve all extensions and other personal records. */
    private static void write(CompoundTag root, int mask, int rounds) {
        var data = root.getCompound(Player.PERSISTED_NBT_TAG);
        var table = data.getCompound(ROOT);
        table.putInt("schema", SCHEMA);
        table.putInt("mask", mask);
        table.putInt("rounds", rounds);
        data.put(ROOT, table);
        root.put(Player.PERSISTED_NBT_TAG, data);
    }

    private static boolean eligible(ServerPlayer player) {
        return player != null && player.server.isSameThread() && player.isAlive() && !player.isRemoved()
                && !player.isChangingDimension() && player.connection != null && player.connection.isAcceptingMessages()
                && player.gameMode.getGameModeForPlayer() == GameType.SURVIVAL && !player.getAbilities().instabuild
                && player.server.getPlayerList().getPlayer(player.getUUID()) == player;
    }

    /** The solo settlement is responsible for ownership, participation and single delivery of the victory. */
    static boolean earned(ServerPlayer player, GuardianKind guardian) {
        return eligible(player) && player.level().dimension() == Level.NETHER
                && remember(player.getPersistentData(), guardian);
    }

    static boolean remember(CompoundTag root, GuardianKind guardian) {
        if (guardian == null) return false;
        int bit = switch (guardian) {
            case CINDER_LION -> 1;
            case MAGMA_SCORPION -> 2;
            case EMBER_PHOENIX -> 4;
            default -> 0;
        };
        if (bit == 0) return false;
        var before = read(root);
        if (!before.valid() || before.rounds() == Integer.MAX_VALUE || (before.mask() & bit) != 0) return false;
        write(root, before.mask() | bit, before.rounds());
        return true;
    }

    /** SUCCESS means that a fresh confirmation could currently succeed. No items or records are changed. */
    public static Outcome preview(ServerPlayer player, int expectedRounds) {
        return attempt(player, expectedRounds, false);
    }

    /** The server menu supplies its own round number and checks that the same player still holds both originals. */
    public static Outcome exchange(ServerPlayer player, int expectedRounds) {
        return attempt(player, expectedRounds, true);
    }

    private static Outcome attempt(ServerPlayer player, int expectedRounds, boolean commit) {
        if (!eligible(player)) return Outcome.UNAVAILABLE;
        return transact(player.getPersistentData(), player.getInventory(), expectedRounds, commit);
    }

    private static boolean plain(ItemStack stack) {
        return !stack.isEmpty() && stack.getCount() <= stack.getMaxStackSize() && stack.getComponentsPatch().isEmpty();
    }

    /** Check destination capacity before payment. A slot about to be emptied does not count as a free slot. */
    static Outcome transact(CompoundTag root, Inventory inventory, int expectedRounds, boolean commit) {
        var before = read(root);
        if (!before.valid()) return Outcome.INVALID;
        if (before.rounds() != expectedRounds || expectedRounds == Integer.MAX_VALUE) return Outcome.STALE;
        if (before.mask() != COMPLETE) return Outcome.INCOMPLETE;
        var guide = inventory.getSelected();
        var gold = inventory.offhand.getFirst();
        if (guide.getCount() != 1 || !GUIDE.equals(BuiltInRegistries.ITEM.getKey(guide.getItem()))
                || !plain(gold) || !INGOT.equals(BuiltInRegistries.ITEM.getKey(gold.getItem()))) return Outcome.HANDS;

        // A preview needs no copies. A confirmation prepares replacements without editing any live stack.
        var planned = commit ? new ArrayList<>(inventory.items) : null;
        int missing = AMETHYST, empty = -1, merge = -1;
        for (int i = 0; i < inventory.items.size(); i++) {
            var stack = inventory.items.get(i);
            if (stack.isEmpty()) {
                if (empty < 0) empty = i;
            } else if (stack.is(Items.AMETHYST_SHARD) && missing > 0 && plain(stack)) {
                int used = Math.min(missing, stack.getCount());
                if (planned != null) planned.set(i, stack.copyWithCount(stack.getCount() - used));
                missing -= used;
            } else if (merge < 0 && stack.is(Items.ECHO_SHARD) && plain(stack)
                    && stack.getCount() < inventory.getMaxStackSize(stack)) {
                merge = i;
            }
        }
        if (missing > 0) return Outcome.MATERIALS;
        if (merge < 0 && empty < 0) return Outcome.FULL;
        if (planned == null) return Outcome.SUCCESS;
        var offhand = gold.copyWithCount(gold.getCount() - 1);
        if (merge >= 0) planned.set(merge, new ItemStack(Items.ECHO_SHARD, planned.get(merge).getCount() + 1));
        else planned.set(empty, new ItemStack(Items.ECHO_SHARD));

        // All mutations run together on the server thread. Never delegate insertion to an overflow/drop path.
        for (int i = 0; i < planned.size(); i++) {
            if (planned.get(i) != inventory.items.get(i)) inventory.items.set(i, planned.get(i));
        }
        inventory.offhand.set(0, offhand);
        write(root, 0, expectedRounds + 1);
        inventory.setChanged();
        return Outcome.SUCCESS;
    }
}
