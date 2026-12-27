package com.abyssredemption.absmod.landmark;

import com.abyssredemption.absmod.boss.GuardianKind;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.loot.LootTable;

/** Personal marks are independent of route selection, team quests and chest ownership. */
public final class LandmarkEchoes {
    static final String TEXT = "echoes.absmod.";
    private static final String CLAIMED = "absmod:landmark_echoes_claimed";
    private static final ResourceKey<LootTable> REWARD = ResourceKey.create(Registries.LOOT_TABLE,
            ResourceLocation.fromNamespaceAndPath("absmod", "rewards/landmark_echoes"));

    private LandmarkEchoes() {}

    private static ResourceLocation advancement(String path) {
        return ResourceLocation.fromNamespaceAndPath("absmod", "progression/" + path);
    }

    static boolean done(Player player, String path) {
        if (!(player instanceof ServerPlayer owner)) return false;
        var goal = owner.server.getAdvancements().get(advancement(path));
        return goal != null && owner.getAdvancements().getOrStartProgress(goal).isDone();
    }

    static int count(Player player) {
        int marks = 0;
        for (var site : Landmark.values()) {
            if (done(player, "echoes/" + site.getSerializedName())) marks++;
        }
        return marks;
    }

    static boolean hasKeepsake(Player player, Landmark site) {
        return BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("absmod", site.keepsake()))
                .map(item -> player.getInventory().contains(stack -> stack.is(item))).orElse(false);
    }

    /** Called only after the item successfully applied its effect and started its normal cooldown. */
    public static void onBlessing(ServerPlayer player, GuardianKind used) {
        var site = LandmarkVisit.together(player, player.blockPosition()).orElse(null);
        if (site == null) return;

        String name = site.getSerializedName();
        var mark = player.server.getAdvancements().get(advancement("echoes/" + name));
        if (mark == null || player.getAdvancements().getOrStartProgress(mark).isDone()) return;
        var required = site.guardian();
        if (used != required) {
            player.displayClientMessage(Component.translatable(TEXT + "wrong", Component.translatable(site.title()),
                    Component.translatable("item.absmod." + required.trophy())), true);
        } else if (!done(player, required.advancement())) {
            player.displayClientMessage(Component.translatable(TEXT + "victory",
                    Component.translatable("entity.absmod." + required.id())), true);
        } else if (player.getAdvancements().award(mark, "complete")) {
            player.sendSystemMessage(Component.translatable(TEXT + "found", Component.translatable(site.title()),
                    count(player), Component.translatable(TEXT + "clue." + name)));
            if (hasKeepsake(player, site)) player.sendSystemMessage(Component.translatable(TEXT + "tip." + name));
            claim(player);
        }
    }

    static boolean claimed(Player player) {
        return player instanceof ServerPlayer owner && (owner.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG)
                .getBoolean(CLAIMED) || done(player, "echoes/complete"));
    }

    /** The final blessing and reopening the compass journal are the only retry points. */
    public static void claim(ServerPlayer player) {
        if (!LandmarkVisit.eligible(player) || claimed(player) || count(player) != Landmark.values().length) return;
        var goal = player.server.getAdvancements().get(advancement("echoes/complete"));
        if (goal == null || !goal.value().rewards().loot().contains(REWARD)
                || player.server.reloadableRegistries().getLootTable(REWARD) == LootTable.EMPTY) {
            player.sendSystemMessage(Component.translatable(TEXT + "missing"));
            return;
        }
        // Vanilla advancement rewards drop overflow. Leave the criterion unearned until one shard fits.
        var inventory = player.getInventory();
        if (inventory.getFreeSlot() < 0 && inventory.getSlotWithRemainingSpace(Items.ECHO_SHARD.getDefaultInstance()) < 0) {
            player.sendSystemMessage(Component.translatable(TEXT + "full"));
            return;
        }
        if (!player.getAdvancements().award(goal, "complete")) return;
        // Revoking the display progress must not reissue an already collected shard.
        var root = player.getPersistentData();
        var kept = root.getCompound(Player.PERSISTED_NBT_TAG);
        kept.putBoolean(CLAIMED, true);
        root.put(Player.PERSISTED_NBT_TAG, kept);
        player.sendSystemMessage(Component.translatable(TEXT + "reward"));
    }
}
