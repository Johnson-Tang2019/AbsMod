package com.abyssredemption.absmod.neoforge.client;

import com.abyssredemption.absmod.client.GuideIndexScreen;
import com.abyssredemption.absmod.network.GuideCompanionPayload;
import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.network.Connection;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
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

    // The payload precedes the vanilla open-book packet on the same ordered connection.
    // A session value in the weak map must never keep its book or its world alive.
    private record Pending(WeakReference<Connection> connection, WeakReference<ClientLevel> level,
                           WeakReference<LocalPlayer> owner, int slot, int tick, GuideCompanionPayload payload) {
        GuideCompanionPayload consume(Minecraft mc) {
            var listener = mc.getConnection();
            return mc.level != null && listener != null && listener.getConnection() == connection.get()
                    && listener.getConnection().isConnected() && level.get() == mc.level
                    && mc.player != null && owner.get() == mc.player && mc.player.isAlive()
                    && slot == mc.player.getInventory().selected && mc.player.tickCount >= tick
                    && mc.player.tickCount - tick <= 40 ? payload : GuideCompanionPayload.EMPTY;
        }
    }

    private static Pending pending;

    public static void accept(GuideCompanionPayload snapshot, Connection connection) {
        var mc = Minecraft.getInstance();
        var listener = mc.getConnection();
        if (listener == null || listener.getConnection() != connection || !connection.isConnected()) return;
        pending = mc.level == null || mc.player == null ? null : new Pending(new WeakReference<>(connection),
                new WeakReference<>(mc.level), new WeakReference<>(mc.player), mc.player.getInventory().selected,
                mc.player.tickCount, snapshot);
    }

    @SubscribeEvent
    public static void logout(ClientPlayerNetworkEvent.LoggingOut event) {
        pending = null;
        SESSIONS.clear();
    }

    @SubscribeEvent
    public static void init(ScreenEvent.Init.Post event) {
        var snapshot = pending;
        pending = null;
        if (event.getScreen().getClass() != BookViewScreen.class) return;
        var book = (BookViewScreen) event.getScreen();
        var session = SESSIONS.computeIfAbsent(book, key -> GuideIndexScreen.forHandbook(key,
                snapshot == null ? GuideCompanionPayload.EMPTY : snapshot.consume(Minecraft.getInstance())));
        if (session != null) session.attach(book, event::addListener);
    }

    @SubscribeEvent
    public static void find(ScreenEvent.KeyPressed.Pre event) {
        int key = event.getKeyCode();
        if ((key != GLFW.GLFW_KEY_F && key != GLFW.GLFW_KEY_R && key != GLFW.GLFW_KEY_J && key != GLFW.GLFW_KEY_K)
                || !(event.getScreen() instanceof BookViewScreen book)) return;
        var session = SESSIONS.get(book);
        if (session != null) {
            if (key == GLFW.GLFW_KEY_K) {
                if (session.controlsShortcut(book, key, event.getScanCode(), event.getModifiers())) event.setCanceled(true);
                return;
            }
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
