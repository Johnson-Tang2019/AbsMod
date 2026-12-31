package test.local.absfield;

import com.abyssredemption.absmod.mixin.client.GuideBookAccessor;
import com.google.gson.JsonObject;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;

/** Inspect the synchronized book in the live screen with the selected client font. */
final class IndexBookFit {
    // Use the same positions and wrap width as 1.21.1 BookViewScreen.render.
    private static final int WIDTH = 114, TOP = BookViewScreen.PAGE_TEXT_Y_OFFSET + 2;
    private static final int ROWS = 128 / 9;
    private final List<String> failed = new ArrayList<>();

    void inspect(Minecraft mc, String name, int count) {
        var screen = (BookViewScreen) mc.screen;
        var access = (GuideBookAccessor) screen;
        var book = access.absmod$getBook();
        int total = book.getPageCount();
        if (access.absmod$getPage() != 0 || total != count)
            throw new AssertionError(name + " opened at page " + (access.absmod$getPage() + 1)
                    + ", got " + total + " pages, expected " + count);
        boolean handbook = name.equals("handbook");
        try {
            for (int number = 1; number <= total; ++number) {
                int page = number - 1;
                if (page > 0 && !screen.setPage(page) || access.absmod$getPage() != page)
                    throw new AssertionError(name + " cannot visit page " + number);
                var value = book.pages().get(page);
                var lines = mc.font.split(book.getPage(page), WIDTH);
                int widest = lines.stream().mapToInt(mc.font::width).max().orElse(0);
                int indicator = mc.font.width(Component.translatable("book.pageIndicator", number, total));
                String raw = value.getString();
                var errors = new ArrayList<String>();
                if (lines.isEmpty() || lines.size() > ROWS) errors.add("rows");
                int extract = handbook && number >= 129 ? mc.font.split(book.getPage(page), 254).size() : 0;
                if (extract > 9) errors.add("journal-rows");
                if (widest < 1 || widest > WIDTH) errors.add("width");
                if (indicator < 1 || indicator > 148 - BookViewScreen.PAGE_TEXT_X_OFFSET) errors.add("indicator");
                if (handbook && (!(value.getContents() instanceof TranslatableContents entry)
                        || !entry.getKey().equals("guide.absmod.page." + number))) errors.add("wrong-key");
                if (raw.contains(".absmod.") || raw.contains("\ufffd")) errors.add("translation");
                // Older single-paragraph entries use an opening phrase, as in GuideSearch.
                var pair = raw.split("[\\r\\n：:]|。|\\. ", 2);
                if (pair.length != 2 || pair[0].isBlank() || pair[1].isBlank()) errors.add("title/body");
                if (!clear(screen, indicator, lines.size())) errors.add("overlap");
                if (!errors.isEmpty()) failed.add(name + "/" + number + "=" + errors);
                var row = new JsonObject();
                row.addProperty("book", name);
                row.addProperty("page", number);
                row.addProperty("lines", lines.size());
                if (extract > 0) row.addProperty("journalRows", extract);
                row.addProperty("width", widest);
                row.addProperty("indicator", indicator);
                row.addProperty("errors", String.join(",", errors));
                row.addProperty("text", raw);
                System.out.println("INDEX_FIT " + row);
                System.out.println((handbook ? "FIELD_RESULT" : "INDEX_BOOK " + name)
                        + " page=" + number + " lines=" + lines.size());
            }
        } finally {
            screen.setPage(0);
        }
    }

    private static boolean clear(BookViewScreen screen, int indicator, int rows) {
        int book = (screen.width - 192) / 2;
        int left = book + BookViewScreen.PAGE_TEXT_X_OFFSET;
        int top = BookViewScreen.PAGE_INDICATOR_TEXT_Y_OFFSET + 2;
        int bottom = TOP + rows * 9;
        if (left < 0 || left + WIDTH > screen.width || bottom > screen.height
                || bottom > 159 || top + 9 > TOP) return false;
        for (var child : screen.children()) {
            if (!(child instanceof AbstractWidget button) || !button.visible) continue;
            int x = button.getX(), y = button.getY();
            int right = x + button.getWidth(), end = y + button.getHeight();
            if (x < 0 || y < 0 || right > screen.width || end > screen.height) return false;
            if (x < left + WIDTH && right > left && y < bottom && end > TOP) return false;
            if (x < book + 148 && right > book + 148 - indicator && y < top + 9 && end > top) return false;
        }
        return true;
    }

    void finish() {
        if (!failed.isEmpty()) throw new AssertionError("Book layout " + failed);
    }
}
