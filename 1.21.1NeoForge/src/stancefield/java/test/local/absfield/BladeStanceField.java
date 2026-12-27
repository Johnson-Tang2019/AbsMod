package test.local.absfield;

import com.abyssredemption.absmod.client.BladeCombatClient;
import com.abyssredemption.absmod.client.CombatVisuals;
import com.abyssredemption.absmod.client.animation.BladeMotionPlayer;
import com.abyssredemption.absmod.client.animation.BladePoseState;
import com.abyssredemption.absmod.client.animation.BladeThirdPerson;
import com.abyssredemption.absmod.item.Petalweaver;
import com.abyssredemption.absmod.network.BladeSwingStyle;
import com.abyssredemption.absmod.network.ClientPayloadBridge;
import java.nio.file.Files;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.client.CameraType;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.RenderPlayerEvent;
import net.neoforged.neoforge.client.event.ViewportEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;

/** Orbit the third-person camera only. All inputs and authorized cuts still use the ordinary client/server path. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class BladeStanceField {
    private static final int Y = 204;
    private final String world = System.getProperty("absmod.stanceField", "");
    private final Set<UUID> ids = new HashSet<>();
    private final Set<String> files = new HashSet<>();
    private final boolean shaders = Boolean.getBoolean("absmod.stanceShaders");
    private final boolean continuous = Boolean.getBoolean("absmod.stanceContinuous");
    private final boolean edgeView = Boolean.getBoolean("absmod.stanceEdgeView");
    private int lastRecorded = -1;
    private int age, orbit, ackAge, hits;
    private long sequence;
    private boolean launched, done, orbiting, left, cutting;
    private Husk target;
    private String still;
    private Frame frame;

    private record Frame(boolean anchored, boolean action, boolean crouched, HumanoidArm arm, float angle,
                         float turn, float pitch, float yaw, float roll, float gait, double z) {}

    public BladeStanceField() {
        if (world.isEmpty()) return;
        check(world.matches("absmod-stance-[0-9]+"), "bad world");
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(this::tick);
        bus.addListener(this::render);
        bus.addListener(this::capture);
        bus.addListener((ViewportEvent.ComputeCameraAngles event) -> {
            if (!orbiting || done) return;
            event.setYaw(orbit);
            event.setPitch(10);
        });
        bus.addListener((LivingDamageEvent.Post event) -> {
            if (event.getEntity() == target && event.getNewDamage() > 0
                    && event.getSource().getDirectEntity() instanceof ServerPlayer player) {
                ++hits;
                System.out.println("STANCE_HIT number=" + hits + " tick=" + player.level().getGameTime()
                        + " damage=" + event.getNewDamage());
            }
        });
    }

    private static void check(boolean valid, String message) {
        if (!valid) throw new AssertionError(message);
    }

    private void start(Minecraft mc) {
        check(!Files.exists(mc.gameDirectory.toPath().resolve("saves").resolve(world)), "existing save");
        launched = true;
        mc.options.pauseOnLostFocus = false;
        mc.getWindow().setWindowed(1152, 768);
        mc.options.fov().set(56);
        mc.options.tutorialStep = net.minecraft.client.tutorial.TutorialSteps.NONE;
        mc.createWorldOpenFlows().createFreshLevel(world,
                new LevelSettings(world, GameType.SURVIVAL, false, Difficulty.EASY, false, new GameRules(),
                        WorldDataConfiguration.DEFAULT), new WorldOptions(314159L, false, false),
                lookup -> lookup.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.NORMAL)
                        .value().createWorldDimensions(), new TitleScreen());
    }

    private static void home(ServerPlayer player) {
        player.teleportTo(player.serverLevel(), .5, Y, .5, Set.of(), 0, 0);
    }

    private void setup(ServerPlayer player) {
        var level = player.serverLevel();
        for (var position : BlockPos.betweenClosed(-12, Y-1, -12, 12, Y-1, 18))
            level.setBlockAndUpdate(position, Blocks.SMOOTH_QUARTZ.defaultBlockState());
        level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, player.server);
        home(player);
        var bag = player.getInventory();
        bag.clearContent();
        bag.setItem(0, BuiltInRegistries.ITEM.getOptional(Petalweaver.id("meow_blade")).orElseThrow().getDefaultInstance());
        bag.setItem(1, Items.DIAMOND_SWORD.getDefaultInstance());
        player.inventoryMenu.broadcastFullState();
        target = EntityType.HUSK.create(level);
        target.moveTo(.5, Y, 13.5, 180, 0);
        target.setNoAi(true);
        target.setPersistenceRequired();
        target.setSilent(true);
        target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(500);
        target.getAttribute(Attributes.ARMOR).setBaseValue(0);
        target.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        target.setHealth(500);
        check(level.addFreshEntity(target), "spawn");
    }

    private void prepare(Minecraft mc) throws ReflectiveOperationException {
        check(BladeMotionPlayer.isReady() && BladeCombatClient.isAvailable(), "missing blade preset/channel");
        check(CombatVisuals.conservative() == shaders, "unexpected shader pipeline");
        if (shaders) check(Boolean.FALSE.equals(Class.forName("net.irisshaders.iris.Iris")
                .getMethod("isFallback").invoke(null)), "shader fallback");
        mc.options.setCameraType(CameraType.THIRD_PERSON_BACK);
        mc.options.hideGui = true;
        var original = ClientPayloadBridge.swing;
        ClientPayloadBridge.swing = packet -> {
            original.accept(packet);
            check(cutting && packet.playerId().equals(mc.player.getUUID()) && packet.sequence() > sequence
                    && packet.style() == BladeSwingStyle.NORMAL && ids.add(packet.attackId()), "wrong attack");
            sequence = packet.sequence();
            ackAge = age;
            System.out.println("STANCE_ACK number=" + ids.size() + " id=" + packet.attackId()
                    + " sequence=" + sequence + " hand=" + mc.player.getMainArm()
                    + " hidden=" + BladeMotionPlayer.hideEffects + " tick=" + age);
            if (ids.size() % 5 == 0) {
                mc.options.keyAttack.setDown(false);
                cutting = false;
            }
        };
        orbiting = true;
        System.out.println("STANCE_PIPELINE shaders=" + shaders);
        if (continuous) System.out.println("STANCE_TAKE from=92 through=184");
        if (edgeView) System.out.println("STANCE_EDGE angle=69 phase=196");
    }

    private void play(Minecraft mc, ServerPlayer player, int t) throws ReflectiveOperationException {
        if (t == 0) prepare(mc);
        int phase = t % 225;
        if (t >= 450) {
            if (t == 450) mc.player.getInventory().selected = 1;
            if (t == 467) still = "vanilla";
            if (t == 488) {
                player.server.submit(() -> check(hits == 10 && target.isAlive(), "wrong real hit count")).join();
                check(ids.size() == 10 && files.contains("vanilla"), "missing shots or vanilla control");
                done = true;
                System.out.println("FIELD_PASS stance cuts=" + ids.size() + " files=" + files.size());
                mc.stop();
            }
            return;
        }
        switch (phase) {
            case 0 -> {
                left = t >= 225;
                BladeMotionPlayer.hideEffects = !left;
                mc.options.mainHand().set(left ? HumanoidArm.LEFT : HumanoidArm.RIGHT);
                mc.options.broadcastOptions();
                orbit = left ? 90 : -90;
                player.server.submit(() -> {
                    home(player);
                    target.moveTo(.5, Y, 13.5, 180, 0);
                }).join();
            }
            case 16 -> still = "side";
            case 20 -> orbit = left ? 45 : -45;
            case 26 -> still = "rear";
            case 30 -> mc.options.keyUp.setDown(true);
            case 40 -> still = "walk";
            case 49 -> mc.options.keyUp.setDown(false);
            case 55 -> mc.options.keyShift.setDown(true);
            case 65 -> still = "crouch";
            case 70 -> mc.options.keyShift.setDown(false);
            case 76 -> {
                orbit = left ? 135 : -135;
                player.server.submit(() -> {
                    home(player);
                    target.moveTo(.5, Y, 2.98, 180, 0);
                }).join();
            }
            case 96 -> still = "guard";
            case 101 -> {
                check(mc.player.getMainArm() == (left ? HumanoidArm.LEFT : HumanoidArm.RIGHT), "wrong hand");
                cutting = true;
                mc.options.keyAttack.setDown(true);
            }
            case 181 -> check(!cutting && ids.size() == (left ? 10 : 5), "incomplete chain");
            // Inspect the narrowest side of the resting blade after the continuous shot has finished.
            case 189 -> { if (edgeView) orbit = left ? 69 : -69; }
            case 196 -> { if (edgeView) still = "edge"; }
            case 200 -> { if (edgeView) orbit = left ? 135 : -135; }
            case 207 -> still = "settled";
        }
    }

    private void tick(ClientTickEvent.Post event) {
        var mc = Minecraft.getInstance();
        try {
            if (!launched && mc.screen instanceof TitleScreen) start(mc);
            if (!launched || done || mc.level == null || mc.player == null || mc.screen != null
                    || mc.getOverlay() != null || mc.gameMode == null) return;
            var player = mc.getSingleplayerServer().getPlayerList().getPlayer(mc.player.getUUID());
            if (player == null) return;
            if (!mc.isWindowActive()) mc.setWindowActive(true);
            if (++age == 30) player.server.submit(() -> setup(player)).join();
            if (age >= 280) play(mc, player, age - 280);
        } catch (Throwable failure) {
            done = true;
            System.out.println("FIELD_FAIL stance tick=" + age + " " + failure);
            failure.printStackTrace();
            mc.stop();
        }
    }

    private void render(RenderPlayerEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (done || !orbiting || mc.player != event.getEntity()) return;
        var model = event.getRenderer().getModel();
        var part = left ? model.leftArm : model.rightArm;
        var pose = ((BladePoseState)model).absmod$bladePose(mc.player);
        boolean action = BladeMotionPlayer.pose(mc.player, event.getPartialTick()) != null;
        frame = new Frame(BladeThirdPerson.anchored(pose), action, mc.player.isCrouching(), mc.player.getMainArm(),
                mc.gameRenderer.getMainCamera().getYRot(), model.body.yRot, part.xRot, part.yRot, part.zRot,
                model.leftLeg.xRot, mc.player.getZ());
    }

    private void capture(RenderFrameEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (done || !orbiting || frame == null || mc.screen != null || mc.getOverlay() != null) return;
        var sample = frame;
        frame = null;
        int phase = (age - 280) % 225;
        boolean take = continuous && age < 730 && phase >= 92 && phase <= 184;
        if (take && lastRecorded == age) return;
        String name;
        if (still != null) {
            name = still;
            still = null;
        } else {
            int count = ids.size();
            int elapsed = age - ackAge;
            if (count == 0 || elapsed > (count % 5 == 0 ? 16 : 7)) {
                if (!take) return;
                // Keep true anticipation, between-cut and return frames. Never reuse a previous screenshot.
                name = "take-" + phase;
            } else {
                name = "cut" + ((count - 1) % 5 + 1) + "-" + (elapsed < 10 ? "0" : "") + elapsed;
            }
        }
        if (!name.equals("vanilla")) name = (left ? "left-" : "right-") + name;
        if (!files.add(name)) return;
        lastRecorded = age;
        long millis = System.nanoTime() / 1_000_000L;
        Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), ignored -> {});
        System.out.println("STANCE_FRAME " + name + " arm=" + sample.arm() + " orbit=" + sample.angle()
                + " anchor=" + sample.anchored() + " active=" + sample.action() + " crouch=" + sample.crouched()
                + " turn=" + sample.turn() + " pitch=" + sample.pitch() + " yaw=" + sample.yaw()
                + " roll=" + sample.roll() + " leg=" + sample.gait() + " z=" + sample.z()
                + " tick=" + age + " phase=" + phase + " millis=" + millis + " take=" + take);
    }
}
