package test.local.absfield;

import com.abyssredemption.absmod.client.GuideIndexScreen;
import com.abyssredemption.absmod.client.GuideJournalScreen;
import com.abyssredemption.absmod.commission.JourneyLog;
import com.abyssredemption.absmod.mixin.client.GuideBookAccessor;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.item.ItemStack;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ScreenEvent;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;

/** Drive the real widgets and compare their labels and landing pages independently of JournalSearch. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class CompassField extends RouteProbe {
    private static final int CTRL = Minecraft.ON_OSX ? GLFW.GLFW_MOD_SUPER : GLFW.GLFW_MOD_CONTROL;
    private static final String FIND = "guide.absmod.journal.find";
    private ItemStack guide;
    private int last;

    public CompassField() {
        super("compass");
        act("journal shortcut", 2, mc -> {
            guide = mc.player.getMainHandItem().copy();
            last = ((GuideBookAccessor) book).absmod$getBook().pages().size();
            landed(mc, 1);
            journal(mc);
            chapter(mc, 11, 0);
            key(mc, GLFW.GLFW_KEY_PAGE_DOWN);
            key(mc, GLFW.GLFW_KEY_DOWN);
            key(mc, GLFW.GLFW_KEY_DOWN);
            chapter(mc, 12, 2);
            var original = mc.screen;
            var focus = original.getFocused();
            for (int mods : new int[]{0, CTRL | GLFW.GLFW_MOD_SHIFT, CTRL | GLFW.GLFW_MOD_ALT}) {
                original.keyPressed(GLFW.GLFW_KEY_F, 0, mods);
                check(mc.screen == original && original.getFocused() == focus, "Stole a modified shortcut");
                original.keyReleased(GLFW.GLFW_KEY_F, 0, mods);
            }
        });
        photo("01-original");
        act("all sections", 2, this::sections);
        photo("02-last-group");
        act("selection", 2, mc -> {
            key(mc, GLFW.GLFW_KEY_PAGE_UP);
            group(mc, JourneyLog.PAGES.size() - 2);
            key(mc, GLFW.GLFW_KEY_PAGE_DOWN);
            key(mc, GLFW.GLFW_KEY_DOWN);
            check(mc.screen.mouseScrolled(120, 90, 0, -1), "Missed wheel");
            key(mc, GLFW.GLFW_KEY_ENTER);
            landed(mc, last - 3);
            journal(mc);
            input(mc, "");
            group(mc, JourneyLog.PAGES.size() - 1);
            search(mc);
            input(mc, "");
            group(mc, JourneyLog.PAGES.size() - 1);
            System.out.println("READ_REFOCUS group=" + JourneyLog.PAGES.size() + " preserved=true");
            key(mc, GLFW.GLFW_KEY_UP);
            key(mc, GLFW.GLFW_KEY_KP_ENTER);
            landed(mc, last - 4);
            journal(mc);
            key(mc, GLFW.GLFW_KEY_ESCAPE);
            chapter(mc, 12, 2);
            System.out.println("READ_FOCUS keys=true wheel=true restored=12/2");
        });
        act("word search", 2, mc -> {
            press(mc, FIND);
            input(mc, "");
            type(mc, "探矿器");
            first(mc, "survey.signal");
            key(mc, GLFW.GLFW_KEY_ENTER);
            landed(mc, 129);
            journal(mc);
            input(mc, "探矿器");
            replace(mc, "ＯＲＥ　探矿器");
            first(mc, "survey.signal");
        });
        photo("03-mixed");
        act("foreign alias", 2, mc -> {
            panel(mc, 110, 60);
            landed(mc, 129);
            journal(mc);
            input(mc, "ＯＲＥ　探矿器");
            replace(mc, "SpYgLaSs  地标谜题");
            first(mc, "treasure.riddle");
        });
        photo("04-spyglass");
        act("aliases", 2, mc -> {
            key(mc, GLFW.GLFW_KEY_ENTER);
            landed(mc, 191);
            journal(mc);
            replace(mc, "ORE FINDER");
            first(mc, "survey.signal");
            replace(mc, "弹反");
            first(mc, "listening_guard.ready");
            replace(mc, "野餐  snack");
            first(mc, "picnic.share");
            if (last >= 209) {
                replace(mc, "矿脉 · 岩页初开");
                first(mc, "geology.first");
                replace(mc, "Geology · First Sample");
                first(mc, "geology.first");
                replace(mc, "织霞 · 双点听拍");
                first(mc, "gun_practice.tempo");
            }
            if (last >= 215) {
                replace(mc, "Reserve · First inlay");
                first(mc, "reserve.fit");
            }
            replace(mc, "第１１９页");
            var links = List.of(0, 1, 2, 5);
            check(rows(mc).size() == links.size(), "Shared page 119 count " + rows(mc).size());
            for (int i = 0; i < links.size(); ++i) {
                int index = links.get(i);
                check(JourneyLog.PAGES.get(1).get(index).page() == 119, "Changed route 1/" + index);
                result(mc, i, 1, index);
                System.out.println("READ_SHARED page=119 source=1/" + index + " result=" + i);
            }
        });
        photo("05-shared");
        act("shared and direct pages", 2, mc -> {
            panel(mc, 110, 108);
            landed(mc, 119);
            journal(mc);
            input(mc, "第１１９页");
            replace(mc, "p.2");
            check(rows(mc).size() == 1 && rows(mc).getFirst().getMessage().equals(
                    Component.translatable("guide.absmod.journal.handbook")), "Invented a stamp on page 2");
        });
        photo("06-direct");
        act("real page", 2, mc -> {
            key(mc, GLFW.GLFW_KEY_ENTER);
            landed(mc, 2);
            journal(mc);
            replace(mc, "#" + last);
            result(mc, 0, JourneyLog.PAGES.size() - 1, 5);
            key(mc, GLFW.GLFW_KEY_ENTER);
            landed(mc, last);
        });
        photo("07-last-page");
        act("empty result", 2, mc -> {
            journal(mc);
            for (String bad : List.of("#0", "#invalid", "#" + (last + 1), "#9999999999999999999", "zzzNoTrailHere")) {
                replace(mc, bad);
                check(rows(mc).isEmpty(), "Unexpected match for " + bad);
                var old = mc.screen;
                key(mc, GLFW.GLFW_KEY_ENTER);
                key(mc, GLFW.GLFW_KEY_PAGE_UP);
                key(mc, GLFW.GLFW_KEY_DOWN);
                check(mc.screen == old, "Empty search changed page");
                input(mc, bad);
            }
            System.out.println("READ_TERMS chinese=129 mixed=129 alias=191 shared=119 direct=2 last=" + last + " empty=5");
        });
        photo("08-empty");
        act("clear and back", 2, mc -> {
            press(mc, "guide.absmod.index.clear");
            chapter(mc, 12, 2);
            press(mc, FIND);
            input(mc, "");
            group(mc, 0);
            panel(mc, 287, 13);
            group(mc, 1);
            panel(mc, 184, 13);
            group(mc, 0);
            replace(mc, "#117");
            press(mc, "guide.absmod.journal.back");
            chapter(mc, 12, 2);
            search(mc);
            input(mc, "#117");
            key(mc, GLFW.GLFW_KEY_ENTER);
            landed(mc, 117);
        });
        photo("09-book");
        act("separate handbook search", 2, mc -> {
            press(mc, "guide.absmod.index.save");
            press(mc, "guide.absmod.index.open");
            check(mc.screen instanceof GuideIndexScreen, "Lost directory");
            var field = edit(mc);
            if (!field.isFocused()) click(mc, field.getX() + 3, field.getY() + 4);
            type(mc, "#129");
            journal(mc);
            input(mc, "#117");
            replace(mc, "ore finder");
            first(mc, "survey.signal");
            key(mc, GLFW.GLFW_KEY_ESCAPE);
            chapter(mc, 12, 2);
            key(mc, GLFW.GLFW_KEY_ESCAPE);
            check(mc.screen instanceof GuideIndexScreen && edit(mc).getValue().equals("#129"),
                    "Journal replaced ordinary book search");
        });
        photo("10-independent");
        act("close", 9, mc -> {
            key(mc, GLFW.GLFW_KEY_ESCAPE);
            landed(mc, 117);
            book.onClose();
        });
        openGuide(false);
        act("new session", 2, mc -> {
            landed(mc, 1);
            journal(mc);
            chapter(mc, 11, 0);
            search(mc);
            input(mc, "");
            group(mc, 0);
            type(mc, "#117");
            key(mc, GLFW.GLFW_KEY_ENTER);
            landed(mc, 117);
        });
        photo("11-bookmark");
        act("unchanged", 6, mc -> {
            named(mc, "guide.absmod.index.saved");
            book.onClose();
        });
        act("verify server", 5, mc -> {
            server(mc, p -> check(ItemStack.matches(guide, p.getMainHandItem()) && p.getOffhandItem().isEmpty(),
                    "Unexpected mutations"));
            System.out.println("READ_PRIVATE index=129 prior=117 clear=true sessionReset=true held=true");
        });
        finish("words=6 shared=4 empty=5 saved=117");
    }

    private void sections(Minecraft mc) {
        search(mc);
        input(mc, "");
        int count = JourneyLog.PAGES.size();
        for (int c = 0; c < count; ++c) {
            group(mc, c);
            if (c < count - 1) key(mc, GLFW.GLFW_KEY_PAGE_DOWN);
        }
        System.out.println("READ_GROUPS tabs=" + count + " rows=" + count * 6);
    }

    private static void chapter(Minecraft mc, int chapter, int selected) {
        check(mc.screen instanceof GuideJournalScreen && rows(mc).size() == 6, "Missing chapter");
        named(mc, FIND);
        var items = rows(mc);
        for (int i = 0; i < 6; ++i) {
            var entry = JourneyLog.PAGES.get(chapter).get(i);
            var row = items.get(i);
            check(row.getMessage().equals(Component.translatable("journey.absmod." + entry.key() + ".name")),
                    "Wrong original chapter " + chapter + "/" + i);
        }
        check(mc.screen.getFocused() == items.get(selected), "Lost focus " + chapter + "/" + selected);
    }

    private static List<Button> rows(Minecraft mc) {
        int limit = mc.screen.width - mc.font.width(Component.translatable("menu.savingLevel")) - 2;
        int top = mc.screen.height - 35;
        for (var b : buttons(mc)) {
            int right = b.getX() + b.getWidth();
            boolean shared = b.getY() < top + mc.font.lineHeight && b.getY() + b.getHeight() > top;
            check(b.getX() >= 0 && right <= mc.screen.width && (!shared || right <= limit),
                    "Unsafe journal button " + b.getMessage().getString() + " right=" + right + " limit=" + limit);
        }
        return buttons(mc).stream().filter(b -> b.getHeight() == 23 && b.getWidth() == 288).toList();
    }

    private static void group(Minecraft mc, int expected) {
        check(rows(mc).size() == 6, "Missing rows for " + expected);
        for (int i = 0; i < 6; ++i) result(mc, i, expected, i);
    }

    private static void first(Minecraft mc, String expected) {
        for (int c = 0; c < JourneyLog.PAGES.size(); c++) {
            var entries = JourneyLog.PAGES.get(c);
            for (int i = 0; i < entries.size(); i++) {
                if (entries.get(i).key().equals(expected)) {
                    result(mc, 0, c, i);
                    return;
                }
            }
        }
        throw new AssertionError("Unknown test entry " + expected);
    }

    private static void result(Minecraft mc, int visible, int chapter, int index) {
        var entry = JourneyLog.PAGES.get(chapter).get(index);
        var expected = Component.translatable("journey.absmod.chapter." + chapter).append(" · ")
                .append(Component.translatable("journey.absmod." + entry.key() + ".name"));
        var row = rows(mc).get(visible);
        check(row.active && row.getMessage().equals(expected) && !row.getMessage().getString().contains(".absmod.")
                && row.getX() >= 0 && row.getX() + row.getWidth() <= mc.screen.width
                && row.getY() >= 0 && row.getY() + row.getHeight() <= mc.screen.height,
                "Bad result " + expected.getString() + " got " + row.getMessage().getString());
    }

    private void landed(Minecraft mc, int expected) {
        check(mc.screen == book && page(mc) == expected, "Wrong landing " + expected);
        var text = ((GuideBookAccessor) book).absmod$getBook().pages().get(expected - 1);
        check(text.getContents() instanceof TranslatableContents tr && tr.getKey().equals("guide.absmod.page." + expected)
                && !text.getString().contains("guide.absmod.page.") && ItemStack.matches(guide, mc.player.getMainHandItem()),
                "Wrong page or handbook at " + expected);
        System.out.println("READ_LANDING " + expected);
    }

    private static void journal(Minecraft mc) {
        if (mc.screen instanceof BookViewScreen) {
            var event = new ScreenEvent.KeyPressed.Pre(mc.screen, GLFW.GLFW_KEY_J, 0, CTRL);
            check(NeoForge.EVENT_BUS.post(event).isCanceled(), "Book missed Ctrl+J");
        } else check(mc.screen.keyPressed(GLFW.GLFW_KEY_J, 0, CTRL), "Directory missed Ctrl+J");
        check(mc.screen instanceof GuideJournalScreen, "Not in journal");
    }

    private static void search(Minecraft mc) {
        check(mc.screen.keyPressed(GLFW.GLFW_KEY_F, 0, CTRL), "Unconsumed Ctrl+F");
        check(mc.screen instanceof GuideJournalScreen, "Wrong search screen");
    }

    private static EditBox edit(Minecraft mc) {
        return mc.screen.children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast)
                .findFirst().orElseThrow();
    }

    private static void input(Minecraft mc, String expected) {
        var field = edit(mc);
        check(mc.screen.getFocused() == field && field.isFocused() && field.getValue().equals(expected),
                "Search focus or value, expected " + expected + " got " + field.getValue());
    }

    private static void replace(Minecraft mc, String value) {
        search(mc);
        type(mc, value);
        input(mc, value);
    }

    private static void type(Minecraft mc, String value) {
        for (char c : value.toCharArray()) check(mc.screen.charTyped(c, 0), "Ignored character " + c);
        check(edit(mc).getValue().equals(value), "Wrong query " + edit(mc).getValue());
    }
}
