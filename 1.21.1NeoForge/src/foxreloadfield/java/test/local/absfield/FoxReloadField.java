package test.local.absfield;

import static test.local.absfield.FoxReloadTrial.*;

import com.abyssredemption.absmod.boss.BlossomGuardian;
import com.tacz.guns.api.client.gameplay.IClientPlayerGunOperator;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.entity.ShootResult;
import com.tacz.guns.api.item.IGun;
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
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Only this private client sends inputs. It never writes the target's health, pose or challenge result. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class FoxReloadField {
    private enum Phase { PREPARE, AIM, SUMMON, FIGHT, REVIEW, FINISH }
    private final String name = System.getProperty("absmod.foxReloadField", "");
    private final FoxReloadTrial trial = new FoxReloadTrial();
    private Phase phase = Phase.PREPARE;
    private boolean started, stopped, photographed;
    private int round, age, resumed, request, reload, aimTicks, hudFrames;
    private boolean earlyShot, draining;

    public FoxReloadField() {
        if (name.isBlank()) return;
        check(name.matches("absmod-foxreload-[0-9]{13}"), "Unexpected world");
        trial.listen(NeoForge.EVENT_BUS);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::tick);
    }

    private void start(Minecraft mc) {
        var directory = mc.gameDirectory.toPath().toAbsolutePath().normalize();
        check(directory.endsWith("build/season47/fox-reload/" + name.substring(name.length() - 13))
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
            check(++age < (phase == Phase.FIGHT ? 1800 : 260), "Client timeout");
            play(mc);
        } catch (Throwable failure) {
            stopped = true;
            System.out.println("FOX_FAIL round=" + round + " phase=" + phase + " age=" + age + " " + failure);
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
                resumed = request = -1;
                hudFrames = 0;
                reload = aimTicks = 0;
                earlyShot = draining = photographed = false;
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
                    check(photographed, "Missing awakening");
                    next(Phase.REVIEW);
                } else if (trial.exiting) {
                    keys.keyAttack.setDown(false);
                    var away = player.position().subtract(CENTER).multiply(1, 0, 1);
                    aim(mc, player.getEyePosition().add(away.lengthSqr() < .01 ? new Vec3(0, 0, 1) : away));
                    move(mc, 1, 0);
                } else if (mc.level.getEntity(trial.entityId) instanceof BlossomGuardian fox && fox.isAlive())
                    fight(mc, fox);
            }
            case REVIEW -> {
                if (age < 45) return;
                server(mc, trial::review);
                select(mc, 0);
                next(round == PLANS.length ? Phase.FINISH : Phase.PREPARE);
            }
            case FINISH -> {
                if (age < 35) return;
                stopped = true;
                System.out.println("FOX_PASS rounds=" + round + " owner=" + player.getUUID());
                mc.stop();
            }
        }
    }

    private static void walk(Minecraft mc, BlossomGuardian boss) {
        var feet = mc.player.position();
        var forward = boss.position().subtract(feet).multiply(1, 0, 1).normalize();
        var left = new Vec3(forward.z, 0, -forward.x);
        double best = Double.NEGATIVE_INFINITY;
        int move = 0, strafe = 0;
        for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) {
            var step = forward.scale(a).add(left.scale(b)).normalize();
            var next = feet.add(step.scale(boss.warnings().isEmpty() ? .9 : 2));
            double score = -Math.abs(next.subtract(boss.position()).horizontalDistance() - 2.5)
                    - Math.max(0, next.subtract(CENTER).horizontalDistance() - 12) * 4;
            for (var warning : boss.warnings()) {
                if (warning.contains(next)) score -= 30;
                if (warning.contains(next.add(step.scale(-.5)))) score -= 5;
            }
            if (score > best) {
                best = score;
                move = a;
                strafe = b;
            }
        }
        mc.options.keyUp.setDown(move > 0);
        mc.options.keyDown.setDown(move < 0);
        mc.options.keyLeft.setDown(strafe > 0);
        mc.options.keyRight.setDown(strafe < 0);
    }

    private void fight(Minecraft mc, BlossomGuardian fox) {
        var player = mc.player;
        var plan = trial.plan;
        boolean awake = fox.stance() == Stance.ASCEND;
        if (fox.awakened() && !awake && resumed < 0) resumed = age;
        int after = resumed < 0 ? -1 : age - resumed;
        aim(mc, fox.getBoundingBox().getCenter());
        walk(mc, fox);
        if (!photographed && awake && fox.stanceTicks() >= 8) {
            Screenshot.grab(mc.gameDirectory, "fox-" + round + ".png", mc.getMainRenderTarget(), ignored -> {});
            photographed = true;
        }
        if (plan == Plan.DELAYED) {
            if (hudFrames == 0 && awake && fox.stanceTicks() >= 31) {
                Screenshot.grab(mc.gameDirectory, "fox-wait.png", mc.getMainRenderTarget(), ignored -> {});
                hudFrames++;
            } else if (hudFrames == 1 && after >= 8) {
                Screenshot.grab(mc.gameDirectory, "fox-fire.png", mc.getMainRenderTarget(), ignored -> {});
                hudFrames++;
            } else if (hudFrames == 2 && after >= (BOUNDARIES ? 47 : 33)) {
                Screenshot.grab(mc.gameDirectory, "fox-secured.png", mc.getMainRenderTarget(), ignored -> {});
                hudFrames++;
            }
        }
        boolean swap = plan == Plan.INTERRUPT && request >= 0 && age - request >= 5 && age - request < 15
                || plan == Plan.SWAP_BACK && after >= 0 && after < 9;
        select(mc, swap ? 2 : 1);
        if (swap || player.getInventory().selected != 1 || age < 10) return;
        var gun = IGun.getIGunOrNull(player.getMainHandItem());
        int remaining = gun.getCurrentAmmoCount(player.getMainHandItem());
        var shooter = IClientPlayerGunOperator.fromLocalPlayer(player);
        var synced = IGunOperator.fromLivingEntity(player);
        boolean unlocked = shooter.getClientShootCoolDown() <= 0 && synced.getSynShootCoolDown() <= 0
                && !shooter.getDataHolder().clientStateLock && !shooter.getDataHolder().clientReloadStarting
                && !synced.getSynReloadState().getStateType().isReloading();
        boolean tactical = request < 0 && remaining > 0 && switch (plan) {
            case EMPTY, SKIP -> false;
            case LATE_START -> after >= 0;
            // TaCZ feeds the magazine before the official finish event. Straddle the transition.
            case LATE_FINISH -> awake && fox.stanceTicks() >= 15;
            default -> awake;
        };
        if (remaining == 0 || tactical) {
            if (unlocked && age - reload >= 3) {
                if (tactical) {
                    request = age;
                    System.out.println("FOX_REQUEST round=" + round + " stance=" + fox.stance()
                            + " magazine=" + remaining + " elapsed=" + fox.stanceTicks());
                }
                shooter.reload();
                reload = age;
            }
            return;
        }
        if (awake) {
            if (plan == Plan.EARLY && !earlyShot && fox.stanceTicks() >= (BOUNDARIES ? 33 : 29) && unlocked)
                earlyShot = shooter.shoot() == ShootResult.SUCCESS;
            return;
        }
        if (after >= 0) {
            int wait = switch (plan) {
                case EARLY -> 46;
                case EXPIRED -> BOUNDARIES ? 39 : 46;
                case DELAYED -> BOUNDARIES ? 38 : 24;
                case SWAP_BACK -> 24;
                default -> 0;
            };
            if (after < wait || request >= 0 && (age - request < 3 || !unlocked)) return;
        }
        if (fox.stance() == Stance.CHARGE || !player.hasLineOfSight(fox) || player.distanceTo(fox) > 16) return;
        if (plan == Plan.EMPTY && !fox.awakened() && fox.getHealth() <= 119) {
            // Use real shots aimed skyward to leave one live round for each attempt to cross half health.
            if (remaining > 1) {
                player.setXRot(-75);
                if (!draining) {
                    aimTicks = 0;
                    draining = true;
                }
            } else if (draining) {
                aimTicks = 0;
                draining = false;
            }
            if (++aimTicks < 4) return;
        }
        shooter.shoot();
    }
}
