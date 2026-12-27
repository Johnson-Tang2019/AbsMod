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

    private GuardianRewards() {}

    public static int pending(ServerPlayer player, GuardianKind kind) {
        var saved = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        var prizes = saved.getList(PENDING, Tag.TAG_STRING);
        String id = kind.trophy();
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
            // Entity saves NeoForgeData, and ServerPlayer.restoreFrom retains PlayerPersisted on respawn.
            var data = player.getPersistentData();
            var saved = data.getCompound(Player.PERSISTED_NBT_TAG);
            var prizes = saved.getList(PENDING, Tag.TAG_STRING);
            prizes.add(StringTag.valueOf(kind.trophy()));
            saved.put(PENDING, prizes);
            data.put(Player.PERSISTED_NBT_TAG, saved);
            MoonveilRitual.tell(player, kind, "full", name);
        }
        GuardianJournal.onVictory(player, kind);
    }

    /** A type mismatch also makes getList return an empty list. Never treat it as a delivered queue. */
    @Nullable
    static ListTag retryQueue(CompoundTag saved) {
        if (!(saved.get(PENDING) instanceof ListTag prizes)) return null;
        if (!prizes.isEmpty()) return prizes.getElementType() == Tag.TAG_STRING ? prizes : null;
        if (prizes.getElementType() == Tag.TAG_END || prizes.getElementType() == Tag.TAG_STRING) {
            saved.remove(PENDING);
        }
        return null;
    }

    /** Called once per second. Process only one token per call, even for unusually large saved lists. */
    public static void retry(ServerPlayer player) {
        if (!MoonveilRitual.survival(player) || player.isChangingDimension() || player.isSleeping()
                || player.server.getPlayerList().getPlayer(player.getUUID()) != player) return;
        var data = player.getPersistentData();
        if (!data.contains(Player.PERSISTED_NBT_TAG, Tag.TAG_COMPOUND)) return;
        var saved = data.getCompound(Player.PERSISTED_NBT_TAG);
        var prizes = retryQueue(saved);
        if (prizes == null) return;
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
        if (prizes.isEmpty()) saved.remove(PENDING);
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
