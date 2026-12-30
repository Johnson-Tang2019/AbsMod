package test.local.absfield;

import static test.local.absfield.HartCounterTrial.*;

import com.abyssredemption.absmod.boss.MoonveilHart;
import com.abyssredemption.absmod.boss.MoonveilHart.Stance;
import java.nio.file.Files;
import java.util.function.Consumer;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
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
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Only this private client sends inputs. It never writes the target's health, pose or challenge result. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class HartCounterField {
    private enum Phase { PREPARE, AIM, SUMMON, FIGHT, REVIEW, FINISH }
    private final String name = System.getProperty("absmod.hartCounterField", "");
    private final HartCounterTrial trial = new HartCounterTrial();
    private Phase phase = Phase.PREPARE;
    private boolean started, stopped, photographed;
    private int round, age, windows, hudFrames;
    private Stance previous;
    private Vec3 center;

    public HartCounterField() {
        if (name.isBlank()) return;
        check(name.matches("absmod-hartcounter-[0-9]{13}"), "Unexpected world");
        trial.listen(NeoForge.EVENT_BUS);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::tick);
    }

    private void start(Minecraft mc) {
        var directory = mc.gameDirectory.toPath().toAbsolutePath().normalize();
        check(directory.endsWith("build/season47/hart-counter/" + name.substring(name.length() - 13))
                && Files.notExists(directory.resolve("saves").resolve(name)), "Expected a fresh field folder");
        started = true;
        mc.options.pauseOnLostFocus = false;
        mc.options.tutorialStep = net.minecraft.client.tutorial.TutorialSteps.NONE;
        mc.getWindow().setWindowed(960, 720);
        var rules = new GameRules();
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
        rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
        mc.createWorldOpenFlows().createFreshLevel(name, new LevelSettings(name, GameType.SURVIVAL, false,
                Difficulty.NORMAL, false, rules, WorldDataConfiguration.DEFAULT), new WorldOptions(7046, false, false),
                lookup -> lookup.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT)
                        .value().createWorldDimensions(), new TitleScreen());
    }

    private void tick(ClientTickEvent.Post event) {
        if (stopped) return;
        var mc = Minecraft.getInstance();
        try {
            if (!started && mc.screen instanceof TitleScreen) start(mc);
            if (!started || mc.player == null || mc.level == null || mc.getSingleplayerServer() == null
                    || mc.getOverlay() != null || round == 0 && (mc.player.tickCount < 45 || mc.screen != null)) return;
            var server = mc.getSingleplayerServer();
            check(!server.isPublished() && server.getPlayerCount() == 1 && name.equals(server.getWorldData().getLevelName())
                    && mc.screen == null && mc.getLanguageManager().getSelected().equals("zh_cn"), "Unexpected session");
            if (!mc.isWindowActive()) mc.setWindowActive(true);
            check(++age < (phase == Phase.FIGHT ? 1350 : 260), "Client timeout");
            play(mc);
        } catch (Throwable failure) {
            stopped = true;
            System.out.println("HART_FAIL round=" + round + " phase=" + phase + " age=" + age + " " + failure);
            failure.printStackTrace();
            mc.stop();
        }
    }

    private static void server(Minecraft mc, Consumer<ServerPlayer> action) {
        var server = mc.getSingleplayerServer();
        var id = mc.player.getUUID();
        server.submit(() -> action.accept(server.getPlayerList().getPlayer(id))).join();
    }

    private void next(Phase step) {
        phase = step;
        age = 0;
    }

    private static void aim(Minecraft mc, Vec3 point) {
        var delta = point.subtract(mc.player.getEyePosition());
        mc.player.setYRot((float) Math.toDegrees(Math.atan2(-delta.x, delta.z)));
        mc.player.setXRot((float) -Math.toDegrees(Math.atan2(delta.y, delta.horizontalDistance())));
    }

    private static void move(Minecraft mc, int forward, int left) {
        mc.options.keyUp.setDown(forward > 0);
        mc.options.keyDown.setDown(forward < 0);
        mc.options.keyLeft.setDown(left > 0);
        mc.options.keyRight.setDown(left < 0);
    }

    private static void select(Minecraft mc, int slot) {
        if (mc.player.getInventory().selected != slot) KeyMapping.click(mc.options.keyHotbarSlots[slot].getKey());
    }

    private void play(Minecraft mc) {
        var keys = mc.options;
        var player = mc.player;
        switch (phase) {
            case PREPARE -> {
                if (age < 8) return;
                round++;
                server(mc, p -> trial.prepare(p, round));
                select(mc, 0);
                previous = null;
                windows = 0;
                hudFrames = 0;
                photographed = false;
                next(Phase.AIM);
            }
            case AIM -> {
                if (age < 20 || !player.onGround() || !player.getOffhandItem().is(KIND.offering())) return;
                keys.keyShift.setDown(true);
                aim(mc, CENTER.add(0, -.01, 0));
                if (age < 30 || !player.isShiftKeyDown()) return;
                check(mc.hitResult instanceof BlockHitResult hit && hit.getBlockPos().equals(ALTAR)
                        && hit.getDirection() == Direction.UP && player.getMainHandItem().is(item("cherry_crystal")),
                        "Wrong ritual aim");
                keys.keyUse.setDown(true);
                KeyMapping.click(keys.keyUse.getKey());
                next(Phase.SUMMON);
            }
            case SUMMON -> {
                keys.keyUse.setDown(false);
                if (trial.entityId < 0) return;
                keys.keyShift.setDown(false);
                select(mc, 1);
                next(Phase.FIGHT);
            }
            case FIGHT -> {
                if (trial.ended) {
                    move(mc, 0, 0);
                    keys.keyAttack.setDown(false);
                    check(photographed, "Missing starfall");
                    next(Phase.REVIEW);
                } else if (trial.exiting) {
                    keys.keyAttack.setDown(false);
                    var away = player.position().subtract(CENTER).multiply(1, 0, 1);
                    aim(mc, player.getEyePosition().add(away.lengthSqr() < .01 ? new Vec3(0, 0, 1) : away));
                    move(mc, 1, 0);
                } else if (mc.level.getEntity(trial.entityId) instanceof MoonveilHart hart && hart.isAlive())
                    fight(mc, hart);
            }
            case REVIEW -> {
                if (age < 45) return;
                server(mc, trial::review);
                select(mc, 0);
                next(round == Plan.values().length ? Phase.FINISH : Phase.PREPARE);
            }
            case FINISH -> {
                if (age < 35) return;
                stopped = true;
                System.out.println("HART_PASS rounds=" + round + " owner=" + player.getUUID());
                mc.stop();
            }
        }
    }

    private void fight(Minecraft mc, MoonveilHart hart) {
        var player = mc.player;
        var plan = trial.plan;
        var stance = hart.stance();
        int elapsed = hart.stanceTicks();
        boolean star = stance == Stance.STARFALL;
        boolean rest = stance == Stance.REST && hart.previousStance() == Stance.STARFALL;
        aim(mc, hart.getBoundingBox().getCenter());
        if (star && previous != stance) {
            windows++;
            check(hart.warnings().size() == 1, "Missing client star");
            center = hart.warnings().getFirst().origin();
        }
        previous = stance;
        boolean first = windows == 1;
        if (plan == Plan.DELAYED && first && rest) {
            if (hudFrames == 0 && elapsed >= 5) {
                Screenshot.grab(mc.gameDirectory, "hart-strike.png", mc.getMainRenderTarget(), ignored -> {});
                hudFrames++;
            } else if (hudFrames == 1 && elapsed >= 17) {
                Screenshot.grab(mc.gameDirectory, "hart-secured.png", mc.getMainRenderTarget(), ignored -> {});
                hudFrames++;
            }
        }
        boolean swap = first && (plan == Plan.SWAP_WARNING && star && elapsed >= 5 && elapsed < 14
                || plan == Plan.SWAP_REST && rest && elapsed < 6);
        select(mc, swap ? 2 : 1);
        double distance = player.position().subtract(hart.position()).horizontalDistance();
        if (star) {
            // Keep the original warning center fixed while circling the stationary hart.
            boolean moving = !(first && plan == Plan.STAY) && player.position().subtract(center).horizontalDistance() < 3.1;
            move(mc, moving && distance > 2.7 ? 1 : 0, moving ? 1 : 0);
            if (!photographed && elapsed >= 27) {
                Screenshot.grab(mc.gameDirectory, "hart-" + round + ".png", mc.getMainRenderTarget(), ignored -> {});
                photographed = true;
            }
        } else {
            move(mc, distance > 2.85 ? 1 : distance < 2 ? -1 : 0,
                    stance == Stance.GATHER && elapsed < 11 ? 1 : 0);
        }
        boolean attack = age >= 10 && stance != Stance.CHARGE && stance != Stance.ASCEND;
        if (plan == Plan.TWICE && first) {
            // Leave most of the health for a second clean window with a different return time.
            attack = rest && elapsed >= 10 && elapsed <= 15;
        } else if (plan == Plan.RETRY && first) {
            // A hit during the first warning invalidates it. Leave the rest of the health for the next starfall.
            attack = star && elapsed < 11;
        } else if (star && (first || (plan == Plan.RETRY || plan == Plan.TWICE) && windows == 2)) {
            attack = first && plan == Plan.CONTINUE;
        } else if (first && rest) {
            if (plan == Plan.MISSED) attack = false;
            if (plan == Plan.SWAP_REST || plan == Plan.DELAYED) attack = elapsed >= 10;
        }
        mc.options.keyAttack.setDown(attack && !swap && player.getInventory().selected == 1
                && mc.hitResult instanceof EntityHitResult hit && hit.getEntity() == hart);
    }
}
