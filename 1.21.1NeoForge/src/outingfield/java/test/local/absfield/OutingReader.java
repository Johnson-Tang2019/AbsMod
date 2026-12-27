package test.local.absfield;

import com.abyssredemption.absmod.client.CatJournalScreen;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Click through real bell menus, including the captured branch after both players reconnect. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class OutingReader {
    private int title, age, joins, step;
    private CatJournalScreen previous;

    public OutingReader() {
        if ("outing".equals(System.getProperty("absfield.profile"))) NeoForge.EVENT_BUS.addListener(this::tick);
    }

    private static void check(boolean valid, String why) {
        if (!valid) throw new AssertionError(why);
    }

    private static void click(CatJournalScreen screen, int action) {
        int left = (screen.width - 308) / 2;
        int top = (screen.height - 214) / 2;
        int x = action < 5 ? 22 : 22 + (action - 5) * 97;
        int y = action < 5 ? 50 + action * 24 : 174;
        check(screen.mouseClicked(left + x, top + y, 0), "Button " + action);
    }

    private static void capture(Minecraft mc, CatJournalScreen screen, String key, int active) {
        var parts = screen.getTitle().getSiblings();
        int count = 0;
        for (var row : parts.get(2).getSiblings()) {
            var fields = row.getSiblings();
            if (!fields.getFirst().getString().equals("-1")) count++;
            check(mc.font.width(fields.get(1)) <= 108, "Too wide " + fields.get(1).getString());
            check(mc.font.split(fields.get(2), 164).size() <= 2, "Too long " + fields.get(2).getString());
        }
        check(count == active, "Unlocked cards " + count + " expected " + active);
        check(!screen.getTitle().getString().contains("outings.absmod."), "Untranslated screen");
        System.out.println("OUTING_PAGE " + key + " buttons=" + count + " title=" + parts.getFirst().getString());
        Screenshot.grab(mc.gameDirectory, "outing-" + key + ".png", mc.getMainRenderTarget(), ignored -> {});
    }

    private void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        try {
            if (mc.screen instanceof DisconnectedScreen screen) {
                if (joins < 2 && screen.getNarrationMessage().getString().contains("OUTING_REJOIN")) {
                    joins++;
                    title = 0;
                    mc.setScreen(new TitleScreen());
                    System.out.println("OUTING_REJOIN " + joins);
                    return;
                }
                check(step == 9 && joins == 2, "Disconnected early");
                System.out.println("OUTING_CLOSED");
                mc.stop();
                return;
            }
            if (mc.screen instanceof TitleScreen && ++title == 25) {
                mc.options.pauseOnLostFocus = false;
                var address = "127.0.0.1:" + Integer.getInteger("absfield.port");
                ConnectScreen.startConnecting(new TitleScreen(), mc, ServerAddress.parseString(address),
                        new ServerData("Outing", address, ServerData.Type.OTHER), false, null);
            }
            if (!(mc.screen instanceof CatJournalScreen screen) || mc.player == null || previous == screen) return;
            mc.getToasts().clear();
            mc.gui.getChat().clearMessages(false);
            if (++age < 12) return;
            previous = screen;
            age = 0;
            boolean alpha = mc.player.getScoreboardName().equals("PetalAlpha");
            switch (step) {
                case 0, 3 -> click(screen, 0);
                case 1, 4 -> click(screen, 3);
                case 2 -> {
                    capture(mc, screen, "waiting", 0);
                    screen.onClose();
                    Files.writeString(Path.of("waiting.done"), "ok");
                }
                case 5 -> {
                    capture(mc, screen, "first", alpha ? 3 : 1);
                    click(screen, 1);
                }
                case 6 -> {
                    capture(mc, screen, "mill", 0);
                    click(screen, 5);
                }
                case 7 -> click(screen, 7);
                case 8 -> {
                    capture(mc, screen, "second", alpha ? 3 : 0);
                    screen.onClose();
                    Files.writeString(Path.of("album.done"), "ok");
                }
            }
            step++;
        } catch (Throwable error) {
            System.out.println("OUTING_FAIL reader " + error);
            error.printStackTrace();
            mc.stop();
        }
    }
}
