package com.abyssredemption.absmod.neoforge.orchard;

import com.abyssredemption.absmod.block.CherryPollination;
import com.abyssredemption.absmod.block.HangingCherriesBlock;
import com.abyssredemption.absmod.garden.OrchardSeason;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingEntityUseItemEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.level.ChunkEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/** Respect the platform's right-click veto before handling a brush. Other crops keep their own behavior. */
public final class OrchardPollinationEvents {
    private OrchardPollinationEvents() {}

    public static void register() {
        CherryPollination.bind(OrchardSeason::garden);
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(EventPriority.LOWEST, OrchardPollinationEvents::brush);
        bus.addListener((PlayerTickEvent.Post event) -> {
            if (event.getEntity() instanceof ServerPlayer player) {
                CherryPollination.observe(player);
                OrchardSeason.tick(player);
            }
        });
        bus.addListener(EventPriority.LOWEST, (LivingEntityUseItemEvent.Start event) -> {
            if (event.getEntity() instanceof ServerPlayer player) OrchardSeason.begin(player, event.getItem());
        });
        bus.addListener(EventPriority.LOWEST, (LivingEntityUseItemEvent.Stop event) -> {
            if (event.getEntity() instanceof ServerPlayer player) OrchardSeason.stop(player);
        });
        bus.addListener(EventPriority.LOWEST, (LivingEntityUseItemEvent.Finish event) -> {
            if (event.getEntity() instanceof ServerPlayer player)
                OrchardSeason.finish(player, event.getItem(), event.getResultStack());
        });
        bus.addListener(EventPriority.LOWEST, (LivingDeathEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) forget(player);
        });
        bus.addListener((PlayerEvent.PlayerLoggedOutEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) forget(player);
        });
        bus.addListener((EntityLeaveLevelEvent event) -> {
            if (event.getEntity() instanceof ServerPlayer player) forget(player);
        });
        bus.addListener((ChunkEvent.Unload event) -> {
            if (event.getLevel() instanceof ServerLevel level && level.dimension() == Level.OVERWORLD) {
                var pos = event.getChunk().getPos();
                CherryPollination.unload(level, pos.x, pos.z);
            }
        });
        bus.addListener((ServerStoppedEvent event) -> {
            CherryPollination.clear();
            OrchardSeason.clear();
        });
    }

    private static void forget(ServerPlayer player) {
        CherryPollination.forget(player);
        OrchardSeason.forget(player);
    }

    private static void brush(PlayerInteractEvent.RightClickBlock event) {
        if (event.isCanceled() || event.getHand() != InteractionHand.MAIN_HAND || !event.getItemStack().is(Items.BRUSH)
                || event.getUseBlock() == TriState.FALSE || event.getUseItem() == TriState.FALSE) return;
        var level = event.getLevel();
        var owner = event.getEntity();
        var pos = event.getPos();
        if (level.dimension() != Level.OVERWORLD || owner instanceof FakePlayer || owner.isShiftKeyDown()
                || owner.isCreative() || owner.isSpectator() || !owner.mayBuild() || !level.isLoaded(pos)
                || !(level.getBlockState(pos).getBlock() instanceof HangingCherriesBlock)) return;
        if (owner instanceof ServerPlayer player)
            CherryPollination.use(player, pos, event.getHitVec().getDirection());
        // Neither side should start the archaeology animation or accidentally harvest a ripe branch.
        event.setCancellationResult(InteractionResult.sidedSuccess(level.isClientSide));
        event.setCanceled(true);
    }
}
