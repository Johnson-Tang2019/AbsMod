package test.local.absfield;

import static test.local.absfield.PortalLedger.*;

import com.abyssredemption.absmod.boss.GuardianEncounter;
import com.abyssredemption.absmod.boss.MoonveilHart.Stance;
import java.nio.file.Files;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Function;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.BackupConfirmScreen;
import net.minecraft.client.gui.screens.DeathScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Isolated integrated survival test. Ritual, attacks and walking use normal client controls. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class TrophyPortalField {
    private enum Phase { INIT, SELECT, RITUAL, FIGHT, VICTORY, APPROACH, CHARGE, ARRIVAL, RETURNED, RESPAWN, PROOF, END }
    private final String world = System.getProperty("absmod.trophyPortalField", "");
    private final String mode = System.getProperty("absmod.trophyMode", "");
    private final PortalLedger ledger;
    private Phase phase = Phase.INIT;
    private boolean started, done;
    private int age, since, round, aligned;
    private boolean charged;

    public TrophyPortalField() {
        if (world.isEmpty()) { ledger = null; return; }
        check(world.matches("absmod-portal-[0-9]{13}") && List.of("fresh", "return", "proof").contains(mode),
                "unexpected trophy session");
        ledger = new PortalLedger(NeoForge.EVENT_BUS);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::tick);
    }

    private void launch(Minecraft mc) {
        var root = mc.gameDirectory.toPath().toAbsolutePath().normalize();
        check(world.equals("absmod-portal-" + root.getFileName()) && root.getParent().getFileName().toString().equals("portal")
                && Files.isRegularFile(root.resolve("profile.json")), "outside the generated fixture");
        boolean fresh = mode.equals("fresh");
        check(Files.exists(root.resolve("saves").resolve(world)) != fresh, "unexpected save state");
        started = true;
        mc.options.pauseOnLostFocus = false;
        mc.options.tutorialStep = net.minecraft.client.tutorial.TutorialSteps.NONE;
        mc.getWindow().setWindowed(960, 720);
        if (!fresh) {
            mc.createWorldOpenFlows().openWorld(world, () -> { throw new AssertionError("lost test world"); });
            return;
        }
        var rules = new GameRules();
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        rules.getRule(GameRules.RULE_KEEPINVENTORY).set(false, null);
        rules.getRule(GameRules.RULE_DO_IMMEDIATE_RESPAWN).set(true, null);
        mc.createWorldOpenFlows().createFreshLevel(world, new LevelSettings(world, GameType.SURVIVAL, false,
                Difficulty.NORMAL, false, rules, WorldDataConfiguration.DEFAULT), new WorldOptions(7044, false, false),
                lookup -> lookup.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT)
                        .value().createWorldDimensions(), new TitleScreen());
    }

    private static <T> T query(Minecraft mc, Function<ServerPlayer, T> action) {
        var server = mc.getSingleplayerServer();
        var id = mc.player.getUUID();
        return server.submit(() -> action.apply(server.getPlayerList().getPlayer(id))).join();
    }

    private static void onServer(Minecraft mc, Consumer<ServerPlayer> action) {
        query(mc, p -> { action.accept(p); return true; });
    }

    private void tick(ClientTickEvent.Post event) {
        if (done) return;
        var mc = Minecraft.getInstance();
        try {
            if (!started && mc.screen instanceof TitleScreen) launch(mc);
            if (started && !mode.equals("fresh") && mc.screen instanceof BackupConfirmScreen warning
                    && warning.getTitle().equals(Component.translatable("selectWorld.backupQuestion.experimental"))) {
                for (var child : List.copyOf(warning.children()))
                    if (child instanceof Button b && b.getMessage().getString()
                            .equals(Component.translatable("selectWorld.backupJoinSkipButton").getString())) {
                        b.onPress();
                        return;
                    }
            }
            if (!started || mc.player == null || mc.level == null || mc.getSingleplayerServer() == null
                    || mc.getOverlay() != null) return;
            var server = mc.getSingleplayerServer();
            // Respawn replaces the ServerPlayer. Count it between server ticks, never halfway through the swap.
            boolean alone = query(mc, p -> p != null && server.getPlayerCount() == 1);
            check(!server.isPublished() && alone && world.equals(server.getWorldData().getLevelName()),
                    "not the isolated solo world");
            if (phase == Phase.RESPAWN && mc.screen instanceof DeathScreen && mc.player.isDeadOrDying()) {
                mc.player.respawn();
                mc.setScreen(null);
                return;
            }
            if (mc.player.tickCount < 40 || mc.screen != null && age == 0) return;
            if (!mc.isWindowActive()) mc.setWindowActive(true);
            check(++age <= 4600 && age - since < 1020, "phase timeout");
            if (age == 1) {
                onServer(mc, p -> ledger.start(p, mode));
                System.out.println("TROPHY_PROFILE mode=" + mode + " player=" + mc.player.getUUID());
            }
            if (age >= 45) play(mc, age - since);
        } catch (Throwable failure) {
            done = true;
            System.out.println("TROPHY_FAIL mode=" + mode + " phase=" + phase + " age=" + age + " " + failure);
            failure.printStackTrace();
            mc.stop();
        }
    }

    private static void picture(Minecraft mc, String name) {
        Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), ignored -> {});
        System.out.println("TROPHY_FRAME " + name);
    }

    private void next(Phase state) {
        phase = state;
        since = age;
        System.out.println("TROPHY_PHASE phase=" + phase + " age=" + age);
    }

    private static void press(KeyMapping key) {
        key.setDown(true);
        KeyMapping.click(key.getKey());
    }

    private static void aim(Minecraft mc, double x, double y, double z) {
        var eye = mc.player.getEyePosition();
        double dx = x - eye.x, dz = z - eye.z;
        mc.player.setYRot((float) Math.toDegrees(Math.atan2(-dx, dz)));
        mc.player.setXRot((float) Math.toDegrees(Math.atan2(eye.y - y, Math.hypot(dx, dz))));
    }

    private void summon(Minecraft mc) {
        ++round;
        onServer(mc, p -> place(p, .5, 2.85));
        KeyMapping.click(mc.options.keyHotbarSlots[0].getKey());
        next(Phase.SELECT);
    }

    private void attack(Minecraft mc) {
        var state = query(mc, ledger::fight);
        if (!state.alive()) {
            mc.options.keyAttack.setDown(false);
            next(Phase.VICTORY);
            return;
        }
        if (state.stance() == Stance.CHARGE || state.stance() == Stance.ASCEND) return;
        var spot = state.aim();
        double distance = mc.player.position().subtract(spot).horizontalDistance();
        if (distance < 1.65 || distance > 2.85) {
            if (age - aligned > 5) {
                onServer(mc, p -> place(p, spot.x, spot.z + (spot.z > .5 ? -2.35 : 2.35)));
                aligned = age;
            }
            return;
        }
        aim(mc, spot.x, spot.y, spot.z);
        if (age - aligned < 4 || age - since < 10 || !(mc.hitResult instanceof EntityHitResult hit)
                || !(hit.getEntity() instanceof GuardianEncounter)) return;
        check(mc.player.getMainHandItem().is(item(BLADE)), "wrong weapon");
        if (!mc.options.keyAttack.isDown()) press(mc.options.keyAttack);
    }

    private void play(Minecraft mc, int elapsed) {
        var keys = mc.options;
        switch (phase) {
            case INIT -> {
                if (mode.equals("fresh")) summon(mc);
                else if (mode.equals("return")) next(Phase.APPROACH);
                else next(Phase.PROOF);
            }
            case SELECT -> {
                keys.keyShift.setDown(true);
                aim(mc, .5, 99.99, .5);
                if (elapsed < 16 || !mc.player.isShiftKeyDown()) return;
                check(mc.player.getMainHandItem().is(item("cherry_crystal"))
                        && mc.player.getOffhandItem().is(Items.CARROT)
                        && mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
                        && hit.getDirection() == Direction.UP && hit.getBlockPos().equals(ALTAR), "ritual kit or aim");
                press(keys.keyUse);
                next(Phase.RITUAL);
            }
            case RITUAL -> {
                keys.keyUse.setDown(false);
                var state = query(mc, ledger::fight);
                if (state == null || state.number() != round || !state.alive()) return;
                keys.keyShift.setDown(false);
                KeyMapping.click(keys.keyHotbarSlots[1].getKey());
                aligned = age;
                next(Phase.FIGHT);
            }
            case FIGHT -> attack(mc);
            case VICTORY -> {
                if (elapsed < 55) return;
                onServer(mc, p -> ledger.audit(p, "win" + round, round, 0));
                picture(mc, "win-" + round);
                if (round == 1) summon(mc);
                else {
                    onServer(mc, ledger::prepare);
                    next(Phase.APPROACH);
                }
            }
            case APPROACH -> {
                if (elapsed < 30 || mc.screen != null || !query(mc, p -> !p.isOnPortalCooldown())) return;
                onServer(mc, ledger::ready);
                picture(mc, mode + "-gate");
                keys.keyUp.setDown(true);
                next(Phase.CHARGE);
            }
            case CHARGE -> {
                if (mc.player.getZ() < ledger.source().getZ() + .88) keys.keyUp.setDown(false);
                if (mc.level.dimension() == ledger.destination()) {
                    keys.keyUp.setDown(false);
                    check(charged, "missing portal contact");
                    onServer(mc, ledger::arrive);
                    next(Phase.ARRIVAL);
                } else if (!charged && query(mc, p -> ledger.contact() >= 40)) {
                    picture(mc, mode + "-charge");
                    charged = true;
                }
            }
            case ARRIVAL -> {
                if (elapsed < 65 || mc.screen != null) return;
                onServer(mc, p -> ledger.audit(p, "across", 2, 0));
                picture(mc, mode + "-across");
                if (mode.equals("fresh")) next(Phase.END);
                else {
                    onServer(mc, ledger::beforeDeath);
                    next(Phase.RETURNED);
                }
            }
            case RETURNED -> {
                if (elapsed < 30) return;
                onServer(mc, ledger::die);
                next(Phase.RESPAWN);
            }
            case RESPAWN -> {
                if (elapsed < 95 || mc.screen != null || !mc.player.isAlive()) return;
                check(mc.player.getInventory().countItem(item("bell_hare_crest")) == 2, "client delivery");
                onServer(mc, ledger::respawned);
                next(Phase.PROOF);
            }
            case PROOF -> {
                // Look at the original drops from beyond their pickup radius.
                aim(mc, 5.5, 100.25, 5.5);
                if (elapsed < 65 || mc.screen != null) return;
                onServer(mc, ledger::drops);
                picture(mc, mode.equals("return") ? "respawn" : "reopen");
                next(Phase.END);
            }
            case END -> {
                if (elapsed < 52) return;
                onServer(mc, p -> ledger.audit(p, "closed", 2, mode.equals("fresh") ? 0 : 2));
                done = true;
                System.out.println("TROPHY_PASS mode=" + mode + " rounds=" + round);
                mc.stop();
            }
        }
    }
}
