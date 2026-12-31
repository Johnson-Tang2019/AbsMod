package test.local.absfield;

import static test.local.absfield.PinField.check;
import static test.local.absfield.PinState.*;

import com.abyssredemption.absmod.client.CommissionScreen;
import com.abyssredemption.absmod.client.JourneyPinHud;
import com.abyssredemption.absmod.commission.Commission;
import com.abyssredemption.absmod.commission.CommissionLedger;
import com.abyssredemption.absmod.commission.JourneyLog;
import com.abyssredemption.absmod.network.JourneyPinPayload;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.level.Level;
import org.lwjgl.glfw.GLFW;

/** Inspect production buttons and payloads without assigning a client pin or invoking its receiver. */
final class PinUi {
    private final Set<Integer> actions = new HashSet<>();

    static void checkLayout() {
        check(JourneyLog.PAGES.size() == 22 && JourneyLog.PAGES.stream().allMatch(tab -> tab.size() == 6)
                && entry(SIGNAL).page() == 129 && entry(DRAW).page() == 141
                && pin(SIGNAL).equals("absmod:progression/survey/signal")
                && pin(OPAL).equals("absmod:progression/survey/opal")
                && pin(DRAW).equals("absmod:progression/practice/draw"), "Missing journal targets");
        for (int i = 1; i <= 238; ++i) label("guide.absmod.page." + i);
        System.out.println("PIN_LAYOUT pages=238 stamps=132");
    }

    private static Object field(Object object, String name) {
        try {
            var type = object instanceof Class<?> c ? c : object.getClass();
            var field = type.getDeclaredField(name);
            field.setAccessible(true);
            return field.get(object instanceof Class<?> ? null : object);
        } catch (ReflectiveOperationException error) {
            throw new AssertionError(error);
        }
    }

    static void status(Minecraft mc, String name, int expected) {
        var payload = (JourneyPinPayload) field(JourneyPinHud.class, "current");
        check(JourneyPinHud.active() == (expected != NONE) && (payload == null) == (expected == NONE),
                "Unexpected pin payload at " + name + ": " + payload);
        if (payload != null) {
            check(payload.page() == expected / 6 && payload.row() == expected % 6 && payload.hint() != null,
                    "Wrong packet at " + name + ": " + payload);
            var title = (Component) field(JourneyPinHud.class, "title");
            var page = (Component) field(JourneyPinHud.class, "reference");
            var hint = payload.hint().getString();
            String key = switch (expected) {
                case 127 -> "spring_tray.tint";
                case 128 -> "spring_tray.chime";
                case 131 -> "spring_tray.harmony";
                case SIGNAL -> mc.player.getInventory().selected == 1 ? "lens.use" : "lens.hold";
                case OPAL -> "ore.iron";
                case DRAW -> mc.level.dimension() == Level.NETHER ? "travel.overworld" : "practice.blade";
                default -> throw new AssertionError("Unexpected target " + expected);
            };
            check(payload.hint().getContents() instanceof TranslatableContents translated
                    && translated.getKey().equals("pin.absmod.hint." + key), "Wrong live hint " + payload.hint());
            check(title.getString().equals(label("journey.absmod." + entry(expected).key() + ".name"))
                    && page.getString().contains(Integer.toString(entry(expected).page()))
                    && !hint.isBlank() && !hint.contains(".absmod.") && !hint.contains("%s") && !hint.contains("$s"),
                    "Untranslated HUD at " + name);
            System.out.println("PIN_HINT " + name + " page=" + entry(expected).page() + " key=" + key
                    + " text=" + hint.replace('\n', ' '));
        }
        if (mc.screen instanceof CommissionScreen screen) {
            var menu = screen.getMenu();
            for (int i = 0; i < 132; ++i)
                check(menu.pinned(i / 6, i % 6) == (i == expected), "Wrong client pin " + i);
        }
    }

    static CommissionScreen board(Minecraft mc) {
        check(mc.screen instanceof CommissionScreen, "Not on the board " + mc.screen);
        return (CommissionScreen) mc.screen;
    }

    private static String label(String key) {
        String text = Component.translatable(key).getString();
        check(!text.equals(key) && !text.isBlank(), "Untranslated " + key);
        return text;
    }

    static int wire(int index, boolean clear) {
        return index < 128 ? (clear ? 256 : 128) + index : 128 + index * 2 + (clear ? 1 : 0);
    }

    private static Button button(CommissionScreen screen, int x, int y) {
        int xx = screen.getGuiLeft() + x, yy = screen.getGuiTop() + y;
        check(xx >= 0 && yy >= 0 && xx < screen.width && yy < screen.height, "Off-screen button");
        var matches = screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                .filter(b -> b.visible && xx >= b.getX() && yy >= b.getY()
                        && xx < b.getX() + b.getWidth() && yy < b.getY() + b.getHeight()).toList();
        check(matches.size() == 1, "Missing or overlapping buttons at " + x + "/" + y + ": " + matches.size());
        return matches.getFirst();
    }

    static void click(Minecraft mc, int x, int y) {
        var screen = board(mc);
        check(button(screen, x, y).active, "Inactive button " + x + "/" + y);
        int xx = screen.getGuiLeft() + x, yy = screen.getGuiTop() + y;
        check(screen.mouseClicked(xx, yy, 0), "Click not handled " + x + "/" + y);
        screen.mouseReleased(xx, yy, 0);
    }

    static void preview(Minecraft mc, boolean selected) {
        var screen = board(mc);
        var menu = screen.getMenu();
        check(menu.receipt() == -1 && menu.check(Commission.Route.KITCHEN) == CommissionLedger.Result.READY
                && button(screen, 232, 198).active == selected && menu.completed(Commission.Route.KITCHEN) == 0,
                "Offer or unpaid preview changed");
        System.out.println("PIN_PREVIEW selected=" + selected + " receipt=-1");
    }

    void tab(Minecraft mc, int page) {
        int x = 48 + 40 * (page % 6);
        var screen = board(mc);
        for (int group = 0; group < JourneyLog.PAGES.size(); group += 6) {
            String first = label("journey.absmod.chapter." + group);
            if (!screen.children().stream().anyMatch(b -> b instanceof Button button && button.visible
                    && first.equals(button.getMessage().getString()))) continue;
            int delta = page / 6 - group / 6;
            for (int i = 0; i < Math.abs(delta); ++i) click(mc, delta < 0 ? 15 : 281, 37);
            break;
        }
        check(button(screen, x, 37).getMessage().getString().equals(label("journey.absmod.chapter." + page)),
                "Wrong chapter label " + page);
        click(mc, x, 37);
        var menu = screen.getMenu();
        for (int row = 0; row < 6; ++row) {
            var line = entry(page * 6 + row);
            int y = 63 + 23 * row;
            var body = button(screen, 110, y);
            check(body.getMessage().getString().contains(label("journey.absmod." + line.key() + ".name")),
                    "Wrong row " + line);
            var pin = button(screen, 274, y);
            boolean open = menu.stamp(page, row) == JourneyLog.Status.OPEN;
            check(pin.active == open, "Unexpected pin availability " + line);
            if (open) {
                boolean pinned = menu.pinned(page, row);
                check(pin.getMessage().getString().equals(label("journey.absmod.pin." + (pinned ? "stop" : "start"))),
                        "Wrong pin action label " + line);
            }
        }
    }

    void recordActions(Minecraft mc, int page) {
        tab(mc, page);
        var menu = board(mc).getMenu();
        for (int row = 0; row < 6; ++row) {
            int action = menu.pinAction(page, row);
            check(action == wire(page * 6 + row, false) && actions.add(action), "Unexpected pin action " + action);
        }
        System.out.println("PIN_CHAPTER page=" + (page + 1) + " rows=6 unique=" + actions.size());
    }

    static void select(Minecraft mc, int index, boolean remove) {
        var menu = board(mc).getMenu();
        int action = menu.pinAction(index / 6, index % 6);
        check(action == wire(index, remove), "Unexpected action for " + pin(index));
        click(mc, 274, 63 + (index % 6) * 23);
        System.out.println("PIN_CLICK " + action + " " + pin(index));
    }

    static void replay(Minecraft mc, int action) {
        mc.gameMode.handleInventoryButtonClick(board(mc).getMenu().containerId, action);
        System.out.println("PIN_REPLAY " + action);
    }

    static void closed(Minecraft mc, int index) {
        var screen = board(mc);
        int y = 63 + 23 * (index % 6);
        check(screen.getMenu().stamp(index / 6, index % 6) == JourneyLog.Status.EARNED
                && !button(screen, 274, y).active, "Completed entry can be pinned");
        screen.mouseClicked(screen.getGuiLeft() + 274, screen.getGuiTop() + y, 0);
        screen.mouseReleased(screen.getGuiLeft() + 274, screen.getGuiTop() + y, 0);
        System.out.println("PIN_DISABLED " + pin(index));
    }

    static void detail(Minecraft mc, int index) {
        var screen = board(mc);
        var journal = field(screen, "journey");
        check((int) field(journal, "page") == index / 6 && (int) field(journal, "detail") == index % 6
                && button(screen, 236, 202).getMessage().getString().equals(label("journey.absmod.back")),
                "Not on the requested excerpt");
        int page = entry(index).page();
        check(mc.font.split(Component.translatable("guide.absmod.page." + page), 254).size() <= 9,
                "Clipped excerpt " + page);
        System.out.println("PIN_DETAIL " + pin(index) + " page=" + page);
    }

    static void f1(Minecraft mc, boolean hidden) {
        check(mc.screen == null && mc.options.hideGui != hidden, "Wrong F1 precondition");
        for (int action : new int[]{GLFW.GLFW_PRESS, GLFW.GLFW_RELEASE})
            mc.keyboardHandler.keyPress(mc.getWindow().getWindow(), GLFW.GLFW_KEY_F1, 0, action, 0);
        check(mc.options.hideGui == hidden, "F1 did not toggle");
        System.out.println("PIN_F1 hidden=" + hidden);
    }
}
