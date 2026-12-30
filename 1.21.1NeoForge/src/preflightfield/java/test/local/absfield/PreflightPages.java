package test.local.absfield;

import static test.local.absfield.PreflightField.check;
import static test.local.absfield.PreflightScenario.*;

import com.abyssredemption.absmod.boss.GuardianKind;
import com.abyssredemption.absmod.expedition.Expedition;
import com.abyssredemption.absmod.mixin.client.GuideBookAccessor;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.level.Level;

/** Inspect the actual open book. Never change the current page through its accessor. */
final class PreflightPages {
    private static final String P = "preflight.absmod.";
    private static final String G = "guide.absmod.guardians.";
    private static final String E = "guide.absmod.expeditions.";
    private static final String REVIEW = "guide.absmod.review.";
    private final List<Component> pages;
    private final Scene scene;

    PreflightPages(Minecraft mc, Scene scene) {
        this.scene = scene;
        var screen = (GuideBookAccessor) mc.screen;
        pages = screen.absmod$getBook().pages();
        check(screen.absmod$getPage() == 0 && pages.size() == (scene.expedition() ? 22
                        : Integer.getInteger("absfield.guardianPages", 47)),
                "Missing synchronized pages " + scene + " count=" + pages.size());
        var content = mc.player.getMainHandItem().get(DataComponents.WRITTEN_BOOK_CONTENT);
        check(content != null && visible().equals(content.pages().stream().map(p -> p.raw().getString()).toList()),
                "Displayed pages differ from the slot");
        int maximum = 0;
        for (int n = 1; n <= pages.size(); ++n) {
            var page = get(n);
            var value = page.getString();
            int height = mc.font.split(page, 114).size();
            maximum = Math.max(maximum, height);
            check(!value.isBlank() && !value.contains(".absmod.") && !value.contains("item.cataclysm.")
                    && !value.contains("item.twilightforest.") && !value.contains("%s") && !value.contains("$s"),
                    "Untranslated " + scene + " " + n + " " + value);
            if (height > 14) System.out.println("PREFLIGHT_OVERFLOW " + scene + " " + n + " lines=" + height
                    + " " + value.replace('\n', '|'));
        }
        if (scene.expedition()) trips();
        else guardians();
        System.out.println("PREFLIGHT_PAGES " + scene + " total=" + pages.size() + " maxLines=" + maximum
                + " history=" + history() + " lang=" + mc.options.languageCode);
    }

    boolean history() { return !scene.expedition() && pages.size() >= 33; }
    private Component get(int page) { return pages.get(page - 1); }
    List<String> visible() { return pages.stream().map(Component::getString).toList(); }

    private static List<TranslatableContents> labels(Component text) {
        var keys = new ArrayList<TranslatableContents>();
        if (text.getContents() instanceof TranslatableContents key) {
            keys.add(key);
            for (var arg : key.getArgs()) if (arg instanceof Component value) keys.addAll(labels(value));
        }
        for (var next : text.getSiblings()) keys.addAll(labels(next));
        return keys;
    }

    private void count(int n, String key, int expected) {
        long actual = labels(get(n)).stream().filter(label -> label.getKey().equals(key)).count();
        check(actual == expected, scene + " p." + n + " " + key + " expected " + expected + " got " + actual
                + " " + get(n).getString());
    }

    private void one(int n, String key) { count(n, key, 1); }

    private void supply(int n, boolean present, Component wanted) {
        var matches = labels(get(n)).stream().filter(t -> t.getKey().equals(P + (present ? "have" : "need")))
                .filter(t -> t.getArgs().length == 1 && t.getArgs()[0] instanceof Component item
                        && wanted.getString().equals(item.getString())).count();
        check(matches == 1, "Wrong supply " + scene + " " + n + " " + wanted.getString() + " " + get(n).getString());
    }

    private static boolean reaches(Component page, String target) {
        var click = page.getStyle().getClickEvent();
        return click != null && click.getAction() == ClickEvent.Action.CHANGE_PAGE && target.equals(click.getValue())
                || page.getSiblings().stream().anyMatch(child -> reaches(child, target));
    }

    private void link(int n, int target) {
        check(target <= pages.size() && reaches(get(n), Integer.toString(target)), "Missing link " + n + " -> " + target);
    }

    private void guardians() {
        one(1, G + "index");
        one(1, P + "open");
        for (int n : new int[]{2, 12, 13, 14}) link(1, n);
        one(2, G + "ritual");
        one(12, G + "party");
        one(13, G + "crests");
        one(14, P + "guardians");
        one(14, P + "local");
        link(14, 1);
        if (history()) {
            link(14, 24);
            one(24, REVIEW + "title");
        }
        if (pages.size() >= 47) {
            String duel = "guide.absmod.duel.";
            one(1, duel + "open");
            link(1, 43);
            one(43, duel + "title");
            link(43, 1);
            link(43, 24);
            var keys = List.of("hare_draw", "wing_cast", "fox_reload", "hart_return");
            for (int i = 0; i < keys.size(); ++i) {
                int detail = 44 + i;
                one(43, duel + "title." + keys.get(i));
                link(43, detail);
                one(detail, duel + "title." + keys.get(i));
                one(detail, duel + "tips." + keys.get(i));
                one(detail, duel + "empty");
                link(detail, 43);
                link(detail, 3 + i);
                link(detail, 15 + i);
            }
        }
        for (var kind : GuardianKind.values()) {
            int old = kind.tier() + 2, n = kind.tier() + 14;
            one(old, G + kind.id());
            one(old, P + "check");
            link(1, old);
            link(old, n);
            link(14, n);
            for (int to : new int[]{old, 14, 2}) link(n, to);
            one(n, "entity.absmod." + kind.id());
            one(n, P + "open_win");
            one(n, P + (kind.dimension() == Level.OVERWORLD ? "here" : "travel"));
            one(n, P + (scene == Scene.ADVENTURE ? "survival" : scene == Scene.PEACE ? "peaceful" : "mode_ok"));
            one(n, P + (scene == Scene.FULL ? "full" : "space"));
            count(n, P + "waiting", 0);
            one(n, P + "altar");
            check(get(n).getString().contains(kind.altar().getName().getString()), "Missing altar name " + n);
            supply(n, true, item(CRYSTAL).getDescription());
            supply(n, scene.stocked(), kind.offering().getDescription());
            boolean night = scene.time >= 13000 && scene.time < 23000;
            count(n, P + "night", kind.isHart() && night ? 1 : 0);
            count(n, P + "wait", kind.isHart() && !night ? 1 : 0);
            if (history()) {
                int log = 24 + kind.tier();
                link(24, log);
                one(log, REVIEW + "empty");
                link(log, 24);
                int report = 33 + kind.tier();
                one(log, "guide.absmod.roles.open");
                link(log, report);
                one(report, "entity.absmod." + kind.id());
                one(report, "guide.absmod.roles.empty");
                one(report, "guide.absmod.roles.start");
                link(report, log);
                link(report, 24);
            }
        }
    }

    private void trips() {
        one(1, E + "index");
        one(1, P + "open");
        link(1, 12);
        one(12, P + "expeditions");
        one(12, P + "next");
        link(12, 1);
        boolean packed = scene == Scene.KIT;
        for (var entry : Expedition.values()) {
            int i = entry.ordinal(), old = i + 2, n = i + 13;
            String key = E + entry.target().getPath();
            one(old, key + ".name");
            one(old, key + ".route");
            one(old, P + "check");
            link(1, old);
            link(old, n);
            link(12, n);
            link(n, old);
            link(n, 12);
            one(n, key + ".name");
            one(n, P + "open_kill");
            check(entry.available() == (i < 8), "Unexpected external mod " + entry);
            if (i >= 8) {
                one(n, E + "absent");
                count(n, P + "need", 0);
                count(n, P + "have", 0);
                continue;
            }
            one(n, P + (i == 6 ? "here" : "travel"));
            count(n, P + "native_open", i > 0 && i < 4 ? 2 : 1);
            count(n, P + "native_done", 0);
            if (i < 4) {
                String[] outcomes = {"naga", "lich", "labyrinth", "hydra"};
                if (i > 0) one(n, P + "native." + outcomes[i - 1]);
                one(n, P + "native." + outcomes[i]);
                one(n, P + "resolve." + outcomes[Math.max(0, i - 1)]);
                supply(n, packed, item(MAP).getDescription());
                if (i >= 2) supply(n, packed, item(MEAL).getDescription());
            } else {
                one(n, P + "native.cataclysm");
                supply(n, packed, item("cataclysm:" + EYES.get(i - 4)).getDescription());
                if (i == 5) supply(n, packed, item(ASHES).getDescription());
                if (i == 6) supply(n, packed, item(SACRIFICE).getDescription());
            }
        }
    }

    static int current(BookViewScreen screen) {
        return ((GuideBookAccessor) screen).absmod$getPage() + 1;
    }

    static void click(BookViewScreen screen, int target) {
        int left = (screen.width - 192) / 2 + 36;
        for (int y = 34; y < 158; y += 9) for (int x = left; x < left + 114; x += 2) {
            var style = screen.getClickedComponentStyleAt(x, y);
            var action = style == null ? null : style.getClickEvent();
            if (action != null && action.getAction() == ClickEvent.Action.CHANGE_PAGE
                    && action.getValue().equals(Integer.toString(target)) && screen.mouseClicked(x, y, 0)) {
                screen.mouseReleased(x, y, 0);
                check(current(screen) == target, "Did not reach " + target);
                return;
            }
        }
        throw new AssertionError("No visible link from " + current(screen) + " to " + target);
    }

    static void turn(BookViewScreen screen, int target) {
        check(Math.abs(target - current(screen)) == 1, "Non-adjacent turn");
        int x = (screen.width - 192) / 2 + (target > current(screen) ? 122 : 50);
        check(screen.mouseClicked(x, 164, 0), "Missing arrow");
        screen.mouseReleased(x, 164, 0);
        check(current(screen) == target, "Arrow did not reach " + target);
    }
}
