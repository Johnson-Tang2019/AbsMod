package test.local.absfield;

import static test.local.absfield.OrchardJournalField.check;

import com.abyssredemption.absmod.client.CatJournalScreen;
import com.google.gson.Gson;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import test.local.absfield.OrchardPlot.Moment;

/** Inspect synchronized text, button hit boxes and all directed page transitions on the native menu. */
final class OrchardPages {
    private static final String PREFIX = "orchard.absmod.ui.";
    private static final String[] PAGES = {"book", "brush", "harvest", "treats", "spring"};
    private static final int[] TOUR = {0, 0, 1, 0, 2, 0, 3, 0, 4, 1, 1, 2, 1, 3, 1, 4, 2, 2, 3, 2, 4, 3, 3, 4, 4, 0};
    private static final int[] QUICK = {0, 1, 2, 3, 4, 0, 0};
    private static final Gson JSON = new Gson();
    private final int[] route;
    private final Moment moment;
    private final boolean[] photographed = new boolean[5];
    private int index, lastTime = -1;
    int lastId = -1;

    OrchardPages(Moment moment) {
        this.moment = moment;
        route = moment == Moment.FIRST ? TOUR : QUICK;
    }

    private static String phrase(String suffix, Object... args) {
        var result = Component.translatable(PREFIX + suffix, args).getString();
        check(!result.contains(PREFIX) && !result.isBlank(), "Untranslated " + suffix);
        return result;
    }

    private static int seconds(Component summary) {
        check(summary.getContents() instanceof TranslatableContents, "Missing summary");
        var content = (TranslatableContents) summary.getContents();
        if (content.getKey().equals(PREFIX + "idle")) return 0;
        check(content.getKey().equals(PREFIX + "time") && content.getArgs().length == 2, "Wrong timing summary");
        var arg = content.getArgs()[1];
        return Integer.parseInt(arg instanceof Component c ? c.getString() : arg.toString());
    }

    private String progress(int bit) {
        var name = phrase("mark." + OrchardPlot.KEYS[bit]);
        return phrase((moment.mask & 1 << bit) != 0 ? "done" : "todo", name);
    }

    private record Line(String label, String value, int left, int right, int height) {}
    private record View(String moment, int index, int id, int page, int action, String title, String summary,
                        int seconds, int server, int headingWidth, int summaryWidth, List<Line> rows,
                        List<String> buttons, List<Integer> widths, String image) {}

    private List<Line> lines(Font font, List<Component> rows, String page) {
        check(rows.size() == 5, "Wrong row count");
        var lines = new ArrayList<Line>();
        for (int i = 0; i < 5; i++) {
            var parts = rows.get(i).getSiblings();
            check(parts.size() == 3 && parts.getFirst().getString().equals("-1"), "Expected a read-only row");
            var first = parts.get(1);
            var second = parts.get(2);
            String label, value;
            if (!page.equals("book")) {
                label = phrase(page + "." + i);
                value = phrase(page + "." + i + ".hint");
            } else if (i < 3) {
                label = progress(i);
                value = progress(i + 3);
            } else {
                label = phrase(i == 3 ? "book.next" : "book.timer");
                value = phrase(i == 4 ? "book.refresh" : moment.active ? "book.choose" : "book.start");
            }
            check(first.getString().equals(label) && second.getString().equals(value), "Mismatch " + page + "/" + i);
            var split = font.split(second, 164);
            int max = split.stream().mapToInt(font::width).max().orElseThrow();
            var line = new Line(label, value, font.width(first), max, split.size());
            if (line.left > 112 || line.right > 164 || line.height > 2) {
                System.out.println("PLOT_OVERFLOW " + page + " " + line);
            }
            lines.add(line);
        }
        return lines;
    }

    private static List<Button> buttons(CatJournalScreen screen) {
        return screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast).toList();
    }

    static void click(CatJournalScreen screen, int target) {
        var button = buttons(screen).get(target);
        int x = button.getX() + button.getWidth() / 2;
        int y = button.getY() + button.getHeight() / 2;
        check(button.active && screen.mouseClicked(x, y, 0), "Button refused " + target);
        screen.mouseReleased(x, y, 0);
    }

    boolean waitForClock() {
        return moment == Moment.FIRST && index == 0;
    }

    boolean inspect(Minecraft mc, CatJournalScreen screen, int now) {
        int page = route[index];
        String key = PAGES[page];
        var parts = screen.getTitle().getSiblings();
        var font = mc.font;
        int count = Integer.bitCount(moment.mask);
        boolean normal = moment == Moment.NORMAL;
        check(screen.width == (normal ? 480 : 320) && screen.height == (normal ? 360 : 240)
                && parts.size() == 4, "Unexpected viewport or title");
        int left = (screen.width - 308) / 2, top = (screen.height - 214) / 2;
        int time = seconds(parts.get(1));
        var title = parts.get(0).getString();
        var summary = parts.get(1).getString();
        check(title.equals(phrase("title", phrase("tab." + key)))
                && summary.equals(moment.active ? phrase("time", count, time) : phrase("idle", count))
                && font.width(title) <= 288 && font.width(summary) <= 288, "Unexpected header " + title + "/" + summary);
        check(moment.active ? time >= now && time <= 300 && (lastTime < 0 || lastTime >= time) : time == 0,
                "Invalid remaining time");
        if (moment == Moment.FIRST && index == 1) check(time < lastTime, "Refresh did not advance server time");
        var rows = lines(font, parts.get(2).getSiblings(), key);
        var widgets = buttons(screen);
        check(widgets.size() == 6 && parts.get(3).getSiblings().size() == 6, "Wrong controls");
        var labels = new ArrayList<String>();
        var widths = new ArrayList<Integer>();
        for (int i = 0; i < 6; i++) {
            var button = widgets.get(i);
            String label = phrase(i == 5 ? "refresh" : "tab." + PAGES[i]);
            int x = left + 9 + i % 3 * 97, y = top + 164 + i / 3 * 22;
            check(button.getX() == x && button.getY() == y && button.getWidth() == 93 && button.getHeight() == 19
                    && button.visible && button.active == (i != page) && button.getMessage().getString().equals(label)
                    && font.width(label) <= 85 && x + 93 <= screen.width && y + 19 <= screen.height,
                    "Clipped or wrong control " + i + " " + label);
            if (i == page) check(!button.mouseClicked(x + 20, y + 6, 0), "Disabled tab accepted a click");
            labels.add(label);
            widths.add(font.width(label));
        }
        int id = screen.getMenu().containerId;
        int action = index + 1 == route.length ? -1 : route[index + 1] == page ? 5 : route[index + 1];
        String image = "";
        if (!photographed[page]) {
            image = "orchard-" + moment.ordinal() + "-" + key + ".png";
            Screenshot.grab(mc.gameDirectory, image, mc.getMainRenderTarget(), ignored -> {});
            photographed[page] = true;
        }
        var view = new View(moment.name(), index, id, page, action, title, summary, time, now,
                font.width(parts.get(0)), font.width(parts.get(1)), rows, labels, widths, image);
        System.out.println("PLOT_PAGE " + JSON.toJson(view));
        lastTime = time;
        lastId = id;
        index++;
        if (action < 0) return true;
        click(screen, action);
        return false;
    }
}
