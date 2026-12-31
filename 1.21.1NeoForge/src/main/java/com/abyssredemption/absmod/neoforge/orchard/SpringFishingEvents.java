package com.abyssredemption.absmod.neoforge.orchard;

import com.abyssredemption.absmod.garden.SpringFishing;
import com.abyssredemption.absmod.garden.SpringSupper;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.player.ItemFishedEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/** Observe real rod loot without modifying the list or charging extra durability. */
public final class SpringFishingEvents {
    private SpringFishingEvents() {}

    public static void register() {
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(EventPriority.LOWEST, SpringFishingEvents::reel);
        bus.addListener(EventPriority.LOWEST, SpringFishingEvents::cook);
        bus.addListener((PlayerTickEvent.Post event) -> {
            if (event.getEntity() instanceof ServerPlayer player && !(player instanceof FakePlayer)) {
                SpringFishing.tick(player);
                SpringSupper.tick(player);
            }
        });
        bus.addListener(EventPriority.LOWEST, (LivingEntityUseItemEvent.Start event) -> {
            if (event.getEntity() instanceof ServerPlayer player) SpringSupper.begin(player, event.getItem());
        });
        bus.addListener(EventPriority.LOWEST, (LivingEntityUseItemEvent.Stop event) -> {
            if (event.getEntity() instanceof ServerPlayer player) SpringSupper.stop(player);
        });
        bus.addListener(EventPriority.LOWEST, (LivingEntityUseItemEvent.Finish event) -> {
            if (event.getEntity() instanceof ServerPlayer player)
                SpringSupper.finish(player, event.getItem(), event.getResultStack());
        });
        bus.addListener((PlayerEvent.PlayerLoggedOutEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) forget(player);
        });
        bus.addListener((EntityLeaveLevelEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) forget(player);
        });
        bus.addListener(EventPriority.LOWEST, (PlayerEvent.PlayerChangeGameModeEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) forget(player);
        });
        bus.addListener(EventPriority.LOWEST, (LivingDeathEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) forget(player);
        });
        bus.addListener((ServerStoppedEvent event) -> {
            SpringFishing.clear();
            SpringSupper.clear();
        });
    }

    private static void forget(ServerPlayer player) {
        SpringFishing.forget(player);
        SpringSupper.forget(player);
    }

    private static void reel(ItemFishedEvent event) {
        if (event.isCanceled() || !(event.getEntity() instanceof ServerPlayer player) || player instanceof FakePlayer
                || event.getDrops().size() != 1) return;
        SpringFishing.reel(player, event.getHookEntity(), event.getDrops().getFirst());
    }

    private static void cook(PlayerInteractEvent.RightClickBlock event) {
        if (event.isCanceled() || event.getHand() != InteractionHand.MAIN_HAND
                || event.getUseBlock() == TriState.FALSE || event.getUseItem() == TriState.FALSE
                || !event.getItemStack().is(Items.BOWL) || event.getEntity() instanceof FakePlayer
                || !SpringFishing.cookingGesture(event.getEntity(), event.getHitVec())) return;
        if (event.getEntity() instanceof ServerPlayer player) SpringFishing.cook(player, event.getHitVec());
        event.setCancellationResult(InteractionResult.sidedSuccess(event.getLevel().isClientSide));
        event.setCanceled(true);
    }
}
