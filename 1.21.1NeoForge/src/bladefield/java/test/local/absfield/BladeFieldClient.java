package test.local.absfield;

import static test.local.absfield.BladeField.*;

import com.abyssredemption.absmod.client.BladeCombatClient;
import com.abyssredemption.absmod.client.BladeKeys;
import com.abyssredemption.absmod.client.EffectBuffers;
import com.abyssredemption.absmod.client.animation.BladeMotionPlayer;
import com.abyssredemption.absmod.item.MeowBladeItem;
import com.abyssredemption.absmod.network.BladeSwingPayload;
import com.abyssredemption.absmod.network.BladeSwingStyle;
import com.abyssredemption.absmod.network.ClientPayloadBridge;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.ParticleStatus;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.ConnectScreen;
import net.minecraft.client.gui.screens.DisconnectedScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.multiplayer.ServerData;
import net.minecraft.client.multiplayer.resolver.ServerAddress;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.HitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderLevelStageEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.network.PacketDistributor;

/** Local inputs on the action client. The optional second client only watches the tracked player. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class BladeFieldClient {
    private static final boolean HUD_CHECK = Boolean.getBoolean("absmod.hudCheck");
    private final String pack = System.getProperty("absfield.pack", "none");
    private final boolean viewer = Boolean.getBoolean("absfield.viewer");
    private final boolean heavyFirst = !viewer && Boolean.getBoolean("absfield.heavyFirst");
    private final Set<UUID> ids = new HashSet<>();
    private Scene scene;
    private int title, joined, age, action, lastCapture, shots, lastShots, lastRender, rendered;
    private int received, afterStop, poseFrames, combo, windup, cooldown;
    private int raisedFrom, raisedThrough, privateStatuses, useAt;
    private int edgePackets, edgeTail, edgeWrong;
    private long sequence;
    private boolean sent, playing, interrupted, failed;
    private CompletableFuture<Void> reload;
    private UUID actor;
    private BladeFieldSweep sweep;
    private BladeFieldSwap swap;
    private boolean releaseSupported;

    public BladeFieldClient() {
        receive = (ignored, code) -> next(code);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, ClientTickEvent.Post.class, this::tick);
        NeoForge.EVENT_BUS.addListener(this::draw);
        NeoForge.EVENT_BUS.addListener(this::capture);
    }

    private void next(int code) {
        var mc = Minecraft.getInstance();
        if (code % 2 == 0) {
            scene = Scene.values()[code / 2];
            swap = null;
            if (sweep != null) sweep.begin(scene);
            sent = playing = interrupted = false;
            age = action = received = poseFrames = combo = windup = cooldown = raisedFrom = raisedThrough = 0;
            lastCapture = afterStop = -1;
            useAt = 12;
            lastShots = shots;
            mc.options.keyAttack.setDown(false);
            if (!viewer && (scene == Scene.INTERRUPT || scene.swapProbe())) mc.player.getInventory().selected = 0;
            mc.options.setCameraType(viewer ? CameraType.FIRST_PERSON : switch (scene) {
                case POSE -> CameraType.THIRD_PERSON_FRONT;
                case FLOW -> CameraType.THIRD_PERSON_BACK;
                case HEAVY, INTERRUPT -> heavyFirst ? CameraType.FIRST_PERSON : CameraType.THIRD_PERSON_BACK;
                default -> CameraType.FIRST_PERSON;
            });
            mc.options.hideGui = viewer ? !RELEASE_CHECK
                    : !mc.options.getCameraType().isFirstPerson() && !(HUD_CHECK && scene == Scene.FLOW);
            mc.options.particles().set(scene.left() ? ParticleStatus.MINIMAL : ParticleStatus.ALL);
            if (!viewer) {
                mc.options.mainHand().set(scene.left() ? HumanoidArm.LEFT : HumanoidArm.RIGHT);
                mc.options.broadcastOptions();
            }
            BladeMotionPlayer.hideEffects = scene == Scene.POSE;
            if (scene == Scene.FAST) reload = mc.reloadResourcePacks();
        } else {
            check(scene != null && code == scene.begin() && sent, "unexpected start");
            sent = false;
            playing = true;
            lastRender = rendered;
        }
    }

    private void observe(BladeSwingPayload p) {
        var mc = Minecraft.getInstance();
        check(playing && !sent && actor.equals(p.playerId()) && ids.add(p.attackId())
                && p.sequence() > sequence, "duplicate, late or foreign swing " + p);
        check(scene != Scene.INTERRUPT, "impact after cancelling windup");
        if (WINDUP_CHECK && scene == Scene.HEAVY) {
            check(raisedFrom > 0 && raisedFrom < action, "no rendered windup before impact");
        }
        sequence = p.sequence();
        ++received;
        var expected = scene == Scene.HEAVY ? BladeSwingStyle.HEAVY_IMPACT
                : scene == Scene.DARK ? BladeSwingStyle.DARK : BladeSwingStyle.NORMAL;
        check(p.style() == expected, "style " + p.style() + " in " + scene);
        var owner = mc.level.getPlayerByUUID(actor);
        check(owner != null, "missing tracked player");
        boolean armed = owner.getMainHandItem().getItem() instanceof MeowBladeItem;
        var sample = BladeMotionPlayer.pose(owner, 0);
        if (swap != null) swap.ack(owner, p.attackId(), action, sample != null);
        check(armed || scene == Scene.SWAP && sample == null, "blade motion after change");
        System.out.println("BLADE_ACK " + scene + " id=" + p.attackId() + " sequence=" + sequence
                + " style=" + p.style() + " clientTick=" + action + " delta=" + (mc.level.getGameTime() - p.startedTick())
                + " interval=" + p.intervalTicks() + " sampled=" + (sample != null) + " armed=" + armed);
    }

    /** Observe the packaged handler after it runs. Older builds have no release channel at all. */
    @SuppressWarnings("unchecked")
    private void watchRelease() throws ReflectiveOperationException {
        java.lang.reflect.Field bridge;
        try {
            bridge = ClientPayloadBridge.class.getField("release");
        } catch (NoSuchFieldException legacy) {
            System.out.println("BLADE_RELEASE_HOOK viewer=" + viewer + " available=false");
            return;
        }
        var handler = (Consumer<Object>) bridge.get(null);
        Consumer<Object> watcher = packet -> {
            handler.accept(packet);
            if (scene != Scene.FRESH_SWAP || !playing || sent) return;
            try {
                var playerId = (UUID) packet.getClass().getMethod("playerId").invoke(packet);
                var attackId = (UUID) packet.getClass().getMethod("attackId").invoke(packet);
                var owner = Minecraft.getInstance().level.getPlayerByUUID(playerId);
                check(actor.equals(playerId) && owner != null, "foreign release");
                swap.release(attackId, action, BladeMotionPlayer.pose(owner, 0) != null);
            } catch (ReflectiveOperationException error) {
                throw new IllegalStateException("Cannot inspect blade release", error);
            }
        };
        bridge.set(null, watcher);
        releaseSupported = true;
        System.out.println("BLADE_RELEASE_HOOK viewer=" + viewer + " available=true");
    }

    /** Report receipt only after the installed handler runs. No test cue modifies combat or animation state. */
    @SuppressWarnings("unchecked")
    private void watchWindup() throws ReflectiveOperationException {
        if (!viewer) {
            var handler = ClientPayloadBridge.status;
            ClientPayloadBridge.status = packet -> {
                handler.accept(packet);
                if (scene != Scene.INTERRUPT || !playing || sent || edgePackets > 0 || packet.windupTicks() <= 0) return;
                ++edgePackets;
                System.out.println("BLADE_WINDUP_OWNER INTERRUPT tick=" + action + " remaining=" + packet.windupTicks());
                PacketDistributor.sendToServer(new Cue(ENTER_WINDUP - packet.windupTicks()));
            };
            return;
        }
        // Older jars used by the standard scenes lack the public windup channel.
        var bridge = ClientPayloadBridge.class.getField("windup");
        var handler = (Consumer<Object>) bridge.get(null);
        Consumer<Object> watcher = packet -> {
            handler.accept(packet);
            if (scene != Scene.INTERRUPT || !playing || sent) return;
            try {
                var id = (UUID) packet.getClass().getMethod("playerId").invoke(packet);
                long source = (long) packet.getClass().getMethod("tick").invoke(packet);
                int remaining = (int) packet.getClass().getMethod("remaining").invoke(packet);
                var mc = Minecraft.getInstance();
                var owner = mc.level.getPlayerByUUID(id);
                check(actor.equals(id) && owner != null, "foreign windup");
                float distance = mc.player.distanceTo(owner);
                boolean pose = BladeMotionPlayer.pose(owner, 0) != null;
                System.out.println("BLADE_WINDUP_REMOTE INTERRUPT index=" + ++edgePackets + " tick=" + action
                        + " source=" + source + " remaining=" + remaining + " distance=" + distance + " pose=" + pose);
                if (edgePackets == 1) {
                    check(remaining > 0 && remaining < 12 && distance < 32 && pose, "no late-entry anticipation");
                    PacketDistributor.sendToServer(new Cue(EXIT_WINDUP - remaining));
                } else {
                    check(edgePackets == 2 && remaining == 0 && distance >= 33 && distance <= 35 && !pose,
                            "missing or duplicate outside cancellation");
                }
            } catch (ReflectiveOperationException error) {
                throw new IllegalStateException("Cannot inspect windup", error);
            }
        };
        bridge.set(null, watcher);
    }

    private void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        try {
            if (mc.screen instanceof DisconnectedScreen) {
                mc.stop();
                return;
            }
            if (mc.screen instanceof TitleScreen && ++title == 22) {
                mc.options.pauseOnLostFocus = false;
                String address = "127.0.0.1:" + PORT;
                ConnectScreen.startConnecting(new TitleScreen(), mc, ServerAddress.parseString(address),
                        new ServerData("Blade field", address, ServerData.Type.OTHER), false, null);
            }
            if (mc.player == null || mc.level == null || mc.gameMode == null || failed) return;
            if (reload != null) {
                if (!reload.isDone()) return;
                reload.join();
                reload = null;
                System.out.println("BLADE_RELOADED " + scene);
            }
            if (playing && !sent && mc.screen != null)
                throw new IllegalStateException("unexpected menu " + mc.screen.getClass().getName() + " at " + action);
            if (mc.screen != null || mc.getOverlay() != null) return;
            // Keep only this test instance's virtual focus while the other real client is foreground.
            if (!mc.isWindowActive()) mc.setWindowActive(true);
            mc.getToasts().clear();
            mc.gui.getChat().clearMessages(false);
            if (scene == null) {
                if (++joined == 36) {
                    check(BladeCombatClient.isAvailable(), "production attack channel unavailable");
                    if (SWEEP_CHECK) sweep = new BladeFieldSweep(mc);
                    var handler = ClientPayloadBridge.swing;
                    ClientPayloadBridge.swing = p -> {
                        handler.accept(p);
                        observe(p);
                    };
                    if (FRESH_TEST) watchRelease();
                    if (WINDUP_EDGE) watchWindup();
                    if (viewer && WINDUP_CHECK) {
                        var statusHandler = ClientPayloadBridge.status;
                        ClientPayloadBridge.status = p -> {
                            statusHandler.accept(p);
                            if (p.windupTicks() != 0 || p.cooldownSeconds() != 0 || RELEASE_CHECK && p.slot() >= 0)
                                ++privateStatuses;
                        };
                    }
                    BladeDelay.install(mc.getConnection().getConnection(), viewer ? VIEWER : DUELIST);
                    PacketDistributor.sendToServer(new Cue(JOIN));
                }
                return;
            }
            if (sweep != null) sweep.sample(mc, action);
            if (sent) return;
            var owner = mc.level.players().stream().filter(p -> DUELIST.equals(p.getScoreboardName())).findFirst().orElse(null);
            if (!playing) {
                check(++age < 300, "preparation timeout " + scene);
                if (age < 23 || rendered == 0 || owner == null) return;
                if (!BuiltInRegistries.ITEM.getKey(owner.getMainHandItem().getItem()).getPath().equals(scene.blade)
                        || owner.getMainArm() != (scene.left() ? HumanoidArm.LEFT : HumanoidArm.RIGHT)) return;
                if (scene.glass()) check(owner.getOffhandItem().is(Items.GLASS), "offhand");
                scene.verifyMastery(owner.getMainHandItem());
                if (scene.swapProbe()) swap = new BladeFieldSwap(scene, viewer, owner);
                if (!viewer && scene == Scene.COVER) check(mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.BLOCK,
                        "no wall under crosshair");
                actor = owner.getUUID();
                pipeline();
                sent = true;
                PacketDistributor.sendToServer(new Cue(scene.setup()));
                return;
            }
            check(owner != null && owner.isAlive(), "actor");
            ++action;
            if (!viewer) inputs(mc);
            if (WINDUP_CHECK && scene.heavy()) {
                var status = BladeCombatClient.visibleStatus(mc);
                if (viewer) check(privateStatuses == 0 && status.windupTicks() == 0 && status.cooldownSeconds() == 0,
                        "private combat state leaked to viewer");
                if (scene == Scene.INTERRUPT && action >= 20) {
                    check(status.windupTicks() == 0 && BladeMotionPlayer.pose(owner, .5F) == null,
                            "pose outlived cancelled windup at " + action);
                }
            }
            if (action >= scene.hold + 38) {
                verify(owner);
                BladeDelay.report(mc.getConnection().getConnection(), scene);
                sent = true;
                PacketDistributor.sendToServer(new Cue(scene.begin()));
            }
        } catch (Throwable problem) {
            failed = true;
            System.out.println("BLADE_FAIL client " + scene + " " + problem);
            problem.printStackTrace();
            mc.stop();
        }
    }

    private void inputs(Minecraft mc) {
        if (swap != null) {
            // Wait out the first recovery. The second legal press precedes the switch by two ticks.
            if (action == 6 || action == 46) mc.options.keyAttack.setDown(true);
            if (action == 8 || action == 48) mc.options.keyAttack.setDown(false);
            if (action == 48) swap.switchSlot(mc.player, action);
            if (action == 68) afterStop = received;
            return;
        }
        if (scene == Scene.VANILLA) {
            if (action == 6) {
                check(mc.hitResult instanceof net.minecraft.world.phys.EntityHitResult hit
                        && hit.getEntity() instanceof net.minecraft.world.entity.animal.IronGolem
                        && mc.player.getAttackStrengthScale(.5F) == 1, "diamond sword aim or strength");
                KeyMapping.click(mc.options.keyAttack.getKey());
            }
        } else if (scene.heavy()) {
            if (action == 6 || action == 36) {
                System.out.println("BLADE_HEAVY key=" + BladeKeys.HEAVY.getKey().getName() + " tick=" + action);
                KeyMapping.click(BladeKeys.HEAVY.getKey());
            }
            // Interrupt through the ordinary use key. Keep the same sword visible on both clients.
            if (scene == Scene.INTERRUPT && (action == useAt || action == useAt + 3)) {
                int pending = BladeCombatClient.visibleStatus(mc).windupTicks();
                // In the delayed release probe, allow up to two more ticks to see the actual raised blade.
                if (action == useAt && RELEASE_CHECK && raisedFrom == 0 && action < 14) {
                    useAt++;
                    return;
                }
                if (action == useAt) check(pending > 0 && raisedFrom > 0, "no active windup to interrupt");
                mc.options.keyUse.setDown(action == useAt);
                System.out.println("BLADE_USE tick=" + action + " down=" + mc.options.keyUse.isDown() + " pending=" + pending);
            }
        } else {
            if (action == 6) mc.options.keyAttack.setDown(true);
            if (scene == Scene.SWAP && action == 15) mc.player.getInventory().selected = 1;
            if (action == scene.hold + 6) mc.options.keyAttack.setDown(false);
        }
        if (action == (scene == Scene.SWAP ? 20 : scene.hold + 12)) afterStop = received;
        if (action > 6 && action < scene.hold + 6 && !scene.heavy() && scene != Scene.VANILLA
                && !mc.options.keyAttack.isDown())
            interrupted = true;
        var status = BladeCombatClient.visibleStatus(mc);
        combo = Math.max(combo, status.comboStacks());
        windup = Math.max(windup, status.windupTicks());
        cooldown = Math.max(cooldown, status.cooldownSeconds());
    }

    private void verify(Player owner) throws ReflectiveOperationException {
        check(rendered > lastRender && shots > lastShots && !interrupted, "capture or key interruption " + scene);
        if (scene == Scene.COVER) check(received == 0 && poseFrames == 0, "wall bypass");
        else if (scene == Scene.VANILLA) check(received == 0 && poseFrames == 0
                && owner.getMainHandItem().is(Items.DIAMOND_SWORD), "custom motion on diamond sword");
        else if (scene == Scene.INTERRUPT) check(received == 0 && raisedFrom > 0 && raisedThrough < 20
                && !Minecraft.getInstance().options.keyUse.isDown(), "failed to cancel active windup");
        else check(received > 0 && poseFrames > 0, "missing movement " + scene);
        if (scene == Scene.HEAVY) check(received == 1, "heavy count");
        if (scene.heavy()) check(viewer || (windup > 0 && cooldown > 0), "heavy cooldown");
        if (WINDUP_EDGE && scene == Scene.INTERRUPT) {
            if (viewer) System.out.println("BLADE_WINDUP_TAIL INTERRUPT frames=" + edgeTail + " wrongFrames=" + edgeWrong);
            check(viewer ? edgePackets == 2 && edgeTail > 0 && edgeWrong == 0 : edgePackets == 1,
                    "incomplete windup delivery or lingering pose");
        }
        if (WINDUP_CHECK && scene.heavy()) {
            check(raisedFrom > 0 && raisedThrough > raisedFrom && privateStatuses == 0, "windup not visible");
            System.out.println("BLADE_WINDUP " + scene + " from=" + raisedFrom + " through=" + raisedThrough
                    + " viewer=" + viewer + " privateLeaks=" + privateStatuses);
        }
        if (scene == Scene.FLOW) check(received >= 20 && (viewer || combo >= 20), "combo " + combo);
        if (scene == Scene.POSE) check(received >= 5, "short slash sequence");
        if (scene == Scene.SWAP) check(owner.getMainHandItem().is(Items.DIAMOND_SWORD), "swap");
        if (swap != null) swap.verify(releaseSupported);
        if (sweep != null) sweep.verify(viewer);
        if (!viewer) check(afterStop == received, "additional confirmations after stop " + scene);
        check(BladeMotionPlayer.pose(owner, .5F) == null, "recovery " + scene);
        pipeline();
        System.out.println("BLADE_VIEW_PASS " + scene + " count=" + received + " poses=" + poseFrames + " rendered="
                + (rendered - lastRender) + " frames=" + (shots - lastShots) + " combo=" + combo
                + " windup=" + windup + " cooldown=" + cooldown + " fxHidden=" + BladeMotionPlayer.hideEffects);
    }

    private void pipeline() throws ReflectiveOperationException {
        check(BladeMotionPlayer.isReady(), "motion preset");
        boolean enabled = !pack.equals("none") && !pack.equals("(off)");
        if (!pack.equals("none")) {
            var api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
            var iris = Class.forName("net.irisshaders.iris.Iris");
            check(Boolean.valueOf(enabled).equals(api.getMethod("isShaderPackInUse").invoke(api.getMethod("getInstance").invoke(null)))
                    && Boolean.FALSE.equals(iris.getMethod("isFallback").invoke(null))
                    && pack.equals(iris.getMethod("getCurrentPackName").invoke(null)), "wrong shader or fallback " + pack);
        } else check(!net.neoforged.fml.ModList.get().isLoaded("iris")
                && !net.neoforged.fml.ModList.get().isLoaded("sodium"), "unclean control profile");
        var particles = Minecraft.getInstance().options.particles().get();
        check(particles == (scene.left() ? ParticleStatus.MINIMAL : ParticleStatus.ALL), "particle setting " + scene);
        if (!LEGACY) {
            var visuals = Class.forName("com.abyssredemption.absmod.client.CombatVisuals");
            boolean conservative = (boolean) visuals.getMethod("conservative").invoke(null);
            boolean reduced = (boolean) visuals.getMethod("reduced").invoke(null);
            System.out.println("BLADE_VISUALS " + scene + " conservative=" + conservative + " reduced=" + reduced);
            check(conservative == enabled, "wrong shader response " + pack);
            check(reduced == (particles == ParticleStatus.MINIMAL), "wrong particle response " + pack);
        }
        System.out.println("BLADE_PIPELINE " + scene + " pack=" + pack + " hand=" + (scene.left() ? "LEFT" : "RIGHT")
                + " particles=" + particles);
    }

    private void draw(RenderLevelStageEvent event) {
        if (event.getStage() != RenderLevelStageEvent.Stage.AFTER_PARTICLES || ++rendered != 1) return;
        var source = Minecraft.getInstance().renderBuffers().bufferSource();
        var effects = EffectBuffers.immediate(source);
        check(effects.getClass() == MultiBufferSource.BufferSource.class, "effects not immediate");
        System.out.println("BLADE_BUFFERS actual=" + source.getClass().getName() + " isolated=" + (source != effects));
    }

    private void capture(RenderFrameEvent.Post event) {
        if (!playing || sent || failed || action == 0) return;
        var mc = Minecraft.getInstance();
        if (mc.level == null || mc.screen != null || mc.getOverlay() != null) return;
        var owner = mc.level.getPlayerByUUID(actor);
        if (owner == null) return;
        var pose = BladeMotionPlayer.pose(owner, event.getPartialTick().getGameTimeDeltaPartialTick(false));
        if (WINDUP_EDGE && scene == Scene.INTERRUPT && viewer && edgePackets == 2) {
            ++edgeTail;
            if (pose != null) ++edgeWrong;
        }
        if (swap != null) swap.frame(owner, action, pose != null);
        if (pose != null) ++poseFrames;
        if (scene == Scene.SWAP && owner.getMainHandItem().is(Items.DIAMOND_SWORD))
            check(pose == null, "blade pose remaining after vanilla swap");
        if (lastCapture == action) return;
        boolean record = switch (scene) {
            case START, POSE, DARK, FAST -> action >= 4 && action <= 38;
            case HEAVY, INTERRUPT -> action >= 5 && action <= 37;
            case FLOW -> action == 5 || (action >= 71 && action <= 106);
            case SWAP, VANILLA -> action >= 4 && action <= 24;
            case STAGE_SWAP, HISTORY_SWAP, FRESH_SWAP -> action >= 5 && action <= 17 || action >= 43 && action <= 72;
            case COVER -> action == 10 || action == 17;
        };
        if (!record && (action < scene.hold + 30 || action > scene.hold + 33)) return;
        if (WINDUP_CHECK && scene.heavy() && received == 0 && pose != null) {
            check(action >= 6 && (scene != Scene.INTERRUPT || action < 20), "unexpected pose timing " + action);
            if (raisedFrom == 0) raisedFrom = action;
            raisedThrough = action;
        }
        if (scene == Scene.SWAP) {
            boolean armed = owner.getMainHandItem().getItem() instanceof MeowBladeItem;
            check(armed || owner.getMainHandItem().is(Items.DIAMOND_SWORD), "unexpected swap item");
            System.out.println("BLADE_SWAP tick=" + action + " armed=" + armed + " pose=" + (pose != null));
        }
        if (!viewer && scene == Scene.HEAVY) {
            boolean first = mc.options.getCameraType().isFirstPerson();
            boolean detached = mc.gameRenderer.getMainCamera().isDetached();
            boolean hud = !mc.options.hideGui;
            check(first == heavyFirst && detached != first && hud == first, "wrong heavy camera or HUD");
            var status = BladeCombatClient.visibleStatus(mc);
            System.out.println("BLADE_HEAVY_CAMERA tick=" + action + " first=" + first + " detached=" + detached
                    + " hud=" + hud + " windup=" + status.windupTicks() + " cooldown=" + status.cooldownSeconds());
        }
        if (RELEASE_CHECK && viewer) {
            check(!mc.options.hideGui && privateStatuses == 0 && BladeCombatClient.visibleStatus(mc).slot() < 0,
                    "unexpected observer status or hidden GUI");
            System.out.println("BLADE_OBSERVER " + scene + " tick=" + action + " gui=true private=0");
        }
        if (HUD_CHECK && !viewer && (scene == Scene.START || scene == Scene.FLOW || scene.heavy() || scene == Scene.VANILLA)) {
            check(!mc.options.hideGui, "combat HUD is hidden in " + scene);
            var info = BladeCombatClient.visibleStatus(mc);
            var viewport = mc.getWindow();
            System.out.println("BLADE_HUD " + scene + " tick=" + action + " width=" + viewport.getGuiScaledWidth()
                    + " height=" + viewport.getGuiScaledHeight() + " slot=" + info.slot() + " stacks=" + info.comboStacks()
                    + " windup=" + info.windupTicks() + " cooldown=" + info.cooldownSeconds());
        }
        lastCapture = action;
        ++shots;
        String file = String.format(java.util.Locale.ROOT, "%02d-%s-%03d.png", scene.ordinal() + 1,
                scene.name().toLowerCase(java.util.Locale.ROOT), action);
        System.out.println("BLADE_FRAME " + scene + " name=" + file + " sequence=" + sequence + " frame=" + rendered
                + " pose=" + (pose != null) + " millis=" + System.nanoTime() / 1_000_000L);
        Screenshot.grab(mc.gameDirectory, file, mc.getMainRenderTarget(), ignored -> {});
    }
}
