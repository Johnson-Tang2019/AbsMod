package com.abyssredemption.absmod.survey;

import com.abyssredemption.absmod.combat.BlossomRelay.Role;
import com.abyssredemption.absmod.item.FieldGuideItem;
import com.abyssredemption.absmod.item.Petalweaver;
import com.abyssredemption.absmod.network.PatrolJournalPayload;
import com.abyssredemption.absmod.network.PatrolJournalPayload.Realm;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

/** Read the three private ledgers without opening a container, touching the book or claiming progress. */
public final class PatrolJournal {
    private static final ResourceLocation LANTERN = Petalweaver.id("cherry_blossom_lantern");

    private static java.util.function.BiConsumer<ServerPlayer, PatrolJournalPayload> sender = (owner, snapshot) -> {};

    private PatrolJournal() {}

    public static void bind(java.util.function.BiConsumer<ServerPlayer, PatrolJournalPayload> send) {
        sender = java.util.Objects.requireNonNull(send);
    }

    public static void open(ServerPlayer player) {
        if (player.isAlive() && !player.isSpectator() && matches(player, InteractionHand.MAIN_HAND))
            sender.accept(player, snapshot(player));
    }

    public static boolean matches(Player player, InteractionHand hand) {
        var lamp = player.getOffhandItem();
        return hand == InteractionHand.MAIN_HAND && !player.isShiftKeyDown()
                && player.getMainHandItem().getItem() instanceof FieldGuideItem
                && !lamp.isEmpty() && LANTERN.equals(BuiltInRegistries.ITEM.getKey(lamp.getItem()));
    }

    public static int current(Player player) {
        var world = player.level().dimension();
        return world == Level.OVERWORLD ? 0 : world == Level.NETHER ? 1 : world == Level.END ? 2 : 3;
    }

    public static PatrolJournalPayload snapshot(ServerPlayer player) {
        return new PatrolJournalPayload(current(player), player.getInventory().selected,
                realm(player, Level.OVERWORLD), realm(player, Level.NETHER), realm(player, Level.END));
    }

    private static Realm realm(ServerPlayer player, ResourceKey<Level> dimension) {
        var page = LanternPatrol.book(player, dimension);
        if (!page.available()) return new Realm(PatrolJournalPayload.UNAVAILABLE, -1, 0, 0, 0, 0);
        if (!page.active()) return new Realm(PatrolJournalPayload.IDLE, -1, 0, 0, 0, 0);
        var roles = page.roles();
        return new Realm(PatrolJournalPayload.ACTIVE, page.distance(),
                role(roles.get(Direction.NORTH)), role(roles.get(Direction.EAST)),
                role(roles.get(Direction.SOUTH)), role(roles.get(Direction.WEST)));
    }

    private static int role(Role role) {
        if (role == null) return PatrolJournalPayload.EMPTY;
        return switch (role) {
            case BLADE -> PatrolJournalPayload.BLADE;
            case BOW -> PatrolJournalPayload.BOW;
            case STAFF -> PatrolJournalPayload.STAFF;
            case GUN -> PatrolJournalPayload.GUN;
        };
    }
}
