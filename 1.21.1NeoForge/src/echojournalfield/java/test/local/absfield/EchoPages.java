package test.local.absfield;

import static test.local.absfield.EchoJournalField.check;

import com.abyssredemption.absmod.client.CatJournalScreen;
import com.google.gson.Gson;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;

/** Inspect rendered menu data and send real vanilla button clicks, including the duplicate-confirmation test. */
final class EchoPages {
    private static final String PREFIX = "nether_echo.absmod.";
    private static final String[] NAMES = {"overview", "lion", "scorpion", "phoenix", "supplies", "preview"};
    private static final Gson JSON = new Gson();
    private final boolean[] captured = new boolean[6];
    final EchoCase test;
    private final int[] route;
    int index, lastMenu = -1;
    boolean changed;

    EchoPages(EchoCase test) {
        this.test = test;
        route = test.tour();
    }

    int page() { return route[index]; }
    boolean ready() { return test.status(changed).equals("success"); }

    private static String text(String key, Object... args) {
        var result = Component.translatable(PREFIX + key, args).getString();
        check(!result.contains(PREFIX) && !result.isBlank(), "Missing phrase " + key);
        return result;
    }

    private static String key(Component component) {
        check(component.getContents() instanceof TranslatableContents, "Untranslated literal");
        String key = ((TranslatableContents) component.getContents()).getKey();
        check(key.startsWith(PREFIX), "Wrong screen " + key);
        return key.substring(PREFIX.length());
    }

    private record Line(String label, String value, int left, int right, int lines) {}
    private record Message(String sample, String key, String value, boolean overlay) {}
    private record Page(String sample, int seq, int menu, int page, int action, String title, String summary,
                        int width, int height, int heading, int status, List<Line> rows, List<String> controls,
                        List<Integer> widths, int enabled, String image) {}

    void notice(ClientChatReceivedEvent.System event) {
        var chat = event.getMessage();
        if (chat.getContents() instanceof TranslatableContents t && t.getKey().startsWith(PREFIX))
            System.out.println("ECHO_NOTICE " + JSON.toJson(new Message(test.name(), key(chat), chat.getString(),
                    event.isOverlay())));
    }

    private List<Line> read(Minecraft mc, List<Component> rows) {
        var data = new ArrayList<Line>();
        check(rows.size() == 5, "Expected five rows");
        for (int i = 0; i < rows.size(); i++) {
            var row = rows.get(i).getSiblings();
            check(row.size() == 3 && row.get(0).getString().equals("-1"), "Row action");
            var first = row.get(1);
            var second = row.get(2);
            String a, b;
            if (page() == 0 && i < 3) {
                a = "guardian." + i;
                b = test == EchoCase.CORRUPT ? "unknown" : (test.mask & (1 << i)) != 0 ? "earned" : "open";
            } else if ((page() == 0 || page() == 5) && i == 4) {
                a = "condition";
                b = "status." + test.status(changed);
            } else {
                a = NAMES[page()] + "." + i;
                b = a + ".detail";
            }
            check(key(first).equals(a) && key(second).equals(b) && first.getString().equals(text(a))
                    && second.getString().equals(text(b)), "Unexpected row " + a + "/" + b + " " + second.getString());
            var split = mc.font.split(second, 164);
            var line = new Line(first.getString(), second.getString(), mc.font.width(first),
                    split.stream().mapToInt(mc.font::width).max().orElseThrow(), split.size());
            if (line.left > 112 || line.right > 164 || line.lines > 2)
                System.out.println("ECHO_CLIPPED " + a + " " + line);
            data.add(line);
        }
        return data;
    }

    private static List<Button> controls(CatJournalScreen screen) {
        return screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast).toList();
    }

    private static void click(CatJournalScreen screen, int index) {
        var button = controls(screen).get(index);
        int x = button.getX() + 38, y = button.getY() + 8;
        check(button.active && screen.mouseClicked(x, y, 0), "Click failed " + index);
        screen.mouseReleased(x, y, 0);
    }

    /** A negative action closes the menu. The last confirm is handled separately after any test mutation. */
    int inspect(Minecraft mc, CatJournalScreen screen) {
        int page = page();
        int menu = screen.getMenu().containerId;
        var parts = screen.getTitle().getSiblings();
        boolean normal = test == EchoCase.REOPEN;
        check(screen.width == (normal ? 480 : 320) && screen.height == (normal ? 360 : 240)
                && parts.size() == 4 && menu != lastMenu, "Unexpected viewport or repeated menu");
        int left = (screen.width - 308) / 2, top = (screen.height - 214) / 2;
        String title = text("title", text("tab." + NAMES[page]));
        String summary = test == EchoCase.CORRUPT ? text("invalid")
                : text("summary", Integer.bitCount(test.mask), test.rounds(changed));
        int heading = mc.font.width(parts.get(0)), status = mc.font.width(parts.get(1));
        check(title.equals(parts.get(0).getString()) && summary.equals(parts.get(1).getString())
                && heading <= 288 && status <= 288, "Wrong or clipped header " + title + " " + summary);
        var rows = read(mc, parts.get(2).getSiblings());
        var buttons = controls(screen);
        var keys = parts.get(3).getSiblings();
        var labels = new ArrayList<String>();
        var widths = new ArrayList<Integer>();
        check(buttons.size() == 6 && keys.size() == 6, "Expected six controls");
        int enabled = 0;
        for (int i = 0; i < buttons.size(); i++) {
            var button = buttons.get(i);
            boolean active = i < 4 ? i + 1 != page : i != 4 || page != 5 || ready();
            String label = text(i < 4 ? "tab." + NAMES[i+1] : i == 4 ? page == 5 ? "confirm" : "tab.preview"
                    : page == 0 ? "refresh" : "tab.overview");
            int x = left + 9 + i % 3 * 97, y = top + 164 + i / 3 * 22;
            var wire = keys.get(i).getSiblings();
            check(wire.size() == 2 && wire.getFirst().getString().equals(Integer.toString(active ? 5 + i : -1))
                    && label.equals(wire.get(1).getString()) && button.visible && button.active == active
                    && button.getMessage().getString().equals(label) && mc.font.width(label) <= 85
                    && button.getX() == x && button.getY() == y && button.getWidth() == 93 && button.getHeight() == 19,
                    "Wrong control " + i + " " + label);
            if (active) enabled |= 1 << i;
            else check(!button.mouseClicked(x + 8, y + 8, 0), "Disabled button accepted");
            labels.add(label);
            widths.add(mc.font.width(label));
        }
        String image = "";
        if (!captured[page] || changed) {
            image = test.name().toLowerCase(Locale.ROOT) + "-" + NAMES[page] + (changed ? "-changed" : "") + ".png";
            Screenshot.grab(mc.gameDirectory, image, mc.getMainRenderTarget(), ignored -> {});
            captured[page] = true;
        }
        int action;
        if (index + 1 < route.length) action = route[index + 1] == 0 ? 5 : route[index + 1] - 1;
        else action = !changed && (test.pay() || test.changeHands() || test.changeTerms()) ? 4 : -1;
        System.out.println("ECHO_PAGE " + JSON.toJson(new Page(test.name(), index + (changed ? 1 : 0), menu, page,
                action, title, summary, screen.width, screen.height, heading, status, rows, labels, widths, enabled, image)));
        lastMenu = menu;
        return action;
    }

    boolean navigate(CatJournalScreen screen, int action) {
        if (index + 1 == route.length) return false;
        click(screen, action);
        index++;
        return true;
    }

    void confirm(Minecraft mc, CatJournalScreen screen) {
        check(page() == 5 && ready() && !changed && screen.getMenu().containerId == lastMenu,
                "Expected the original confirmation");
        click(screen, 4);
        if (test.pay()) {
            // Simulate a double submit on this same menu. The first exchange must close that menu.
            mc.gameMode.handleInventoryButtonClick(lastMenu, 9);
            System.out.println("ECHO_DUPLICATE sample=" + test + " menu=" + lastMenu);
        }
        changed = test.changeTerms();
    }
}
