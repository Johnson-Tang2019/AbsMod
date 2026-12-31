package com.abyssredemption.absmod.neoforge.survey;

import com.abyssredemption.absmod.survey.CrystalSounding;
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
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

/** The survey has no persistent player data and does not claim interactions vetoed by other mods. */
public final class CrystalSoundingEvents {
    private CrystalSoundingEvents() {}

    public static void register() {
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(EventPriority.LOWEST, CrystalSoundingEvents::tap);
        bus.addListener((PlayerEvent.PlayerLoggedOutEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) CrystalSounding.forget(player);
        });
        bus.addListener((EntityLeaveLevelEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) CrystalSounding.forget(player);
        });
        bus.addListener(EventPriority.LOWEST, (PlayerEvent.PlayerChangeGameModeEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) CrystalSounding.forget(player);
        });
        bus.addListener(EventPriority.LOWEST, (LivingDeathEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) CrystalSounding.forget(player);
        });
        bus.addListener((ServerStoppedEvent event) -> CrystalSounding.clear());
    }

    private static void tap(PlayerInteractEvent.RightClickBlock event) {
        if (event.isCanceled() || event.getHand() != InteractionHand.MAIN_HAND
                || event.getUseBlock() == TriState.FALSE || event.getUseItem() == TriState.FALSE
                || !event.getItemStack().is(Items.COPPER_INGOT) || event.getEntity() instanceof FakePlayer) return;
        var level = event.getLevel();
        if (!level.isLoaded(event.getPos()) || !CrystalSounding.matches(event.getEntity(),
                level.getBlockState(event.getPos()))) return;
        if (event.getEntity() instanceof ServerPlayer player) CrystalSounding.tap(player, event.getHitVec());
        event.setCancellationResult(InteractionResult.sidedSuccess(level.isClientSide));
        event.setCanceled(true);
    }
}
