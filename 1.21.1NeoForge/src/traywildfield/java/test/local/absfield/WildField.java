package test.local.absfield;

import static org.lwjgl.glfw.GLFW.*;

import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Predicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.Registries;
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
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Drive real workbench, placement, interaction, inventory and mining inputs in a private client. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class WildField {
    private static final String PREFIX = "message.absmod.spring_tray.";
    static final boolean SOUNDING = Boolean.getBoolean("absfield.sounding");
    private final String world = System.getProperty("absmod.wildWorld", "");

    private final String locale = System.getProperty("absmod.testLocale", "");
    private record Task(String name, int delay, int limit, Predicate<Minecraft> ready) {}
    private final ArrayDeque<Task> route = new ArrayDeque<>();

    private boolean opening, started, done;
    private int age, photos, loadingFrames;
    private long renderFrames, sampleStart, sampleFrames;
    String cue = "-";

    public WildField() {
        check(world.matches("absmod-wild-[0-9]{13}"), "Unexpected world");
        NeoForge.EVENT_BUS.addListener(this::tick);
        if (SOUNDING) NeoForge.EVENT_BUS.addListener((RenderFrameEvent.Post event) -> renderFrames++);

        NeoForge.EVENT_BUS.addListener((ClientChatReceivedEvent.System event) -> {
            if (!(event.getMessage().getContents() instanceof TranslatableContents t)) return;
            boolean sounding = SOUNDING && t.getKey().startsWith("sounding.absmod.");
            if (sounding || t.getKey().startsWith(PREFIX)) {
                String suffix = t.getKey().substring(sounding ? "sounding.absmod.".length() : PREFIX.length());
                System.out.println("WILD_NOTICE key=" + suffix + " overlay=" + event.isOverlay());
                var mc = Minecraft.getInstance();
                String display = event.getMessage().getString();
                System.out.println("WILD_TEXT key=" + suffix + " width=" + mc.font.width(display)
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
        String path = SOUNDING ? "season51/sounding/" : "tray-qa/natural/records/";
        check(root.endsWith(path + world.substring(world.length() - 13))
                && locale.equals(mc.getLanguageManager().getSelected()), "Unexpected launcher");
        opening = true;
        mc.options.pauseOnLostFocus = false;
        mc.options.tutorialStep = net.minecraft.client.tutorial.TutorialSteps.NONE;
        mc.getWindow().setWindowed(960, 720);
        check(!Files.exists(save), "Fresh world required");
        mc.createWorldOpenFlows().createFreshLevel(world, new LevelSettings(world, GameType.SURVIVAL, false,
                Difficulty.PEACEFUL, false, new GameRules(), WorldDataConfiguration.DEFAULT),
                new WorldOptions(18744L, true, false), lookup -> lookup.lookupOrThrow(Registries.WORLD_PRESET)
                        .getOrThrow(WorldPresets.NORMAL).value().createWorldDimensions(), new TitleScreen());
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
        step(name, SOUNDING && name.startsWith("b") ? 8 : 5, mc -> {
            if (SOUNDING) {
                TrayRendererProbe.capture("SOUND_RENDER", name);
                if (name.endsWith("-center") || name.endsWith("-pip")) {
                    var eye = mc.gameRenderer.getMainCamera().getPosition();
                    System.out.println("SOUND_CAMERA name=" + name + " x=" + eye.x + " y=" + eye.y + " z=" + eye.z);
                }
                if (name.equals("08-seed") || name.equals("b00-center")) {
                    sampleStart = System.nanoTime();
                    sampleFrames = renderFrames;
                } else if (name.equals("10-ripe") || name.equals("b32-bare")) {
                    System.out.println("SOUND_FPS end=" + name + " frames=" + (renderFrames - sampleFrames)
                            + " nanos=" + (System.nanoTime() - sampleStart)
                            + " limit=" + mc.options.framerateLimit().get());
                }
            }
            Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), ignored -> {});
            System.out.println("WILD_FRAME name=" + name);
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
            }
            var game = mc.getSingleplayerServer();
            if (!opening || game == null || mc.level == null || mc.player == null || mc.player.tickCount < 75) return;
            check(!game.isPublished() && game.getPlayerCount() == 1 && mc.player.isAlive(), "Expected local survival");
            if (!mc.isWindowActive()) mc.setWindowActive(true);
            mc.getToasts().clear();
            if (!started) {
                if (mc.screen != null) return;
                started = true;
                GeodeSurvey.observe();
                new WildRoute(this, mc.gameDirectory.toPath()).schedule();
                step("end", 35, current -> {
                    check(mc.screen == null && !current.options.keyUse.isDown() && !current.options.keyAttack.isDown(),
                            "Input still active");
                    done = true;
                    System.out.println("WILD_PASS owner=" + current.player.getUUID()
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
            System.out.println("WILD_FAIL age=" + age + " task=" + (route.isEmpty() ? "init" : route.getFirst().name())
                    + " " + error);
            error.printStackTrace();
            mc.stop();
        }
    }
}
