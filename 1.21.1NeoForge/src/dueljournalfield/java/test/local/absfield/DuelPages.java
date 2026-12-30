package test.local.absfield;

import static test.local.absfield.DuelJournalField.check;
import static test.local.absfield.JournalStates.KEYS;

import com.abyssredemption.absmod.mixin.client.GuideBookAccessor;
import com.google.gson.JsonObject;
import java.util.ArrayDeque;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;

/** Scan real client hit regions and follow vanilla page events. No forced page jump is accepted. */
final class DuelPages {
    private static final int WIDTH = 114;
    private static final int TOP = BookViewScreen.PAGE_TEXT_Y_OFFSET + 2;
    private static final int ROWS = 128 / 9;
    private final ArrayDeque<Integer> route = new ArrayDeque<>();
    private final Set<Integer> photographed = new HashSet<>();
    private final JournalStates.Case sample;
    private final Minecraft mc;
    private final BookViewScreen book;
    private final GuideBookAccessor accessor;
    private int clicks;
    int errors;

    DuelPages(Minecraft mc, BookViewScreen book, JournalStates.Case sample) {
        this.sample = sample;
        this.mc = mc;
        this.book = book;
        this.accessor = (GuideBookAccessor) book;
        check(page() == 1 && accessor.absmod$getBook().getPageCount() == 47, "Expected 47 pages on page one");
        check(book.width == 320 && book.height == 240, "Expected compact viewport");
        for (int number = 1; number <= 47; number++) inspect(number);
        route.add(43);
        for (int i = 0; i < KEYS.length; i++) {
            int detail = 44 + i;
            route.addAll(List.of(detail, 43, detail, 3+i, 1, 43, detail, 15+i, 3+i, 1, 43));
        }
        route.addAll(List.of(1, 43, 24, 1, 14, 24, 33, 42, 33, 24, 1));
    }

    int page() {
        return accessor.absmod$getPage() + 1;
    }

    private void note(boolean ok, int number, String detail) {
        if (ok) return;
        errors++;
        System.out.println("JOURNAL_ERROR sample=" + sample + " page=" + number + " error=" + detail);
    }

    private static String text(String suffix, Object... args) {
        String key = "guide.absmod.duel." + suffix;
        var result = Component.translatable(key, args).getString();
        check(!result.isBlank() && !result.contains(key), "Missing translation " + key);
        return result;
    }

    private void inspect(int number) {
        var page = accessor.absmod$getBook().getPage(number - 1);
        String raw = page.getString();
        var lines = mc.font.split(page, WIDTH);
        int widest = lines.stream().mapToInt(mc.font::width).max().orElse(0);
        int header = mc.font.width(Component.translatable("book.pageIndicator", number, 47));
        note(!lines.isEmpty() && lines.size() <= ROWS && widest > 0 && widest <= WIDTH
                && header > 0 && header <= 148 - BookViewScreen.PAGE_TEXT_X_OFFSET, number, "overflow");
        note(!raw.contains(".absmod.") && !raw.contains("\ufffd"), number, "untranslated");
        if (number == 1) note(raw.contains(text("open")), number, "entry");
        if (number == 43) {
            note(raw.startsWith(text("title")) && raw.contains(text("legend")) && raw.contains(text("rules")),
                    number, "overview");
            int prior = -1;
            for (int i = 0; i < KEYS.length; i++) {
                int found = raw.indexOf(sample.record(i).symbol + text("title." + KEYS[i]));
                note(found > prior, number, "missing or reordered status " + KEYS[i]);
                prior = found;
            }
        } else if (number > 43) {
            int i = number - 44;
            var record = sample.record(i);
            note(raw.startsWith(text("title." + KEYS[i])) && raw.contains(text("solo"))
                    && raw.contains(text("tips." + KEYS[i])), number, "title or instructions");
            String expected = switch (record) {
                case BLANK -> text("empty");
                case ERROR -> text("unreadable");
                case MAX, ZERO -> text("wins", record.wins) + "\n" + text("best", record.best) + "\n"
                        + text("last", record.last);
            };
            note(raw.contains(expected) && raw.contains(text("empty")) == (record == JournalStates.Record.BLANK)
                    && raw.contains(text("unreadable")) == (record == JournalStates.Record.ERROR), number, "wrong record");
        }
        var row = new JsonObject();
        row.addProperty("sample", sample.toString());
        row.addProperty("page", number);
        row.addProperty("lines", lines.size());
        row.addProperty("width", widest);
        row.addProperty("header", header);
        row.addProperty("text", raw);
        System.out.println("JOURNAL_FIT " + row);
    }

    private void checkButtons(int number) {
        int start = (book.width - 192) / 2;
        int left = start + BookViewScreen.PAGE_TEXT_X_OFFSET;
        int bottom = TOP + 9 * mc.font.split(accessor.absmod$getBook().getPage(number-1), WIDTH).size();
        int top = BookViewScreen.PAGE_INDICATOR_TEXT_Y_OFFSET + 2;
        int indicator = mc.font.width(Component.translatable("book.pageIndicator", number, 47));
        note(left >= 0 && left + WIDTH <= book.width && bottom <= 159 && top + 9 <= TOP, number, "outside book");
        for (var control : book.children()) {
            if (!(control instanceof AbstractWidget button) || !button.visible) continue;
            int x = button.getX(), y = button.getY(), right = x + button.getWidth(), end = y + button.getHeight();
            note(x >= 0 && y >= 0 && right <= book.width && end <= book.height, number, "button outside viewport");
            note(!(x < left + WIDTH && right > left && y < bottom && end > TOP), number, "button over body");
            note(!(x < start + 148 && right > start + 148 - indicator && y < top + 9 && end > top),
                    number, "button over header");
        }
    }

    private void click(int target) {
        int from = page();
        int left = (book.width - 192) / 2 + 36;
        for (int y = 34; y < 158; y += 9) for (int x = left; x < left + WIDTH; x++) {
            var style = book.getClickedComponentStyleAt(x, y);
            var event = style == null ? null : style.getClickEvent();
            if (event == null || event.getAction() != ClickEvent.Action.CHANGE_PAGE
                    || !Integer.toString(target).equals(event.getValue())) continue;
            check(book.mouseClicked(x, y, 0) && page() == target, "Dead link " + from + "->" + target);
            clicks++;
            System.out.println("JOURNAL_LINK sample=" + sample + " from=" + from + " to=" + target + " x=" + x + " y=" + y);
            return;
        }
        note(false, from, "Unclickable target " + target);
        // Continue collecting diagnostics, but any forced page makes the run fail.
        check(book.setPage(target - 1), "Missing target " + target);
    }

    boolean step() {
        int number = page();
        if ((number == 1 || number >= 43) && photographed.add(number)) {
            checkButtons(number);
            String name = sample.name().toLowerCase(java.util.Locale.ROOT) + "-" + number;
            Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), ignored -> {});
        }
        if (!route.isEmpty()) {
            click(route.removeFirst());
            return false;
        }
        check(photographed.size() == 6 && page() == 1, "Incomplete page route");
        System.out.println("JOURNAL_CASE sample=" + sample + " pages=47 links=" + clicks + " images=" + photographed.size());
        book.onClose();
        return true;
    }
}
