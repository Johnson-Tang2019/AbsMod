package test.local.absfield;

import static test.local.absfield.MidranksTrial.*;

import com.abyssredemption.absmod.boss.GuardianEncounter;
import com.abyssredemption.absmod.boss.MoonveilHart.Stance;
import com.tacz.guns.api.client.gameplay.IClientPlayerGunOperator;
import com.tacz.guns.api.entity.IGunOperator;
import com.tacz.guns.api.item.IGun;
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
import net.minecraft.world.InteractionHand;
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

/** Drives only the disposable integrated client. Movement, aim and inputs stay on the client during combat. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class MidranksField {
    private enum Phase { PREPARE, AIM, SUMMON, FIGHT, REVIEW, FINISH }
    private final String name = System.getProperty("absmod.midranksField", "");
    private final MidranksTrial trial = new MidranksTrial();
    private Phase phase = Phase.PREPARE;
    private boolean started, stopped, photo, requested;
    private int round, age, reload, cast;
    private long draw;

    public MidranksField() {
        if (name.isBlank()) return;
        check(name.matches("absmod-midranks-[0-9]{13}"), "Unexpected game");
        trial.listen(NeoForge.EVENT_BUS);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::tick);
    }

    private void start(Minecraft mc) {
        var directory = mc.gameDirectory.toPath().toAbsolutePath().normalize();
        check(directory.endsWith("build/season46/midranks/" + name.substring(name.length() - 13))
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
                    && mc.screen == null && mc.getLanguageManager().getSelected().equals("zh_cn"), "Unexpected game state");
            if (!mc.isWindowActive()) mc.setWindowActive(true);
            check(++age < (phase == Phase.FIGHT ? 1800 : 240), "Timeout");
            play(mc);
        } catch (Throwable failure) {
            stopped = true;
            System.out.println("MID_FAIL round=" + round + " phase=" + phase + " age=" + age + " " + failure);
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
                photo = requested = false;
                next(Phase.AIM);
            }
            case AIM -> {
                if (age < 20 || !player.onGround() || !player.getOffhandItem().is(trial.kind.offering())) return;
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
                    check(photo, "Missing second phase");
                    next(Phase.REVIEW);
                } else if (mc.level.getEntity(trial.entityId) instanceof GuardianEncounter boss && boss.isAlive()
                        && player.getInventory().selected == round) fight(mc, boss);
            }
            case REVIEW -> {
                if (age < 38) return;
                server(mc, trial::review);
                KeyMapping.click(keys.keyHotbarSlots[0].getKey());
                next(round == ROUNDS ? Phase.FINISH : Phase.PREPARE);
            }
            case FINISH -> {
                if (age < 30) return;
                stopped = true;
                System.out.println("MID_PASS rounds=" + round + " owner=" + player.getUUID());
                mc.stop();
            }
        }
    }

    // All four roles use the same close-range policy, including backing away from the visible warning shapes.
    private static void walk(Minecraft mc, GuardianEncounter boss) {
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

    private void fight(Minecraft mc, GuardianEncounter boss) {
        var player = mc.player;
        var held = player.getMainHandItem();
        double distance = player.distanceTo(boss);
        var target = boss.getBoundingBox().getCenter();
        if (trial.role == Role.BOW) target = target.add(0, .0025 * distance * distance + .08, 0);
        aim(mc, target);
        walk(mc, boss);
        if (!photo && boss.stance() == Stance.ASCEND && boss.stanceTicks() >= 5) {
            Screenshot.grab(mc.gameDirectory, "midranks-" + round + ".png", mc.getMainRenderTarget(), ignored -> {});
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
                boolean partial = trial.tactical() && !requested && boss.stance() == Stance.ASCEND
                        && remaining > 0 && remaining < 28;
                if (remaining > 0 && !partial) {
                    if (ready) shooter.shoot();
                } else if (age - reload >= 3 && shooter.getClientShootCoolDown() <= 0 && synced.getSynShootCoolDown() <= 0
                        && !shooter.getDataHolder().clientStateLock && !shooter.getDataHolder().clientReloadStarting
                        && !synced.getSynReloadState().getStateType().isReloading()) {
                    if (partial) {
                        requested = true;
                        System.out.println("MID_REQUEST round=" + round + " magazine=" + remaining
                                + " stance=" + boss.stance() + " elapsed=" + boss.stanceTicks());
                    }
                    shooter.reload();
                    reload = age;
                }
            }
        }
    }
}
