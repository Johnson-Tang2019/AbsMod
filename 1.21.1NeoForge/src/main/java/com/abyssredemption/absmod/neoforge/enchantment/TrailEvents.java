package com.abyssredemption.absmod.neoforge.enchantment;

import com.abyssredemption.absmod.enchantment.TrailEnchantments;
import com.abyssredemption.absmod.neoforge.LandmarkTrailEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.item.Items;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.event.entity.living.LivingFallEvent;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;

@EventBusSubscriber(modid = "absmod")
public final class TrailEvents {
    static final String NEXT_ECHO = "absmod:next_chest_whisper";
    private static final int COOLDOWN = 100;

    private TrailEvents() {}

    @SubscribeEvent(priority = EventPriority.LOW)
    public static void compass(PlayerInteractEvent.RightClickItem event) {
        var player = event.getEntity();
        if (event.getHand() != InteractionHand.MAIN_HAND || !player.getMainHandItem().is(Items.COMPASS)
                || !player.isShiftKeyDown() || player.isSpectator()) return;
        int radius = TrailEnchantments.range(player);
        if (radius == 0) return;
        event.setCanceled(true);
        event.setCancellationResult(InteractionResult.sidedSuccess(player.level().isClientSide));
        if (!(player instanceof ServerPlayer server)) return;
        LandmarkTrailEvents.chestFeedback(server);

        // Keep the ordinary compass usable. Replacing the compass does not reset the listener.
        var data = server.getPersistentData();
        long now = server.server.overworld().getGameTime();
        long remaining = data.getLong(NEXT_ECHO) - now;
        if (remaining > 0 && remaining <= COOLDOWN) {
            server.displayClientMessage(Component.translatable("harmony.absmod.wait", (remaining + 19) / 20), true);
            return;
        }
        data.putLong(NEXT_ECHO, now + COOLDOWN);
        TrailEnchantments.listen(server, radius);
    }

    // Other fall listeners, including the petal anklet, should see the unmodified jump first.
    @SubscribeEvent(priority = EventPriority.LOWEST)
    public static void landing(LivingFallEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && !player.isSpectator()
                && event.getDistance() > 0 && event.getDamageMultiplier() > 0) {
            event.setDistance(TrailEnchantments.cushion(player, event.getDistance()));
        }
    }
}
