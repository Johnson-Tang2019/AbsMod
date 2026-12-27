package com.abyssredemption.absmod.neoforge.enchantment;

import com.abyssredemption.absmod.enchantment.OreCharms;
import com.abyssredemption.absmod.survey.VeinOreBlock;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.inventory.CraftingContainer;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.common.util.FakePlayer;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.level.BlockDropsEvent;

@EventBusSubscriber(modid = "absmod")
public final class OreCharmEvents {
    private OreCharmEvents() {}

    @SubscribeEvent
    public static void take(PlayerEvent.ItemCraftedEvent event) {
        if (event.getEntity() instanceof ServerPlayer player && !(player instanceof FakePlayer)
                && event.getInventory() instanceof CraftingContainer grid)
            OreCharms.crafted(player, event.getCrafting(), grid);
    }

    @SubscribeEvent(priority = EventPriority.HIGHEST)
    public static void remember(BlockDropsEvent event) {
        if (event.getBreaker() instanceof ServerPlayer player && !(player instanceof FakePlayer)
                && event.getState().getBlock() instanceof VeinOreBlock)
            OreCharms.capture(event.getLevel(), player, event.getPos(), event.getState(), event.getTool(),
                    event.getDrops(), event::isCanceled);
    }
}
