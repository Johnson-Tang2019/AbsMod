package test.local.absfield;

import static test.local.absfield.PracticeChecks.*;

import com.abyssredemption.absmod.client.BladeCombatClient;
import com.abyssredemption.absmod.client.CombatVisuals;
import com.abyssredemption.absmod.client.animation.BladeMotionPlayer;
import com.abyssredemption.absmod.client.animation.BladePoseState;
import com.abyssredemption.absmod.client.animation.BladeThirdPerson;
import com.abyssredemption.absmod.network.BladeSwingPayload;
import com.abyssredemption.absmod.network.BladeSwingStyle;
import com.abyssredemption.absmod.network.ClientPayloadBridge;
import com.abyssredemption.absmod.neoforge.journey.JourneyMilestoneEvent;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;
import java.util.function.Function;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.BackupConfirmScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.monster.Husk;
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
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.InputEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.player.AdvancementEvent;

/** Exercise the ordinary controls in two launches of one isolated survival world. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class PracticeField {
    private enum Phase {
        READY, USE, ENTER, OBSTRUCT, DENIED, CLEAR, AIM, STRIKE, COAST, SWAP, RETURN, RETRY,
        LEAVE, STRAFE, STOP, FINISH, REPLAY, CLOSE, EXIT, HELD_EXIT
    }

    private final String world = System.getProperty("absmod.practiceField", "");
    private final boolean reopening = Boolean.getBoolean("absmod.practiceReopen");
    private final HeldPracticeChecks held = reopening && Boolean.getBoolean("absmod.practiceHeldExit")
            ? new HeldPracticeChecks() : null;
    private final PracticeChecks checks = new PracticeChecks();
    private final Set<UUID> ids = new HashSet<>();
    private boolean launched, done, retry;
    private int age, since, accepted, goal, handled, frameTick = -1, shot, count;
    private long sequence;
    private Phase phase = Phase.READY;
    private String lesson = "", take;
    private Float turn;
    private String problem;

    public PracticeField() {
        if (world.isBlank()) return;
        check(world.matches("absmod-practice-[0-9]+"), "invalid world");
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(EventPriority.LOWEST, this::tick);
        if (held != null) {
            bus.addListener(EventPriority.LOWEST, true, InputEvent.InteractionKeyMappingTriggered.class, held::observe);
        }
        bus.addListener(this::render);
        bus.addListener(this::capture);
        bus.addListener((ClientChatReceivedEvent.System event) -> {
            var text = event.getMessage();
            if (text.getContents() instanceof TranslatableContents content
                    && content.getKey().startsWith("practice.absmod.")) {
                System.out.println("PRACTICE_HINT " + content.getKey() + " text=" + text.getString());
                if (text.getString().contains("practice.absmod.")) problem = "missing translation " + content.getKey();
            }
        });
        bus.addListener((ViewportEvent.ComputeCameraAngles event) -> {
            if (done || take == null || isFirstPerson()) return;
            // The camera alone orbits the pupil. The player's pick ray still aims at the target.
            event.setYaw(Minecraft.getInstance().player.getYRot() - 135);
            event.setPitch(10);
        });
        bus.addListener((LivingDamageEvent.Post event) -> {
            if (event.getSource().getEntity() instanceof ServerPlayer && event.getNewDamage() > 0)
                checks.damage();
        });
        bus.addListener((AdvancementEvent.AdvancementEarnEvent event) -> {
            var id = event.getAdvancement().id();
            if (event.getEntity() instanceof ServerPlayer && id.getNamespace().equals("absmod")
                    && id.getPath().startsWith("progression/practice/"))
                System.out.println("PRACTICE_EARN " + id.getPath().substring("progression/practice/".length()));
        });
        bus.addListener((JourneyMilestoneEvent event) -> {
            var notice = event.milestone();
            var id = notice.advancement();
            if (id.getNamespace().equals("absmod") && id.getPath().startsWith("progression/practice/"))
                System.out.println("PRACTICE_NOTICE " + id.getPath().substring("progression/practice/".length())
                        + " player=" + notice.playerId() + " dimension=" + notice.dimension() + " tick=" + notice.gameTime());
        });
    }

    private void launch(Minecraft mc) {
        check(Files.exists(mc.gameDirectory.toPath().resolve("saves").resolve(world)) == reopening, "unexpected save");
        check(mc.getLanguageManager().getSelected().equals("zh_cn"), "wrong locale");
        launched = true;
        mc.options.pauseOnLostFocus = false;
        mc.options.tutorialStep = net.minecraft.client.tutorial.TutorialSteps.NONE;
        mc.getWindow().setWindowed(1152, 768);
        mc.options.fov().set(60);
        if (reopening) {
            mc.createWorldOpenFlows().openWorld(world, () -> { throw new AssertionError("save missing"); });
            return;
        }
        var rules = new GameRules();
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        mc.createWorldOpenFlows().createFreshLevel(world, new LevelSettings(world, GameType.SURVIVAL, false,
                Difficulty.EASY, false, rules, WorldDataConfiguration.DEFAULT), new WorldOptions(731L, false, false),
                lookup -> lookup.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT)
                        .value().createWorldDimensions(), new TitleScreen());
    }

    private static <T> T server(Minecraft mc, Function<ServerPlayer, T> op) {
        var server = mc.getSingleplayerServer();
        var id = mc.player.getUUID();
        return server.submit(() -> op.apply(server.getPlayerList().getPlayer(id))).join();
    }

    private static void run(Minecraft mc, Consumer<ServerPlayer> action) {
        server(mc, p -> { action.accept(p); return true; });
    }

    private void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (done) return;
        try {
            if (!launched && mc.screen instanceof TitleScreen) launch(mc);
            if (reopening && launched && mc.screen instanceof BackupConfirmScreen warning
                    && warning.getTitle().equals(Component.translatable("selectWorld.backupQuestion.experimental"))) {
                for (var child : List.copyOf(warning.children()))
                    if (child instanceof Button button && button.getMessage().getString()
                            .equals(Component.translatable("selectWorld.backupJoinSkipButton").getString())) {
                        button.onPress();
                        return;
                    }
            }
            if (!launched || mc.player == null || mc.level == null || mc.getSingleplayerServer() == null
                    || mc.screen != null || mc.getOverlay() != null || mc.player.tickCount < 40) return;
            var server = mc.getSingleplayerServer();
            check(!server.isPublished() && server.getPlayerCount() == 1
                    && world.equals(server.getWorldData().getLevelName()), "wrong world");
            if (!mc.isWindowActive()) mc.setWindowActive(true);
            check(problem == null, problem);
            check(++age < 1300 && age - since < 180, "phase timeout");
            if (age == 1) {
                run(mc, p -> checks.setup(p, reopening));
                var practice = ClientPayloadBridge.practice;
                ClientPayloadBridge.practice = packet -> {
                    practice.accept(packet);
                    if (held != null) held.mode(packet.open());
                    if (!TARGET.equals(packet.anchor()) || packet.slot() != 0) problem = "wrong practice response";
                    System.out.println("PRACTICE_MODE " + packet.session() + " open=" + packet.open());
                };
                var original = ClientPayloadBridge.swing;
                ClientPayloadBridge.swing = packet -> {
                    original.accept(packet);
                    try { confirm(mc, packet); }
                    catch (Throwable ex) { problem = "confirmation " + ex; }
                };
            }
            if (age >= 46) {
                check(BladeCombatClient.motionStatus(mc).comboStacks() == 0, "combat combo active");
                play(mc, server(mc, PracticeChecks::state), age - since);
            }
        } catch (Throwable ex) {
            done = true;
            System.out.println("FIELD_FAIL practice tick=" + age + " phase=" + phase + " lesson=" + lesson + " " + ex);
            ex.printStackTrace();
            mc.stop();
        }
    }

    private void confirm(Minecraft mc, BladeSwingPayload packet) {
        check(phase == Phase.STRIKE && accepted < goal && packet.playerId().equals(mc.player.getUUID())
                && packet.origin().matches(mc.player, true) && packet.style() == BladeSwingStyle.NORMAL
                && ids.add(packet.attackId()) && packet.sequence() > sequence, "unexpected " + phase + " " + packet);
        sequence = packet.sequence();
        ++accepted;
        System.out.println("PRACTICE_ACK " + lesson + " id=" + packet.attackId() + " seq=" + sequence
                + " at=" + age + " slot=" + packet.origin().slot() + " hidden=" + BladeMotionPlayer.hideEffects);
        if (accepted == goal && !lesson.equals("swap") && !lesson.equals("disconnect"))
            mc.options.keyAttack.setDown(false);
    }

    private void next(Phase next) {
        phase = next;
        since = age;
        System.out.println("PRACTICE_PHASE " + next + " tick=" + age + " lesson=" + lesson);
    }

    private static void aim(Minecraft mc, boolean block) {
        var eye = mc.player.getEyePosition();
        double dx = .5 - eye.x, dz = .5 - eye.z;
        mc.player.setYRot((float)Math.toDegrees(Math.atan2(-dx, dz)));
        mc.player.setXRot((float)Math.toDegrees(Math.atan2(eye.y - (block ? 100.5 : 101.6), Math.hypot(dx, dz))));
    }

    private static void press(KeyMapping key) {
        key.setDown(true);
        KeyMapping.click(key.getKey());
    }

    private void target(Minecraft mc) {
        mc.options.setCameraType(CameraType.FIRST_PERSON);
        aim(mc, true);
        next(Phase.USE);
    }

    private boolean isFirstPerson() { return lesson.equals("draw") || lesson.equals("right"); }

    private void begin(Minecraft mc, String name) {
        lesson = name;
        accepted = 0;
        goal = name.equals("chain") ? 5 : 1;
        BladeMotionPlayer.hideEffects = name.equals("draw") || name.equals("left");
        mc.options.setCameraType(isFirstPerson() ? CameraType.FIRST_PERSON : CameraType.THIRD_PERSON_BACK);
        aim(mc, false);
        next(Phase.AIM);
    }

    private void verify(Minecraft mc, String label, int expected) {
        run(mc, p -> checks.verify(p, label, expected));
    }

    private void finish(Minecraft mc) {
        done = true;
        System.out.println("FIELD_PASS practice=" + (reopening ? "reopen" : "initial") + " acks=" + ids.size()
                + " frames=" + count);
        mc.stop();
    }

    private void play(Minecraft mc, State state, int elapsed) {
        var keys = mc.options;
        switch (phase) {
            case READY -> {
                check(mc.player.onGround() && server(mc, p -> p.onGround() && Math.abs(p.getY() - 100) < .01),
                        "not on the practice floor");
                check(BladeCombatClient.isAvailable() && BladeMotionPlayer.isReady() && state.idle()
                        && !BladeMotionPlayer.active(mc.player.getUUID()), "stale or unavailable");
                boolean shader = CombatVisuals.conservative();
                check(shader == Boolean.getBoolean("absmod.practiceShader"), "unexpected shader mode");
                System.out.println("PRACTICE_RENDER shader=" + shader);
                target(mc);
            }
            case USE -> {
                if (elapsed < 6) return;
                check(mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
                        && TARGET.equals(hit.getBlockPos()), "target not under cursor");
                press(keys.keyUse);
                next(Phase.ENTER);
            }
            case ENTER -> {
                keys.keyUse.setDown(false);
                if (elapsed < 9 || state.idle()) return;
                String expected = (reopening || retry) ? "chain" : "draw";
                check(state.lesson().equals(expected) && !state.settling() && state.cuts() == 0, "entry " + state);
                System.out.println("PRACTICE_ENTER " + expected + " retry=" + retry);
                if (reopening || retry) {
                    begin(mc, retry ? "disconnect" : "chain");
                } else {
                    aim(mc, false);
                    run(mc, checks::obstruct);
                    next(Phase.OBSTRUCT);
                }
            }
            case OBSTRUCT -> {
                if (elapsed < 7 || !(mc.hitResult instanceof EntityHitResult hit && hit.getEntity() instanceof Husk)) return;
                check(state.lesson().equals("draw") && !keys.keyAttack.isDown(), "probe interrupted");
                press(keys.keyAttack);
                next(Phase.DENIED);
            }
            case DENIED -> {
                check(state.lesson().equals("draw") && state.cuts() == 0 && ids.isEmpty(), "obstruction granted a swing");
                if (elapsed == 5)
                    Screenshot.grab(mc.gameDirectory, "obstruction.png", mc.getMainRenderTarget(), ignored -> {});
                if (elapsed < 16) return;
                keys.keyAttack.setDown(false);
                run(mc, checks::remove);
                verify(mc, "blocked", 0);
                next(Phase.CLEAR);
            }
            case CLEAR -> {
                if (elapsed >= 12) begin(mc, "draw");
            }
            case AIM -> {
                if (elapsed < 8) return;
                check(!state.idle() && !state.settling() && mc.hitResult.getType() == HitResult.Type.MISS,
                        "not aiming in free space " + state);
                if (elapsed == 8 && !lesson.equals("disconnect") && !lesson.equals("swap")) {
                    take = lesson;
                    shot = 0;
                }
                if (elapsed < 13) return;
                press(keys.keyAttack);
                next(Phase.STRIKE);
            }
            case STRIKE -> {
                if (accepted < goal) return;
                switch (lesson) {
                    case "swap" -> {
                        check(state.lesson().equals("chain") && state.cuts() == 1, "swap before first cut");
                        KeyMapping.click(keys.keyHotbarSlots[1].getKey());
                        next(Phase.SWAP);
                    }
                    case "disconnect" -> next(Phase.LEAVE);
                    default -> {
                        handled = 0;
                        next(Phase.COAST);
                    }
                }
            }
            case COAST -> {
                check(!keys.keyAttack.isDown(), "key not released");
                if (elapsed >= 19) take = null;
                if (state.settling()) {
                    check(state.cuts() == (lesson.equals("right") ? 2 : goal), "wrong recovery count");
                    handled++;
                    return;
                }
                if (handled == 0 || elapsed < 20) return;
                check(handled >= 20 && BladeMotionPlayer.pose(mc.player, 0) == null, "incomplete recovery");
                System.out.println("PRACTICE_RECOVERY " + lesson + " sampled=" + handled);
                switch (lesson) {
                    case "draw" -> {
                        check(state.lesson().equals("chain") && state.cuts() == 0, "draw transition " + state);
                        verify(mc, "draw", 1);
                        begin(mc, "swap");
                    }
                    case "chain", "left" -> {
                        boolean right = lesson.equals("left");
                        check(state.lesson().equals("step") && state.cuts() == (right ? 1 : 0), "step " + state);
                        verify(mc, lesson, 3);
                        lesson = right ? "right" : "left";
                        mc.player.setYRot(180);
                        mc.player.setXRot(0);
                        keys.setCameraType(CameraType.FIRST_PERSON);
                        next(Phase.STRAFE);
                    }
                    case "right" -> {
                        check(state.idle(), "not finished");
                        next(Phase.FINISH);
                    }
                }
            }
            case SWAP -> {
                if (elapsed < 8) return;
                check(state.idle() && keys.keyAttack.isDown() && mc.player.getMainHandItem().is(Items.DIAMOND_SWORD)
                        && server(mc, p -> p.getMainHandItem().is(Items.DIAMOND_SWORD))
                        && BladeMotionPlayer.pose(mc.player, 0) == null, "lingering swap");
                Screenshot.grab(mc.gameDirectory, "diamond.png", mc.getMainRenderTarget(), ignored -> {});
                verify(mc, "diamond", 1);
                KeyMapping.click(keys.keyHotbarSlots[0].getKey());
                next(Phase.RETURN);
            }
            case RETURN -> {
                check(state.idle() && keys.keyAttack.isDown(), "practice restarted by old hold");
                if (elapsed < 18) return;
                check(mc.player.getInventory().selected == 0 && BladeMotionPlayer.pose(mc.player, 0) == null,
                        "unexpected inherited swing");
                keys.keyAttack.setDown(false);
                verify(mc, "returned", 1);
                retry = true;
                next(Phase.RETRY);
            }
            case RETRY -> { if (elapsed >= 8) target(mc); }
            case LEAVE -> {
                check(state.lesson().equals("chain") && state.cuts() == 1 && keys.keyAttack.isDown(),
                        "must quit in the middle of a real held chain");
                if (elapsed < 3) return;
                verify(mc, "disconnect", 1);
                finish(mc);
            }
            case STRAFE -> {
                boolean right = lesson.equals("right");
                var key = right ? keys.keyRight : keys.keyLeft;
                double lateral = (mc.player.getX() - .5) * (right ? 1 : -1);
                key.setDown(lateral < .70);
                if (!key.isDown()) next(Phase.STOP);
            }
            case STOP -> {
                if (elapsed < 10) return;
                double side = server(mc, p -> p.getX() - .5);
                double distance = side * (lesson.equals("left") ? -1 : 1);
                check(distance >= .75 && distance <= 1.60, "bad step " + side);
                System.out.println("PRACTICE_STEP " + lesson + " lateral=" + side);
                begin(mc, lesson);
            }
            case FINISH -> {
                check(state.idle() && !keys.keyAttack.isDown(), "still practicing");
                if (elapsed < 22) return;
                verify(mc, "complete", 7);
                // A completed player can restart from the first lesson, then leave by right-clicking again.
                aim(mc, true);
                next(Phase.REPLAY);
            }
            case REPLAY -> {
                if (elapsed < 7) return;
                check(mc.hitResult instanceof BlockHitResult hit && hit.getType() == HitResult.Type.BLOCK
                        && TARGET.equals(hit.getBlockPos()), "replay target");
                press(keys.keyUse);
                next(Phase.CLOSE);
            }
            case CLOSE -> {
                keys.keyUse.setDown(false);
                if (elapsed < 12) return;
                check(state.lesson().equals("draw") && state.cuts() == 0, "repeat from draw " + state);
                press(keys.keyUse);
                next(Phase.EXIT);
            }
            case EXIT -> {
                keys.keyUse.setDown(false);
                if (elapsed < 5) return;
                check(state.idle() && BladeMotionPlayer.pose(mc.player, 0) == null, "dangling session");
                if (elapsed >= 25) {
                    verify(mc, "exit", 7);
                    if (held != null) next(Phase.HELD_EXIT);
                    else finish(mc);
                }
            }
            case HELD_EXIT -> {
                if (held.tick(mc, state)) {
                    check(server(mc, p -> p.getOffhandItem().isEmpty()), "offhand did not return");
                    verify(mc, "held", 7);
                    finish(mc);
                }
            }
        }
    }

    private void render(RenderPlayerEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (done || take == null || mc.player != event.getEntity() || isFirstPerson()) return;
        var model = event.getRenderer().getModel();
        var pose = ((BladePoseState)model).absmod$bladePose(mc.player);
        turn = BladeThirdPerson.anchored(pose) ? model.body.yRot : null;
    }

    private void capture(RenderFrameEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (done || take == null || age == frameTick || mc.screen != null || mc.getOverlay() != null) return;
        if (!isFirstPerson() && turn == null) return;
        frameTick = age;
        String file = take + "-" + String.format(java.util.Locale.ROOT, "%03d", shot++);
        var pose = BladeMotionPlayer.pose(mc.player, mc.getTimer().getGameTimeDeltaPartialTick(false));
        long ms = System.nanoTime() / 1_000_000;
        Screenshot.grab(mc.gameDirectory, file + ".png", mc.getMainRenderTarget(), ignored -> {});
        System.out.println("PRACTICE_FRAME " + file + " tick=" + age + " millis=" + ms + " cuts=" + accepted
                + " active=" + (pose != null) + " first=" + isFirstPerson() + " hidden=" + BladeMotionPlayer.hideEffects
                + " turn=" + (isFirstPerson() ? "none" : turn));
        turn = null;
        count++;
    }
}
