package test.local.absfield;

import static test.local.absfield.NineArena.*;

import com.abyssredemption.absmod.mixin.client.GuideBookAccessor;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import dev.ftb.mods.ftbquests.client.ClientQuestFile;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardOpenOption;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/** Check the real rendered pages, including every return route and actual FTB client translations. */
final class NineScreen {
    private final String phase;
    private int frames, detail;

    NineScreen(boolean reopen) { phase = reopen ? "reopen" : "initial"; }

    static void photo(Minecraft mc, String name) {
        Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), ignored -> {});
    }

    private static int page(BookViewScreen book) { return ((GuideBookAccessor)book).absmod$getPage() + 1; }

    private static boolean follow(BookViewScreen book, int target) {
        int start = (book.width - 192) / 2 + 36;
        for (int y = 34; y < 158; y += 9) for (int x = start; x < start + 114; x += 2) {
            var style = book.getClickedComponentStyleAt(x, y);
            var link = style == null ? null : style.getClickEvent();
            if (link == null || link.getAction() != ClickEvent.Action.CHANGE_PAGE
                    || !link.getValue().equals(Integer.toString(target))) continue;
            return book.mouseClicked(x, y, 0) && page(book) == target;
        }
        return false;
    }

    private static String label(String key, Object... values) {
        String path = "guide.absmod.review." + key;
        String value = Component.translatable(path, values).getString();
        check(!value.isBlank() && !value.equals(path), "missing " + path);
        return value;
    }

    void clientQuests(Minecraft mc) throws IOException {
        var chapter = ClientQuestFile.getInstance().getChapter(NineLog.CHAPTER);
        check(chapter != null && chapter.getQuests().size() == 301, "client chapter");
        var gson = new Gson();
        var fields = new JsonObject();
        fields.addProperty("chapter." + chapter.getCodeString() + ".title", chapter.getTitle().getString());
        for (var quest : chapter.getQuests()) {
            String key = "quest." + quest.getCodeString();
            fields.addProperty(key + ".title", quest.getTitle().getString());
            fields.add(key + ".quest_desc", gson.toJsonTree(quest.getDescription().stream().map(Component::getString).toList()));
        }
        Files.writeString(mc.gameDirectory.toPath().resolve(phase + "-ftb.json"), gson.toJson(fields),
                StandardOpenOption.CREATE_NEW);
    }

    boolean manual(Minecraft mc, BookViewScreen book) {
        if (++frames == 4) {
            var pages = ((GuideBookAccessor)book).absmod$getBook().pages();
            check(pages.size() == 208, "wrong handbook size " + pages.size());
            for (int i = 147; i <= 208; i++) {
                var text = pages.get(i - 1);
                int lines = mc.font.split(text, 114).size();
                check(!text.getString().contains("guide.absmod.") && lines > 0 && lines <= 14, "handbook " + i);
            }
            book.setPage(151);
        }
        if (frames != 10) return false;
        check(page(book) == 152, "cannot reach last solo review page");
        photo(mc, phase + "-manual");
        book.onClose();
        frames = 0;
        return true;
    }

    boolean journal(Minecraft mc, BookViewScreen book, List<NineLog.Entry> entries) {
        var pages = ((GuideBookAccessor)book).absmod$getBook().pages();
        if (++frames == 5) {
            check(page(book) == 1 && pages.size() == 33, "wrong journal size " + pages.size());
            for (int i = 24; i <= 33; i++) {
                var text = pages.get(i - 1);
                int lines = mc.font.split(text, 114).size();
                check(lines > 0 && lines <= 14 && !text.getString().contains("guide.absmod.")
                        && !text.getString().contains("entity.absmod."), "journal layout " + i + " " + lines);
            }
            if (!follow(book, 24))
                for (int i = 1; i < 24; ++i) book.keyPressed(GLFW.GLFW_KEY_PAGE_DOWN, 0, 0);
            check(page(book) == 24, "unreachable review index");
        } else if (frames >= 11 && (frames - 11) % 6 == 0) {
            if (page(book) == 24) {
                check(pages.get(23).getString().contains(label("title")), "review title");
                if (detail == 9) {
                    photo(mc, phase + "-back");
                    book.onClose();
                    return true;
                }
                if (detail == 0) photo(mc, phase + "-index");
                check(follow(book, 25 + detail), "missing detail " + detail);
            } else {
                check(page(book) == 25 + detail, "wrong review page");
                var kind = KINDS[detail];
                var row = entries.get(detail);
                String seconds = String.format(Locale.ROOT, "%.2f", row.ticks() / 20.0);
                String text = pages.get(24 + detail).getString();
                check(text.contains(Component.translatable("entity.absmod." + kind.id()).getString())
                        && text.contains(label("wins", 1, row.losses() == 0 ? 1 : 0))
                        && text.contains(label("hits", row.hits(), row.losses()))
                        && text.indexOf(seconds) >= 0 && text.indexOf(seconds) != text.lastIndexOf(seconds)
                        && !text.contains(label("empty")), "wrong record " + kind + " " + text);
                photo(mc, phase + "-" + kind.id());
                System.out.println("NINE_PAGE rank=" + kind.tier() + " page=" + page(book)
                        + " seconds=" + seconds + " hits=" + row.hits() + " losses=" + row.losses());
                check(follow(book, 24), "missing return " + kind);
                ++detail;
            }
        }
        return false;
    }
}
