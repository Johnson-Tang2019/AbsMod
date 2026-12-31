package test.local.absfield;

import com.abyssredemption.absmod.client.GuideIndexScreen;
import com.abyssredemption.absmod.client.GuideRouteScreen;
import com.abyssredemption.absmod.mixin.client.GuideBookAccessor;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.HitResult;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Shared by disposable book probes. Never load an existing world or local reading history. */
abstract class RouteProbe {
    private record Step(String name, int delay, Predicate<Minecraft> task) {}
    private final String name = System.getProperty("absmod.readingField", "");
    private final boolean compact = Boolean.getBoolean("absfield.compact");
    private final ArrayDeque<Step> steps = new ArrayDeque<>();
    private final String group;
    private boolean opened, done;
    private int busy, wait, shots;
    private String shot;
    protected BookViewScreen book;

    RouteProbe(String group) {
        this.group = group;
        check(name.matches("absmod-" + group + "-[0-9]{13}"), "Expected an isolated guide world");
        NeoForge.EVENT_BUS.addListener(this::tick);
        NeoForge.EVENT_BUS.addListener(this::frame);
        act("equip", 15, mc -> server(mc, p -> {
            check(p.getMainHandItem().isEmpty() && p.getOffhandItem().isEmpty(), "Unexpected initial hands");
            p.teleportTo(p.serverLevel(), p.getX(), p.getY(), p.getZ(), 0, -20);
            p.setItemInHand(InteractionHand.MAIN_HAND, item("field_guide"));
            p.inventoryMenu.broadcastChanges();
        }));
        openGuide(true);
    }

    static void check(boolean ok, String why) {
        if (!ok) throw new AssertionError(why);
    }

    static ItemStack item(String id) {
        return BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("absmod", id))
                .orElseThrow().getDefaultInstance();
    }

    static List<Button> buttons(Minecraft mc) {
        return mc.screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                .filter(b -> b.visible).toList();
    }

    static int page(Minecraft mc) {
        return ((GuideBookAccessor) mc.screen).absmod$getPage() + 1;
    }

    static Button named(Minecraft mc, String key) {
        String label = Component.translatable(key).getString();
        check(!label.equals(key) && !label.isBlank(), "Missing " + key);
        var found = buttons(mc).stream().filter(b -> b.getMessage().getString().equals(label)).toList();
        check(found.size() == 1, "Missing or duplicate " + key + " on " + mc.screen);
        return found.getFirst();
    }

    static void click(Minecraft mc, int x, int y) {
        var previous = mc.screen;
        check(x >= 0 && y >= 0 && x < previous.width && y < previous.height
                && previous.mouseClicked(x, y, 0), "Failed click " + x + "," + y + " on " + previous);
        if (mc.screen == previous) previous.mouseReleased(x, y, 0);
    }

    static void press(Minecraft mc, String key) {
        var button = named(mc, key);
        check(button.active, "Disabled " + key);
        click(mc, button.getX() + button.getWidth() / 2, button.getY() + button.getHeight() / 2);
    }

    static void key(Minecraft mc, int key) {
        var previous = mc.screen;
        check(previous.keyPressed(key, 0, 0), "Unhandled key " + key + " on " + previous);
        if (mc.screen == previous) previous.keyReleased(key, 0, 0);
    }

    static void panel(Minecraft mc, int x, int y) {
        click(mc, (mc.screen.width - 308) / 2 + x, (mc.screen.height - 224) / 2 + y);
    }

    static void openRoutes(Minecraft mc) {
        check(mc.screen instanceof BookViewScreen || mc.screen instanceof GuideIndexScreen, "Wrong route origin");
        press(mc, "guide.absmod.routes.open");
        check(mc.screen instanceof GuideRouteScreen, "Routes did not open");
    }

    final void openGuide(boolean first) {
        act("right click", 5, mc -> {
            check(mc.screen == null && mc.player.onGround() && !mc.player.isShiftKeyDown()
                    && mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.MISS
                    && mc.player.getMainHandItem().is(item("field_guide").getItem())
                    && mc.player.getOffhandItem().isEmpty(), "Wrong stance");
            KeyMapping.click(mc.options.keyUse.getKey());
        });
        await("ordinary book", mc -> {
            if (!(mc.screen instanceof BookViewScreen guide)) return false;
            check(book != guide && ((GuideBookAccessor) guide).absmod$getBook().pages().size() == 250,
                    "Expected a new 250-page book");
            book = guide;
            check(!compact || book.width == 320 && book.height == 240, "Not a compact viewport");
            if (first) System.out.println("FIELD_LAYOUT " + mc.getLanguageManager().getSelected() + " " + book.width
                    + "x" + book.height + " compact=" + compact);
            return true;
        });
    }

    final void finish(String summary) {
        act("save", 18, mc -> {
            check(mc.screen == null && shot == null && mc.player.onGround(), "Not safe to save");
            server(mc, p -> {
                check(p.containerMenu == p.inventoryMenu, "Unexpected menu");
                p.server.saveEverything(true, true, true);
            });
        });
        act("exit", 0, mc -> {
            done = true;
            System.out.println("READ_PASS " + group + " " + summary + " shots=" + shots
                    + " owner=" + mc.player.getUUID());
            mc.stop();
        });
    }

    final void await(String label, Predicate<Minecraft> task) {
        steps.addLast(new Step(label, 1, task));
    }

    static void server(Minecraft mc, Consumer<ServerPlayer> action) {
        var game = mc.getSingleplayerServer();
        var owner = mc.player.getUUID();
        game.submit(() -> action.accept(game.getPlayerList().getPlayer(owner))).join();
    }

    final void act(String label, int after, Consumer<Minecraft> action) {
        steps.addLast(new Step(label, after, mc -> { action.accept(mc); return true; }));
    }

    final void photo(String label) {
        act("request " + label, 0, mc -> shot = label);
        steps.addLast(new Step("frame " + label, 0, mc -> shot == null));
    }

    private void frame(RenderFrameEvent.Post event) {
        if (done || shot == null) return;
        var mc = Minecraft.getInstance();
        if (mc.getOverlay() != null) return;
        ++shots;
        Screenshot.grab(mc.gameDirectory, shot + ".png", mc.getMainRenderTarget(), ignored -> {});
        System.out.println("READ_FRAME " + shot);
        shot = null;
    }

    private void tick(ClientTickEvent.Post event) {
        if (done) return;
        var mc = Minecraft.getInstance();
        try {
            var folder = mc.gameDirectory.toPath().toRealPath();
            var save = folder.resolve("saves").resolve(name);
            if (!opened && mc.screen instanceof TitleScreen) {
                check(folder.getParent().endsWith("forge18/" + group)
                        && name.equals("absmod-" + group + "-" + folder.getFileName())
                        && Files.isRegularFile(folder.resolve("profile.json"))
                        && !Files.exists(folder.resolve("config/absmod-guide.json")) && !Files.exists(save),
                        "Expected an isolated test profile");
                check(mc.getLanguageManager().getSelected().equals(System.getProperty("absmod.testLocale")), "Locale");
                opened = true;
                mc.options.tutorialStep = TutorialSteps.NONE;
                mc.options.pauseOnLostFocus = false;
                mc.getWindow().setWindowed(compact ? 960 : 1320, compact ? 720 : 816);
                var rules = new GameRules();
                rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
                mc.createWorldOpenFlows().createFreshLevel(name, new LevelSettings(name, GameType.SURVIVAL,
                        false, Difficulty.PEACEFUL, false, rules, WorldDataConfiguration.DEFAULT),
                        new WorldOptions(28019L, false, false), lookup -> lookup.lookupOrThrow(Registries.WORLD_PRESET)
                                .getOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new TitleScreen());
                return;
            }
            var game = mc.getSingleplayerServer();
            if (!opened || game == null || mc.level == null || mc.player == null || mc.player.tickCount < 50) return;
            check(!game.isPublished() && game.getPlayerCount() == 1 && name.equals(game.getWorldData().getLevelName())
                    && game.getWorldPath(LevelResource.ROOT).toRealPath().equals(save), "Not a disposable solo world");
            if (mc.getOverlay() != null) return;
            if (!mc.isWindowActive()) mc.setWindowActive(true);
            mc.getToasts().clear();
            if (wait > 0) { --wait; return; }
            var step = steps.getFirst();
            check(++busy < 260, "Timeout " + step.name());
            if (step.task().test(mc)) {
                steps.removeFirst();
                busy = 0;
                wait = step.delay();
            }
        } catch (Throwable error) {
            done = true;
            System.out.println("READ_FAIL " + (steps.isEmpty() ? "exit" : steps.getFirst().name()) + " " + error);
            error.printStackTrace();
            mc.stop();
        }
    }
}
