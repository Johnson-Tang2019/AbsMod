package test.local.absfield;

import static org.lwjgl.glfw.GLFW.*;

import com.abyssredemption.absmod.client.BladeKeys;
import com.abyssredemption.absmod.client.TemperingScreen;
import com.abyssredemption.absmod.mixin.client.GuideBookAccessor;
import java.util.List;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import net.minecraft.client.gui.screens.options.controls.KeyBindsScreen;
import net.minecraft.network.chat.Component;
import net.neoforged.neoforge.client.ClientHooks;

/** Check controls with the live keys, screen navigation, vanilla editor and synchronized guide. */
final class ControlRows {
    private static final boolean OPTIONAL = Boolean.getBoolean("absfield.optional");
    private static final String[] TABS = {"common", "weapons", "gun"};
    private static final int[][] PAGES = {{9, 91, 112, 160, 173, 112}, {9, 179, 10, 63, 64, 172},
            {91, 91, 90, 91, 91, 91}};

    private static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static String tr(String key) {
        return Component.translatable("guide.absmod.controls." + key).getString();
    }

    private static List<Button> buttons(Minecraft mc) {
        return mc.screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                .filter(b -> b.visible).toList();
    }

    private static Button button(Minecraft mc, String key) {
        return buttons(mc).stream().filter(b -> b.getMessage().getString().equals(tr(key))).findFirst()
                .orElseThrow(() -> new AssertionError("No control " + key));
    }

    private static void click(Minecraft mc, Button button) {
        check(button.active && mc.screen.mouseClicked(button.getX() + button.getWidth() / 2.0,
                button.getY() + button.getHeight() / 2.0, 0), "No click " + button.getMessage());
    }

    private static void tab(Minecraft mc, int index) {
        var tab = button(mc, TABS[index]);
        if (tab.active) click(mc, tab);
        check(!button(mc, TABS[index]).active, "Wrong tab");
    }

    private static List<Button> rows(Minecraft mc) {
        var actions = buttons(mc).stream().filter(b -> b.getMessage().getString().contains("\n")).toList();
        check(actions.size() == 6, "Wrong row count " + actions);
        return actions;
    }

    private static void open(Minecraft mc) {
        click(mc, button(mc, "open"));
        check(mc.screen.getClass().getSimpleName().equals("GuideControlsScreen"), "Not controls");
    }

    static void excluded(Minecraft mc) {
        check(buttons(mc).stream().noneMatch(b -> b.getMessage().getString().equals(tr("open"))),
                "Added controls to a different book");
        check(!ClientHooks.onScreenKeyPressedPre(mc.screen, GLFW_KEY_K, 0, GLFW_MOD_CONTROL), "Wrong shortcut");
        System.out.println("CONTROL_EXCLUDED");
    }

    private static void capture(Minecraft mc, String name) {
        Screenshot.grab(mc.gameDirectory, "keys-" + name + ".png", mc.getMainRenderTarget(), ignored -> {});
    }

    private static void expect(Minecraft mc, int index, String label) {
        String contents = rows(mc).get(index).getMessage().getString();
        check(contents.contains(" · " + label + "\n"), "Expected " + label + " in " + contents);
    }

    private static void inspect(Minecraft mc, int section) {
        check(!button(mc, TABS[section]).active, "Wrong open section");
        var visible = buttons(mc);
        for (var a : visible) {
            int x = a.getX(), y = a.getY(), end = x + a.getWidth(), bottom = y + a.getHeight();
            check(x >= 0 && y >= 0 && end <= mc.screen.width && bottom <= mc.screen.height, "Off screen");
            for (var b : visible) if (a != b)
                check(x >= b.getX() + b.getWidth() || y >= b.getY() + b.getHeight() || end <= b.getX()
                        || bottom <= b.getY(), "Overlapping controls");
        }
        for (var row : rows(mc)) {
            var message = row.getMessage().getString();
            check(!message.contains("guide.absmod.") && !message.contains("key.tacz.") && row.active,
                    "Unlocalized or inactive " + message);
            var text = message.split("\n");
            int badge = Math.clamp(row.getWidth() / 3, 78, 106);
            int length = mc.font.width(text[1]), room = row.getWidth() - badge - 27;
            check(TemperingScreen.labelScale(length, room) * length <= room, "Clipped instruction " + message);
            var cut = text[0].lastIndexOf(" · ");
            check(cut > 0, "No key for " + message);
            var caption = text[0].substring(0, cut);
            var shortcut = text[0].substring(cut + 3);
            int nameWidth = mc.font.width(caption);
            check(TemperingScreen.labelScale(nameWidth, room) * nameWidth <= room, "Clipped title " + caption);
            int badgeRoom = badge - 6;
            if (mc.font.width(shortcut) > badgeRoom && shortcut.contains(" + ")) {
                int split = shortcut.indexOf(" + ") + 3;
                for (String line : java.util.List.of(shortcut.substring(0, split), shortcut.substring(split))) {
                    int w = mc.font.width(line);
                    check(TemperingScreen.labelScale(w, badgeRoom) * w <= badgeRoom, "Clipped chord " + line);
                }
            } else {
                int w = mc.font.width(shortcut);
                check(TemperingScreen.labelScale(w, badgeRoom) * w <= badgeRoom, "Clipped key " + shortcut);
            }
            System.out.println("CONTROL_ROW tab=" + section + " pixels=" + length + "/" + room + " "
                    + message.replace('\n', ' '));
        }
    }

    private static void edit(Minecraft mc, int key) {
        var editor = (KeyBindsScreen) mc.screen;
        editor.selectedKey = BladeKeys.HEAVY;
        if (key != GLFW_KEY_ESCAPE) editor.keyPressed(GLFW_KEY_LEFT_CONTROL, 0, GLFW_MOD_CONTROL);
        editor.keyPressed(key, 0, 0);
        editor.keyReleased(key, 0, 0);
        if (key != GLFW_KEY_ESCAPE) editor.keyReleased(GLFW_KEY_LEFT_CONTROL, 0, 0);
        check(editor.selectedKey == null, "Key editor still listening");
        editor.onClose();
    }

    static void test(Minecraft mc, int tick) {
        switch (tick) {
            case 0 -> {
                check(mc.screen instanceof BookViewScreen && mc.player != null && mc.getSingleplayerServer() != null, "Not a book");
                check(!ClientHooks.onScreenKeyPressedPre(mc.screen, GLFW_KEY_K, 0, GLFW_MOD_CONTROL | GLFW_MOD_SHIFT),
                        "Claimed Ctrl+Shift+K");
                check(!ClientHooks.onScreenKeyPressedPre(mc.screen, GLFW_KEY_K, 0, 0), "Claimed K alone");
                open(mc);
            }
            case 6 -> {
                inspect(mc, 0);
                expect(mc, 0, BladeKeys.HEAVY.getTranslatedKeyMessage().getString());
                expect(mc, 1, OPTIONAL ? "G" : tr("missing"));
                expect(mc, 2, OPTIONAL ? "G" : tr("missing"));
                expect(mc, 5, tr("unbound"));
                capture(mc, "overview");
                mc.screen.keyPressed(GLFW_KEY_RIGHT, 0, 0);
            }
            case 12 -> {
                inspect(mc, 1);
                capture(mc, "weapons");
                tab(mc, 2);
            }
            case 18 -> {
                inspect(mc, 2);
                if (!OPTIONAL) for (int i = 0; i < 6; i++) expect(mc, i, tr("missing"));
                capture(mc, "petalweaver");
                for (int i = 0; i < PAGES.length; ++i) {
                    tab(mc, i);
                    for (int j = 0; j < 6; ++j) {
                        if (j % 2 == 0) click(mc, rows(mc).get(j));
                        else mc.screen.keyPressed(GLFW_KEY_1 + j, 0, 0);
                        int page = ((GuideBookAccessor) mc.screen).absmod$getPage() + 1;
                        check(page == PAGES[i][j], "Page destination " + i + "/" + j + " -> " + page);
                        open(mc);
                        check(!button(mc, TABS[i]).active, "Lost tab");
                    }
                }
                tab(mc, 0);
                click(mc, button(mc, "settings"));
            }
            case 25 -> {
                check(mc.screen instanceof KeyBindsScreen, "Not the vanilla editor");
                capture(mc, "settings");
                edit(mc, GLFW_KEY_F16);
            }
            case 32 -> {
                String key = BladeKeys.HEAVY.getTranslatedKeyMessage().getString();
                check(key.contains("F16") && BladeKeys.HEAVY.getKeyModifier().name().equals("CONTROL"), "Chord " + key);
                expect(mc, 0, key);
                capture(mc, "rebound");
                click(mc, button(mc, "settings"));
                edit(mc, GLFW_KEY_ESCAPE);
            }
            case 39 -> {
                check(BladeKeys.HEAVY.isUnbound(), "Expected an unbound key");
                expect(mc, 0, tr("unbound"));
                capture(mc, "unbound");
                click(mc, button(mc, "settings"));
                var editor = (KeyBindsScreen) mc.screen;
                editor.selectedKey = BladeKeys.HEAVY;
                editor.mouseClicked(10, 10, 4);
                editor.onClose();
                check(BladeKeys.HEAVY.matchesMouse(4), "Mouse side key");
                expect(mc, 0, BladeKeys.HEAVY.getTranslatedKeyMessage().getString());
                BladeKeys.HEAVY.setToDefault();
                KeyMapping.resetMapping();
                mc.options.save();
                mc.screen.onClose();
            }
            case 50 -> {
                var book = (BookViewScreen) mc.screen;
                check(((GuideBookAccessor) book).absmod$getPage() == 90, "Lost page");
                check(ClientHooks.onScreenKeyPressedPre(book, GLFW_KEY_K, 0, GLFW_MOD_CONTROL), "Shortcut");
                expect(mc, 0, "G");
                click(mc, button(mc, "back"));
                check(mc.screen == book && ((GuideBookAccessor) book).absmod$getPage() == 90, "Lost session");
                book.setPage(0);
                System.out.println("CONTROL_ROWS_PASS pages=18 optional=" + OPTIONAL);
            }
        }
    }
}
