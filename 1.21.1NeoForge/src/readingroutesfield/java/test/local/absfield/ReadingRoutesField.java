package test.local.absfield;

import com.abyssredemption.absmod.client.GuideIndexScreen;
import com.abyssredemption.absmod.client.GuideJournalScreen;
import com.abyssredemption.absmod.commission.JourneyLog;
import com.abyssredemption.absmod.client.GuideRecipeScreen;
import com.abyssredemption.absmod.client.GuideRouteScreen;
import com.abyssredemption.absmod.client.GuideRoutes;
import com.abyssredemption.absmod.mixin.client.GuideBookAccessor;
import java.util.function.Supplier;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import org.lwjgl.glfw.GLFW;

/** Open all route cards and compare each destination with an independent handbook matrix. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class ReadingRoutesField extends RouteProbe {
    private static final String[] THEMES = {
        "start", "blade", "arsenal", "trials", "survey", "cats", "home", "expedition"
    };
    private static final int[][] EXPECTED = {
        {1, 2, 77, 113, 117, 159}, {2, 141, 10, 3, 60, 160},
        {63, 64, 65, 66, 89, 92}, {107, 108, 110, 161, 166, 147},
        {129, 130, 131, 132, 135, 153}, {13, 15, 25, 28, 27, 123},
        {70, 71, 72, 55, 56, 73}, {101, 102, 119, 104, 105, 106}
    };
    private ItemStack guide;

    public ReadingRoutesField() {
        super("reading-routes");
        act("initial page", 2, mc -> {
            guide = mc.player.getMainHandItem().copy();
            landed(mc, 1);
            check(GuideRoutes.all().size() == 8, "Wrong topic count");
            for (int i = 0; i < THEMES.length; ++i) {
                var theme = GuideRoutes.all().get(i);
                check(theme.key().equals(THEMES[i]) && theme.steps().size() == 6, "Wrong topic at " + i);
                icon(theme.icon(), theme.icon(), theme.iconId());
                for (int j = 0; j < theme.steps().size(); ++j) {
                    var row = theme.steps().get(j);
                    icon(row.icon(), row.icon(), row.iconId());
                    check(row.page() == EXPECTED[i][j] && !row.hint().getString().isBlank()
                            && !row.hint().getString().startsWith("guide.absmod."), "Bad route text or target");
                }
            }
        });
        photo("01-guide");
        act("main entry", 2, mc -> {
            openRoutes(mc);
            themes(mc);
        });
        journal();
        photo("02-grid");
        for (int i = 0; i < THEMES.length; ++i) topic(i);
        keyboard();
        trial();
        index();
        reopen();
        alternate("landmarks", () -> Items.COMPASS.getDefaultInstance(), 15);
        alternate("guardians", () -> item("cherry_crystal"), Integer.getInteger("absfield.guardianPages", 47));
        alternate("expeditions", () -> Items.MAP.getDefaultInstance(), 22);
        alternate("techniques", () -> Items.FEATHER.getDefaultInstance(), 8);
        finish("topics=8 steps=48 unique=47 side=4");
    }

    private static void icon(ItemStack one, ItemStack two, net.minecraft.resources.ResourceLocation id) {
        check(!one.isEmpty() && one != two && ItemStack.matches(one, two)
                && net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(one.getItem()).equals(id),
                "Fallback or shared icon " + id);
    }

    private void landed(Minecraft mc, int expected) {
        check(mc.screen == book && page(mc) == expected, "Wrong source book or destination " + expected);
        Component line = ((GuideBookAccessor) book).absmod$getBook().pages().get(expected - 1);
        check(line.getContents() instanceof TranslatableContents key
                && key.getKey().equals("guide.absmod.page." + expected)
                && !line.getString().contains("guide.absmod.page."), "Missing actual text " + expected);
        check(ItemStack.matches(guide, mc.player.getMainHandItem()), "Navigation mutated the guide");
    }

    private static void present(Minecraft mc, Component label, int x, int y) {
        var results = buttons(mc).stream().filter(b -> b.getMessage().equals(label)).toList();
        check(results.size() == 1 && !label.getString().startsWith("guide.absmod."), "No unique tile " + label);
        Button tile = results.getFirst();
        check(tile.active && tile.getX() >= 0 && tile.getY() >= 0
                && tile.getX() + tile.getWidth() <= mc.screen.width && tile.getY() + tile.getHeight() <= mc.screen.height
                && tile.isMouseOver((mc.screen.width - 308) / 2 + x, (mc.screen.height - 224) / 2 + y),
                "Clipped or inaccessible tile " + label);
    }

    private static void themes(Minecraft mc) {
        check(mc.screen instanceof GuideRouteScreen, "Expected topics");
        for (int i = 0; i < THEMES.length; ++i)
            present(mc, GuideRoutes.all().get(i).name(), 74 + 146 * (i % 2), 62 + 36 * (i / 2));
    }

    private static void rows(Minecraft mc, int i) {
        check(mc.screen instanceof GuideRouteScreen, "Expected steps " + THEMES[i]);
        Component trial = Component.translatable("guide.absmod.routes.trial");
        check(buttons(mc).stream().filter(b -> b.getMessage().equals(trial)).count() == (i == 4 ? 1 : 0),
                "Misplaced trial button on " + THEMES[i]);
        for (int j = 0; j < 6; ++j)
            present(mc, GuideRoutes.all().get(i).steps().get(j).name(), 120, 57 + 24 * j);
    }

    private void topic(int i) {
        act("topic " + THEMES[i], 1, mc -> {
            themes(mc);
            panel(mc, 74 + 146 * (i % 2), 62 + 36 * (i / 2));
            rows(mc, i);
        });
        photo("topic-" + THEMES[i]);
        for (int j = 0; j < 6; ++j) {
            int step = j, destination = EXPECTED[i][j];
            act("page " + destination, 1, mc -> {
                rows(mc, i);
                panel(mc, 120, 57 + 24 * step);
                landed(mc, destination);
                System.out.println("READ_LINK " + THEMES[i] + " slot=" + (step + 1) + " page=" + destination);
            });
            if (destination == 117) {
                act("bookmark", 2, mc -> click(mc, mc.screen.width / 2 + 108, 53));
                photo("03-marked");
            }
            if (destination == 166) photo("04-trials");
            act("return " + destination, 1, mc -> {
                openRoutes(mc);
                rows(mc, i);
            });
            if (destination == 117) photo("05-here");
        }
        act("topics", 1, mc -> {
            panel(mc, 49, 205);
            themes(mc);
        });
    }

    private static void focused(Minecraft mc, Component expected) {
        check(mc.screen.getFocused() instanceof Button b && b.getMessage().equals(expected), "Wrong focus " + expected);
    }

    private void keyboard() {
        act("topic keys", 1, mc -> {
            key(mc, GLFW.GLFW_KEY_HOME);
            key(mc, GLFW.GLFW_KEY_DOWN);
            key(mc, GLFW.GLFW_KEY_RIGHT);
            focused(mc, GuideRoutes.all().get(3).name());
            check(mc.screen.mouseScrolled(45, 55, 0, -1), "No wheel navigation");
            focused(mc, GuideRoutes.all().get(4).name());
            key(mc, GLFW.GLFW_KEY_ENTER);
            rows(mc, 4);
            key(mc, GLFW.GLFW_KEY_END);
            key(mc, GLFW.GLFW_KEY_UP);
            focused(mc, GuideRoutes.all().get(4).steps().get(4).name());
            key(mc, GLFW.GLFW_KEY_ENTER);
            landed(mc, 135);
        });
        act("numeric keys", 1, mc -> {
            openRoutes(mc);
            rows(mc, 4);
            key(mc, GLFW.GLFW_KEY_BACKSPACE);
            themes(mc);
            key(mc, GLFW.GLFW_KEY_8);
            rows(mc, 7);
            key(mc, GLFW.GLFW_KEY_KP_6);
            landed(mc, 106);
            openRoutes(mc);
            key(mc, GLFW.GLFW_KEY_ESCAPE);
            themes(mc);
            key(mc, GLFW.GLFW_KEY_ESCAPE);
            landed(mc, 106);
            System.out.println("READ_KEYS arrows wheel enter backspace escape number keypad");
        });
    }

    private static void ignored(Minecraft mc, int key) {
        var screen = mc.screen;
        var focus = screen.getFocused();
        screen.keyPressed(key, 0, 0);
        check(mc.screen == screen && screen.getFocused() == focus, "Unexpected navigation on " + key);
        screen.keyReleased(key, 0, 0);
    }

    private static boolean journalKey(Minecraft mc, int modifiers) {
        if (mc.screen instanceof BookViewScreen) {
            var event = new net.neoforged.neoforge.client.event.ScreenEvent.KeyPressed.Pre(
                    mc.screen, GLFW.GLFW_KEY_J, 0, modifiers);
            return net.neoforged.neoforge.common.NeoForge.EVENT_BUS.post(event).isCanceled();
        }
        return mc.screen.keyPressed(GLFW.GLFW_KEY_J, 0, modifiers);
    }

    private static void noteRows(Minecraft mc, int chapter) {
        check(mc.screen instanceof GuideJournalScreen, "Missing field notes");
        var entries = JourneyLog.PAGES.get(chapter);
        for (int i = 0; i < 6; ++i) {
            var entry = entries.get(i);
            String key = "journey.absmod." + entry.key();
            present(mc, Component.translatable(key + ".name"), 110, 60 + 24 * i);
            // Both lines span the icon-to-page gap in a single column on this screen.
            int room = named(mc, key + ".name").getWidth() - 76;
            int title = mc.font.width(Component.translatable(key + ".name"));
            int hint = mc.font.width(Component.translatable(key + ".action"));
            check(title <= room && hint <= room, "Overlong note " + key + " " + title + "/" + hint + " > " + room);
        }
    }

    private void journal() {
        act("notes from route", 2, mc -> {
            panel(mc, 192, 14);
            noteRows(mc, 11);
        });
        photo("11-notes");
        act("note groups", 2, mc -> {
            panel(mc, 287, 37);
            noteRows(mc, 12);
            panel(mc, 21, 37);
            noteRows(mc, 6);
            panel(mc, 54 + 5 * 40, 37);
            noteRows(mc, 11);
            key(mc, GLFW.GLFW_KEY_PAGE_DOWN);
            noteRows(mc, 12);
        });
        photo("12-guard");
        act("browse all notes", 1, mc -> {
            key(mc, GLFW.GLFW_KEY_HOME);
            for (int chapter = 0; chapter < JourneyLog.PAGES.size(); ++chapter) {
                noteRows(mc, chapter);
                key(mc, GLFW.GLFW_KEY_RIGHT);
            }
            key(mc, GLFW.GLFW_KEY_END);
            noteRows(mc, JourneyLog.PAGES.size() - 1);
            key(mc, GLFW.GLFW_KEY_BACKSPACE);
            themes(mc);
            key(mc, GLFW.GLFW_KEY_ESCAPE);
            landed(mc, 1);
            int modifier = Minecraft.ON_OSX ? GLFW.GLFW_MOD_SUPER : GLFW.GLFW_MOD_CONTROL;
            check(!journalKey(mc, modifier | GLFW.GLFW_MOD_SHIFT) && mc.screen == book, "Stole Shift+Ctrl+J");
            check(journalKey(mc, modifier), "Missing Ctrl+J on the guide");
            noteRows(mc, JourneyLog.PAGES.size() - 1);
            key(mc, GLFW.GLFW_KEY_HOME);
            for (int i = 0; i < 12; ++i) key(mc, GLFW.GLFW_KEY_RIGHT);
            key(mc, GLFW.GLFW_KEY_KP_6);
            landed(mc, 184);
            check(journalKey(mc, modifier), "Missing Ctrl+J after landing");
            check(mc.screen.mouseScrolled(150, 100, 0, 1), "Note wheel");
            key(mc, GLFW.GLFW_KEY_ENTER);
            landed(mc, 183);
            openRoutes(mc);
            check(journalKey(mc, modifier), "Missing Ctrl+J on routes");
            panel(mc, 110, 60);
            landed(mc, 179);
            book.setPage(0);
            landed(mc, 1);
            openRoutes(mc);
            themes(mc);
            System.out.println("READ_JOURNAL chapters=" + JourneyLog.PAGES.size()
                    + " keys=184,183 mouse=179 prior=1 return=true");
        });
    }

    private void trial() {
        act("survey extra link", 2, mc -> {
            landed(mc, 106);
            openRoutes(mc);
            themes(mc);
            key(mc, GLFW.GLFW_KEY_1);
            rows(mc, 0);
            ignored(mc, GLFW.GLFW_KEY_T);
            key(mc, GLFW.GLFW_KEY_ESCAPE);
            key(mc, GLFW.GLFW_KEY_5);
            rows(mc, 4);
            key(mc, GLFW.GLFW_KEY_HOME);
            ignored(mc, GLFW.GLFW_KEY_T);
            key(mc, GLFW.GLFW_KEY_DOWN);
            focused(mc, GuideRoutes.all().get(4).steps().get(1).name());
            ignored(mc, GLFW.GLFW_KEY_C);
            present(mc, Component.translatable("guide.absmod.routes.trial"), 278, 81);
        });
        photo("09-trial");
        act("trial button", 2, mc -> {
            panel(mc, 278, 81);
            landed(mc, 167);
        });
        photo("10-trial-guide");
        act("trial key and ordinary links", 1, mc -> {
            Component opal = GuideRoutes.all().get(4).steps().get(1).name();
            openRoutes(mc);
            rows(mc, 4);
            focused(mc, opal);
            key(mc, GLFW.GLFW_KEY_T);
            landed(mc, 167);
            openRoutes(mc);
            focused(mc, opal);
            key(mc, GLFW.GLFW_KEY_2);
            landed(mc, 130);
            openRoutes(mc);
            focused(mc, opal);
            key(mc, GLFW.GLFW_KEY_ENTER);
            landed(mc, 130);
            openRoutes(mc);
            panel(mc, 120, 81);
            landed(mc, 130);
            openRoutes(mc);
            for (int row : new int[]{0, 2, 5}) {
                key(mc, GLFW.GLFW_KEY_HOME);
                for (int i = 0; i < row; ++i) key(mc, GLFW.GLFW_KEY_DOWN);
                Component name = GuideRoutes.all().get(4).steps().get(row).name();
                focused(mc, name);
                ignored(mc, GLFW.GLFW_KEY_T);
                key(mc, GLFW.GLFW_KEY_C);
                check(mc.screen instanceof GuideRecipeScreen, "Lost recipe on survey step " + (row + 1));
                key(mc, GLFW.GLFW_KEY_ESCAPE);
                rows(mc, 4);
                focused(mc, name);
            }
            key(mc, GLFW.GLFW_KEY_ESCAPE);
            themes(mc);
            key(mc, GLFW.GLFW_KEY_ESCAPE);
            landed(mc, 130);
            System.out.println("READ_TRIAL click=167 key=167 ordinary=130 recipes=3");
        });
    }

    private static EditBox query(Minecraft mc) {
        check(mc.screen instanceof GuideIndexScreen, "Expected the original search index");
        return mc.screen.children().stream().filter(EditBox.class::isInstance).map(EditBox.class::cast)
                .findFirst().orElseThrow();
    }

    private void index() {
        act("index query", 3, mc -> {
            openRoutes(mc);
            panel(mc, 264, 14);
            EditBox input = query(mc);
            if (!input.isFocused()) click(mc, input.getX() + 3, input.getY() + 3);
            for (char c : "#117".toCharArray()) check(mc.screen.charTyped(c, 0), "Rejected index input");
            check("#117".equals(query(mc).getValue()), "Missing search query");
            check(journalKey(mc, Minecraft.ON_OSX ? GLFW.GLFW_MOD_SUPER : GLFW.GLFW_MOD_CONTROL), "Index notes");
            noteRows(mc, 12);
            key(mc, GLFW.GLFW_KEY_ESCAPE);
            check("#117".equals(query(mc).getValue()), "Journal changed search");
        });
        photo("06-index");
        act("return to search", 1, mc -> {
            openRoutes(mc);
            themes(mc);
            key(mc, GLFW.GLFW_KEY_ESCAPE);
            check("#117".equals(query(mc).getValue()), "Lost query");
            openRoutes(mc);
            key(mc, GLFW.GLFW_KEY_1);
            key(mc, GLFW.GLFW_KEY_5);
            landed(mc, 117);
            openRoutes(mc);
            rows(mc, 0);
            panel(mc, 221, 205);
            landed(mc, 117);
            book.onClose();
        });
    }

    private void reopen() {
        act("confirm held item", 8, mc -> server(mc, p -> {
            check(ItemStack.matches(guide, p.getMainHandItem()) && p.getOffhandItem().isEmpty(), "Changed held book");
            check(p.containerMenu == p.inventoryMenu, "Leaked container");
        }));
        openGuide(false);
        act("new book", 1, mc -> {
            landed(mc, 1);
            openRoutes(mc);
            themes(mc);
            panel(mc, 264, 14);
            check(query(mc).getValue().isEmpty(), "Leaked previous search");
            pressWithLast(mc);
            landed(mc, 117);
            System.out.println("READ_NOTES prior=117 saved=117 queryReset=true untouched=true");
        });
        photo("07-reopened");
        act("verify bookmark", 12, mc -> {
            named(mc, "guide.absmod.index.saved");
            book.onClose();
        });
    }

    private static void pressWithLast(Minecraft mc) {
        String expected = Component.translatable("guide.absmod.index.last", 117).getString();
        Button result = buttons(mc).stream().filter(b -> b.getMessage().getString().equals(expected))
                .findFirst().orElseThrow();
        click(mc, result.getX() + 12, result.getY() + 7);
    }

    private void alternate(String journal, Supplier<ItemStack> offhand, int pages) {
        act("provide " + journal, 12, mc -> server(mc, p -> {
            p.setItemInHand(InteractionHand.OFF_HAND, offhand.get());
            p.inventoryMenu.broadcastChanges();
        }));
        act("use " + journal, 4, mc -> {
            check(mc.screen == null && ItemStack.matches(mc.player.getOffhandItem(), offhand.get()), "Wrong offhand");
            KeyMapping.click(mc.options.keyUse.getKey());
        });
        await("journal " + journal, mc -> {
            if (!(mc.screen instanceof BookViewScreen other)) return false;
            check(other != book && ((GuideBookAccessor) other).absmod$getBook().pages().size() == pages,
                    "Wrong book " + journal);
            String label = Component.translatable("guide.absmod.routes.open").getString();
            check(buttons(mc).stream().noneMatch(b -> b.getMessage().getString().equals(label)), "Route on " + journal);
            var before = mc.screen;
            check(!journalKey(mc, Minecraft.ON_OSX ? GLFW.GLFW_MOD_SUPER : GLFW.GLFW_MOD_CONTROL)
                    && mc.screen == before, "Notes opened on " + journal);
            System.out.println("READ_OTHER " + journal + " pages=" + pages + " routes=false");
            return true;
        });
        if (journal.equals("techniques")) photo("08-side");
        act("close " + journal, 8, mc -> mc.screen.onClose());
    }
}
