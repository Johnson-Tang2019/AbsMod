package test.local.absfield;

import java.nio.file.Files;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.BackupConfirmScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.client.tutorial.TutorialSteps;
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

/** One new isolated world. Travel may be abbreviated, gathering is audited in survival. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class SupplyField {
    private final String world = System.getProperty("absmod.supplyField", "");
    private final long seed = Long.getLong("absmod.supplySeed", 18744L);
    private final boolean survey = Boolean.getBoolean("absmod.surveyOnly");
    private boolean started, done, backedUp;
    private final int hunt = Integer.getInteger("absmod.huntArt", 0);
    private java.util.function.Supplier<String> run;
    private int settle;

    public SupplyField() {
        if (!world.matches("absmod-supply-[0-9]{13}")) throw new IllegalStateException("Unknown material test");
        NeoForge.EVENT_BUS.addListener(this::tick);
    }

    private void tick(ClientTickEvent.Post event) {
        if (done) return;
        Minecraft client = Minecraft.getInstance();
        try {
            if (!started && client.screen instanceof TitleScreen) {
                var save = client.gameDirectory.toPath().resolve("saves").resolve(world);
                if (hunt < 0 || hunt > 3 || hunt > 0 && survey || (hunt == 0) == Files.exists(save))
                    throw new IllegalStateException("Unexpected test, world or mode");
                started = true;
                client.options.pauseOnLostFocus = false;
                client.options.tutorialStep = TutorialSteps.NONE;
                client.getWindow().setWindowed(1320, 816);
                if (hunt > 0) {
                    client.createWorldOpenFlows().openWorld(world, () -> { throw new IllegalStateException("Cannot open copy"); });
                    return;
                }
                var rules = new GameRules();
                rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
                rules.getRule(GameRules.RULE_DO_WARDEN_SPAWNING).set(false, null);
                client.createWorldOpenFlows().createFreshLevel(world, new LevelSettings(world, GameType.SURVIVAL,
                        false, Difficulty.EASY, false, rules, WorldDataConfiguration.DEFAULT),
                        new WorldOptions(seed, true, false), registry -> registry.lookupOrThrow(Registries.WORLD_PRESET)
                                .getOrThrow(WorldPresets.NORMAL).value().createWorldDimensions(), new TitleScreen());
            }
            if (started && hunt > 0 && !backedUp && client.screen instanceof BackupConfirmScreen backup) {
                var folder = client.gameDirectory.toPath().toRealPath();
                var copy = folder.resolve("saves").resolve(world);
                if (!Files.isRegularFile(folder.resolve("origin.json")) || !copy.toRealPath().equals(copy)
                        || !folder.getFileName().toString().matches("[0-9]{13}")
                        || !folder.getParent().endsWith("forge18/hunt"))
                    throw new IllegalStateException("Expected isolated hunting world");
                String title = Component.translatable("selectWorld.backupJoinConfirmButton").getString();
                var button = backup.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                        .filter(b -> title.equals(b.getMessage().getString())).findFirst().orElseThrow();
                backedUp = true;
                System.out.println("HUNT_BACKUP " + world);
                button.onPress();
                return;
            }
            var game = client.getSingleplayerServer();
            if (!started || game == null || client.level == null || client.player == null || client.player.tickCount < 50)
                return;
            if (!world.equals(game.getWorldData().getLevelName()) || game.isPublished() || game.getPlayerCount() != 1)
                throw new IllegalStateException("Unexpected test world");
            if (run == null && client.screen != null) return;
            if (!client.isWindowActive()) client.setWindowActive(true);
            client.getToasts().clear();
            if (settle > 0) {
                if (--settle == 0) {
                    done = true;
                    System.out.println("FIELD_PASS " + (hunt > 0 ? "hunt" : survey ? "survey" : "supply") + " seed=" + seed);
                    client.stop();
                }
                return;
            }
            var id = client.player.getUUID();
            String message = game.submit(() -> {
                if (run == null) {
                    var player = game.getPlayerList().getPlayer(id);
                    if (player == null || player.serverLevel().getSeed() != seed)
                        throw new IllegalStateException("Unexpected seed or player");
                    run = hunt > 0 ? new SupplyHunt(player, hunt)::tick : new SupplyRun(player, survey)::tick;
                }
                return run.get();
            }).join();
            if ("end".equals(message)) settle = 30;
            else if (message != null) Screenshot.grab(client.gameDirectory, message + ".png", client.getMainRenderTarget(), ignored -> {});
        } catch (Throwable problem) {
            done = true;
            System.out.println("FIELD_FAIL supply " + problem);
            problem.printStackTrace();
            client.stop();
        }
    }
}
