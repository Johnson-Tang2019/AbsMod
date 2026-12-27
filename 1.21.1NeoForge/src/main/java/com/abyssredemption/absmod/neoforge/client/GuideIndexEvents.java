package com.abyssredemption.absmod.neoforge.client;

import com.abyssredemption.absmod.client.GuideIndexScreen;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.ScreenEvent;
import org.lwjgl.glfw.GLFW;

/** Optional client controls on the ordinary handbook. Page rendering stays with the original book. */
@EventBusSubscriber(modid = "absmod", value = Dist.CLIENT)
public final class GuideIndexEvents {
    private static final Map<BookViewScreen, GuideIndexScreen.Session> SESSIONS = new WeakHashMap<>();

    private GuideIndexEvents() {}

    @SubscribeEvent
    public static void init(ScreenEvent.Init.Post event) {
        if (event.getScreen().getClass() != BookViewScreen.class) return;
        var book = (BookViewScreen) event.getScreen();
        var session = SESSIONS.computeIfAbsent(book, GuideIndexScreen::forHandbook);
        if (session != null) session.attach(book, event::addListener);
    }

    @SubscribeEvent
    public static void find(ScreenEvent.KeyPressed.Pre event) {
        int key = event.getKeyCode();
        if ((key != GLFW.GLFW_KEY_F && key != GLFW.GLFW_KEY_R && key != GLFW.GLFW_KEY_J)
                || !(event.getScreen() instanceof BookViewScreen book)) return;
        var session = SESSIONS.get(book);
        if (session != null) {
            if (key == GLFW.GLFW_KEY_J) {
                if (session.journalShortcut(book, key, event.getScanCode(), event.getModifiers())) event.setCanceled(true);
                return;
            }
            if (!Screen.hasControlDown()) return;
            event.setCanceled(true);
            if (key == GLFW.GLFW_KEY_R) session.routes(book);
            else session.open(book);
        }
    }

    @SubscribeEvent
    public static void closed(ScreenEvent.Closing event) {
        if (!(event.getScreen() instanceof BookViewScreen book)) return;
        var session = SESSIONS.get(book);
        if (session != null && session.finish(book)) SESSIONS.remove(book);
    }
}
