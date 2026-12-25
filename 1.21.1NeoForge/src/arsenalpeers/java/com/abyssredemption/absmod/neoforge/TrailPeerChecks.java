package com.abyssredemption.absmod.neoforge;

import com.abyssredemption.absmod.landmark.Landmark;
import com.abyssredemption.absmod.registry.ModItems;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;

/** Exercise real saved player data across dimensions and a second client login. Fixture only. */
final class TrailPeerChecks {
    private CompoundTag ownerTrail, guestTrail;
    private ServerPlayer previous;
    private int ticks;

    private static void check(boolean ok, String why) {
        if (!ok) throw new IllegalStateException("Trail peers: " + why);
    }

    private static CompoundTag trail(ServerPlayer player) {
        return player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getCompound("absmod:landmark_trail");
    }

    private static void prepare(ServerPlayer player, int x) {
        var level = player.server.overworld();
        level.setBlockAndUpdate(new BlockPos(x, 174, 0), Blocks.SMOOTH_QUARTZ.defaultBlockState());
        player.setGameMode(GameType.SURVIVAL);
        player.teleportTo(level, x + .5, 175, .5, Set.of(), 0, 0);
        player.setItemInHand(InteractionHand.MAIN_HAND, ModItems.FIELD_GUIDE.get().getDefaultInstance());
        player.setItemInHand(InteractionHand.OFF_HAND, Items.COMPASS.getDefaultInstance());
        check(trail(player).isEmpty(), "requires fresh world and player data");
    }

    private static CompoundTag snapshot(ServerPlayer player, Landmark site) {
        var data = trail(player);
        String key = site.getSerializedName();
        long[] history = data.getLongArray(key);
        check(key.equals(data.getString("Site")) && data.contains("Entrance") && history.length == 1
                && history[0] == data.getLong("Entrance"), "unexpected personal target for " + key);
        return data.copy();
    }

    void tick(ServerPlayer owner, ServerPlayer guest) {
        var server = owner.server;
        if (previous != null) {
            if (previous == guest || guest.tickCount < 60) return;
            check(previous.getUUID().equals(guest.getUUID()), "guest identity changed");
            check(trail(owner).equals(ownerTrail) && trail(guest).equals(guestTrail), "relogin");
            server.getCommands().performPrefixedCommand(owner.createCommandSourceStack(), "absmod-trail stop");
            check(!trail(owner).contains("Site") && !trail(owner).contains("Entrance")
                    && trail(owner).getLongArray("brook_wheel").length == 1, "owner stop or history");
            check(trail(guest).equals(guestTrail), "guest route canceled by owner");
            System.out.println("TRAIL_PEERS_PASS distinct destinations, round trip, reconnect, stop isolation");
            owner.connection.disconnect(Component.literal("PETAL_DONE"));
            guest.connection.disconnect(Component.literal("PETAL_DONE"));
            server.halt(false);
            return;
        }
        if (++ticks == 1) {
            check(server.getWorldData().getLevelName().matches("absmod-trail-peers-[0-9]+"), "isolated world required");
            prepare(owner, 0);
            prepare(guest, 2);
        }
        if (ticks == 180) {
            ownerTrail = snapshot(owner, Landmark.BROOK_WHEEL);
            guestTrail = snapshot(guest, Landmark.BLOOM_TEA_HOUSE);
            check(ownerTrail.getLong("Entrance") != guestTrail.getLong("Entrance"), "shared destinations");
            System.out.println("TRAIL_PEERS_FOUND owner=" + BlockPos.of(ownerTrail.getLong("Entrance"))
                    + " guest=" + BlockPos.of(guestTrail.getLong("Entrance")));
            guest.teleportTo(server.getLevel(Level.NETHER), .5, 129, .5, Set.of(), 0, 0);
        }
        if (ticks == 260) {
            check(guest.level().dimension() == Level.NETHER && trail(guest).equals(guestTrail), "Nether");
            guest.teleportTo(server.overworld(), 2.5, 175, .5, Set.of(), 0, 0);
        }
        if (ticks == 330) {
            check(guest.level().dimension() == Level.OVERWORLD && trail(guest).equals(guestTrail), "return");
            previous = guest;
            guest.connection.disconnect(Component.literal("PETAL_REJOIN"));
        }
    }
}
