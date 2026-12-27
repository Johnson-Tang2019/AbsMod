package com.abyssredemption.absmod.neoforge.journey;

import com.abyssredemption.absmod.api.journey.JourneyMilestone;
import com.abyssredemption.absmod.commission.JourneyLog;
import com.mojang.logging.LogUtils;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.advancements.AdvancementProgress;
import net.minecraft.advancements.AdvancementRequirements;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.player.AdvancementEvent.AdvancementProgressEvent;

@EventBusSubscriber(modid = "absmod")
public final class JourneyMilestoneBridge {
    private record Key(UUID player, ResourceLocation advancement) {}

    private static final ThreadLocal<Set<Key>> DELIVERING = ThreadLocal.withInitial(HashSet::new);

    private JourneyMilestoneBridge() {}

    static boolean listed(ResourceLocation id) {
        if (!id.getNamespace().equals("absmod") || !id.getPath().startsWith("progression/")) return false;
        for (var page : JourneyLog.PAGES) {
            for (var row : page) if (row.advancement().equals(id)) return true;
        }
        return false;
    }

    private static boolean completed(AdvancementProgress progress, String criterion) {
        var status = progress.getCriterion(criterion);
        return status != null && status.isDone();
    }

    // An extra criterion in an already satisfied OR group is not a new milestone.
    static boolean becameComplete(AdvancementProgress progress, AdvancementRequirements requirements, String granted) {
        return progress.isDone() && completed(progress, granted)
                && !requirements.test(key -> !key.equals(granted) && completed(progress, key));
    }

    // In NeoForge 21.1.265 AdvancementEarnEvent is inside display().ifPresent, missing hidden entries.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void progression(AdvancementProgressEvent event) {
        if (event.getProgressType() != AdvancementProgressEvent.ProgressType.GRANT
                || !(event.getEntity() instanceof ServerPlayer player) || player instanceof FakePlayer) return;
        var holder = event.getAdvancement();
        if (!listed(holder.id()) || !player.server.isSameThread() || !player.isAlive()
                || player.connection == null || !player.connection.isAcceptingMessages()
                || player.server.getPlayerList().getPlayer(player.getUUID()) != player
                || player.server.getAdvancements().get(holder.id()) != holder) return;
        var mode = player.gameMode.getGameModeForPlayer();
        if (mode != GameType.SURVIVAL && mode != GameType.ADVENTURE) return;

        if (!becameComplete(event.getAdvancementProgress(), holder.value().requirements(), event.getCriterionName())) return;

        var notice = new JourneyMilestone(player.getUUID(), player.level().dimension().location(),
                holder.id(), player.serverLevel().getGameTime());
        try {
            relay(notice, NeoForge.EVENT_BUS::post);
        } catch (RuntimeException error) {
            // The vanilla award and its own rewards are still in progress at this point.
            LogUtils.getLogger().error("Journey milestone subscriber failed for {}", holder.id(), error);
        }
    }

    static void relay(JourneyMilestone notice, Consumer<JourneyMilestoneEvent> deliver) {
        var stack = DELIVERING.get();
        var key = new Key(notice.playerId(), notice.advancement());
        if (!stack.add(key)) return;
        try {
            deliver.accept(new JourneyMilestoneEvent(notice));
        } finally {
            stack.remove(key);
            if (stack.isEmpty()) DELIVERING.remove();
        }
    }
}
