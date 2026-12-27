package test.local.absfield;

import com.abyssredemption.absmod.client.BladeCombatClient;
import com.abyssredemption.absmod.client.CombatVisuals;
import com.abyssredemption.absmod.client.animation.BladeMotionPlayer;
import com.abyssredemption.absmod.client.animation.BladePoseState;
import com.abyssredemption.absmod.client.animation.BladeThirdPerson;
import com.abyssredemption.absmod.item.MeowBladeItem;
import com.abyssredemption.absmod.item.Petalweaver;
import com.abyssredemption.absmod.network.BladeSwingPayload;
import com.abyssredemption.absmod.network.BladeSwingStyle;
import com.abyssredemption.absmod.network.ClientPayloadBridge;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.function.Function;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.level.BlockEvent;

/** Real client controls and one ordinary resource reload in an isolated integrated survival world. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class BladeBreakField {
    private static final BlockPos DIRT = new BlockPos(0, 101, 2);
    private final String world = System.getProperty("absmod.bladeBreakField", "");
    private final Set<UUID> ids = new HashSet<>();
    private enum Phase {
        PREPARE, START, RELOAD, HELD, RELEASE, RECOVER, PLACE, MINE, THROUGH, TURN, MIRROR,
        PASS, OFFHAND, RESTORE, REST, LEFT, SETTLE, DARK
    }
    private Phase phase = Phase.PREPARE;
    private boolean launched, done, awaiting, hold, changed, newAnchor, nativeSwing;
    private long generation, sequence;
    private int age, start, ack, lastFrame = -1, shots, reasserted, mining, overlays, extra;
    private volatile int breaks;
    private String error;
    private CompletableFuture<Void> reload;
    private int menuProbe;
    private final HeavyReloadCheck dark = Boolean.getBoolean("absmod.breakHeavyReload") ? new HeavyReloadCheck() : null;
    private Boolean anchor;

    public BladeBreakField() {
        if (world.isBlank()) return;
        check(world.matches("absmod-blade-break-[0-9]+"), "invalid world");
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(EventPriority.LOWEST, this::tick);
        bus.addListener(this::render);
        bus.addListener(this::capture);
        if (dark != null) bus.addListener(dark::notice);
        bus.addListener((ClientTickEvent.Pre event) -> {
            if (!hold || done) return;
            var key = Minecraft.getInstance().options.keyAttack;
            // Maintain one physical-hold simulation across the overlay, without synthesizing a new click.
            if (!key.isDown()) {
                key.setDown(true);
                reasserted++;
            }
        });
        bus.addListener((BlockEvent.BreakEvent event) -> {
            if (event.getPlayer() instanceof ServerPlayer && DIRT.equals(event.getPos())
                    && event.getState().is(Blocks.DIRT)) breaks++;
        });
    }

    private static void check(boolean ok, String reason) {
        if (!ok) throw new AssertionError(reason);
    }

    private void launch(Minecraft mc) {
        check(!Files.exists(mc.gameDirectory.toPath().resolve("saves").resolve(world)), "existing save");
        launched = true;
        mc.options.pauseOnLostFocus = false;
        mc.options.tutorialStep = net.minecraft.client.tutorial.TutorialSteps.NONE;
        mc.getWindow().setWindowed(1152, 768);
        var rules = new GameRules();
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        mc.createWorldOpenFlows().createFreshLevel(world, new LevelSettings(world, GameType.SURVIVAL, false,
                Difficulty.EASY, false, rules, WorldDataConfiguration.DEFAULT), new WorldOptions(5327L, false, false),
                lookup -> lookup.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT)
                        .value().createWorldDimensions(), new TitleScreen());
    }

    private static <T> T server(Minecraft mc, Function<ServerPlayer, T> op) {
        var server = mc.getSingleplayerServer();
        var id = mc.player.getUUID();
        return server.submit(() -> op.apply(server.getPlayerList().getPlayer(id))).join();
    }

    private void setup(Minecraft mc) {
        server(mc, p -> {
            var level = p.serverLevel();
            for (var pos : BlockPos.betweenClosed(-8, 99, -8, 8, 99, 8))
                level.setBlockAndUpdate(pos, Blocks.CHERRY_PLANKS.defaultBlockState());
            p.teleportTo(level, .5, 100.125, .5, Set.of(), 0, 0);
            p.getInventory().clearContent();
            var blade = BuiltInRegistries.ITEM.getOptional(Petalweaver.id("meow_blade")).orElseThrow();
            p.getInventory().setItem(0, blade.getDefaultInstance());
            if (dark != null) p.getInventory().setItem(1, HeavyReloadCheck.sword());
            p.setItemInHand(InteractionHand.OFF_HAND, Items.GLASS.getDefaultInstance());
            p.inventoryMenu.broadcastFullState();
            return true;
        });
        mc.options.setCameraType(CameraType.FIRST_PERSON);
        mc.options.mainHand().set(HumanoidArm.RIGHT);
        mc.options.broadcastOptions();
        var original = ClientPayloadBridge.swing;
        ClientPayloadBridge.swing = packet -> {
            original.accept(packet);
            try { confirm(mc, packet); }
            catch (Throwable problem) { error = "unexpected packet " + problem; }
        };
    }

    private void confirm(Minecraft mc, BladeSwingPayload packet) {
        check(awaiting && ids.add(packet.attackId()) && packet.sequence() > sequence
                && packet.playerId().equals(mc.player.getUUID()) && packet.style() == BladeSwingStyle.NORMAL
                && packet.origin().matches(mc.player, true) && active(mc), phase + " " + packet);
        sequence = packet.sequence();
        ack = age;
        awaiting = false;
        if (phase != Phase.START && phase != Phase.PASS) up(mc);
        System.out.println("BREAK_ACK " + phase + " id=" + packet.attackId() + " seq=" + sequence
                + " tick=" + ack + " held=" + hold + " arm=" + mc.player.getMainArm());
    }

    private static boolean active(Minecraft mc) {
        return BladeMotionPlayer.pose(mc.player, .5F) != null;
    }

    private static boolean equipped(Minecraft mc) {
        return mc.player.getMainHandItem().getItem() instanceof MeowBladeItem;
    }

    private static void checkHands(Minecraft mc, boolean blade) {
        check(equipped(mc) == blade && (blade ? mc.player.getOffhandItem() : mc.player.getMainHandItem()).is(Items.GLASS)
                && (blade ? mc.player.getMainHandItem() : mc.player.getOffhandItem()).getItem() instanceof MeowBladeItem,
                "client equipment");
        check(server(mc, p -> (blade ? p.getMainHandItem() : p.getOffhandItem()).getItem() instanceof MeowBladeItem
                && (blade ? p.getOffhandItem() : p.getMainHandItem()).is(Items.GLASS)), "server equipment");
    }

    private void step(Phase next) {
        phase = next;
        start = age;
        System.out.println("BREAK_PHASE " + phase + " tick=" + age);
    }

    private void down(Minecraft mc, Phase next) {
        check(!hold && !awaiting && !mc.options.keyAttack.isDown(), "unreleased key");
        checkHands(mc, true);
        check(mc.hitResult.getType() == (next == Phase.MINE ? HitResult.Type.BLOCK : HitResult.Type.MISS),
                "wrong aim " + next + " " + mc.hitResult);
        step(next);
        awaiting = next != Phase.MINE;
        hold = true;
        mc.options.keyAttack.setDown(true);
        KeyMapping.click(mc.options.keyAttack.getKey());
    }

    private void up(Minecraft mc) {
        hold = false;
        mc.options.keyAttack.setDown(false);
    }

    private void tick(ClientTickEvent.Post event) {
        if (done) return;
        var mc = Minecraft.getInstance();
        try {
            if (!launched && mc.screen instanceof TitleScreen) launch(mc);
            if (phase == Phase.DARK && mc.screen != null) {
                check(menuProbe == 2 && error == null && ids.size() == 5
                        && mc.screen.getClass().getName().equals("top.theillusivec4.curios.client.gui.CuriosScreen"),
                        "unexpected menu during heavy input " + mc.screen.getClass().getName());
                System.out.println("BREAK_CURIO normal=open dark=charge");
                finish(mc);
                return;
            }
            if (!launched || mc.player == null || mc.level == null || mc.getSingleplayerServer() == null
                    || mc.screen != null || mc.player.tickCount < 40) return;
            check(error == null, error);
            if (mc.getOverlay() != null) {
                if (phase == Phase.RELOAD) overlays++;
                if (phase == Phase.DARK) dark.overlay();
                return;
            }
            var server = mc.getSingleplayerServer();
            check(!server.isPublished() && server.getPlayerCount() == 1
                    && world.equals(server.getWorldData().getLevelName()), "wrong world");
            if (!mc.isWindowActive()) mc.setWindowActive(true);
            check(++age < 850 && age - start < 150, "timeout");
            if (age == 1) setup(mc);
            if (age >= 46) play(mc, age - start);
        } catch (Throwable problem) {
            done = true;
            System.out.println("FIELD_FAIL bladeBreak phase=" + phase + " tick=" + age + " " + problem);
            problem.printStackTrace();
            mc.stop();
        }
    }

    private void play(Minecraft mc, int elapsed) throws ReflectiveOperationException {
        var keys = mc.options;
        switch (phase) {
            case PREPARE -> {
                check(BladeMotionPlayer.isReady() && BladeCombatClient.isAvailable()
                        && mc.player.getMainArm() == HumanoidArm.RIGHT, "missing preset or channel");
                check(!active(mc), "unexpected opening pose");
                generation = BladeMotionPlayer.generation();
                down(mc, Phase.START);
            }
            case START -> {
                if (awaiting || age - ack < 3) return;
                check(hold && active(mc), "reload must interrupt a live held swing");
                step(Phase.RELOAD);
                reload = mc.reloadResourcePacks();
            }
            case RELOAD -> {
                if (!reload.isDone()) return;
                reload.join();
                check(overlays > 0 && BladeMotionPlayer.generation() > generation && BladeMotionPlayer.isReady()
                        && !BladeMotionPlayer.active(mc.player.getUUID()) && !active(mc), "reload left stale motion");
                boolean shader = CombatVisuals.conservative();
                check(shader == Boolean.getBoolean("absmod.breakShaders"), "unexpected shader mode");
                if (shader) check(Boolean.FALSE.equals(Class.forName("net.irisshaders.iris.Iris")
                        .getMethod("isFallback").invoke(null)), "shader fallback");
                System.out.println("BREAK_RELOAD old=" + generation + " new=" + BladeMotionPlayer.generation()
                        + " overlayTicks=" + overlays + " shader=" + shader);
                step(Phase.HELD);
            }
            case HELD -> {
                check(!active(mc) && ids.size() == 1, "held key attacked again after reload");
                if (elapsed == 19) up(mc);
                if (elapsed >= 25) down(mc, Phase.RELEASE);
            }
            case RELEASE -> {
                if (awaiting) return;
                check(!hold && active(mc), "released swing dropped instead of recovering");
                step(Phase.RECOVER);
            }
            case RECOVER -> {
                check(!hold && ids.size() == 2, "release created an attack");
                if (elapsed < 35) return;
                check(!active(mc), "recovery still playing");
                check(server(mc, p -> p.serverLevel().setBlockAndUpdate(DIRT, Blocks.DIRT.defaultBlockState())),
                        "test block placement");
                step(Phase.PLACE);
            }
            case PLACE -> {
                if (elapsed < 6 || !(mc.hitResult instanceof BlockHitResult block)
                        || !block.getBlockPos().equals(DIRT)) return;
                check(mc.mouseHandler.isMouseGrabbed(), "client needs focus for vanilla continuous block breaking");
                down(mc, Phase.MINE);
            }
            case MINE -> {
                check(!active(mc) && ids.size() == 2 && hold, "swing triggered during native mining");
                if (mc.gameMode.isDestroying()) {
                    mining++;
                    nativeSwing |= mc.player.swinging;
                    check(BladeThirdPerson.resolve(mc.player, mc.player.tickCount) == null, "mining stance");
                }
                if (mining == 0 || !mc.level.isEmptyBlock(DIRT) || !server(mc, p -> p.level().isEmptyBlock(DIRT))) return;
                check(breaks == 1 && nativeSwing, "missing player break or mining animation");
                int wear = server(mc, p -> p.getMainHandItem().getDamageValue());
                check(wear == 2, "expected ordinary sword wear for one dirt block, got " + wear);
                System.out.println("BREAK_DIRT mining=" + mining + " breaks=" + breaks + " wear=" + wear);
                step(Phase.THROUGH);
            }
            case THROUGH -> {
                check(!active(mc) && ids.size() == 2, "held after digging became an attack");
                if (elapsed == 18) {
                    check(mc.hitResult.getType() == HitResult.Type.MISS && keys.keyAttack.isDown(), "not holding over air");
                    up(mc);
                    keys.setCameraType(CameraType.THIRD_PERSON_FRONT);
                }
                if (elapsed >= 27) down(mc, Phase.TURN);
            }
            case TURN -> {
                if (awaiting || age - ack < 3) return;
                check(!hold && active(mc) && mc.player.getMainArm() == HumanoidArm.RIGHT, "turn timing");
                // This changes the preferred arm, not the item or the offhand. The authorized cut is already released.
                keys.mainHand().set(HumanoidArm.LEFT);
                keys.broadcastOptions();
                step(Phase.MIRROR);
            }
            case MIRROR -> {
                if (mc.player.getMainArm() != HumanoidArm.LEFT) return;
                check(!active(mc), "right-handed clip persisted on left arm");
                if (elapsed < 18) return;
                check(changed && newAnchor && server(mc, p -> p.getMainArm() == HumanoidArm.LEFT), "no left rest");
                down(mc, Phase.PASS);
            }
            case PASS -> {
                if (awaiting || age - ack < 3) return;
                check(hold && active(mc), "F test needs a live held swing");
                KeyMapping.click(keys.keySwapOffhand.getKey());
                step(Phase.OFFHAND);
            }
            case OFFHAND -> {
                if (equipped(mc)) return;
                check(!active(mc) && ids.size() == 4 && hold, "transferred swing");
                if (elapsed < 18) return;
                checkHands(mc, false);
                check(extra > 0, "no model rendered with the blade in the offhand");
                KeyMapping.click(keys.keySwapOffhand.getKey());
                step(Phase.RESTORE);
            }
            case RESTORE -> {
                check(!active(mc) && ids.size() == 4, "stale attack on return");
                if (equipped(mc)) {
                    checkHands(mc, true);
                    step(Phase.REST);
                }
            }
            case REST -> {
                check(!active(mc) && ids.size() == 4, "held key resumed before a release");
                if (elapsed == 18) {
                    check(keys.keyAttack.isDown(), "not held on restored blade");
                    up(mc);
                    keys.setCameraType(CameraType.FIRST_PERSON);
                }
                if (elapsed >= 27) down(mc, Phase.LEFT);
            }
            case LEFT -> {
                if (awaiting) return;
                check(!hold && active(mc) && mc.player.getMainArm() == HumanoidArm.LEFT, "no fresh left-handed cut");
                step(Phase.SETTLE);
            }
            case SETTLE -> {
                if (elapsed < 40) return;
                checkHands(mc, true);
                check(!hold && !active(mc) && ids.size() == 5 && breaks == 1
                        && server(mc, p -> p.getMainHandItem().getDamageValue() == 2), "final state");
                if (dark == null) finish(mc);
                else {
                    step(Phase.DARK);
                    KeyMapping.click(keys.keyHotbarSlots[1].getKey());
                }
            }
            case DARK -> {
                if (menuProbe > 0) {
                    if (menuProbe == 1 && mc.player.getInventory().selected == 0 && equipped(mc)) {
                        var binding = com.abyssredemption.absmod.client.BladeKeys.HEAVY;
                        check(binding.isDefault(), "changed heavy key");
                        menuProbe = 2;
                        KeyMapping.click(binding.getKey());
                    }
                    return;
                }
                if (!dark.tick(mc)) return;
                check(!hold && !active(mc) && ids.size() == 5 && breaks == 1
                        && server(mc, HeavyReloadCheck::unchanged), "heavy cancellation spent an attack or durability");
                menuProbe = 1;
                KeyMapping.click(keys.keyHotbarSlots[0].getKey());
            }
        }
    }

    private void finish(Minecraft mc) {
        done = true;
        System.out.println("FIELD_PASS bladeBreak acks=5 frames=" + shots + " reasserted=" + reasserted
                + " offhandModels=" + extra);
        mc.stop();
    }

    private void render(RenderPlayerEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (done || mc.player != event.getEntity() || mc.options.getCameraType().isFirstPerson()) return;
        var model = event.getRenderer().getModel();
        var pose = ((BladePoseState)model).absmod$bladePose(mc.player);
        anchor = BladeThirdPerson.anchored(pose);
        if (phase == Phase.MIRROR && mc.player.getMainArm() == HumanoidArm.LEFT) {
            changed = true;
            newAnchor |= anchor;
            if (active(mc)) error = "old right-hand action on first left-hand frame";
        }
        if ((phase == Phase.OFFHAND || phase == Phase.RESTORE) && !equipped(mc)) {
            if (anchor || active(mc)) error = "custom main-hand pose with blade in offhand";
            ++extra;
        }
    }

    private void capture(RenderFrameEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (done || age == lastFrame || mc.player == null || mc.screen != null || mc.getOverlay() != null
                || phase == Phase.PREPARE || phase == Phase.RELOAD || phase == Phase.PLACE) return;
        if (!mc.options.getCameraType().isFirstPerson() && anchor == null) return;
        lastFrame = age;
        String shot = phase.name().toLowerCase(java.util.Locale.ROOT) + "-" + age;
        long millis = System.nanoTime() / 1_000_000L;
        Screenshot.grab(mc.gameDirectory, shot + ".png", mc.getMainRenderTarget(), ignored -> {});
        System.out.println("BREAK_FRAME " + shot + " ms=" + millis + " acks=" + ids.size()
                + " arm=" + mc.player.getMainArm() + " main=" + equipped(mc) + " active=" + active(mc)
                + " anchor=" + (mc.options.getCameraType().isFirstPerson() ? "none" : anchor)
                + " down=" + mc.options.keyAttack.isDown() + " mining=" + mc.gameMode.isDestroying());
        ++shots;
        anchor = null;
    }
}
