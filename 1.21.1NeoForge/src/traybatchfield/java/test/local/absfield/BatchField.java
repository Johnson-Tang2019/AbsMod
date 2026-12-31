package test.local.absfield;

import static org.lwjgl.glfw.GLFW.*;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Hidden single-player host. No production code is placed on the development classpath. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class BatchField {
    private final String world = System.getProperty("absmod.batchWorld", "");
    private final Set<String> pictures = new HashSet<>();
    private final BatchGarden garden = new BatchGarden();
    private boolean created, started, done;
    private int age;

    public BatchField() {
        require(world.matches("absmod-batch-[0-9]{13}"), "Bad world identifier");
        NeoForge.EVENT_BUS.addListener(this::client);
    }

    static void require(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
    }

    private void open(Minecraft mc, Path root) {
        require(root.endsWith("tray-qa/batch/records/" + world.substring(world.length()-13))
                && !Files.exists(root.resolve("saves").resolve(world))
                && mc.getLanguageManager().getSelected().equals("zh_cn"), "Expected an isolated client");
        created = true;
        mc.options.pauseOnLostFocus = false;
        mc.options.tutorialStep = net.minecraft.client.tutorial.TutorialSteps.NONE;
        mc.getWindow().setWindowed(960, 720);
        var rules = new GameRules();
        rules.getRule(GameRules.RULE_SPAWN_CHUNK_RADIUS).set(0, null);
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
        rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
        mc.createWorldOpenFlows().createFreshLevel(world, new LevelSettings(world, GameType.SURVIVAL, false,
                Difficulty.EASY, false, rules, WorldDataConfiguration.DEFAULT), new WorldOptions(50126L, false, false),
                lookup -> lookup.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT)
                        .value().createWorldDimensions(), new TitleScreen());
    }

    private void client(ClientTickEvent.Post event) {
        if (done) return;
        var mc = Minecraft.getInstance();
        try {
            long window = mc.getWindow().getWindow();
            require(glfwGetWindowAttrib(window, GLFW_VISIBLE) == GLFW_FALSE
                    && glfwGetWindowAttrib(window, GLFW_FOCUSED) == GLFW_FALSE, "Window visible or focused");
            require(++age < 7600, "Client timeout");
            if (!created && mc.screen instanceof TitleScreen) open(mc, mc.gameDirectory.toPath().toRealPath());
            var server = mc.getSingleplayerServer();
            if (!created || server == null || mc.player == null || mc.player.tickCount < 100 || mc.level == null) return;
            require(!server.isPublished() && server.getPlayerCount() == 1 && mc.player.isAlive(), "Not local survival");
            if (!mc.isWindowActive()) mc.setWindowActive(true);
            mc.getToasts().clear();
            if (!started && mc.screen == null) {
                started = true;
                var id = mc.player.getUUID();
                server.submit(() -> garden.begin(server.getPlayerList().getPlayer(id))).join();
            }
            String image = garden.image;
            if (!image.isEmpty() && pictures.add(image)) {
                Screenshot.grab(mc.gameDirectory, image + ".png", mc.getMainRenderTarget(), ignored -> {});
                System.out.println("BATCH_FRAME name=" + image);
            }
            if (garden.failure != null) throw new AssertionError("Server checks", garden.failure);
            if (garden.finished) {
                Files.writeString(mc.gameDirectory.toPath().resolve("ticks.csv"), garden.stats.toString());
                System.out.println("BATCH_PASS owner=" + mc.player.getUUID() + " images=" + pictures.size());
                done = true;
                mc.stop();
            }
        } catch (Throwable e) {
            done = true;
            System.out.println("BATCH_FAIL " + e);
            e.printStackTrace();
            mc.stop();
        }
    }
}
