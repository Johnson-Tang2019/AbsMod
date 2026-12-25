package com.abyssredemption.absmod.garden;

import com.abyssredemption.absmod.spirit.BladeAdvancements;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

public final class GardenPath {
    private static final String UNLOCKED = "absmod_cultivation";
    public static final String DAO = "abyssredemptiondaomod";

    private GardenPath() {}

    public static boolean done(ServerPlayer player, String goal) {
        var advancement = player.server.getAdvancements().get(ResourceLocation.parse("absmod:progression/" + goal));
        return advancement != null && player.getAdvancements().getOrStartProgress(advancement).isDone();
    }

    public static boolean unlocked(Player player) {
        return player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getBoolean(UNLOCKED);
    }

    public static void unlock(ServerPlayer player) {
        var root = player.getPersistentData();
        var progress = root.getCompound(Player.PERSISTED_NBT_TAG);
        progress.putBoolean(UNLOCKED, true);
        root.put(Player.PERSISTED_NBT_TAG, progress);
        BladeAdvancements.award(player, "cultivation");
    }

    public static void meditation(ServerPlayer player) {
        if (!unlocked(player) || done(player, "first_meditation")) return;
        BladeAdvancements.award(player, "first_meditation");
        message(player, "ready");
    }

    static void report(ServerPlayer player) {
        var progress = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        if (done(player, "petal_mastery") && !progress.getBoolean("absmod_lantern_awarded")) {
            var lantern = BuiltInRegistries.ITEM.get(ResourceLocation.parse("absmod:cherry_blossom_lantern"));
            if (!player.addItem(new ItemStack(lantern))) {
                message(player, "one_space");
                return;
            }
            progress.putBoolean("absmod_lantern_awarded", true);
            BladeAdvancements.award(player, "return_lantern");
            message(player, "lantern");
            return;
        }
        message(player, done(player, "first_meditation") ? "practice" : "meditate");
    }

    static void reward(ServerPlayer player) {
        if (unlocked(player)) {
            message(player, "welcome");
            return;
        }
        var guide = BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath(DAO, "cultivation_guide_book"));
        var cushion = BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath(DAO, "putuan"));
        if (guide.isEmpty() || cushion.isEmpty()) {
            message(player, "missing_dao");
            return;
        }
        if (player.getInventory().items.stream().filter(ItemStack::isEmpty).count() < 2) {
            message(player, "space");
            return;
        }
        unlock(player);
        player.addItem(new ItemStack(guide.get()));
        player.addItem(new ItemStack(cushion.get()));
        message(player, "unlocked");
    }

    public static void message(ServerPlayer player, String key) {
        player.sendSystemMessage(Component.translatable("garden.absmod." + key));
    }
}
