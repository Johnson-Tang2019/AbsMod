package com.abyssredemption.absmod.item;

import com.abyssredemption.absmod.growth.TemperingMenu;
import com.abyssredemption.absmod.spirit.ResonanceEscrow;
import com.abyssredemption.absmod.spirit.ResonanceMenu;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResultHolder;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

public final class ResonanceHeartItem extends Item {
    public ResonanceHeartItem(Properties properties) { super(properties.stacksTo(1)); }

    @Override public InteractionResultHolder<ItemStack> use(Level level, Player player, InteractionHand hand) {
        if (player instanceof ServerPlayer server && ResonanceEscrow.recover(server)) {
            if (player.isShiftKeyDown()) {
                TemperingMenu.open(server);
            } else {
                server.openMenu(new SimpleMenuProvider((id, inventory, viewer) -> new ResonanceMenu(id, inventory),
                        Component.translatable("container.absmod.resonance")));
            }
        }
        return InteractionResultHolder.sidedSuccess(player.getItemInHand(hand), level.isClientSide());
    }
}
