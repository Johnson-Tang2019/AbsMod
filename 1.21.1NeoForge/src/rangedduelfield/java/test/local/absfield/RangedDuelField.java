package test.local.absfield;

import static org.lwjgl.glfw.GLFW.*;
import static test.local.absfield.DuelRound.*;

import com.abyssredemption.absmod.boss.GuardianEncounter;
import java.nio.file.Files;
import java.util.function.Consumer;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Automated survival client restricted to one newly prepared private field directory. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class RangedDuelField {
    private enum Phase { PREPARE, AIM, SUMMON, FIGHT, REVIEW, FINISH }
    private final String name = System.getProperty("absmod.rangedDuel", "");
    private final DuelRound trial = new DuelRound();
    private Phase phase = Phase.PREPARE;
    private boolean started, stopped;
    private int round, age;
    private DuelPilot pilot;

    public RangedDuelField() {
        check(name.matches("absmod-ranged-duel-[0-9]{13}"), "Unexpected world");
        trial.listen(NeoForge.EVENT_BUS);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::tick);
    }

    private void start(Minecraft mc) throws Exception {
        var directory = mc.gameDirectory.toPath().toRealPath();
        check(directory.endsWith("build/season47/ranged-duel/" + name.substring(name.length() - 13))
                && Files.notExists(directory.resolve("saves").resolve(name)), "Expected a new folder");
        started = true;
        mc.options.pauseOnLostFocus = false;
        mc.options.tutorialStep = net.minecraft.client.tutorial.TutorialSteps.NONE;
        mc.getWindow().setWindowed(960, 720);
        var rules = new GameRules();
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
        rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
        mc.createWorldOpenFlows().createFreshLevel(name, new LevelSettings(name, GameType.SURVIVAL, false,
                Difficulty.NORMAL, false, rules, WorldDataConfiguration.DEFAULT), new WorldOptions(7047, false, false),
                lookup -> lookup.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT)
                        .value().createWorldDimensions(), new TitleScreen());
    }

    private void tick(ClientTickEvent.Post event) {
        if (stopped) return;
        var mc = Minecraft.getInstance();
        try {
            if (trial.failure != null) throw trial.failure;
            long window = mc.getWindow().getWindow();
            check(glfwGetWindowAttrib(window, GLFW_VISIBLE) == GLFW_FALSE
                    && glfwGetWindowAttrib(window, GLFW_FOCUSED) == GLFW_FALSE, "Expected hidden client");
            if (!started && mc.screen instanceof TitleScreen) start(mc);
            if (!started || mc.player == null || mc.level == null || mc.getSingleplayerServer() == null
                    || mc.getOverlay() != null || round == 0 && (mc.player.tickCount < 45 || mc.screen != null)) return;
            var server = mc.getSingleplayerServer();
            check(!server.isPublished() && server.getPlayerCount() == 1 && name.equals(server.getWorldData().getLevelName())
                    && mc.screen == null && mc.getLanguageManager().getSelected().equals("zh_cn"), "Unexpected session");
            if (!mc.isWindowActive()) mc.setWindowActive(true);
            check(++age < (phase == Phase.FIGHT ? 1700 : 210), "Timeout");
            play(mc);
        } catch (Throwable problem) {
            stopped = true;
            System.out.println("DUEL_FAIL round=" + round + " phase=" + phase + " age=" + age + " " + problem);
            problem.printStackTrace();
            mc.stop();
        }
    }

    private static void server(Minecraft mc, Consumer<ServerPlayer> action) {
        var server = mc.getSingleplayerServer();
        var owner = mc.player.getUUID();
        server.submit(() -> action.accept(server.getPlayerList().getPlayer(owner))).join();
    }

    private void next(Phase step) { phase = step; age = 0; }

    static void aim(Minecraft mc, Vec3 point) {
        var delta = point.subtract(mc.player.getEyePosition());
        mc.player.setYRot((float) Math.toDegrees(Math.atan2(-delta.x, delta.z)));
        mc.player.setXRot((float) -Math.toDegrees(Math.atan2(delta.y, delta.horizontalDistance())));
    }

    private void play(Minecraft mc) {
        var keys = mc.options;
        var p = mc.player;
        switch (phase) {
            case PREPARE -> {
                if (age < 7) return;
                round++;
                server(mc, owner -> trial.prepare(owner, round));
                KeyMapping.click(keys.keyHotbarSlots[0].getKey());
                pilot = new DuelPilot(mc, trial.plan, round);
                next(Phase.AIM);
            }
            case AIM -> {
                if (age < 20 || !p.onGround() || !p.getOffhandItem().is(trial.kind.offering())) return;
                keys.keyShift.setDown(true);
                aim(mc, CENTER.add(0, -.01, 0));
                if (age < 30 || !p.isShiftKeyDown()) return;
                check(mc.hitResult instanceof BlockHitResult hit && hit.getBlockPos().equals(ALTAR)
                        && hit.getDirection() == Direction.UP && p.getMainHandItem().is(item("cherry_crystal")),
                        "Wrong ritual aim");
                keys.keyUse.setDown(true);
                KeyMapping.click(keys.keyUse.getKey());
                next(Phase.SUMMON);
            }
            case SUMMON -> {
                keys.keyUse.setDown(false);
                if (trial.entityId < 0) return;
                keys.keyShift.setDown(false);
                KeyMapping.click(keys.keyHotbarSlots[1].getKey());
                next(Phase.FIGHT);
            }
            case FIGHT -> {
                if (trial.finished) {
                    pilot.stop();
                    next(Phase.REVIEW);
                } else if (mc.level.getEntity(trial.entityId) instanceof GuardianEncounter boss && boss.isAlive()
                        && p.getInventory().selected != 0) pilot.step(boss, age);
            }
            case REVIEW -> {
                if (age == 15) mc.getToasts().clear();
                if (age == 24) pilot.photograph("-review");
                if (age < 38) return;
                server(mc, trial::review);
                KeyMapping.click(keys.keyHotbarSlots[0].getKey());
                next(round == trial.plans.length ? Phase.FINISH : Phase.PREPARE);
            }
            case FINISH -> {
                if (age < 28) return;
                stopped = true;
                System.out.println("DUEL_PASS rounds=" + round + " owner=" + p.getUUID() + " baseline=" + BASELINE);
                mc.stop();
            }
        }
    }
}
