package com.abyssredemption.absmod.neoforge;

import com.abyssredemption.absmod.landmark.Landmark;
import com.abyssredemption.absmod.registry.ModItems;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** Field-guide buttons remain usable when chat is hidden. Never forward command text. */
final class LandmarkTrailClient {
    private LandmarkTrailClient() {}

    static void onPress(ScreenEvent.MouseButtonPressed.Pre event) {
        if (event.getButton() != 0 || !(event.getScreen() instanceof BookViewScreen book)) return;
        var player = Minecraft.getInstance().player;
        if (player == null || !player.getMainHandItem().is(ModItems.FIELD_GUIDE.get())
                || !player.getOffhandItem().is(Items.COMPASS)) return;
        var style = book.getClickedComponentStyleAt(event.getMouseX(), event.getMouseY());
        var click = style == null ? null : style.getClickEvent();
        if (click == null || click.getAction() != ClickEvent.Action.RUN_COMMAND) return;
        String action = click.getValue();
        int selection = -1;
        if (action.equals("/absmod-trail stop")) selection = 0;
        for (var site : Landmark.values()) {
            if (action.equals("/absmod-trail " + site.getSerializedName())) selection = site.ordinal() + 1;
        }
        if (selection < 0) return;
        event.setCanceled(true);
        PacketDistributor.sendToServer(new LandmarkTrailPayload(selection));
        book.onClose();
    }
}
