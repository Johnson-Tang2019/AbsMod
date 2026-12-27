package com.abyssredemption.absmod.spirit;

import com.abyssredemption.absmod.entity.BladeSpiritEntity;
import com.abyssredemption.absmod.item.MilkshakeItem;
import com.abyssredemption.absmod.item.MilkshakeVariant;
import java.lang.ref.WeakReference;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** Personal journal only. Neither a sword snapshot nor a pending invitation belongs in player save data. */
public final class TeaKeepsakes {
    public static final List<MilkshakeVariant> FLAVORS = List.of(MilkshakeVariant.PLAIN, MilkshakeVariant.PINK,
            MilkshakeVariant.GOLD, MilkshakeVariant.CHORUS);
    private static final String JOURNAL = "absmod:tea_keepsakes";
    private static final String GAME = "game", CUP = "cup";
    // PROPOSED duration in running server ticks. Sleeping does not advance the deadline.
    private static final int WINDOW_TICKS = 5 * 60 * 20;

    private TeaKeepsakes() {}

    public record History(Set<MilkshakeVariant> tasted, MilkshakeVariant cup, SpiritGameType game) {}

    /** Object identity ties a newly started game to the exact serving and live player session. */
    static final class Invitation {
        private final WeakReference<ServerPlayer> owner;
        private final ResourceKey<Level> dimension;
        private final MilkshakeVariant flavor;
        private final long served;

        Invitation(ServerPlayer player, MilkshakeVariant flavor) {
            this.owner = new WeakReference<>(player);
            this.dimension = player.level().dimension();
            this.flavor = flavor;
            this.served = player.server.overworld().getGameTime();
        }

        int remaining(ServerLevel level) {
            var player = owner.get();
            if (player == null || player.level() != level || !dimension.equals(level.dimension()) || !eligible(player)) return 0;
            long age = player.server.overworld().getGameTime() - served;
            return age >= 0 && age < WINDOW_TICKS ? WINDOW_TICKS - (int) age : 0;
        }

        boolean validFor(ServerPlayer player) {
            return owner.get() == player && remaining(player.serverLevel()) > 0;
        }
    }

    private static boolean eligible(ServerPlayer player) {
        return player.isAlive() && !player.isSpectator() && player.connection != null
                && player.server.getPlayerList().getPlayer(player.getUUID()) == player;
    }

    private static CompoundTag child(CompoundTag data, String key, boolean create) {
        if (data == null || data.contains(key) && !data.contains(key, Tag.TAG_COMPOUND)) return null;
        var value = data.getCompound(key);
        if (create && !data.contains(key)) data.put(key, value);
        return value;
    }

    // Unknown or malformed notes must never reset other persistent player data or block ordinary tea.
    private static CompoundTag entry(ServerPlayer player, UUID soul, boolean create) {
        var saved = child(player.getPersistentData(), Player.PERSISTED_NBT_TAG, create);
        var notes = child(child(saved, JOURNAL, create), soul.toString(), create);
        if (notes == null) return null;
        for (var flavor : FLAVORS) {
            if (notes.contains(flavor.itemId()) && !notes.contains(flavor.itemId(), Tag.TAG_BYTE)) return null;
        }
        if (notes.contains(CUP) || notes.contains(GAME)) {
            if (flavor(notes.getString(CUP)) == null || game(notes.getString(GAME)) == null) return null;
        }
        return notes;
    }

    private static MilkshakeVariant flavor(String id) {
        for (var variant : FLAVORS) if (variant.itemId().equals(id)) return variant;
        return null;
    }

    private static SpiritGameType game(String id) {
        for (var game : SpiritGameType.values()) if (game.advancement().equals(id)) return game;
        return null;
    }

    public static History read(ServerPlayer owner, UUID soul) {
        var notes = entry(owner, soul, false);
        if (notes == null) return null;
        var tasted = EnumSet.noneOf(MilkshakeVariant.class);
        for (var variant : FLAVORS) if (notes.getBoolean(variant.itemId())) tasted.add(variant);
        return new History(Set.copyOf(tasted), flavor(notes.getString(CUP)), game(notes.getString(GAME)));
    }

    public static Component name(MilkshakeVariant flavor) {
        return Component.translatable("item.absmod." + flavor.itemId());
    }

    public static Component text(String key, Object... args) {
        return Component.translatable("tea.absmod.notes." + key, args);
    }

    /** Called only after the original tray removed its own cup and issued the bucket. */
    static Invitation served(ServerPlayer player, BladeSpiritEntity spirit, ItemStack cup) {
        if (!eligible(player) || !player.getUUID().equals(spirit.ownerId()) || !spirit.active()
                || !(cup.getItem() instanceof MilkshakeItem)) return null;
        var id = BuiltInRegistries.ITEM.getKey(cup.getItem());
        if (!id.getNamespace().equals("absmod")) return null;
        var flavor = flavor(id.getPath());
        if (flavor == null) return null;
        var notes = entry(player, spirit.soulId(), true);
        if (notes == null) {
            player.sendSystemMessage(text("unavailable"));
            return null;
        }
        boolean fresh = !notes.getBoolean(flavor.itemId());
        notes.putBoolean(flavor.itemId(), true);
        int total = 0;
        for (var variant : FLAVORS) if (notes.getBoolean(variant.itemId())) ++total;
        if (fresh) player.sendSystemMessage(text("new", name(flavor), total, FLAVORS.size()));
        if (total == FLAVORS.size()) BladeAdvancements.award(player, "keepsakes/four_flavors");
        return new Invitation(player, flavor);
    }

    static void finishGame(ServerPlayer player, BladeSpiritEntity spirit, Invitation invitation, SpiritGameType type) {
        var notes = entry(player, spirit.soulId(), false);
        if (notes == null || !notes.getBoolean(invitation.flavor.itemId())) return;
        notes.putString(CUP, invitation.flavor.itemId());
        notes.putString(GAME, type.advancement());
        BladeAdvancements.award(player, "keepsakes/tea_game");
        player.sendSystemMessage(text("finished", name(invitation.flavor), type.title()));
    }
}
