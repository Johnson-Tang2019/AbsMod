package test.local.absfield;

import static test.local.absfield.RoleLedger.check;

import com.abyssredemption.absmod.boss.GuardianDamage.Source;
import com.abyssredemption.absmod.boss.GuardianKind;
import com.abyssredemption.absmod.mixin.client.GuideBookAccessor;
import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.toasts.ToastComponent;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;

/** Visit every link using the real rendered book. Never set its page or rebuild the server book. */
final class RoleBook {
    private final String label;
    private final RoleLedger.Report report;
    private final int limit;
    private int frames, phase, index, waitTicks;

    RoleBook(String label, RoleLedger.Report report, boolean all) {
        this.label = label;
        this.report = report;
        this.limit = all ? 9 : 1;
    }

    static void photo(Minecraft mc, String name) {
        Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), ignored -> {});
        System.out.println("ROLE_PHOTO name=" + name);
    }

    private static int page(BookViewScreen book) { return ((GuideBookAccessor)book).absmod$getPage() + 1; }

    private static void click(BookViewScreen book, int target) {
        int left = (book.width - 192) / 2 + 36;
        for (int y = 34; y < 158; y += 9) for (int x = left; x < left + 114; ++x) {
            var style = book.getClickedComponentStyleAt(x, y);
            var event = style == null ? null : style.getClickEvent();
            if (event == null || event.getAction() != ClickEvent.Action.CHANGE_PAGE
                    || !event.getValue().equals(Integer.toString(target))) continue;
            check(book.mouseClicked(x, y, 0) && page(book) == target, "dead link " + target);
            return;
        }
        throw new AssertionError("missing link " + page(book) + " -> " + target);
    }

    private static String value(String key, Object... args) {
        String path = "guide.absmod." + key;
        String text = Component.translatable(path, args).getString();
        check(!text.isBlank() && !text.contains(path), "untranslated " + path);
        return text;
    }

    private void validate(int i, String review, String roles) {
        String guardian = Component.translatable("entity.absmod." + GuardianKind.values()[i].id()).getString();
        check(review.contains(guardian) && roles.contains(guardian) && review.contains(value("roles.open"))
                && roles.contains(value("roles.title")) && roles.contains(value("roles.back")), "wrong guardian " + i);
        boolean won = i == 0 && report.row().wins() > 0;
        if (won) {
            var row = report.row();
            check(review.contains(value("review.wins", row.wins(), row.clean()))
                    && review.contains(value("review.hits", row.hits(), row.losses()))
                    && review.contains(value("review.best", String.format(Locale.ROOT, "%.2f", row.best() / 20.0)))
                    && review.contains(value("review.last", String.format(Locale.ROOT, "%.2f", row.last() / 20.0))),
                    "base review changed " + review);
        } else check(review.contains(value("review.empty")), "invented base record");
        if (!won || report.damage() == null) {
            check(roles.contains(value(won ? "roles.old" : "roles.empty")) && roles.contains(value("roles.start"))
                    && !roles.contains("%") && !roles.contains(value("roles.total", "96.0")), "invented shares " + roles);
            return;
        }
        var damage = report.damage();
        check(roles.contains(value("roles.total", "96.0")) && roles.contains(value("roles.note"))
                && roles.chars().filter(c -> c == '%').count() == 5, "wrong role summary " + roles);
        for (var source : Source.values()) {
            String key = "roles." + source.name().toLowerCase(Locale.ROOT);
            check(roles.contains(value(key, damage.points(source), damage.share(source))), "bad " + source + " " + roles);
        }
    }

    // Small screens share pixels with new advancements and FTB notifications. Let both queues drain.
    private static boolean unobstructed(Minecraft mc) {
        try {
            for (String name : List.of("visible", "queued")) {
                var field = ToastComponent.class.getDeclaredField(name);
                field.setAccessible(true);
                if (!((Collection<?>) field.get(mc.getToasts())).isEmpty()) return false;
            }
            return true;
        } catch (ReflectiveOperationException error) {
            throw new AssertionError("Cannot inspect notification queues", error);
        }
    }

    boolean tick(Minecraft mc, BookViewScreen book) {
        if (!unobstructed(mc)) {
            ++waitTicks;
            frames = 0;
            return false;
        }
        if (++frames < 4) return false;
        frames = 0;
        var pages = ((GuideBookAccessor)book).absmod$getBook().pages();
        int review = 25 + index, roles = 34 + index;
        switch (phase) {
            case 0 -> {
                check(book.width == 320 && book.height == 240 && page(book) == 1
                                && pages.size() == Integer.getInteger("absfield.guardianPages", 47),
                        "wrong book " + pages.size() + " viewport " + book.width + "x" + book.height);
                for (int n = 24; n <= pages.size(); ++n) {
                    var text = pages.get(n - 1);
                    int rows = mc.font.split(text, 114).size();
                    check(rows > 0 && rows <= 14 && !text.getString().contains("guide.absmod.")
                            && !text.getString().contains("entity.absmod."), "layout " + n + " " + rows + " " + text.getString());
                }
                for (int i = 0; i < 9; i++) validate(i, pages.get(24 + i).getString(), pages.get(33 + i).getString());
                click(book, 24);
                phase++;
            }
            case 1 -> {
                check(page(book) == 24, "no index");
                if (index == limit) {
                    System.out.println("ROLE_NOTIFICATIONS name=" + label + " waited=" + waitTicks);
                    System.out.println("ROLE_LINKS name=" + label + " chains=" + limit
                            + " pages=" + pages.size() + " size=320x240");
                    book.onClose();
                    return true;
                }
                click(book, review);
                phase++;
            }
            case 2 -> {
                check(page(book) == review, "wrong guardian");
                if (index == 0) photo(mc, label + "-review");
                click(book, roles);
                phase++;
            }
            case 3 -> {
                check(page(book) == roles, "wrong breakdown");
                if (index == 0) {
                    photo(mc, label + "-roles");
                    String text = pages.get(roles - 1).getString();
                    System.out.println("ROLE_PAGE name=" + label + " rows=" + mc.font.split(pages.get(roles - 1), 114).size()
                            + " text64=" + Base64.getEncoder().encodeToString(text.getBytes(StandardCharsets.UTF_8)));
                }
                if (index == 8) photo(mc, label + "-last");
                click(book, review);
                phase++;
            }
            case 4 -> {
                check(page(book) == review, "wrong return");
                click(book, roles);
                phase++;
            }
            case 5 -> {
                check(page(book) == roles, "wrong repeat");
                click(book, 24);
                ++index;
                phase = 1;
            }
        }
        return false;
    }
}
