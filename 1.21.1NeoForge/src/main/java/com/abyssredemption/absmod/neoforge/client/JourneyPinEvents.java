package com.abyssredemption.absmod.neoforge.client;

import com.abyssredemption.absmod.client.FieldTemperHud;
import com.abyssredemption.absmod.client.JourneyPinHud;
import com.abyssredemption.absmod.client.SpringTrayHud;
import net.minecraft.client.Minecraft;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.CustomizeGuiOverlayEvent;
import net.neoforged.neoforge.client.event.RenderGuiEvent;

/** Observe boss bars during their normal draw pass. No overlay is replaced or cancelled. */
@EventBusSubscriber(modid = "absmod", value = Dist.CLIENT)
public final class JourneyPinEvents {
    private static int bossLeft, bossBottom;

    private JourneyPinEvents() {}

    @SubscribeEvent
    public static void begin(RenderGuiEvent.Pre event) {
        bossLeft = Integer.MAX_VALUE;
        bossBottom = 0;
    }

    @SubscribeEvent
    public static void boss(CustomizeGuiOverlayEvent.BossEventProgress event) {
        if (!JourneyPinHud.active() && !FieldTemperHud.active() && !SpringTrayHud.active(Minecraft.getInstance())) return;
        int center = event.getGuiGraphics().guiWidth() / 2;
        int width = Minecraft.getInstance().font.width(event.getBossEvent().getName());
        bossLeft = Math.min(bossLeft, Math.min(event.getX(), center - (width + 1) / 2));
        bossBottom = Math.max(bossBottom, event.getY() + 6);
    }

    @SubscribeEvent
    public static void draw(RenderGuiEvent.Post event) {
        SpringTrayHud.render(Minecraft.getInstance(), event.getGuiGraphics(), bossBottom);
        if (JourneyPinHud.active()) {
            JourneyPinHud.render(Minecraft.getInstance(), event.getGuiGraphics(), bossLeft, bossBottom);
        }
        if (FieldTemperHud.active()) {
            FieldTemperHud.render(Minecraft.getInstance(), event.getGuiGraphics(), bossLeft, bossBottom);
        }
    }

    @SubscribeEvent
    public static void tick(ClientTickEvent.Post event) {
        if (JourneyPinHud.active()) JourneyPinHud.tick(Minecraft.getInstance());
        FieldTemperHud.tick(Minecraft.getInstance());
    }

    @SubscribeEvent
    public static void disconnect(ClientPlayerNetworkEvent.LoggingOut event) {
        JourneyPinHud.clear();
        FieldTemperHud.clear();
    }
}
