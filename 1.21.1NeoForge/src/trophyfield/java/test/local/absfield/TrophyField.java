package test.local.absfield;

import static test.local.absfield.TrophyLedger.*;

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

/** Isolated integrated survival test. Only the player is positioned. All attacks and drops use client input. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class TrophyField {
    private enum Phase { INIT, SELECT, RITUAL, FIGHT, VICTORY, RESPAWN, FULL, DROP, CLAIM, DRAIN, TEXT, LIST, PROOF, END }
    private final String world = System.getProperty("absmod.trophyField", "");
    private final String mode = System.getProperty("absmod.trophyMode", "");
    private final TrophyLedger ledger;
    private Phase phase = Phase.INIT;
    private boolean started, done;
    private int age, since, round, aligned, target;

    public TrophyField() {
        if (world.isEmpty()) { ledger = null; return; }
        check(world.matches("absmod-trophy-[0-9]{13}") && List.of("fresh", "drain", "proof").contains(mode),
                "unexpected trophy session");
        ledger = new TrophyLedger(NeoForge.EVENT_BUS);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::tick);
    }

    private void launch(Minecraft mc) {
        var root = mc.gameDirectory.toPath().toAbsolutePath().normalize();
        check(world.equals("absmod-trophy-" + root.getFileName()) && root.getParent().getFileName().toString().equals("trophy")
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
        rules.getRule(GameRules.RULE_KEEPINVENTORY).set(true, null);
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
            boolean alone = phase == Phase.RESPAWN
                    ? query(mc, p -> p != null && server.getPlayerCount() == 1)
                    : server.getPlayerCount() == 1;
            check(!server.isPublished() && alone && world.equals(server.getWorldData().getLevelName()),
                    "not the isolated solo world");
            if (phase == Phase.RESPAWN && mc.screen instanceof DeathScreen && mc.player.isDeadOrDying()) {
                mc.player.respawn();
                mc.setScreen(null);
                return;
            }
            if (mc.player.tickCount < 40 || mc.screen != null && age == 0) return;
            if (!mc.isWindowActive()) mc.setWindowActive(true);
            check(++age <= 3200 && age - since < (phase == Phase.FIGHT ? 850 : 340), "phase timeout");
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

    private void selectDrop(Minecraft mc, int number) {
        target = number;
        KeyMapping.click(mc.options.keyHotbarSlots[6 + target].getKey());
        next(Phase.DROP);
    }

    private void play(Minecraft mc, int elapsed) {
        var keys = mc.options;
        switch (phase) {
            case INIT -> {
                if (mode.equals("fresh")) summon(mc);
                else next(mode.equals("drain") ? Phase.FULL : Phase.PROOF);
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
                    onServer(mc, ledger::die);
                    next(Phase.RESPAWN);
                }
            }
            case RESPAWN -> {
                if (elapsed < 50 || mc.screen != null || !mc.player.isAlive()) return;
                onServer(mc, ledger::respawned);
                picture(mc, "respawn");
                next(Phase.END);
            }
            case FULL -> {
                if (elapsed < 36) return;
                onServer(mc, p -> ledger.audit(p, "still_full", 2, 0));
                picture(mc, "full");
                selectDrop(mc, 1);
            }
            case DROP -> {
                if (elapsed < 8) return;
                check(mc.player.getInventory().selected == 6 + target && mc.player.getMainHandItem().is(Items.WOODEN_SHOVEL),
                        "wrong drop slot");
                KeyMapping.click(keys.keyDrop.getKey());
                next(Phase.CLAIM);
            }
            case CLAIM -> {
                if (elapsed < 47 || !query(mc, p -> ledger.ready(target))) return;
                check(mc.player.getInventory().countItem(item("bell_hare_crest")) == target, "client delivery");
                onServer(mc, p -> ledger.audit(p, "claim" + target, 2, target));
                picture(mc, "claim-" + target);
                if (target == 1) selectDrop(mc, 2);
                else next(Phase.DRAIN);
            }
            case DRAIN -> {
                if (elapsed < 45) return;
                onServer(mc, p -> ledger.inject(p, false));
                next(Phase.TEXT);
            }
            case TEXT -> {
                if (elapsed < 55) return;
                onServer(mc, p -> ledger.inject(p, true));
                next(Phase.LIST);
            }
            case LIST -> {
                if (elapsed < 55) return;
                onServer(mc, p -> ledger.audit(p, "list_retained", 2, 2));
                next(Phase.END);
            }
            case PROOF -> {
                if (elapsed < 48) return;
                onServer(mc, ledger::removeFixture);
                picture(mc, "reopen");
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
