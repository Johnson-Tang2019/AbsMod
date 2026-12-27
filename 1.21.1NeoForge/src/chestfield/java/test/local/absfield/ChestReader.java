package test.local.absfield;

import com.abyssredemption.absmod.landmark.Landmark;
import com.abyssredemption.absmod.neoforge.LandmarkTrailPayload;
import com.abyssredemption.absmod.registry.ModItems;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.ContainerScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;

/** Both clients retain the original slot and attempt a real quick move when the server releases the race. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class ChestReader {
    private int title, ticks, slot = -1;
    private String overlay = "", failure;
    private boolean selected, raced, photo;

    public ChestReader() {
        if (!"chest".equals(System.getProperty("absfield.profile"))) return;
        NeoForge.EVENT_BUS.addListener(this::tick);
        NeoForge.EVENT_BUS.addListener(this::message);
    }

    private void message(ClientChatReceivedEvent.System event) {
        if (event.isOverlay() && event.getMessage().getContents() instanceof TranslatableContents value) {
            if (value.getKey().startsWith("harmony.absmod.") || value.getKey().startsWith("trail.absmod.")) {
                overlay = value.getKey();
            }
        }
        String signal = event.getMessage().getString();
        if (event.isOverlay() || !signal.startsWith("CHEST_CHECK ")) return;
        event.setCanceled(true);
        var expected = signal.substring("CHEST_CHECK ".length());
        if (!overlay.equals(expected)) failure = "Expected " + expected + " got " + overlay;
        if (expected.equals("harmony.absmod.echo")) photo = true;
        System.out.println("ECHO_PROBE " + expected.substring(expected.lastIndexOf('.') + 1) + " actual=" + overlay);
    }

    private static void capture(Minecraft mc, String label) {
        Screenshot.grab(mc.gameDirectory, "chest-" + label + ".png", mc.getMainRenderTarget(), ignored -> {});
    }

    private void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        try {
            if (failure != null) throw new AssertionError(failure);
            if (mc.screen instanceof DisconnectedScreen) {
                if (!raced) throw new AssertionError("Disconnected early");
                System.out.println("ECHO_CLOSED");
                mc.stop();
                return;
            }
            if (mc.screen instanceof TitleScreen && ++title == 25) {
                mc.options.pauseOnLostFocus = false;
                var address = "127.0.0.1:" + Integer.getInteger("absfield.port");
                ConnectScreen.startConnecting(new TitleScreen(), mc, ServerAddress.parseString(address),
                        new ServerData("Shared chest", address, ServerData.Type.OTHER), false, null);
            }
            var player = mc.player;
            if (player == null || mc.level == null || mc.gameMode == null) return;
            mc.getToasts().clear();
            mc.gui.getChat().clearMessages(false);
            if (!selected && player.getMainHandItem().is(ModItems.FIELD_GUIDE.get())
                    && player.getOffhandItem().is(Items.COMPASS)) {
                var site = player.getScoreboardName().equals("PetalAlpha") ? Landmark.BROOK_WHEEL : Landmark.DEW_OBSERVATORY;
                PacketDistributor.sendToServer(new LandmarkTrailPayload(site.ordinal() + 1));
                selected = true;
                System.out.println("ECHO_TARGET " + site);
            }
            if (photo) {
                capture(mc, "probe");
                photo = false;
            }
            if (raced || !(mc.screen instanceof ContainerScreen) || !(player.containerMenu instanceof ChestMenu menu)) return;
            if (++ticks == 12) {
                for (int i = 0; i < 27; ++i) {
                    var current = menu.getSlot(i).getItem();
                    if (BuiltInRegistries.ITEM.getKey(current.getItem()).toString().equals("absmod:cherry_crystal")) {
                        if (slot >= 0 || current.getCount() != 1) throw new AssertionError("Extra crystal");
                        slot = i;
                    }
                }
                if (slot < 0) throw new AssertionError("Missing crystal");
                capture(mc, "inventory");
                Files.writeString(Path.of("slot.txt"), Integer.toString(slot));
            }
            if (slot >= 0 && Files.isRegularFile(Path.of("../server/race.go"))) {
                mc.gameMode.handleInventoryMouseClick(menu.containerId, slot, 0, ClickType.QUICK_MOVE, player);
                raced = true;
                Files.writeString(Path.of("click.done"), Integer.toString(slot));
                System.out.println("ECHO_RACE slot=" + slot);
            }
        } catch (Throwable error) {
            System.out.println("ECHO_FAIL reader " + error);
            error.printStackTrace();
            mc.stop();
        }
    }
}
