package test.local.absfield;

import static test.local.absfield.ReviewChecks.*;

import com.abyssredemption.absmod.boss.GuardianKind;
import com.abyssredemption.absmod.mixin.client.GuideBookAccessor;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import org.lwjgl.glfw.GLFW;

/** Read actual localized book pages and press rendered links. No journal data is assembled by this check. */
final class ReviewBook {
    private int frames;

    private static int page(BookViewScreen book) { return ((GuideBookAccessor)book).absmod$getPage() + 1; }

    private static String label(String key, Object... values) {
        String path = "guide.absmod.review." + key;
        String content = Component.translatable(path, values).getString();
        check(!content.isBlank() && !content.equals(path), "missing label " + path);
        return content;
    }

    private static boolean link(BookViewScreen book, int target, boolean follow) {
        int start = (book.width - 192) / 2 + 36;
        for (int y = 34; y < 158; y += 9) for (int x = start; x < start + 114; x += 2) {
            var style = book.getClickedComponentStyleAt(x, y);
            var click = style == null ? null : style.getClickEvent();
            if (click == null || click.getAction() != ClickEvent.Action.CHANGE_PAGE
                    || !click.getValue().equals(Integer.toString(target))) continue;
            if (follow) check(book.mouseClicked(x, y, 0) && page(book) == target, "dead page link " + target);
            return true;
        }
        return false;
    }

    private static String seconds(int ticks) { return String.format(Locale.ROOT, "%.2f", ticks / 20.0); }

    private static void photo(Minecraft mc, String name) {
        Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), ignored -> {});
    }

    boolean tick(Minecraft mc, BookViewScreen book, String name, ReviewChecks.Record row) {
        var pages = ((GuideBookAccessor)book).absmod$getBook().pages();
        if (++frames == 5) {
            check(page(book) == 1 && pages.size() == Integer.getInteger("absfield.guardianPages", 47),
                    "unexpected guardian book " + pages.size());
            for (int number = 24; number <= pages.size(); number++) {
                var page = pages.get(number - 1);
                int lines = mc.font.split(page, 114).size();
                check(lines > 0 && lines <= 14 && !page.getString().contains("guide.absmod.")
                        && !page.getString().contains("entity.absmod."), "bad layout " + number + " " + lines);
                if (number >= 43) {
                    String key = number == 43 ? "title" : "empty";
                    check(page.getString().contains(Component.translatable("guide.absmod.duel." + key).getString()),
                            "unexpected technique in a hare blade trial " + number);
                } else if (number > 33) {
                    var kind = GuardianKind.values()[number - 34];
                    String title = Component.translatable("entity.absmod." + kind.id()).getString();
                    var role = number == 34 && row.wins() > 0
                            ? Component.translatable("guide.absmod.roles.blade", "96.0", "100.0%")
                            : Component.translatable("guide.absmod.roles.empty");
                    check(page.getString().contains(title) && page.getString().contains(role.getString()),
                            "wrong role breakdown " + number);
                } else if (number > 24) {
                    var kind = GuardianKind.values()[number - 25];
                    String title = Component.translatable("entity.absmod." + kind.id()).getString();
                    check(page.getString().contains(title), "wrong rank " + number);
                    if (number > 25 || row.wins() == 0)
                        check(page.getString().contains(label("empty")), "unexpected history " + kind);
                }
            }
            if (!link(book, 24, true)) {
                for (int i = 1; i < 24; ++i) book.keyPressed(GLFW.GLFW_KEY_PAGE_DOWN, 0, 0);
            }
            check(page(book) == 24, "no route to review");
        } else if (frames == 12) {
            check(page(book) == 24 && pages.get(23).getString().contains(label("title")), "wrong review index");
            for (int target = 25; target <= 33; target++)
                check(link(book, target, false), "missing guardian row " + target);
            photo(mc, name + "-index");
            check(link(book, 25, true), "no Bell Hare link");
        } else if (frames == 19) {
            check(page(book) == 25, "missing Bell Hare page");
            String text = pages.get(24).getString();
            if (row.wins() > 0) {
                check(!text.contains(label("empty")) && text.contains(label("wins", row.wins(), row.clean()))
                        && text.contains(seconds(row.best())) && text.contains(seconds(row.last()))
                        && text.contains(label("hits", row.hits(), row.losses())), "wrong battle record " + text);
            }
            photo(mc, name + "-hare");
            System.out.println("REVIEW_BOOK " + name + " pages=" + pages.size() + " links=9 wins=" + row.wins() + " text64="
                    + Base64.getEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_8)));
            check(link(book, 34, true), "missing Bell Hare role link");
        } else if (frames == 23) {
            check(page(book) == 34 && link(book, 24, false) && link(book, 25, true), "bad role return links");
        } else if (frames == 27) {
            check(page(book) == 25 && link(book, 24, true), "missing return link");
            System.out.println("REVIEW_ROLES " + name + " page=34 return=25");
        } else if (frames == 33) {
            check(page(book) == 24, "did not return to the review index");
            photo(mc, name + "-back");
            book.onClose();
            return true;
        }
        return false;
    }
}
