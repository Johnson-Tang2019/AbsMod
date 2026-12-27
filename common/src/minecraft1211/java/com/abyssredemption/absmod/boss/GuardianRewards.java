package com.abyssredemption.absmod.boss;

import javax.annotation.Nullable;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

/** Each unclaimed victory is one whitelisted trophy ID. No serialized stacks, quantities or item data are trusted. */
public final class GuardianRewards {
    private static final String PENDING = "absmod:pending_guardian_trophies";

    // A sibling of PlayerPersisted. It must survive a malformed parent or a future queue type.
    private static final String INBOX = "absmod:guardian_inbox";

    private GuardianRewards() {}

    public static int pending(ServerPlayer player, GuardianKind kind) {
        var data = player.getPersistentData();
        var saved = data.getCompound(Player.PERSISTED_NBT_TAG);
        return count(saved, PENDING, kind.trophy()) + count(data, INBOX, kind.trophy());
    }

    private static int count(CompoundTag parent, String key, String id) {
        if (!(parent.get(key) instanceof ListTag prizes) || prizes.getElementType() != Tag.TAG_STRING) return 0;
        int count = 0;
        for (int i = 0; i < prizes.size(); ++i) {
            if (id.equals(prizes.getString(i))) ++count;
        }
        return count;
    }

    private static ItemStack trophy(GuardianKind kind) {
        var key = ResourceLocation.fromNamespaceAndPath("absmod", kind.trophy());
        return new ItemStack(BuiltInRegistries.ITEM.getOptional(key).orElseThrow());
    }

    static void award(ServerPlayer player, GuardianKind kind) {
        var prize = trophy(kind);
        var name = prize.getHoverName();
        if (insert(player, prize)) {
            sync(player);
            MoonveilRitual.tell(player, kind, "victory", name);
        } else {
            var data = player.getPersistentData();
            boolean separate = !regularQueue(data);
            if (!reserve(data, kind.trophy())) {
                // A second independently damaged destination is never silently replaced.
                player.sendSystemMessage(Component.translatable("guardian.absmod.queue_conflict", name));
            } else if (separate) {
                player.sendSystemMessage(Component.translatable("guardian.absmod.inbox", name));
            } else {
                MoonveilRitual.tell(player, kind, "full", name);
            }
        }
        GuardianJournal.onVictory(player, kind);
    }

    private static boolean writable(@Nullable Tag tag) {
        return tag == null || tag instanceof ListTag list && (list.getElementType() == Tag.TAG_STRING
                || (list.isEmpty() && list.getElementType() == Tag.TAG_END));
    }

    private static boolean regularQueue(CompoundTag data) {
        var root = data.get(Player.PERSISTED_NBT_TAG);
        return root == null || root instanceof CompoundTag saved && writable(saved.get(PENDING));
    }

    /** Appending to a new list returned for a mismatched getList would replace the old data. */
    static boolean reserve(CompoundTag data, String id) {
        if (regularQueue(data)) {
            var saved = data.getCompound(Player.PERSISTED_NBT_TAG);
            append(saved, PENDING, id);
            data.put(Player.PERSISTED_NBT_TAG, saved);
            return true;
        }
        if (!writable(data.get(INBOX))) return false;
        append(data, INBOX, id);
        return true;
    }

    private static void append(CompoundTag parent, String key, String id) {
        var prizes = parent.get(key) instanceof ListTag queue ? queue : new ListTag();
        prizes.add(StringTag.valueOf(id));
        parent.put(key, prizes);
    }

    /** Preserve the exact extra field on respawn, including data from a later release. */
    static void copyInbox(CompoundTag from, CompoundTag to) {
        var original = from.get(INBOX);
        if (original != null && !to.contains(INBOX)) to.put(INBOX, original.copy());
    }

    public static void restore(ServerPlayer original, ServerPlayer replacement) {
        if (original != replacement && original.getUUID().equals(replacement.getUUID())) {
            copyInbox(original.getPersistentData(), replacement.getPersistentData());
        }
    }

    @Nullable
    static ListTag retryQueue(CompoundTag saved) {
        return retryQueue(saved, PENDING);
    }

    @Nullable
    private static ListTag retryQueue(CompoundTag parent, String key) {
        if (!(parent.get(key) instanceof ListTag prizes) || !writable(prizes)) return null;
        if (!prizes.isEmpty()) return prizes;
        parent.remove(key);
        return null;
    }

    /** Called once per second. Process only one token per call, even for unusually large saved lists. */
    public static void retry(ServerPlayer player) {
        if (!MoonveilRitual.survival(player) || player.isChangingDimension() || player.isSleeping()
                || player.server.getPlayerList().getPlayer(player.getUUID()) != player) return;
        var data = player.getPersistentData();
        // Even when both queues are valid, at most one token is handled per second.
        var prizes = retryQueue(data, INBOX);
        CompoundTag parent = data;
        String key = INBOX;
        if (prizes == null) {
            if (!(data.get(Player.PERSISTED_NBT_TAG) instanceof CompoundTag saved)) return;
            prizes = retryQueue(saved);
            if (prizes == null) return;
            parent = saved;
            key = PENDING;
        }
        // Popping the tail keeps the work constant even if a save contains many bogus entries.
        int last = prizes.size() - 1;
        String id = prizes.getString(last);
        Component name = null;
        for (var kind : GuardianKind.values()) {
            if (!kind.trophy().equals(id)) continue;
            var prize = trophy(kind);
            name = prize.getHoverName();
            if (!insert(player, prize)) return;
            break;
        }
        prizes.remove(last);
        if (prizes.isEmpty()) parent.remove(key);
        if (name != null) {
            sync(player);
            player.displayClientMessage(Component.translatable("guardian.absmod.claimed", name), true);
        }
    }

    private static boolean insert(ServerPlayer player, ItemStack prize) {
        // All trophies are non-stackable. Use a real empty slot, never a toss or a creative overflow.
        var inventory = player.getInventory();
        int slot = inventory.getFreeSlot();
        if (slot < 0) return false;
        inventory.setItem(slot, prize);
        return true;
    }

    private static void sync(ServerPlayer player) {
        player.getInventory().setChanged();
        player.inventoryMenu.broadcastChanges();
        if (player.containerMenu != player.inventoryMenu) player.containerMenu.broadcastChanges();
    }
}
