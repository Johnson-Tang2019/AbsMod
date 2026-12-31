package test.local.absfield;

import com.abyssredemption.absmod.client.CommissionScreen;
import com.abyssredemption.absmod.commission.CommissionMenu;
import com.abyssredemption.absmod.commission.JourneyLog;
import com.abyssredemption.absmod.mixin.client.GuideBookAccessor;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import dev.ftb.mods.ftblibrary.ui.IScreenWrapper;
import dev.ftb.mods.ftbquests.client.ClientQuestFile;
import dev.ftb.mods.ftbquests.client.gui.quests.QuestScreen;
import java.io.IOException;
import java.nio.file.Files;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import net.minecraft.network.chat.Component;

import static test.local.absfield.RouteRun.*;
import static test.local.absfield.RouteWorkshop.*;

final class RoutePages {
    private static final int FIRST_PAGE = 129, LAST_PAGE = 256;
    static final List<String> LAST = List.of("practice/draw", "practice/chain", "practice/step",
            "trek/opal", "trek/silver", "trek/tide",
            "review/clear", "review/again", "review/clean", "review/overworld", "review/nether", "review/end",
            "patrol/overworld", "patrol/nether", "patrol/end", "patrol/focus", "patrol/relay", "patrol/complete",
            "technique_encore/start", "technique_encore/repeat", "technique_encore/blade",
            "technique_encore/bow", "technique_encore/staff", "technique_encore/relay",
            "field_temper/sample", "field_temper/defeat", "field_temper/complete",
            "field_temper/overworld", "field_temper/nether", "field_temper/end",
            "mineral_step/first", "mineral_step/dawn", "mineral_step/ember",
            "mineral_step/tide", "mineral_step/complete", "mineral_step/follow_up",
            "listening_guard/ready", "listening_guard/deflect", "listening_guard/answer",
            "listening_guard/night", "listening_guard/sidestep", "listening_guard/steadfast",
            "picnic/share", "picnic/wish", "picnic/pair",
            "picnic/camp", "picnic/moon", "picnic/album",
            "treasure/riddle", "treasure/trace", "treasure/attune",
            "treasure/clear", "treasure/volumes", "treasure/all",
            "ranged/middle", "ranged/close_in", "ranged/all_ranges",
            "ranged/left", "ranged/right", "ranged/reverse",
            "gun_practice/tempo", "gun_practice/switch", "gun_practice/loop",
            "gun_practice/reload", "gun_practice/follow", "gun_practice/reserve",
            "geology/first", "geology/echo", "geology/layers",
            "geology/span", "geology/methods", "geology/worlds",
            "reserve/fit", "reserve/trigger", "reserve/refill",
            "reserve/dawn", "reserve/ember", "reserve/tide",
            "ore_charms/bind", "ore_charms/trace", "ore_charms/gather",
            "ore_charms/silk", "ore_charms/duet", "ore_charms/bloom",
            "homecoming/sample", "homecoming/victory", "homecoming/picnic",
            "homecoming/deep", "homecoming/wish", "homecoming/encore",
            "spring_tray/seed", "spring_tray/tint", "spring_tray/chime",
            "spring_tray/harvest", "spring_tray/blossom", "spring_tray/harmony",
            "sounding/signal", "sounding/closer", "sounding/chord",
            "sounding/cradle", "sounding/cluster", "sounding/sow",
            "spring_fishing/cast", "spring_fishing/catch", "spring_fishing/lantern",
            "spring_fishing/pair", "spring_fishing/steam", "spring_fishing/gift",
            "spring_supper/meal", "spring_supper/tea", "spring_supper/cordial",
            "spring_supper/lantern", "spring_supper/cat", "spring_supper/menu");
    private final JsonObject pages = new JsonObject();
    private final JsonObject quests = new JsonObject();
    private final String locale = System.getProperty("absmod.testLocale");
    private QuestScreen screen;

    void photo(Minecraft mc, String name) {
        Screenshot.grab(mc.gameDirectory, "route-" + locale + "-" + name + ".png", mc.getMainRenderTarget(), message -> {});
    }

    private static String label(String key) {
        String name = "journey.absmod." + key;
        String value = Component.translatable(name).getString();
        check(!value.equals(name), "untranslated " + name);
        return value;
    }

    private static Button find(Minecraft mc, String message) {
        return mc.screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                .filter(b -> b.visible && b.active && b.getMessage().getString().equals(message))
                .findFirst().orElseThrow(() -> new AssertionError("missing control " + message));
    }

    static void click(Minecraft mc, String key) {
        int tab = key.startsWith("chapter.") ? Integer.parseInt(key.substring("chapter.".length())) : -1;
        if (tab > 0 && tab % 6 == 0) {
            var board = (CommissionScreen) mc.screen;
            check(board.mouseClicked(board.getGuiLeft() + 281, board.getGuiTop() + 37, 0), "next tab group");
            board.mouseReleased(board.getGuiLeft() + 281, board.getGuiTop() + 37, 0);
        }
        var button = find(mc, label(key));
        if (tab >= 0) {
            var board = (CommissionScreen) mc.screen;
            check(button.getX() == board.getGuiLeft() + 29 + 40 * (tab % 6) && button.getWidth() == 38
                    && mc.font.width(button.getMessage()) <= 31
                    && button.getY() == board.getGuiTop() + 28 && button.getHeight() == 18, "tab layout " + key);
        }
        check(button.getX() >= 0 && button.getX() + button.getWidth() <= mc.screen.width
                && button.getY() >= 0 && button.getY() + button.getHeight() <= mc.screen.height
                && mc.screen.mouseClicked(button.getX() + button.getWidth() / 2, button.getY() + button.getHeight() / 2, 0),
                "failed to click " + key);
    }

    // Pages 159 and 160 explain tools. Neither grants a stamp.
    static int targetPage(int tail) {
        return tail < 18 ? 141 + tail : 161 + (tail - 18);
    }

    static int sample(int index) {
        if (index == 0) return FIRST_PAGE;
        if (index == 1) return 140;
        return targetPage((index - 2) * 6 + 5);
    }

    // Collecting drops in the three dimensions also earns three geology entries.
    static final List<String> GEOLOGY = List.of("geology/first", "geology/echo", "geology/worlds");

    void stamps(Minecraft mc, int tab) {
        check(mc.screen instanceof CommissionScreen && mc.player.containerMenu instanceof CommissionMenu, "board closed");
        var menu = (CommissionMenu) mc.player.containerMenu;
        int earned = 0;
        for (int i = 0; i < 6; i++) {
            int index = (tab - 4) * 6 + i;
            var row = JourneyLog.PAGES.get(tab).get(i);
            String path = tab >= 6 ? LAST.get(index - MARKS.size()) : "survey/" + MARKS.get(index);
            boolean done = tab < 6 || GEOLOGY.contains(path);
            if (done) ++earned;
            var status = done ? JourneyLog.Status.EARNED : JourneyLog.Status.OPEN;
            check(row.advancement().equals(key("progression/" + path))
                    && row.page() == (tab < 6 ? 129 + index : targetPage(index - MARKS.size())) && menu.stamp(tab, i) == status, "personal row " + row);
            find(mc, label(row.key() + ".name") + " " + label(row.key() + ".action")
                    + " " + label(done ? "done" : "pending"));
        }
        photo(mc, "marks-" + (tab + 1));
        System.out.println("ROUTE_STAMPS group=" + (tab + 1) + " earned=" + earned);
    }

    // Use the same six row buttons a player uses. Leave a render interval before capturing the extract.
    void supper(Minecraft mc, int step) {
        int row = step / 2;
        var entry = JourneyLog.PAGES.get(24).get(row);
        int page = entry.page();
        check(page == 251 + row, "supper page " + row);
        String message = label(entry.key() + ".name") + " " + label(entry.key() + ".action") + " " + label("pending");
        if (step % 2 == 0) {
            var button = find(mc, message);
            int x = button.getX() + button.getWidth() / 2, y = button.getY() + button.getHeight() / 2;
            check(mc.screen.mouseClicked(x, y, 0), "open supper extract " + page);
            mc.screen.mouseReleased(x, y, 0);
        } else {
            find(mc, label("back"));
            photo(mc, "extract-" + page);
            click(mc, "back");
            find(mc, message);
            System.out.println("ROUTE_EXTRACT page=" + page + " row=" + row);
        }
    }

    void book(Minecraft mc) {
        var book = (BookViewScreen) mc.screen;
        var access = ((GuideBookAccessor) book).absmod$getBook();
        check(access.pages().size() == LAST_PAGE, "handbook pages " + access.pages().size());
        for (int number = FIRST_PAGE; number <= LAST_PAGE; number++) {
            var page = access.pages().get(number - 1);
            var key = "guide.absmod.page." + number;
            check(!page.getString().isBlank() && !page.getString().contains("guide.absmod."), "handbook " + key);
            int lines = mc.font.split(page, 114).size(), extract = mc.font.split(page, 254).size();
            System.out.println("ROUTE_PAGE number=" + number + " lines=" + lines + " extract=" + extract);
            check(lines <= 14 && extract <= 9, "handbook overflow " + number);
            pages.addProperty(key, page.getString());
        }
        check(book.setPage(128), "page 129");
    }

    void page(Minecraft mc, int number) {
        check(((GuideBookAccessor) mc.screen).absmod$getPage() == number - 1, "wrong page " + number);
        photo(mc, "guide-" + number);
    }

    void openQuests() {
        screen = ClientQuestFile.openGui();
    }

    void selectChapter() {
        screen.selectChapter(ClientQuestFile.getInstance().getChapter(0x1C4E810187B7DDC2L));
    }

    void details() {
        var file = ClientQuestFile.getInstance();
        for (int index = 0; index < MARKS.size(); index++) {
            var quest = file.getQuest(QUEST + index);
            var key = "quest." + quest.getCodeString();
            check(quest.isOptional() && quest.getRewards().isEmpty() && quest.getTasks().size() == 1
                    && quest.streamDependencies().findAny().isEmpty(), "unexpected conditions " + key);
            var task = quest.getTasks().iterator().next();
            check(task.getCodeString().equals("%016X".formatted(TASK + index)), "wrong task " + key);
            quests.addProperty(key + ".title", quest.getTitle().getString());
            quests.add(key + ".quest_desc", new Gson().toJsonTree(quest.getDescription().stream().map(Component::getString).toList()));
        }
        screen.viewQuest(file.getQuest(QUEST + 11));
    }

    void record(Minecraft mc) throws IOException {
        check(mc.screen instanceof IScreenWrapper wrapper && wrapper.getGui() == screen, "FTB screen closed");
        check(quests.size() == 24 && pages.size() == LAST_PAGE - FIRST_PAGE + 1, "incomplete texts");
        var rendered = new JsonObject();
        rendered.add("ftb", quests);
        rendered.add("pages", pages);
        Files.writeString(mc.gameDirectory.toPath().resolve("route-" + locale + ".json"), rendered.toString());
        photo(mc, "ftb");
        System.out.println("ROUTE_FTB locale=" + locale + " quests=12 fields=24 rewards=0");
    }
}
