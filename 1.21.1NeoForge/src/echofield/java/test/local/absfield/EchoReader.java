package test.local.absfield;

import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.ClickEvent;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Read the actual synchronized book using the two clients' different language settings. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class EchoReader {
    private static final String[] VIEWS = {"before", "full", "after"};
    private int title, book, age;
    private boolean rejoined;

    public EchoReader() {
        if ("echo".equals(System.getProperty("absfield.profile"))) NeoForge.EVENT_BUS.addListener(this::tick);
    }

    private static void follow(BookViewScreen screen, int target) {
        int left = (screen.width - 192) / 2 + 36;
        for (int y = 34; y < 158; y += 9) {
            for (int x = left; x < left + 114; x += 3) {
                var style = screen.getClickedComponentStyleAt(x, y);
                var click = style == null ? null : style.getClickEvent();
                if (click != null && click.getAction() == ClickEvent.Action.CHANGE_PAGE
                        && click.getValue().equals(Integer.toString(target)) && screen.mouseClicked(x, y, 0)) return;
            }
        }
        throw new AssertionError("No link to page " + target);
    }

    private void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        try {
            if (mc.screen instanceof DisconnectedScreen screen) {
                if (!rejoined && screen.getNarrationMessage().getString().contains("ECHO_REJOIN")) {
                    rejoined = true;
                    title = 0;
                    mc.setScreen(new TitleScreen());
                    System.out.println("ECHO_REJOIN");
                    return;
                }
                if (book != VIEWS.length) throw new AssertionError("Disconnected before all pages arrived");
                System.out.println("ECHO_CLOSED");
                mc.stop();
                return;
            }
            if (mc.screen instanceof TitleScreen && ++title == 25) {
                mc.options.pauseOnLostFocus = false;
                var address = "127.0.0.1:" + Integer.getInteger("absfield.port");
                ConnectScreen.startConnecting(new TitleScreen(), mc, ServerAddress.parseString(address),
                        new ServerData("Echo", address, ServerData.Type.OTHER), false, null);
            }
            if (mc.player == null || !(mc.screen instanceof BookViewScreen screen)) return;
            mc.getToasts().clear();
            mc.gui.getChat().clearMessages(false);
            String view = VIEWS[book];
            if (++age == 8) {
                var content = mc.player.getMainHandItem().get(DataComponents.WRITTEN_BOOK_CONTENT);
                if (content == null || content.pages().size() != 15) throw new AssertionError("Wrong journal");
                int height = 0;
                for (var page : content.pages()) {
                    var text = page.raw();
                    int lines = mc.font.split(text, 114).size();
                    if (lines > 14 || text.getString().contains("echoes.absmod."))
                        throw new AssertionError("Bad book page, lines=" + lines + " " + text.getString());
                    height = Math.max(lines, height);
                }
                String index = content.pages().get(8).raw().getString();
                var marks = index.chars().filter(c -> c == '+').count();
                if (marks != (book == 0 ? 0 : 12)) throw new AssertionError("Bad marks " + index);
                System.out.println("ECHO_BOOK " + view + " maxLines=" + height + " marks=" + marks
                        + " locale=" + mc.options.languageCode);
                follow(screen, 9);
            }
            if (age == 18 || age == 34) {
                String name = "echo-" + view + (age == 18 ? "-index.png" : "-site.png");
                Screenshot.grab(mc.gameDirectory, name, mc.getMainRenderTarget(), ignored -> {});
            }
            if (age == 23) follow(screen, 11);
            if (age == 44) {
                screen.onClose();
                Files.writeString(Path.of("book-" + view + ".done"), "ok");
                age = 0;
                book++;
            }
        } catch (Throwable error) {
            System.out.println("ECHO_FAIL reader " + error);
            error.printStackTrace();
            mc.stop();
        }
    }
}
