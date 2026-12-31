package test.local.absfield;

import static org.lwjgl.glfw.GLFW.*;

import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.BackupConfirmScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Drive real workbench, placement, interaction, inventory and mining inputs in a private client. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class SpringTrayField {
    private static final String PREFIX = "message.absmod.spring_tray.";
    private final String world = System.getProperty("absmod.springTray", "");
    private final String chapter = System.getProperty("absmod.continuation", "");
    private final String mode = System.getProperty("absmod.trayMode", "");
    private final String locale = System.getProperty("absmod.testLocale", "");
    private record Task(String name, int delay, int limit, Predicate<Minecraft> ready) {}
    private final ArrayDeque<Task> route = new ArrayDeque<>();
    private final TrayShore shore = new TrayShore();
    private boolean opening, started, done, confirmed;
    private int age, photos, loadingFrames;
    private String cue = "-";

    public SpringTrayField() {
        check(world.matches("absmod-spring-tray-[0-9]{13}")
                && List.of("grow", "resume", "edges", "replant", "unload", "heart", "angling", "supper").contains(mode),
                "Unexpected test mode or world");
        NeoForge.EVENT_BUS.addListener(this::tick);
        if (mode.equals("angling") || mode.equals("supper")) {
            NeoForge.EVENT_BUS.addListener((ClientChatReceivedEvent.System event) -> {
                if (event.getMessage().getContents() instanceof TranslatableContents t && t.getKey().startsWith("angling.absmod.")) {
                    cue = t.getKey().substring("angling.absmod.".length());
                    var mc = Minecraft.getInstance();
                    String text = event.getMessage().getString();
                    System.out.println("ANGLING_TEXT key=" + cue + " overlay=" + event.isOverlay()
                            + " width=" + mc.font.width(text) + " available=" + mc.getWindow().getGuiScaledWidth()
                            + " text=" + text);
                }
            });
        }
        NeoForge.EVENT_BUS.addListener((ServerTickEvent.Post event) -> shore.monitor(event.getServer()));
        NeoForge.EVENT_BUS.addListener((ClientChatReceivedEvent.System event) -> {
            if (event.getMessage().getContents() instanceof TranslatableContents t && t.getKey().startsWith(PREFIX)) {
                String suffix = t.getKey().substring(PREFIX.length());
                System.out.println("TRAY_NOTICE key=" + suffix + " overlay=" + event.isOverlay());
                var mc = Minecraft.getInstance();
                String display = event.getMessage().getString();
                System.out.println("TRAY_TEXT key=" + suffix + " width=" + mc.font.width(display)
                        + " available=" + mc.getWindow().getGuiScaledWidth() + " translated="
                        + (!display.isBlank() && !display.contains(PREFIX)) + " value=" + display);
                if (event.isOverlay()) cue = suffix;
            }
        });
    }

    static void check(boolean passed, String why) {
        if (!passed) throw new AssertionError(why);
    }

    private void open(Minecraft mc) throws Exception {
        var root = mc.gameDirectory.toPath().toRealPath();
        var save = root.resolve("saves").resolve(world);
        String parent = mode.equals("supper") ? "build/season53/supper/"
                : mode.equals("angling") ? "build/season52/angling/" : Boolean.getBoolean("absfield.resumeBill")
                ? "build/season51/review-transfer/" : "build/season50/spring-tray/";
        String stamp = mode.equals("supper") ? System.getProperty("absfield.session", "") : world.substring(world.length() - 13);
        check(stamp.matches("[0-9]{13}") && root.endsWith(parent + stamp)
                && locale.equals(mc.getLanguageManager().getSelected()), "Unexpected launcher");
        opening = true;
        mc.options.pauseOnLostFocus = false;
        mc.options.tutorialStep = net.minecraft.client.tutorial.TutorialSteps.NONE;
        mc.getWindow().setWindowed(960, 720);
        if (resume()) {
            check(save.toRealPath().equals(save) && Files.isRegularFile(save.resolve("level.dat"))
                    && Files.isRegularFile(root.resolve("source.json")), "Need sealed tray world");
            mc.createWorldOpenFlows().openWorld(world, () -> { throw new AssertionError("Cannot open copy"); });
        } else {
            check(!Files.exists(save), "Fresh world required");
            var rules = new GameRules();
            if (mode.equals("unload")) rules.getRule(GameRules.RULE_SPAWN_CHUNK_RADIUS).set(0, null);
            rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
            rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
            rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
            mc.createWorldOpenFlows().createFreshLevel(world, new LevelSettings(world, GameType.SURVIVAL, false,
                    Difficulty.EASY, false, rules, WorldDataConfiguration.DEFAULT), new WorldOptions(50126L, false, false),
                    lookup -> lookup.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT)
                            .value().createWorldDimensions(), new TitleScreen());
        }
    }

    private boolean resume() {
        return mode.equals("resume") || mode.equals("supper") && !chapter.equals("first");
    }

    static <T> T server(Minecraft mc, Function<ServerPlayer,T> action) {
        var game = mc.getSingleplayerServer();
        var id = mc.player.getUUID();
        return game.submit(() -> action.apply(game.getPlayerList().getPlayer(id))).join();
    }

    void step(String label, int delay, Consumer<Minecraft> action) {
        route.add(new Task(label, delay, delay + 60, mc -> { action.accept(mc); return true; }));
    }

    void inspect(String label, int delay, Consumer<ServerPlayer> action) {
        step(label, delay, mc -> server(mc, p -> { action.accept(p); return true; }));
    }

    void until(String label, int limit, Predicate<Minecraft> task) {
        route.add(new Task(label, 1, limit, task));
    }

    void capture(String name) {
        step(name, 5, mc -> {
            if (mode.equals("heart")) TrayRendererProbe.capture(name);
            Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), ignored -> {});
            System.out.println("TRAY_FRAME name=" + name);
            photos++;
        });
    }

    void select(int slot) {
        step("select " + slot, 2, mc -> {
            if (mc.player.getInventory().selected != slot) KeyMapping.click(mc.options.keyHotbarSlots[slot].getKey());
            cue = "-";
        });
        until("held " + slot, 60, mc -> mc.player.getInventory().selected == slot
                && server(mc, p -> p.getInventory().selected == slot));
    }

    void verifyCue(String key) {
        step("check hint " + key, 5, mc -> check(cue.equals(key), "Expected " + key + ", received " + cue));
    }

    private void tick(ClientTickEvent.Post event) {
        if (done) return;
        var mc = Minecraft.getInstance();
        try {
            long window = mc.getWindow().getWindow();
            check(glfwGetWindowAttrib(window, GLFW_VISIBLE) == GLFW_FALSE
                    && glfwGetWindowAttrib(window, GLFW_FOCUSED) == GLFW_FALSE, "Expected an invisible client");
            if (!opening && mc.screen instanceof TitleScreen) open(mc);
            if (opening && !started) {
                check(++loadingFrames < 2600, "World loading timed out at " + mc.screen);
                if (!confirmed && resume() && mc.screen instanceof BackupConfirmScreen prompt) {
                    confirmed = true;
                    String label = Component.translatable("selectWorld.backupJoinConfirmButton").getString();
                    prompt.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                            .filter(button -> label.equals(button.getMessage().getString())).findFirst().orElseThrow().onPress();
                    System.out.println("TRAY_OPEN sealed=true");
                    return;
                }
            }
            var game = mc.getSingleplayerServer();
            if (!opening || game == null || mc.level == null || mc.player == null || mc.player.tickCount < 75) return;
            check(!game.isPublished() && game.getPlayerCount() == 1 && mc.player.isAlive(), "Expected local survival");
            if (!mc.isWindowActive()) mc.setWindowActive(true);
            mc.getToasts().clear();
            if (!started) {
                if (mc.screen != null) return;
                started = true;
                if (!chapter.isEmpty() && mode.equals("resume")) new SecondStage(this).schedule(chapter);
                else if (mode.equals("heart")) new ClusterRoute(this, shore).schedule();
                else if (mode.equals("angling")) new AnglingField(this).schedule();
                // Keep the earlier spring and fishing fixtures runnable against their archived JARs.
                else if (mode.equals("supper")) Class.forName("test.local.absfield.SupperField")
                        .getDeclaredMethod("schedule", SpringTrayField.class, String.class).invoke(null, this, chapter);
                else new TrayRoute(this, shore).schedule(mode);
                step("end", 35, current -> {
                    check(mc.screen == null && !current.options.keyUse.isDown() && !current.options.keyAttack.isDown(),
                            "Input still active");
                    done = true;
                    System.out.println("TRAY_PASS mode=" + mode + " owner=" + current.player.getUUID()
                            + " locale=" + locale + " frames=" + photos);
                    current.stop();
                });
            }
            var task = route.getFirst();
            check(++age <= task.limit(), "Timeout " + mc.screen + " expected " + task.name());
            if (age >= task.delay() && task.ready().test(mc)) {
                age = 0;
                route.remove();
            }
        } catch (Throwable error) {
            done = true;
            mc.options.keyUse.setDown(false);
            mc.options.keyAttack.setDown(false);
            mc.options.keyShift.setDown(false);
            mc.options.keyUp.setDown(false);
            mc.options.keyDown.setDown(false);
            System.out.println("TRAY_FAIL age=" + age + " task=" + (route.isEmpty() ? "init" : route.getFirst().name())
                    + " " + error);
            error.printStackTrace();
            mc.stop();
        }
    }
}
