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
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.AdvancementEvent.AdvancementProgressEvent;

/** Two client processes share one disposable, unpublished, single-player save. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class TrekField {
    private final String name = System.getProperty("absmod.trekField", "");
    private final boolean reopen = Boolean.getBoolean("absmod.trekReopen");
    private boolean opened, backedUp, done;
    private int settling;
    private TrekRun run;

    public TrekField() {
        check(name.matches("absmod-trek-[0-9]{13}"), "Missing test world");
        NeoForge.EVENT_BUS.addListener(this::tick);
        NeoForge.EVENT_BUS.addListener(this::hint);
        NeoForge.EVENT_BUS.addListener(this::goal);
    }

    private void goal(AdvancementProgressEvent event) {
        var id = event.getAdvancement().id();
        if (id.getNamespace().equals("absmod") && id.getPath().startsWith("progression/trek/")
                && event.getProgressType() == AdvancementProgressEvent.ProgressType.GRANT
                && event.getAdvancementProgress().isDone()) {
            System.out.println("TREK_GRANT " + id + " for=" + event.getEntity().getUUID());
        }
    }

    static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    private void hint(ClientChatReceivedEvent.System event) {
        if (event.getMessage().getContents() instanceof TranslatableContents translated
                && (translated.getKey().contains("trek") || translated.getKey().startsWith("survey.absmod.lens.")
                || translated.getKey().startsWith("waypoint.absmod."))) {
            System.out.println("TREK_HINT " + translated.getKey() + " " + event.getMessage().getString());
        }
    }

    private void tick(ClientTickEvent.Post event) {
        if (done) return;
        var client = Minecraft.getInstance();
        try {
            var folder = client.gameDirectory.toPath().toRealPath();
            var save = folder.resolve("saves").resolve(name);
            if (!opened && client.screen instanceof TitleScreen) {
                check(folder.getParent().endsWith("season21/trek")
                        && name.equals("absmod-trek-" + folder.getFileName())
                        && Files.isRegularFile(folder.resolve("profile.json")) && reopen == Files.exists(save),
                        "Expected a fresh isolated test");
                opened = true;
                client.options.tutorialStep = TutorialSteps.NONE;
                client.options.pauseOnLostFocus = false;
                client.getWindow().setWindowed(1320, 816);
                if (reopen) {
                    check(save.toRealPath().equals(save) && Files.isRegularFile(folder.resolve("first.log")),
                            "Expected an earlier first pass");
                    client.createWorldOpenFlows().openWorld(name, () -> { throw new AssertionError("Cannot reopen test"); });
                } else {
                    var rules = new GameRules();
                    rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
                    client.createWorldOpenFlows().createFreshLevel(name, new LevelSettings(name, GameType.SURVIVAL,
                            false, Difficulty.PEACEFUL, false, rules, WorldDataConfiguration.DEFAULT),
                            new WorldOptions(21204L, false, false), registry -> registry.lookupOrThrow(Registries.WORLD_PRESET)
                                    .getOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new TitleScreen());
                }
                return;
            }
            if (reopen && opened && !backedUp && client.screen instanceof BackupConfirmScreen dialog) {
                check(save.toRealPath().equals(save) && Files.isRegularFile(folder.resolve("first.log")),
                        "Backup is restricted to the isolated first run");
                String label = Component.translatable("selectWorld.backupJoinConfirmButton").getString();
                var backup = dialog.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                        .filter(b -> label.equals(b.getMessage().getString())).findFirst().orElseThrow();
                backedUp = true;
                System.out.println("TREK_BACKUP " + name);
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
            if (settling > 0) {
                if (--settling == 0) {
                    done = true;
                    System.out.println("TREK_CLOSED");
                    client.stop();
                }
                return;
            }
            var id = client.player.getUUID();
            var step = game.submit(() -> {
                var player = game.getPlayerList().getPlayer(id);
                check(player != null, "No local player");
                if (run == null) run = new TrekRun(player, reopen);
                return run.tick();
            }).join();
            if ("end".equals(step)) settling = 35;
            else if (step != null) {
                Screenshot.grab(client.gameDirectory, step + ".png", client.getMainRenderTarget(), ignored -> {});
                System.out.println("TREK_VIEW " + step);
            }
        } catch (Throwable error) {
            done = true;
            System.out.println("TREK_FAIL " + error);
            error.printStackTrace();
            client.stop();
        }
    }
}
