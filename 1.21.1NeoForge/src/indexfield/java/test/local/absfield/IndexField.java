package test.local.absfield;

import com.abyssredemption.absmod.client.GuideIndexScreen;
import com.abyssredemption.absmod.commission.CommissionMenu;
import com.abyssredemption.absmod.mixin.client.GuideBookAccessor;
import java.nio.file.Files;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.ClientHooks;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.settings.KeyModifier;
import net.neoforged.neoforge.common.NeoForge;
import org.lwjgl.glfw.GLFW;

/** Click the synchronized books, including their original component links, in a fresh profile only. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class IndexField {
    private static final int LAST = 250;
    private static final int GUARDIANS = Integer.getInteger("absfield.guardianPages", 47);
    private static final boolean CONTROLS = Boolean.getBoolean("absfield.controls");
    private final String world = System.getProperty("absmod.indexField", "");
    private final boolean compact = Boolean.getBoolean("absfield.compact");
    private final IndexBookFit fit = new IndexBookFit();
    private final boolean chinese = "zh_cn".equals(System.getProperty("absmod.testLocale"));
    private boolean launched, done;
    private int age;

    public IndexField() {
        if (world.isBlank()) return;
        check(world.matches("absmod-index-[0-9]+"), "invalid test world");
        NeoForge.EVENT_BUS.addListener(this::tick);
    }

    private static void check(boolean condition, String reason) {
        if (!condition) throw new AssertionError(reason);
    }

    private void tick(ClientTickEvent.Post event) {
        if (done) return;
        var mc = Minecraft.getInstance();
        try {
            if (!launched && mc.screen instanceof TitleScreen) {
                var root = mc.gameDirectory.toPath();
                check(!Files.exists(root.resolve("saves").resolve(world))
                        && !Files.exists(root.resolve("config/absmod-guide.json")), "not fresh");
                check(mc.getLanguageManager().getSelected().equals(System.getProperty("absmod.testLocale")), "locale");
                launched = true;
                mc.options.pauseOnLostFocus = false;
                mc.options.tutorialStep = net.minecraft.client.tutorial.TutorialSteps.NONE;
                mc.getWindow().setWindowed(compact ? 960 : 1320, compact ? 720 : 816);
                var rules = new GameRules();
                rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
                mc.createWorldOpenFlows().createFreshLevel(world, new LevelSettings(world, GameType.SURVIVAL,
                        false, Difficulty.EASY, false, rules, WorldDataConfiguration.DEFAULT),
                        new WorldOptions(1919L, false, false),
                        lookup -> lookup.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT)
                                .value().createWorldDimensions(), new TitleScreen());
            }
            if (!launched || mc.player == null || mc.level == null || mc.getSingleplayerServer() == null
                    || mc.player.tickCount < 40 || age == 0 && mc.screen != null) return;
            var game = mc.getSingleplayerServer();
            check(!game.isPublished() && game.getWorldData().getLevelName().equals(world)
                    && game.getPlayerCount() == 1, "wrong world");
            mc.getToasts().clear();
            run(mc, ++age);
        } catch (Throwable error) {
            done = true;
            System.out.println("FIELD_FAIL tick=" + age + " screen=" + mc.screen + " error=" + error);
            error.printStackTrace();
            mc.stop();
        }
    }

    private static ItemStack item(String id) {
        var key = ResourceLocation.fromNamespaceAndPath("absmod", id);
        return new ItemStack(BuiltInRegistries.ITEM.getOptional(key).orElseThrow());
    }

    private static ItemStack vanillaBook() {
        var written = new ItemStack(Items.WRITTEN_BOOK);
        var link = Component.literal("Next page").withStyle(style ->
                style.withClickEvent(new ClickEvent(ClickEvent.Action.CHANGE_PAGE, "2")));
        written.set(DataComponents.WRITTEN_BOOK_CONTENT, new WrittenBookContent(Filterable.passThrough("Guide"),
                "Test", 0, List.of(Filterable.passThrough(link), Filterable.passThrough(Component.literal("End"))), true));
        return written;
    }

    private static void open(Minecraft mc, ItemStack primary, ItemStack other) {
        check(mc.screen == null, "previous book not closed");
        var game = mc.getSingleplayerServer();
        var id = mc.player.getUUID();
        game.submit(() -> {
            var p = game.getPlayerList().getPlayer(id);
            p.setItemInHand(InteractionHand.MAIN_HAND, primary);
            p.setItemInHand(InteractionHand.OFF_HAND, other);
            p.inventoryMenu.broadcastChanges();
            p.gameMode.useItem(p, p.level(), p.getMainHandItem(), InteractionHand.MAIN_HAND);
        }).join();
    }

    private static int page(Minecraft mc) {
        return ((GuideBookAccessor) mc.screen).absmod$getPage() + 1;
    }

    private static void click(Minecraft mc, Button button) {
        int x = button.getX(), y = button.getY(), w = button.getWidth(), h = button.getHeight();
        check(x >= 0 && y >= 0 && x + w <= mc.screen.width && y + h <= mc.screen.height
                && mc.screen.mouseClicked(x + w / 2, y + h / 2, 0), "not clickable " + button.getMessage());
    }

    private static List<Button> buttons(Minecraft mc) {
        return mc.screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                .filter(b -> b.visible).toList();
    }

    private static String label(String key, Object... args) {
        return Component.translatable("guide.absmod.index." + key, args).getString();
    }

    private static void press(Minecraft mc, String key, Object... args) {
        var label = label(key, args);
        click(mc, buttons(mc).stream().filter(b -> b.getMessage().getString().equals(label)).findFirst()
                .orElseThrow(() -> new AssertionError("missing button " + label)));
    }

    private static Button result(Minecraft mc, int page) {
        return buttons(mc).stream().filter(b -> b.getMessage().getString().startsWith(page + " ")).findFirst()
                .orElseThrow(() -> new AssertionError("no match " + page));
    }

    private static EditBox query(Minecraft mc) {
        check(mc.screen instanceof GuideIndexScreen, "expected index");
        return (EditBox) mc.screen.children().stream().filter(EditBox.class::isInstance).findFirst().orElseThrow();
    }

    private static void type(Minecraft mc, String text) {
        var input = query(mc);
        if (!input.isFocused()) mc.screen.mouseClicked(input.getX() + 3, input.getY() + 3, 0);
        check(input.isFocused(), "search lost focus");
        for (char c : text.toCharArray()) check(mc.screen.charTyped(c, 0), "input " + c);
        check(query(mc).getValue().equals(text), "wrong text");
    }

    private static void capture(Minecraft mc, String name) {
        Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), ignored -> {});
    }

    private static void follow(Minecraft mc, String name) {
        follow(mc, name, 0);
    }

    private static void follow(Minecraft mc, String name, int expected) {
        var book = (BookViewScreen) mc.screen;
        if (CONTROLS) ControlRows.excluded(mc);
        check(buttons(mc).stream().noneMatch(b -> b.getMessage().getString().equals(label("open"))), "index on " + name);
        int left = (book.width - 192) / 2 + 36;
        for (int y = 34; y < 158; y += 9) for (int x = left; x < left + 114; x += 2) {
            var style = book.getClickedComponentStyleAt(x, y);
            var click = style == null ? null : style.getClickEvent();
            if (click == null || click.getAction() != ClickEvent.Action.CHANGE_PAGE
                    || expected > 0 && !Integer.toString(expected).equals(click.getValue())
                    || !book.mouseClicked(x, y, 0)) continue;
            check((expected == 1 || page(mc) > 1) && page(mc) == Integer.parseInt(click.getValue()),
                    "link target " + name);
            System.out.println((expected == 0 ? "FIELD_RESULT book=" : "INDEX_LINK book=") + name + " link=" + page(mc));
            return;
        }
        throw new AssertionError("no vanilla link " + name);
    }

    private static void duels(Minecraft mc, int elapsed) {
        switch (elapsed) {
            case 0 -> {
                check(page(mc) == 33, "did not return to the last review");
                follow(mc, "guardians", 24);
            }
            case 6 -> follow(mc, "guardians", 1);
            case 12 -> follow(mc, "guardians", 43);
            case 18 -> {
                capture(mc, "21-duels");
                follow(mc, "guardians", 47);
            }
            case 24 -> {
                capture(mc, "22-duel-end");
                follow(mc, "guardians", 43);
            }
            case 30 -> follow(mc, "guardians", 1);
        }
    }

    private static void shortcutChecks(Minecraft mc, BookViewScreen book) {
        int ctrl = GLFW.GLFW_MOD_CONTROL;
        var keys = List.of(GLFW.GLFW_KEY_F, GLFW.GLFW_KEY_R, GLFW.GLFW_KEY_J, GLFW.GLFW_KEY_K);
        for (int key : keys) {
            for (int mods : List.of(0, ctrl | GLFW.GLFW_MOD_SHIFT, ctrl | GLFW.GLFW_MOD_ALT)) {
                check(!ClientHooks.onScreenKeyPressedPre(book, key, 0, mods), "unwanted chord " + key);
            }
            var foreign = new EditBox(mc.font, 0, 0, 80, 12, Component.literal("external"));
            var before = book.getFocused();
            book.setFocused(foreign);
            try {
                check(!ClientHooks.onScreenKeyPressedPre(book, key, 0, ctrl), "external search " + key);
            } finally {
                book.setFocused(before);
            }
        }
        // Restore the isolated test binding before opening another screen or closing the client.
        var swap = mc.options.keySwapOffhand;
        var previous = swap.getKeyModifier();
        var code = swap.getKey();
        try {
            swap.setKeyModifierAndCode(KeyModifier.CONTROL, code);
            check(!ClientHooks.onScreenKeyPressedPre(book, GLFW.GLFW_KEY_F, 0, ctrl), "bound Ctrl+F");
        } finally {
            swap.setKeyModifierAndCode(previous, code);
        }
        for (var mapped : mc.options.keyMappings) {
            if (keys.stream().anyMatch(key -> mapped.matches(key, 0))) {
                System.out.println("INDEX_BINDING " + mapped.getName() + " " + mapped.getKey().getName() + " "
                        + mapped.getKeyModifier() + " context=" + mapped.getKeyConflictContext());
            }
        }
        for (int key : List.of(GLFW.GLFW_KEY_J, GLFW.GLFW_KEY_K)) {
            String expected = key == GLFW.GLFW_KEY_J ? "GuideJournalScreen" : "GuideControlsScreen";
            check(ClientHooks.onScreenKeyPressedPre(book, key, 0, ctrl), "book shortcut to " + expected);
            check(mc.screen.getClass().getSimpleName().equals(expected), "wrong screen for " + expected);
            mc.screen.onClose();
            check(mc.screen == book, "failed return from " + expected);
        }
        check(ClientHooks.onScreenKeyPressedPre(book, GLFW.GLFW_KEY_R, 0, ctrl), "book Ctrl+R");
        check(mc.screen.getClass().getSimpleName().equals("GuideRouteScreen"), "no routes");
        check(mc.screen.keyPressed(GLFW.GLFW_KEY_F, 0, ctrl), "routes Ctrl+F");
        check(query(mc).isFocused(), "index focus");
        check(mc.screen.keyPressed(GLFW.GLFW_KEY_R, 0, ctrl), "index Ctrl+R");
        check(mc.screen.getClass().getSimpleName().equals("GuideRouteScreen"), "no routes from index");
        check(mc.screen.keyPressed(GLFW.GLFW_KEY_R, 0, ctrl), "routes Ctrl+R");
        check(query(mc).isFocused(), "lost index");
        mc.screen.onClose();
        check(mc.screen == book, "shortcut changed books");
    }

    private void run(Minecraft mc, int tick) {
        if (CONTROLS && tick >= 19) {
            if (tick < 83) {
                ControlRows.test(mc, tick - 19);
                return;
            }
            tick -= 64;
        }
        if (GUARDIANS >= 47 && tick >= 280) {
            if (tick < 316) {
                duels(mc, tick - 280);
                return;
            }
            tick -= 36;
        }
        switch (tick) {
            case 1 -> open(mc, item("field_guide"), ItemStack.EMPTY);
            case 19 -> {
                var book = (BookViewScreen) mc.screen;
                if (compact) check(book.width == 320 && book.height == 240, "viewport");
                System.out.println("FIELD_LAYOUT " + mc.getLanguageManager().getSelected() + " " + book.width + "x"
                        + book.height + " compact=" + compact);
                fit.inspect(mc, "handbook", LAST);
                capture(mc, "01-handbook");
                shortcutChecks(mc, book);
                press(mc, "open");
            }
            case 30 -> {
                capture(mc, "02-index");
                result(mc, 1);
                mc.screen.mouseScrolled(40, 60, 0, -1);
                check(buttons(mc).stream().noneMatch(b -> b.getMessage().getString().startsWith("1 ")), "scroll");
                type(mc, chinese ? "备料计划" : "PLAN SUPPLIES");
            }
            case 41 -> {
                capture(mc, "03-heading");
                click(mc, result(mc, 117));
            }
            case 52 -> {
                check(page(mc) == 117, "heading jump");
                press(mc, "save");
            }
            case 63 -> {
                capture(mc, "04-marked");
                press(mc, "open");
                check(query(mc).getValue().equals(chinese ? "备料计划" : "PLAN SUPPLIES"), "forgot search");
                press(mc, "clear");
                type(mc, chinese ? "樱晶 回响碎片" : "echo CHERRY CRYSTALS");
                result(mc, 109);
            }
            case 74 -> {
                capture(mc, "05-body");
                mc.screen.keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0);
                check(page(mc) == 109, "body search");
                check(mc.screen.mouseClicked(mc.screen.width / 2 + 30, 164, 0) && page(mc) == 110,
                        "original next page");
                press(mc, "open");
                press(mc, "clear");
                type(mc, "#999999999999");
                mc.screen.keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0);
                check(mc.screen instanceof GuideIndexScreen, "overflow jump");
            }
            case 80 -> {
                capture(mc, "06-no-match");
                press(mc, "clear");
                type(mc, chinese ? "双点听拍" : "Two Taps");
                mc.screen.keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0);
                check(page(mc) == 203, "shooting stamp");
                press(mc, "open");
                press(mc, "clear");
                type(mc, chinese ? "岩页初开" : "First Sample");
                result(mc, 209);
            }
            case 85 -> {
                capture(mc, "19-alias");
                mc.screen.keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0);
                check(page(mc) == 209, "geology stamp");
                press(mc, "open");
                if (LAST >= 220) {
                    press(mc, "clear");
                    type(mc, chinese ? "星潮逐风" : "Tidal wind");
                    mc.screen.keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0);
                    check(page(mc) == 220, "reserve stamp");
                    press(mc, "open");
                }
                System.out.println("INDEX_TITLES_PASS 203 209" + (LAST >= 220 ? " 220" : ""));
                press(mc, "clear");
                type(mc, "#140");
                click(mc, result(mc, 140));
                check(page(mc) == 140, "survey page");
                press(mc, "open");
                press(mc, "clear");
                type(mc, "#146");
                click(mc, result(mc, 146));
                check(page(mc) == 146, "field page");
                press(mc, "open");
                press(mc, "clear");
                type(mc, "#" + LAST);
                click(mc, result(mc, LAST));
                check(page(mc) == LAST, "last page");
                check(ClientHooks.onScreenKeyPressedPre(mc.screen, GLFW.GLFW_KEY_F, 0, GLFW.GLFW_MOD_CONTROL), "book Ctrl+F");
                press(mc, "clear");
                type(mc, Component.translatable("journey.absmod.spring_tray.harmony.action").getString());
                result(mc, 238);
                check(mc.screen.keyPressed(GLFW.GLFW_KEY_F, 0, GLFW.GLFW_MOD_CONTROL), "index Ctrl+F");
                check(query(mc).getHighlighted().equals(query(mc).getValue()), "no selection");
            }
            case 88 -> {
                capture(mc, "23-operation");
                mc.screen.keyPressed(GLFW.GLFW_KEY_ENTER, 0, 0);
                check(page(mc) == 238, "operation search");
                System.out.println("INDEX_SHORTCUT_PASS chords=FRJK external=4 conflict=1 action=238");
            }
            case 89 -> {
                press(mc, "open");
                press(mc, "clear");
                type(mc, Component.translatable("journey.absmod.spring_fishing.gift.action").getString());
                click(mc, result(mc, LAST));
                check(page(mc) == LAST, "fishing action search");
            }
            case 90 -> {
                capture(mc, "14-last");
                press(mc, "open");
                press(mc, "clear");
                press(mc, "favorites");
                result(mc, 117);
            }
            case 96 -> {
                capture(mc, "07-favorites");
                press(mc, "read");
                check(page(mc) == LAST, "reading position lost");
                mc.screen.onClose();
            }
            case 109 -> open(mc, item("field_guide"), ItemStack.EMPTY);
            case 120 -> {
                check(page(mc) == 1, "automatically skipped page one");
                press(mc, "open");
                check(query(mc).getValue().isEmpty(), "query persisted");
                press(mc, "favorites");
                result(mc, 117);
            }
            case 139 -> {
                capture(mc, "08-reopen");
                press(mc, "last", LAST);
                check(page(mc) == LAST, "saved position");
                mc.screen.onClose();
            }
            case 152 -> open(mc, item("field_guide"), new ItemStack(Items.COMPASS));
            case 181 -> open(mc, item("field_guide"), new ItemStack(Items.MAP));
            case 224 -> open(mc, item("field_guide"), item("cherry_crystal"));
            case 285 -> open(mc, vanillaBook(), item("field_guide"));
            case 169, 198, 241, 302 -> {
                String name = switch (tick) {
                    case 169 -> "09-compass";
                    case 198 -> "10-map";
                    case 241 -> "11-crystal";
                    default -> "12-vanilla";
                };
                if (tick == 169) fit.inspect(mc, "landmarks", 15);
                if (tick == 198) fit.inspect(mc, "trips", 22);
                if (tick == 241) fit.inspect(mc, "guardians", GUARDIANS);
                capture(mc, name);
                follow(mc, name);
                if (tick == 169 || tick == 302) mc.screen.onClose();
            }
            case 204, 247 -> check(((BookViewScreen) mc.screen).setPage(0), "back to book index");
            case 210 -> follow(mc, "trips", 12);
            case 216 -> {
                capture(mc, "15-trip-check");
                mc.screen.onClose();
            }
            case 253 -> follow(mc, "guardians", 14);
            case 259 -> {
                capture(mc, "16-guardian-check");
                follow(mc, "guardians", 24);
            }
            case 265 -> {
                capture(mc, "17-review");
                follow(mc, "guardians", 33);
            }
            case 271 -> {
                capture(mc, "18-review-end");
                follow(mc, "guardians", 42);
            }
            case 277 -> {
                capture(mc, "20-role-end");
                follow(mc, "guardians", 33);
            }
            case 280 -> {
                check(page(mc) == (GUARDIANS >= 47 ? 1 : 33), "wrong final guardian page");
                mc.screen.onClose();
            }
            case 312 -> open(mc, item("field_guide"), new ItemStack(Items.PAPER));
            case 329 -> {
                check(mc.player.containerMenu instanceof CommissionMenu, "paper board");
                capture(mc, "13-commission");
                mc.screen.onClose();
            }
            case 345 -> {
                fit.finish();
                done = true;
                System.out.println("FIELD_PASS index pages=" + LAST + " search=2 saved=117 last=" + LAST + " links=4 board=1");
                mc.stop();
            }
        }
    }
}
