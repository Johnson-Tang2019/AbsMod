package com.abyssredemption.absmod.landmark;

import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Rarity;
import net.minecraft.world.item.TooltipFlag;

public final class KeepsakeItem extends Item {
    private final Landmark site;

    public KeepsakeItem(Properties properties, Landmark site) {
        super(properties.rarity(Rarity.UNCOMMON).stacksTo(16));
        this.site = site;
    }

    @Override
    public void appendHoverText(ItemStack stack, TooltipContext context, List<Component> lines, TooltipFlag flag) {
        lines.add(Component.translatable(site.title()).withStyle(ChatFormatting.LIGHT_PURPLE));
        lines.add(Component.translatable("guide.absmod.landmarks.hint").withStyle(ChatFormatting.GRAY));
    }
}
