package test.local.absfield;

import java.nio.file.Files;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.BackupConfirmScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.InteractionHand;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Two client processes share one disposable, unpublished, single-player save. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class WaypointField {
    private final String name = System.getProperty("absmod.waypointField", "");
    private final boolean reopen = Boolean.getBoolean("absmod.waypointReturn");
    private boolean opened, backedUp, done;
    private int settling, blocked, swings;
    private WaypointRun run;

    public WaypointField() {
        check(name.matches("absmod-waypoint-[0-9]{13}"), "Missing test world");
        NeoForge.EVENT_BUS.addListener(this::tick);
        NeoForge.EVENT_BUS.addListener(this::hint);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, true, InputEvent.InteractionKeyMappingTriggered.class,
                this::observe);
    }

    private void observe(InputEvent.InteractionKeyMappingTriggered event) {
        if (!event.isUseItem() || event.getHand() != InteractionHand.MAIN_HAND || !event.isCanceled()) return;
        var player = Minecraft.getInstance().player;
        if (player == null || !(player.getMainHandItem().getItem()
                instanceof com.abyssredemption.absmod.survey.StarTideShuttleItem)) return;
        blocked++;
        if (event.shouldSwingHand()) swings++;
    }

    static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private void hint(ClientChatReceivedEvent.System event) {
        if (event.getMessage().getContents() instanceof TranslatableContents translated
                && translated.getKey().startsWith("waypoint.absmod.")) {
            System.out.println("WAYPOINT_HINT " + translated.getKey() + " " + event.getMessage().getString());
        }
    }

    private void tick(ClientTickEvent.Post event) {
        if (done) return;
        var client = Minecraft.getInstance();
        try {
            var folder = client.gameDirectory.toPath().toRealPath();
            var save = folder.resolve("saves").resolve(name);
            if (!opened && client.screen instanceof TitleScreen) {
                check(folder.getParent().endsWith("season20/waypoint")
                        && name.equals("absmod-waypoint-" + folder.getFileName())
                        && Files.isRegularFile(folder.resolve("profile.json")) && reopen == Files.exists(save),
                        "Expected a fresh isolated test");
                opened = true;
                client.options.tutorialStep = TutorialSteps.NONE;
                client.options.pauseOnLostFocus = false;
                client.getWindow().setWindowed(1320, 816);
                if (reopen) {
                    check(save.toRealPath().equals(save) && Files.isRegularFile(folder.resolve("mark.log")),
                            "Expected an earlier marking pass");
                    client.createWorldOpenFlows().openWorld(name, () -> { throw new AssertionError("Cannot reopen test"); });
                } else {
                    var rules = new GameRules();
                    rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
                    client.createWorldOpenFlows().createFreshLevel(name, new LevelSettings(name, GameType.SURVIVAL,
                            false, Difficulty.PEACEFUL, false, rules, WorldDataConfiguration.DEFAULT),
                            new WorldOptions(19570L, false, false), registry -> registry.lookupOrThrow(Registries.WORLD_PRESET)
                                    .getOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new TitleScreen());
                }
                return;
            }
            if (reopen && opened && !backedUp && client.screen instanceof BackupConfirmScreen dialog) {
                check(save.toRealPath().equals(save) && Files.isRegularFile(folder.resolve("mark.log")),
                        "Backup is restricted to the isolated marking run");
                String label = Component.translatable("selectWorld.backupJoinConfirmButton").getString();
                var backup = dialog.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                        .filter(b -> label.equals(b.getMessage().getString())).findFirst().orElseThrow();
                backedUp = true;
                System.out.println("WAYPOINT_BACKUP " + name);
                backup.onPress();
                return;
            }
            var game = client.getSingleplayerServer();
            if (!opened || game == null || client.level == null || client.player == null || client.player.tickCount < 50) return;
            check(!game.isPublished() && game.getPlayerCount() == 1 && name.equals(game.getWorldData().getLevelName())
                    && game.getWorldPath(LevelResource.ROOT).toRealPath().equals(save), "Not the designated test world");
            if (client.screen != null) return;
            if (!client.isWindowActive()) client.setWindowActive(true);
            client.getToasts().clear();
            client.gui.getChat().clearMessages(false);
            if (settling > 0) {
                if (--settling == 0) {
                    done = true;
                    System.out.println("WAYPOINT_CLOSED");
                    client.stop();
                }
                return;
            }
            var id = client.player.getUUID();
            var step = game.submit(() -> {
                var player = game.getPlayerList().getPlayer(id);
                check(player != null, "No local player");
                if (run == null) run = new WaypointRun(player, reopen);
                return run.tick();
            }).join();
            client.options.keyUse.setDown(run.held);
            if ("end".equals(step)) {
                if (reopen) {
                    check(blocked > 0 && swings == 0, "No retry blocked or unwanted hand animation");
                    System.out.println("WAYPOINT_INPUT blocked=" + blocked + " swings=" + swings);
                }
                settling = 35;
            }
            else if (step != null) {
                Screenshot.grab(client.gameDirectory, step + ".png", client.getMainRenderTarget(), ignored -> {});
                System.out.println("WAYPOINT_VIEW " + step);
            }
        } catch (Throwable error) {
            done = true;
            client.options.keyUse.setDown(false);
            System.out.println("WAYPOINT_FAIL " + error);
            error.printStackTrace();
            client.stop();
        }
    }
}
