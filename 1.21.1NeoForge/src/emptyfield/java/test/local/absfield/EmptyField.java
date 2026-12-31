package test.local.absfield;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.BackupConfirmScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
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
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

import java.nio.file.Files;

/** One new isolated world. Travel may be abbreviated, gathering is audited in survival. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class EmptyField {
    private final String world = System.getProperty("absmod.emptyField", "");
    private final long seed = Long.getLong("absmod.supplySeed", 18744L);
    private boolean started, done, backedUp;
    // Journey resolves registered items, so load it only after the game has started.
    private final boolean resume = !"gather".equals(System.getProperty("absmod.journey"));
    private final boolean upgrade = Boolean.getBoolean("absmod.upgrade53");
    private final String isolatedRoot =
            upgrade ? "build/season53/empty-pack" : "build/season52/empty-pack";
    private java.util.function.Supplier<String> run;
    private int settle;

    public EmptyField() {
        if (!world.matches("absmod-supply-[0-9]{13}"))
            throw new IllegalStateException("Unknown material test");
        if (upgrade && !"reload".equals(System.getProperty("absmod.journey")))
            throw new IllegalStateException("Upgrade requires a previously paid blade");
        NeoForge.EVENT_BUS.addListener(this::tick);
    }

    private static void expectEmpty(ServerPlayer player, String group, String... goals) {
        for (String name : goals) {
            var id =
                    ResourceLocation.fromNamespaceAndPath(
                            "absmod", "progression/" + group + "/" + name);
            var advancement = player.server.getAdvancements().get(id);
            if (advancement == null
                    || player.getAdvancements().getOrStartProgress(advancement).hasProgress())
                throw new IllegalStateException("Missing or credited goal " + id);
        }
    }

    private static void verifyUpgrade(ServerPlayer player) {
        expectEmpty(player, "spring_fishing", "cast", "catch", "lantern", "pair", "steam", "gift");
        expectEmpty(player, "spring_supper", "meal", "tea", "cordial", "lantern", "cat", "menu");
        System.out.println("PATH_UPDATE fishing=0/6 supper=0/6");
    }

    private void tick(ClientTickEvent.Post event) {
        if (done) return;
        Minecraft client = Minecraft.getInstance();
        try {
            if (!started && client.screen instanceof TitleScreen) {
                var root = client.gameDirectory.toPath().toRealPath();
                if (!root.getParent().endsWith(isolatedRoot)
                        || !root.getFileName().toString().matches("[0-9]{13}"))
                    throw new IllegalStateException("Expected isolated campaign directory");
                var save = root.resolve("saves").resolve(world);
                if (resume != Files.exists(save)
                        || (resume
                                && (!Files.isRegularFile(root.resolve("origin.json"))
                                        || !save.toRealPath().equals(save))))
                    throw new IllegalStateException("Unexpected test, world or mode");
                started = true;
                client.options.pauseOnLostFocus = false;
                client.options.tutorialStep = TutorialSteps.NONE;
                client.getWindow().setWindowed(1080, 720);
                if (resume) {
                    client.createWorldOpenFlows()
                            .openWorld(
                                    world,
                                    () -> {
                                        throw new IllegalStateException("Cannot open copy");
                                    });
                    return;
                }
                var rules = new GameRules();
                client.createWorldOpenFlows()
                        .createFreshLevel(
                                world,
                                new LevelSettings(
                                        world,
                                        GameType.SURVIVAL,
                                        false,
                                        Difficulty.PEACEFUL,
                                        false,
                                        rules,
                                        WorldDataConfiguration.DEFAULT),
                                new WorldOptions(seed, true, false),
                                registry ->
                                        registry.lookupOrThrow(Registries.WORLD_PRESET)
                                                .getOrThrow(WorldPresets.NORMAL)
                                                .value()
                                                .createWorldDimensions(),
                                new TitleScreen());
            }
            if (started
                    && resume
                    && !backedUp
                    && client.screen instanceof BackupConfirmScreen backup) {
                var folder = client.gameDirectory.toPath().toRealPath();
                var copy = folder.resolve("saves").resolve(world);
                if (!Files.isRegularFile(folder.resolve("origin.json"))
                        || !copy.toRealPath().equals(copy)
                        || !folder.getFileName().toString().matches("[0-9]{13}")
                        || !folder.getParent().endsWith(isolatedRoot))
                    throw new IllegalStateException("Expected isolated campaign world");
                String title =
                        Component.translatable("selectWorld.backupJoinConfirmButton").getString();
                var button =
                        backup.children().stream()
                                .filter(Button.class::isInstance)
                                .map(Button.class::cast)
                                .filter(b -> title.equals(b.getMessage().getString()))
                                .findFirst()
                                .orElseThrow();
                backedUp = true;
                System.out.println("PATH_COPY " + world);
                button.onPress();
                return;
            }
            var game = client.getSingleplayerServer();
            if (!started
                    || game == null
                    || client.level == null
                    || client.player == null
                    || client.player.tickCount < 50) return;
            if (!world.equals(game.getWorldData().getLevelName())
                    || game.isPublished()
                    || game.getPlayerCount() != 1)
                throw new IllegalStateException("Unexpected test world");
            if (run == null && client.screen != null) return;
            if (!client.isWindowActive()) client.setWindowActive(true);
            client.getToasts().clear();
            if (settle > 0) {
                if (--settle == 0) {
                    done = true;
                    System.out.println("FIELD_PASS " + Journey.part + " seed=" + seed);
                    client.stop();
                }
                return;
            }
            var id = client.player.getUUID();
            String message =
                    game.submit(
                                    () -> {
                                        if (run == null) {
                                            var player = game.getPlayerList().getPlayer(id);
                                            if (player == null
                                                    || player.serverLevel().getSeed() != seed)
                                                throw new IllegalStateException(
                                                        "Unexpected seed or player");
                                            if (upgrade) verifyUpgrade(player);
                                            run = new Journey(player)::tick;
                                        }
                                        return run.get();
                                    })
                            .join();
            Company.control(client);
            JourneyWorkshop.control(client);
            if ("end".equals(message)) settle = 30;
            else if (message != null)
                Screenshot.grab(
                        client.gameDirectory,
                        message + ".png",
                        client.getMainRenderTarget(),
                        ignored -> {});
        } catch (Throwable problem) {
            done = true;
            System.out.println("FIELD_FAIL supply " + problem);
            problem.printStackTrace();
            client.stop();
        }
    }
}
