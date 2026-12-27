package test.local.absfield;

import static test.local.absfield.NaturalProof.*;

import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.BackupConfirmScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Walk, survey, swing the pick, collect and report using the client's normal key mappings. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class NaturalTrekField {
    private record Step(String name, int waitTicks, Predicate<Minecraft> task) {}
    private final ArrayDeque<Step> steps = new ArrayDeque<>();
    private final String world = System.getProperty("absmod.naturalTrek", "");
    private final NaturalProof proof = new NaturalProof();
    private final boolean trial = Boolean.getBoolean("absmod.naturalTrial");
    private final boolean illuminated = Boolean.getBoolean("absmod.naturalNightVision");
    private boolean struck;
    private SurveyTunnel route;
    private boolean opened, backup, done;
    private int wait, busy;

    public NaturalTrekField() {
        check(world.matches("absmod-ores-[0-9]{13}"), "Expected a completed survey");
        NeoForge.EVENT_BUS.addListener(this::tick);
        NeoForge.EVENT_BUS.addListener(this::hint);
        act("prepare", 15, mc -> {
            var game = mc.getSingleplayerServer();
            var owner = mc.player.getUUID();
            route = game.submit(() -> proof.begin(game.getPlayerList().getPlayer(owner))).join();
        });
        if (trial) observe("equip", 4, player -> {
            player.server.setDifficulty(Difficulty.NORMAL, true);
            NaturalOpponent.equip(player);
            if (illuminated) {
                check(player.addEffect(new MobEffectInstance(MobEffects.NIGHT_VISION, 6000)), "Missing night vision");
                System.out.println("NATURAL_TRIAL_LIGHT night_vision=true");
            }
        });
        act("position", 35, mc -> server(mc, proof::position));
        act("start", 8, mc -> {
            server(mc, proof::start);
            check(mc.player.getMainHandItem().is(item(NEEDLE)) && mc.player.getOffhandItem().is(item(LENS)), "Equipment");
            face(mc, true);
            mc.gui.getChat().clearMessages(false);
            mc.options.keyShift.setDown(true);
        });
        use("mark", true);
        act("stand", 6, mc -> {
            server(mc, proof::marked);
            mc.options.keyShift.setDown(false);
        });
        if (trial) {
            slot(3);
            use("trial", false);
            observe("verify start", 1, p -> NaturalTrialProof.state(p, "start"));
        }
        slot(2);
        act("swap hands", 15, mc -> {
            check(mc.player.getMainHandItem().is(item(LAMP)) && mc.player.getOffhandItem().is(item(LENS)), "Swap source");
            KeyMapping.click(mc.options.keySwapOffhand.getKey());
            System.out.println("TREK_NATURAL_SWAP lantern=off lens=main");
        });
        photo("01-camp");
        walk("outbound", 7.4, true);
        act("lens", 4, mc -> check(mc.player.getMainHandItem().is(item(LENS))
                && mc.player.getOffhandItem().is(item(LAMP)), "Lost lens or lamp"));
        use("signal", false);
        act("echo", 2, mc -> server(mc, proof::heard));
        photo("02-signal");
        slot(1);
        walk("approach", 2.4, true);
        act("aim", 8, mc -> {
            var look = Vec3.atCenterOf(route.target()).subtract(mc.player.getEyePosition());
            mc.player.setYRot((float) Math.toDegrees(Math.atan2(-look.x, look.z)));
            mc.player.setXRot((float) Math.toDegrees(Math.atan2(-look.y, look.horizontalDistance())));
        });
        photo("03-natural");
        act("pick", 0, mc -> {
            target(mc);
            check(mc.mouseHandler.isMouseGrabbed(), "Vanilla continuous breaking needs a focused game window");
            check(mc.player.getMainHandItem().is(Items.IRON_PICKAXE) && !mc.player.getMainHandItem().isEnchanted()
                    && mc.player.getMainHandItem().getDamageValue() == 0, "Expected an ordinary pick");
            mc.options.keyAttack.setDown(true);
            KeyMapping.click(mc.options.keyAttack.getKey());
        });
        until("break", 8, mc -> {
            if (mc.level.getBlockState(route.target()).isAir()) {
                mc.options.keyAttack.setDown(false);
                return true;
            }
            target(mc);
            mc.options.keyAttack.setDown(true);
            return false;
        });
        walk("pickup", 1.05, true);
        until("collect", 8, mc -> mc.player.getInventory().countItem(item(RAW)) == 1);
        act("harvest", 0, mc -> server(mc, proof::harvest));
        photo("04-collected");
        if (trial) calibrate();
        slot(0);
        act("turn", 7, mc -> face(mc, false));
        photo("05-return");
        walk("back", SurveyTunnel.LENGTH - .7, false);
        act("arrive", 8, mc -> {
            server(mc, proof::arrived);
            face(mc, true);
        });
        use("report", false);
        until("credit", 8, mc -> mc.getSingleplayerServer().submit(proof::reported).join());
        photo("06-complete");
        use("again", false);
        act("save", 40, mc -> server(mc, proof::finish));
        act("close", 0, mc -> {
            release(mc);
            done = true;
            System.out.println("TREK_NATURAL_CLOSED");
            mc.stop();
        });
    }

    private void observe(String label, int delay, Consumer<ServerPlayer> action) {
        act(label, delay, mc -> {
            var server = mc.getSingleplayerServer();
            var id = mc.player.getUUID();
            server.submit(() -> action.accept(server.getPlayerList().getPlayer(id))).join();
        });
    }

    private void calibrate() {
        observe("verify natural trial sample", 1, p -> NaturalTrialProof.state(p, "mined"));
        slot(2);
        act("lens to offhand", 10, mc -> {
            face(mc, false);
            KeyMapping.click(mc.options.keySwapOffhand.getKey());
        });
        slot(4);
        photo("07-trial-sample");
        observe("one natural trial opponent", 1, p -> NaturalOpponent.spawn(p, route));
        until("earn one combat credit", 15, mc -> {
            var game = mc.getSingleplayerServer();
            var id = mc.player.getUUID();
            boolean won = game.submit(() -> NaturalOpponent.won(game.getPlayerList().getPlayer(id))).join();
            face(mc, false);
            mc.player.setXRot(8);
            if (illuminated && !struck) {
                for (var entity : mc.level.entitiesForRendering()) {
                    if (entity instanceof Husk husk && husk.isAlive() && husk.hurtTime > 0 && husk.distanceTo(mc.player) < 4) {
                        check(mc.player.hasEffect(MobEffects.NIGHT_VISION), "Expected in-game night vision");
                        Screenshot.grab(mc.gameDirectory, "10-trial-strike.png", mc.getMainRenderTarget(), ignored -> {});
                        System.out.println("NATURAL_TRIAL_STRIKE visible=true");
                        struck = true;
                        break;
                    }
                }
                check(!won || struck, "No combat frame");
            }
            mc.options.keyAttack.setDown(!won);
            return won;
        });
        observe("verify trial combat", 1, p -> NaturalTrialProof.state(p, "defeated"));
        photo("08-trial-return");
        act("settle with original blade", 28, mc -> mc.options.keyShift.setDown(true));
        act("stand after trial", 8, mc -> mc.options.keyShift.setDown(false));
        observe("verify both ledgers", 1, p -> NaturalTrialProof.state(p, "finished"));
        photo("09-trial-done");
        slot(2);
        act("restore lantern", 10, mc -> KeyMapping.click(mc.options.keySwapOffhand.getKey()));
    }

    static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private void hint(ClientChatReceivedEvent.System event) {
        if (event.getMessage().getContents() instanceof TranslatableContents text
                && (text.getKey().startsWith("trek.absmod.") || text.getKey().startsWith("survey.absmod.lens.")
                || text.getKey().startsWith("waypoint.absmod."))) {
            System.out.println("TREK_NATURAL_HINT " + text.getKey() + " " + event.getMessage().getString());
        }
    }

    private void until(String name, int delay, Predicate<Minecraft> task) {
        steps.addLast(new Step(name, delay, task));
    }

    private void act(String name, int delay, Consumer<Minecraft> task) {
        until(name, delay, mc -> { task.accept(mc); return true; });
    }

    private static void server(Minecraft mc, Runnable action) {
        mc.getSingleplayerServer().submit(action).join();
    }

    private void slot(int slot) {
        act("hotbar " + slot, 8, mc -> {
            KeyMapping.click(mc.options.keyHotbarSlots[slot].getKey());
            System.out.println("TREK_NATURAL_SLOT " + slot);
        });
    }

    private void use(String name, boolean crouch) {
        act("use " + name, 16, mc -> {
            check(mc.player.isShiftKeyDown() == crouch && mc.player.onGround() && mc.hitResult != null
                    && mc.hitResult.getType() == HitResult.Type.MISS, "Expected an air use " + name + " " + mc.hitResult);
            KeyMapping.click(mc.options.keyUse.getKey());
            System.out.println("TREK_NATURAL_USE " + name + " shift=" + crouch);
        });
    }

    private void face(Minecraft mc, boolean inward) {
        mc.player.setYRot((inward ? route.outward().getOpposite() : route.outward()).toYRot());
        mc.player.setXRot(0);
    }

    private void walk(String label, double stop, boolean inward) {
        until("walk " + label, 12, mc -> {
            face(mc, inward);
            double gap = route.distance(mc.player.position());
            boolean proceed = inward ? gap > stop : gap < stop;
            mc.options.keyUp.setDown(proceed);
            if (!proceed) System.out.println("TREK_NATURAL_WALK " + label + " at=" + mc.player.blockPosition().toShortString());
            return !proceed;
        });
    }

    private void target(Minecraft mc) {
        check(mc.hitResult instanceof BlockHitResult hit && hit.getBlockPos().equals(route.target())
                && mc.level.getBlockState(route.target()).getBlock().asItem() == item(route.block()),
                "Lost natural sample " + mc.hitResult);
    }

    private void photo(String name) {
        act("capture " + name, 3, mc -> {
            if (name.equals("03-natural")) target(mc);
            String expected = trial && name.contains("-trial-") ? LENS : LAMP;
            check(mc.player.getOffhandItem().is(item(expected)), "Wrong offhand " + name);
            Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), ignored -> {});
            System.out.println("TREK_NATURAL_VIEW " + name);
        });
    }

    private static void release(Minecraft mc) {
        mc.options.keyUp.setDown(false);
        mc.options.keyShift.setDown(false);
        mc.options.keyAttack.setDown(false);
    }

    private void tick(ClientTickEvent.Post event) {
        if (done) return;
        var mc = Minecraft.getInstance();
        try {
            var folder = mc.gameDirectory.toPath().toRealPath();
            var save = folder.resolve("saves").resolve(world);
            if (!opened && mc.screen instanceof TitleScreen) {
                check(folder.getParent().endsWith("season21/trek-natural") && folder.getFileName().toString().matches("[0-9]{13}")
                        && save.toRealPath().equals(save) && Files.isRegularFile(folder.resolve("origin.json"))
                        && Files.isRegularFile(folder.resolve("samples.tsv")) && Files.isRegularFile(folder.resolve("ore-plan.tsv")),
                        "Expected an isolated copy of a complete survey");
                opened = true;
                mc.options.tutorialStep = TutorialSteps.NONE;
                mc.options.pauseOnLostFocus = false;
                mc.options.autoJump().set(false);
                mc.getWindow().setWindowed(1320, 816);
                mc.createWorldOpenFlows().openWorld(world, () -> { throw new AssertionError("Cannot open the survey copy"); });
                return;
            }
            if (opened && !backup && mc.screen instanceof BackupConfirmScreen dialog) {
                check(save.toRealPath().equals(save) && Files.isRegularFile(folder.resolve("origin.json")), "Missing copy metadata");
                String text = Component.translatable("selectWorld.backupJoinConfirmButton").getString();
                var button = dialog.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                        .filter(b -> text.equals(b.getMessage().getString())).findFirst().orElseThrow();
                backup = true;
                button.onPress();
                return;
            }
            var game = mc.getSingleplayerServer();
            if (!opened || game == null || mc.player == null || mc.level == null || mc.player.tickCount < 50) return;
            check(!game.isPublished() && game.getPlayerCount() == 1 && game.getWorldPath(LevelResource.ROOT).toRealPath().equals(save),
                    "Only the designated single-player copy may run this test");
            if (mc.screen != null) return;
            if (!mc.isWindowActive()) mc.setWindowActive(true);
            mc.getToasts().clear();
            if (wait > 0) { --wait; return; }
            var step = steps.getFirst();
            check(++busy < 360, "Timeout at " + step.name + " position=" + mc.player.position());
            if (step.task.test(mc)) {
                wait = step.waitTicks;
                steps.removeFirst();
                busy = 0;
            }
        } catch (Throwable error) {
            done = true;
            if (opened) release(mc);
            System.out.println("TREK_NATURAL_FAIL " + (steps.isEmpty() ? "end" : steps.getFirst().name) + " " + error);
            error.printStackTrace();
            mc.stop();
        }
    }
}
