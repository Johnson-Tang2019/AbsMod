package com.abyssredemption.absmod.neoforge.boss;

import com.abyssredemption.absmod.boss.BlossomGuardian;
import com.abyssredemption.absmod.boss.DuelChallenge;
import com.abyssredemption.absmod.boss.GuardianEncounter;
import com.abyssredemption.absmod.boss.GuardianKind;
import com.abyssredemption.absmod.boss.GuardianRewards;
import com.abyssredemption.absmod.boss.MoonveilHart;
import com.abyssredemption.absmod.boss.MoonveilRitual;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntityType;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.common.damagesource.DamageContainer;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.common.util.TriState;
import net.neoforged.neoforge.event.entity.EntityLeaveLevelEvent;
import net.neoforged.neoforge.event.entity.EntityAttributeCreationEvent;
import net.neoforged.neoforge.event.entity.EntityTravelToDimensionEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;
import net.neoforged.neoforge.registries.DeferredRegister;

public final class MoonveilEncounters {
    private MoonveilEncounters() {}

    public static void register(IEventBus modBus) {
        DeferredRegister<EntityType<?>> entities = DeferredRegister.create(Registries.ENTITY_TYPE, "absmod");
        entities.register("moonveil_hart", MoonveilHart::create);
        for (var kind : GuardianKind.values()) {
            if (!kind.isHart()) entities.register(kind.id(), () -> BlossomGuardian.create(kind));
        }
        entities.register(modBus);
        modBus.addListener((EntityAttributeCreationEvent event) -> {
            event.put(MoonveilHart.type(), MoonveilHart.attributes().build());
            for (var kind : GuardianKind.values()) {
                if (!kind.isHart()) event.put(BlossomGuardian.type(kind), BlossomGuardian.attributes(kind).build());
            }
        });
        var game = NeoForge.EVENT_BUS;
        game.addListener(EventPriority.LOWEST, MoonveilEncounters::summon);
        game.addListener((PlayerEvent.Clone event) -> {
            if (event.getOriginal() instanceof ServerPlayer original
                    && event.getEntity() instanceof ServerPlayer replacement) {
                GuardianRewards.restore(original, replacement);
            }
        });
        game.addListener((PlayerTickEvent.Post event) -> {
            if (event.getEntity() instanceof ServerPlayer player && !(player instanceof FakePlayer)
                    && player.tickCount % 20 == 0) GuardianRewards.retry(player);
        });
        game.addListener((EntityTravelToDimensionEvent event) -> {
            if (event.getEntity() instanceof GuardianEncounter) event.setCanceled(true);
        });
        game.addListener((EntityLeaveLevelEvent event) -> {
            if (event.getEntity() instanceof GuardianEncounter guardian) guardian.endEncounter();
            if (event.getEntity() instanceof ServerPlayer player) DuelChallenge.departed(player);
        });
        game.addListener((LivingDamageEvent.Post event) -> {
            if (event.getEntity() instanceof ServerPlayer player && (event.getNewDamage() > 0
                    || event.getReduction(DamageContainer.Reduction.ABSORPTION) > 0)) DuelChallenge.injured(player);
        });
        game.addListener(EventPriority.HIGHEST, (LivingIncomingDamageEvent event) -> {
            if (event.getEntity() instanceof GuardianEncounter && event.getSource().getEntity() instanceof FakePlayer)
                event.setCanceled(true);
        });
        game.addListener(EventPriority.LOWEST, (LivingDamageEvent.Pre event) -> {
            if (event.getEntity() instanceof GuardianEncounter guardian
                    && !event.getSource().is(net.minecraft.world.damagesource.DamageTypes.GENERIC_KILL))
                event.setNewDamage(guardian.limitDamage(event.getNewDamage()));
        });
    }

    private static void summon(PlayerInteractEvent.RightClickBlock event) {
        if (event.getHand() != InteractionHand.MAIN_HAND || event.getFace() != Direction.UP
                || event.getUseBlock() == TriState.FALSE || event.getUseItem() == TriState.FALSE
                || !event.getEntity().isShiftKeyDown() || !MoonveilRitual.isCrystal(event.getItemStack())) return;
        var altar = MoonveilRitual.altar(event.getLevel().getBlockState(event.getPos()));
        var offhand = event.getEntity().getOffhandItem();
        // Leave ordinary offhand placement and tools alone. An empty hand can still request the recipe hint.
        if (altar == null || !offhand.isEmpty() && !MoonveilRitual.isOffering(offhand)) return;
        if (event.getEntity() instanceof ServerPlayer player && !(player instanceof FakePlayer))
            MoonveilRitual.invoke(player, event.getPos());
        // Consume the gesture on both sides. A failed attempt must not place a blossom or eat chorus fruit.
        event.setCancellationResult(InteractionResult.sidedSuccess(event.getLevel().isClientSide()));
        event.setCanceled(true);
    }
}
