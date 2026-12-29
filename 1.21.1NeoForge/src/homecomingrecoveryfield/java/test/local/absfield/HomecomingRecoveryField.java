package test.local.absfield;

import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.BackupConfirmScreen;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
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
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Only accepts a new, isolated profile under the recovery runner. Reopen uses a second JVM. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class HomecomingRecoveryField {
    private record Action(String name, int delay, Predicate<Minecraft> task) {}
    private final String world = System.getProperty("absmod.recoveryField", "");
    private final boolean reopen = Boolean.getBoolean("absmod.recoveryReopen");
    private final ArrayDeque<Action> steps = new ArrayDeque<>();
    private boolean launched, done, confirmed;
    private int delay, waiting;

    public HomecomingRecoveryField() {
        if (world.isBlank()) return;
        check(world.matches("absmod-recovery-[0-9]{13}"), "unexpected recovery session");
        NeoForge.EVENT_BUS.addListener(this::tick);
        new RecoveryRoute(this).schedule(reopen);
    }

    static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private void launch(Minecraft mc) throws Exception {
        var root = mc.gameDirectory.toPath().toRealPath();
        var save = root.resolve("saves").resolve(world);
        check(world.equals("absmod-recovery-" + root.getFileName()) && root.getParent().endsWith("season45/recovery")
                && Files.isRegularFile(root.resolve("profile.json")) && Files.exists(save) == reopen
                && !Files.isSymbolicLink(save) && !Files.isSymbolicLink(save.getParent()), "unexpected test folder");
        launched = true;
        mc.options.pauseOnLostFocus = false;
        mc.options.autoJump().set(false);
        mc.options.tutorialStep = TutorialSteps.NONE;
        mc.getWindow().setWindowed(960, 720);
        if (reopen) {
            check(save.toRealPath().equals(save) && Files.isRegularFile(root.resolve("initial.log")), "missing first run");
            mc.createWorldOpenFlows().openWorld(world, () -> { throw new AssertionError("lost test world"); });
            return;
        }
        var rules = new GameRules();
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        rules.getRule(GameRules.RULE_KEEPINVENTORY).set(false, null);
        rules.getRule(GameRules.RULE_DO_IMMEDIATE_RESPAWN).set(true, null);
        mc.createWorldOpenFlows().createFreshLevel(world, new LevelSettings(world, GameType.SURVIVAL, false,
                Difficulty.NORMAL, false, rules, WorldDataConfiguration.DEFAULT), new WorldOptions(7044L, false, false),
                lookup -> lookup.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.NORMAL)
                        .value().createWorldDimensions(), new TitleScreen());
    }

    static boolean query(Minecraft mc, Predicate<ServerPlayer> task) {
        var server = mc.getSingleplayerServer();
        var id = mc.player.getUUID();
        return server.submit(() -> task.test(server.getPlayerList().getPlayer(id))).join();
    }

    void until(String label, Predicate<Minecraft> task) {
        steps.addLast(new Action(label, 0, task));
    }

    void act(String label, int delay, Consumer<Minecraft> task) {
        steps.addLast(new Action(label, delay, mc -> { task.accept(mc); return true; }));
    }

    void server(String label, int delay, Consumer<ServerPlayer> task) {
        act(label, delay, mc -> query(mc, p -> { task.accept(p); return true; }));
    }

    static void release(Minecraft mc) {
        mc.options.keyAttack.setDown(false);
        mc.options.keyShift.setDown(false);
        mc.options.keyUse.setDown(false);
    }

    private void tick(ClientTickEvent.Post event) {
        if (done) return;
        var mc = Minecraft.getInstance();
        try {
            if (!launched && mc.screen instanceof TitleScreen) launch(mc);
            if (launched && reopen && !confirmed && mc.screen instanceof BackupConfirmScreen warning) {
                confirmed = true;
                var skip = Component.translatable("selectWorld.backupJoinSkipButton").getString();
                for (var child : List.copyOf(warning.children())) {
                    if (child instanceof Button button && button.getMessage().getString().equals(skip)) {
                        button.onPress();
                        return;
                    }
                }
                throw new AssertionError("unknown world warning");
            }
            var game = mc.getSingleplayerServer();
            if (!launched || game == null || mc.player == null || mc.level == null || mc.getOverlay() != null) return;
            if (reopen && mc.screen instanceof DeathScreen && mc.player.isDeadOrDying()) {
                mc.player.respawn();
                mc.setScreen(null);
                return;
            }
            if (mc.player.tickCount < 40 || mc.screen != null || mc.player.isDeadOrDying()) return;
            check(!game.isPublished() && game.getPlayerCount() == 1 && game.getWorldData().getLevelName().equals(world)
                    && game.getWorldPath(LevelResource.ROOT).toRealPath()
                    .equals(mc.gameDirectory.toPath().toRealPath().resolve("saves").resolve(world)), "unexpected level");
            if (!mc.isWindowActive()) mc.setWindowActive(true);
            mc.getToasts().clear();
            if (delay > 0) { --delay; return; }
            if (steps.isEmpty()) {
                done = true;
                release(mc);
                query(mc, p -> { p.server.saveEverything(true, true, true); return true; });
                System.out.println("RECOVERY_PASS reopen=" + reopen);
                mc.stop();
                return;
            }
            var step = steps.getFirst();
            check(++waiting < 450, "timed out at " + step.name() + " target=" + mc.hitResult);
            if (step.task().test(mc)) {
                steps.removeFirst();
                waiting = 0;
                delay = step.delay();
            }
        } catch (Throwable error) {
            done = true;
            release(mc);
            System.out.println("RECOVERY_FAIL " + (steps.isEmpty() ? "exit" : steps.getFirst().name()) + " " + error);
            error.printStackTrace();
            mc.stop();
        }
    }
}
