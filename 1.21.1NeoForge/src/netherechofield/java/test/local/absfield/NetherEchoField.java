package test.local.absfield;

import static test.local.absfield.EchoTrial.*;

import com.abyssredemption.absmod.boss.GuardianEncounter;
import com.abyssredemption.absmod.boss.MoonveilHart.Stance;
import com.tacz.guns.api.client.gameplay.IClientPlayerGunOperator;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.item.IGun;
import static org.lwjgl.glfw.GLFW.*;

import java.nio.file.Files;
import java.util.function.Consumer;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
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
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Drives only the disposable integrated client. Movement, aim and inputs stay on the client during combat. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class NetherEchoField {
    private enum Phase { PREPARE, AIM, SUMMON, FIGHT, REVIEW, RETURN, FINISH }
    private final String name = System.getProperty("absmod.netherEchoField", "");
    private final EchoTrial trial = new EchoTrial();
    private Phase phase = Phase.PREPARE;
    private boolean started, stopped, photo, portrait, confirmed;
    private int round, age, reload, cast;
    private long draw;

    public NetherEchoField() {
        if (name.isBlank()) return;
        check(name.matches("absmod-nether-echo-[0-9]{13}"), "Unexpected game");
        trial.listen(NeoForge.EVENT_BUS);
        NeoForge.EVENT_BUS.addListener((ClientChatReceivedEvent.System event) -> {
            if (event.getMessage().getContents() instanceof TranslatableContents key
                    && key.getKey().startsWith("nether_echo.absmod."))
                System.out.println("ECHO_CHAT round=" + round + " key=" + key.getKey()
                        + " overlay=" + event.isOverlay() + " text=" + event.getMessage().getString());
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::tick);
    }

    private void start(Minecraft mc) throws java.io.IOException {
        var directory = mc.gameDirectory.toPath().toRealPath();
        check(directory.endsWith("build/season49/nether-echo/" + name.substring(name.length() - 13))
                && (REPLAY || Files.notExists(directory.resolve("saves").resolve(name))), "Expected a fresh field folder");
        started = true;
        mc.options.pauseOnLostFocus = false;
        mc.options.fov().set(85);
        mc.options.tutorialStep = net.minecraft.client.tutorial.TutorialSteps.NONE;
        mc.getWindow().setWindowed(960, 720);
        if (REPLAY) {
            EchoReplay.open(mc, directory, name);
            return;
        }
        var rules = new GameRules();
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
        rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
        mc.createWorldOpenFlows().createFreshLevel(name, new LevelSettings(name, GameType.SURVIVAL, false,
                Difficulty.NORMAL, false, rules, WorldDataConfiguration.DEFAULT), new WorldOptions(7049, false, false),
                lookup -> lookup.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT)
                        .value().createWorldDimensions(), new TitleScreen());
    }

    private void tick(ClientTickEvent.Post event) {
        if (stopped) return;
        var mc = Minecraft.getInstance();
        try {
            long window = mc.getWindow().getWindow();
            check(glfwGetWindowAttrib(window, GLFW_VISIBLE) == GLFW_FALSE
                    && glfwGetWindowAttrib(window, GLFW_FOCUSED) == GLFW_FALSE, "Expected a hidden unfocused window");
            if (!started && mc.screen instanceof TitleScreen) start(mc);
            if (started && REPLAY && !confirmed && EchoReplay.confirm(mc)) {
                confirmed = true;
                return;
            }
            if (!started || mc.player == null || mc.level == null || mc.getSingleplayerServer() == null
                    || mc.getOverlay() != null || round == 0 && (mc.player.tickCount < 45 || mc.screen != null)) return;
            if ((phase == Phase.AIM || phase == Phase.FINISH) && mc.screen != null) return;
            var server = mc.getSingleplayerServer();
            check(!server.isPublished() && server.getPlayerCount() == 1
                    && (REPLAY ? EchoReplay.SOURCE : name).equals(server.getWorldData().getLevelName())
                    && mc.screen == null && mc.getLanguageManager().getSelected().equals("zh_cn"), "Unexpected game state");
            if (!mc.isWindowActive()) mc.setWindowActive(true);
            check(++age < (phase == Phase.FIGHT ? 5900 : 600), "Timeout");
            play(mc);
        } catch (Throwable failure) {
            stopped = true;
            System.out.println("ECHO_FAIL round=" + round + " phase=" + phase + " age=" + age + " " + failure);
            failure.printStackTrace();
            mc.stop();
        }
    }

    private static void server(Minecraft mc, Consumer<ServerPlayer> action) {
        var server = mc.getSingleplayerServer();
        var player = mc.player.getUUID();
        server.submit(() -> action.accept(server.getPlayerList().getPlayer(player))).join();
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

    private void play(Minecraft mc) {
        var keys = mc.options;
        var player = mc.player;
        switch (phase) {
            case PREPARE -> {
                if (age < 7) return;
                round++;
                server(mc, p -> trial.prepare(p, round));
                KeyMapping.click(keys.keyHotbarSlots[0].getKey());
                reload = cast = 0;
                draw = 0;
                photo = portrait = false;
                next(Phase.AIM);
            }
            case AIM -> {
                if (age < 20 || mc.level.dimension() != Level.NETHER || !player.onGround()
                        || !player.getOffhandItem().is(trial.kind.offering())) return;
                if (player.getInventory().selected != 0) {
                    KeyMapping.click(keys.keyHotbarSlots[0].getKey());
                    return;
                }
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
                KeyMapping.click(keys.keyHotbarSlots[round].getKey());
                next(Phase.FIGHT);
            }
            case FIGHT -> {
                if (trial.won) {
                    keys.keyUp.setDown(false);
                    keys.keyDown.setDown(false);
                    keys.keyLeft.setDown(false);
                    keys.keyRight.setDown(false);
                    keys.keyUse.setDown(false);
                    keys.keyAttack.setDown(false);
                    check(photo && portrait, "Missing portrait or second phase");
                    next(Phase.REVIEW);
                } else if (mc.level.getEntity(trial.entityId) instanceof GuardianEncounter boss && boss.isAlive()
                        && player.getInventory().selected == round) fight(mc, boss);
            }
            case REVIEW -> {
                if (age == 12) capture(mc, "win");
                if (age < 45) return;
                server(mc, trial::review);
                KeyMapping.click(keys.keyHotbarSlots[0].getKey());
                next(round == ROUNDS ? Phase.RETURN : Phase.PREPARE);
            }
            case RETURN -> {
                if (age < 8 || player.getInventory().selected != 0) return;
                server(mc, EchoSeals::bringHome);
                next(Phase.FINISH);
            }
            case FINISH -> {
                if (age < 60 || mc.level.dimension() != Level.OVERWORLD || !player.onGround()) return;
                if (REPLAY) {
                    if (player.getInventory().selected != 5) {
                        KeyMapping.click(keys.keyHotbarSlots[5].getKey());
                        return;
                    }
                    // Allow the vanilla hotbar selection packet to reach the server after the dimension change.
                    var server = mc.getSingleplayerServer();
                    var owner = player.getUUID();
                    if (!server.submit(() -> server.getPlayerList().getPlayer(owner).getInventory().selected == 5)
                            .join()) return;
                }
                server(mc, EchoSeals::seal);
                capture(mc, "home");
                stopped = true;
                System.out.println("ECHO_PASS rounds=" + round + " owner=" + player.getUUID());
                mc.stop();
            }
        }
    }

    private void capture(Minecraft mc, String phase) {
        Screenshot.grab(mc.gameDirectory, "echo-" + round + "-" + phase + ".png", mc.getMainRenderTarget(), ignored -> {});
    }

    // Use only the synchronized warning shapes. Look far enough ahead to sidestep the scorpion's circle.
    private void walk(Minecraft mc, GuardianEncounter boss) {
        var feet = mc.player.position();
        var forward = boss.position().subtract(feet).multiply(1, 0, 1).normalize();
        var left = new Vec3(forward.z, 0, -forward.x);
        double spacing = trial.role == Role.BLADE ? 2.65 : 6.75;
        double best = Double.NEGATIVE_INFINITY;
        int move = 0, strafe = 0;
        for (int a = -1; a <= 1; a++) for (int b = -1; b <= 1; b++) {
            var step = forward.scale(a).add(left.scale(b)).normalize();
            var next = feet.add(step.scale(boss.warnings().isEmpty() ? .8 : 3.5));
            double score = -Math.abs(next.subtract(boss.position()).horizontalDistance() - spacing)
                    - Math.max(0, next.subtract(CENTER).horizontalDistance() - 12) * 4;
            for (var warning : boss.warnings()) {
                if (warning.contains(next)) score -= 30;
                if (warning.contains(next.add(step.scale(-.5)))) score -= 5;
                if (warning.contains(feet.add(step.scale(1.6)))) score -= 1.5;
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

    private void fight(Minecraft mc, GuardianEncounter boss) {
        var player = mc.player;
        var held = player.getMainHandItem();
        double distance = player.distanceTo(boss);
        var target = boss.getBoundingBox().getCenter();
        if (trial.role == Role.BOW) target = target.add(0, .0025 * distance * distance + .08, 0);
        aim(mc, target);
        walk(mc, boss);
        if (!portrait && age >= 8) {
            capture(mc, "spawn");
            portrait = true;
        }
        if (!photo && boss.stance() == Stance.ASCEND && boss.stanceTicks() >= 5) {
            capture(mc, "awaken");
            photo = true;
        }
        boolean ready = age >= 10 && boss.stance() != Stance.CHARGE && boss.stance() != Stance.ASCEND
                && player.hasLineOfSight(boss) && distance <= 16;
        switch (trial.role) {
            case BLADE -> mc.options.keyAttack.setDown(ready
                    && mc.hitResult instanceof EntityHitResult hit && hit.getEntity() == boss);
            case STAFF -> {
                if (ready && age - cast >= 4 && !player.getCooldowns().isOnCooldown(held.getItem())) {
                    mc.gameMode.useItem(player, InteractionHand.MAIN_HAND);
                    cast = age;
                }
            }
            case BOW -> {
                if (!player.isUsingItem()) {
                    if (!ready) return;
                    mc.options.keyUse.setDown(true);
                    check(mc.gameMode.useItem(player, InteractionHand.MAIN_HAND).consumesAction(), "Draw rejected");
                    draw = System.nanoTime();
                } else if (ready && player.getTicksUsingItem() >= 22 && System.nanoTime() - draw >= 1_070_000_000L) {
                    mc.options.keyUse.setDown(false);
                    mc.gameMode.releaseUsingItem(player);
                }
            }
            case GUN -> {
                var gun = IGun.getIGunOrNull(held);
                var shooter = IClientPlayerGunOperator.fromLocalPlayer(player);
                var synced = IGunOperator.fromLivingEntity(player);
                int remaining = gun.getCurrentAmmoCount(held);
                if (remaining > 0) {
                    if (ready) shooter.shoot();
                } else if (age - reload >= 3 && shooter.getClientShootCoolDown() <= 0 && synced.getSynShootCoolDown() <= 0
                        && !shooter.getDataHolder().clientStateLock && !shooter.getDataHolder().clientReloadStarting
                        && !synced.getSynReloadState().getStateType().isReloading()) {
                    shooter.reload();
                    reload = age;
                }
            }
        }
    }
}
