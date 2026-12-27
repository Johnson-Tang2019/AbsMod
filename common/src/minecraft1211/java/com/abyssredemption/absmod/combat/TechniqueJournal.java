package com.abyssredemption.absmod.combat;

import com.abyssredemption.absmod.combat.BlossomRelay.Role;
import com.abyssredemption.absmod.item.FieldGuideItem;
import com.abyssredemption.absmod.network.TechniqueJournalPayload;
import com.abyssredemption.absmod.network.TechniqueJournalPayload.Entry;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import java.util.function.BiConsumer;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.HitResult;

/** Server-side personal score projection. Opening the journal cannot record a run or claim a stamp. */
public final class TechniqueJournal {
    private static final List<Role> ORDER = List.of(Role.BLADE, Role.BOW, Role.STAFF, Role.GUN);
    private static final List<ResourceLocation> STAMPS = List.of("start", "repeat", "blade", "bow", "staff", "relay")
            .stream().map(name -> ResourceLocation.fromNamespaceAndPath("absmod", "progression/technique_encore/" + name))
            .toList();
    private static BiConsumer<ServerPlayer, TechniqueJournalPayload> sender = (owner, snapshot) -> {};

    private TechniqueJournal() {}

    public static void bind(BiConsumer<ServerPlayer, TechniqueJournalPayload> send) {
        sender = Objects.requireNonNull(send);
    }

    public static boolean matches(Player player, InteractionHand hand) {
        return hand == InteractionHand.MAIN_HAND && !player.isShiftKeyDown()
                && player.getMainHandItem().getItem() instanceof FieldGuideItem
                && player.getOffhandItem().is(Items.FEATHER);
    }

    public static void open(ServerPlayer player) {
        if (!matches(player, InteractionHand.MAIN_HAND) || !player.isAlive() || player.isSpectator()
                || player.isSleeping() || player.isChangingDimension() || player.connection == null
                || !player.connection.isAcceptingMessages() || player.server.getPlayerList().getPlayer(player.getUUID()) != player
                || player.containerMenu != player.inventoryMenu || !player.inventoryMenu.getCarried().isEmpty()) return;
        if (player.pick(player.blockInteractionRange(), 1, false).getType() != HitResult.Type.MISS
                || BladeAttackExecutor.pick(player).getType() != HitResult.Type.MISS) return;
        sender.accept(player, snapshot(player));
    }

    public static TechniqueJournalPayload snapshot(ServerPlayer player) {
        var data = TechniqueRecords.snapshot(player);
        int known = 0, earned = 0;
        for (int i = 0; i < STAMPS.size(); ++i) {
            var goal = player.server.getAdvancements().get(STAMPS.get(i));
            if (goal == null || !goal.value().criteria().keySet().equals(Set.of("complete"))) continue;
            known |= 1 << i;
            if (player.getAdvancements().getOrStartProgress(goal).isDone()) earned |= 1 << i;
        }
        int active = data.available() ? mask(data.active()) : 0;
        return new TechniqueJournalPayload(player.getInventory().selected, player.level().dimension().location(),
                data.available(), data.gunAvailable(), mask(data.passed()), active,
                active == 0 ? 0 : data.remainingTicks(), known, earned,
                entry(data, Role.BLADE), entry(data, Role.BOW), entry(data, Role.STAFF), entry(data, Role.GUN));
    }

    private static int mask(Set<Role> roles) {
        int bits = 0;
        for (int i = 0; i < ORDER.size(); ++i) if (roles.contains(ORDER.get(i))) bits |= 1 << i;
        return bits;
    }

    private static Entry entry(TechniqueRecords.Snapshot data, Role role) {
        if (!data.available()) return Entry.EMPTY;
        var score = data.score(role);
        if (score.count() == 0) return Entry.EMPTY;
        return new Entry(score.count(), score.last(), score.best(), trend(score.lastTrend()), trend(score.bestTrend()));
    }

    private static int trend(TechniqueRecords.Trend value) {
        return switch (value) {
            case NONE -> TechniqueJournalPayload.NONE;
            case BETTER -> TechniqueJournalPayload.BETTER;
            case SAME -> TechniqueJournalPayload.SAME;
            case WORSE -> TechniqueJournalPayload.WORSE;
        };
    }
}
