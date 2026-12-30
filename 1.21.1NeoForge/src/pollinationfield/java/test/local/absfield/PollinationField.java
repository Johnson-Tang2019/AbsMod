package test.local.absfield;

import static org.lwjgl.glfw.GLFW.*;
import static test.local.absfield.OrchardSite.*;
import static test.local.absfield.OrchardPlan.Action.*;

import java.nio.file.Files;
import java.util.function.Function;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.BackupConfirmScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Aim and interact in the local game window. Only the integrated server can mutate the observed crops. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class PollinationField {
    private enum Phase { PREPARE, START, SOUTH, PORTRAIT, CROSS, NORTH, DETAIL, SELECT, OBSERVE, GATHER, HOMEWARD, FINISH }
    private static final String PREFIX = "orchard.absmod.";
    private final String world = System.getProperty("absmod.pollenWorld", "");
    private final String session = System.getProperty("absmod.pollenSession", "");
    private final OrchardObserver observer = new OrchardObserver();
    private final OrchardPlan steps = new OrchardPlan();
    private OrchardPlan.Step active;
    private Phase phase = Phase.PREPARE;
    private boolean started, closed, ripe, confirmed;
    private int age, expected, pictures, loading;
    private String cue = "-";

    public PollinationField() {
        check(world.matches("absmod-pollination-[0-9]{13}") && session.matches("[0-9]{13}")
                && world.endsWith(session) != MODE.copy(), "Unexpected session");
        observer.register(NeoForge.EVENT_BUS);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::tick);
        NeoForge.EVENT_BUS.addListener((ClientChatReceivedEvent.System event) -> {
            if (event.getMessage().getContents() instanceof TranslatableContents t && t.getKey().startsWith(PREFIX)) {
                String key = t.getKey().substring(PREFIX.length());
                System.out.println("POLLEN_NOTICE key=" + key + " overlay=" + event.isOverlay());
                if (event.isOverlay()) cue = cue.equals("-") ? key : cue + "+" + key;
            }
        });
    }

    private void open(Minecraft mc) throws Exception {
        var root = mc.gameDirectory.toPath().toRealPath();
        var save = root.resolve("saves").resolve(world);
        check(root.endsWith("build/season48/pollination/" + session)
                && MODE.copy() == Files.isRegularFile(save.resolve("level.dat"))
                && (!MODE.copy() || save.toRealPath().equals(save) && Files.exists(root.resolve("source.json")))
                && (MODE.copy() || Files.notExists(save)), "Expected a disposable orchard test");
        started = true;
        mc.options.pauseOnLostFocus = false;
        mc.options.fov().set(92);
        mc.options.tutorialStep = net.minecraft.client.tutorial.TutorialSteps.NONE;
        mc.getWindow().setWindowed(960, 720);
        if (MODE.copy()) {
            mc.createWorldOpenFlows().openWorld(world, () -> { throw new IllegalStateException("Closed copy unavailable"); });
            return;
        }
        var rules = new GameRules();
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
        rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
        rules.getRule(GameRules.RULE_RANDOMTICKING).set(0, null);
        mc.createWorldOpenFlows().createFreshLevel(world, new LevelSettings(world, GameType.SURVIVAL, false,
                Difficulty.NORMAL, false, rules, WorldDataConfiguration.DEFAULT), new WorldOptions(48021L, false, false),
                lookup -> lookup.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT)
                        .value().createWorldDimensions(), new TitleScreen());
    }

    private void tick(ClientTickEvent.Post event) {
        if (closed) return;
        var mc = Minecraft.getInstance();
        try {
            long window = mc.getWindow().getWindow();
            check(glfwGetWindowAttrib(window, GLFW_VISIBLE) == GLFW_FALSE
                    && glfwGetWindowAttrib(window, GLFW_FOCUSED) == GLFW_FALSE, "Expected a hidden private client");
            if (!started && mc.screen instanceof TitleScreen) open(mc);
            if (started && MODE.copy() && !confirmed && mc.screen instanceof BackupConfirmScreen prompt) {
                confirmed = true;
                String text = Component.translatable("selectWorld.backupJoinConfirmButton").getString();
                System.out.println("POLLEN_OPEN copy=" + session + " prompt=" + prompt.getClass().getSimpleName());
                prompt.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                        .filter(b -> text.equals(b.getMessage().getString())).findFirst().orElseThrow().onPress();
                return;
            }
            if (started && phase == Phase.PREPARE && ++loading > 1250)
                throw new IllegalStateException("Still opening copy " + session + " screen=" +
                        (mc.screen == null ? "-" : mc.screen.getClass().getSimpleName() + " " + mc.screen.getTitle().getString()));
            if (!started || mc.player == null || mc.level == null || mc.getSingleplayerServer() == null
                    || mc.player.tickCount < 55 || mc.getOverlay() != null || phase == Phase.PREPARE && mc.screen != null)
                return;
            var level = mc.getSingleplayerServer();
            check(level.getPlayerCount() == 1 && !level.isPublished() && world.equals(level.getWorldData().getLevelName())
                    && mc.screen == null && mc.getLanguageManager().getSelected().equals("zh_cn"), "Unexpected connection");
            if (!mc.isWindowActive()) mc.setWindowActive(true);
            check(++age < (active != null && active.action() == SUN ? 1150 : 180), "Timeout");
            advance(mc);
        } catch (Throwable failure) {
            closed = true;
            System.out.println("POLLEN_FAIL mode=" + MODE + " phase=" + phase + " age=" + age
                    + " step=" + (active == null ? "-" : active.name()) + " " + failure);
            failure.printStackTrace();
            mc.stop();
        }
    }

    private static <T> T server(Minecraft mc, Function<ServerPlayer,T> action) {
        var server = mc.getSingleplayerServer();
        var owner = mc.player.getUUID();
        return server.submit(() -> action.apply(server.getPlayerList().getPlayer(owner))).join();
    }

    private static void aim(Minecraft mc, Vec3 target) {
        var v = target.subtract(mc.player.getEyePosition());
        mc.player.setYRot((float) Math.toDegrees(Math.atan2(-v.x, v.z)));
        mc.player.setXRot((float) -Math.toDegrees(Math.atan2(v.y, v.horizontalDistance())));
    }

    private boolean approach(Minecraft mc, Vec3 position) {
        var d = position.subtract(mc.player.position()).multiply(1, 0, 1);
        if (d.horizontalDistance() >= .33) aim(mc, mc.player.getEyePosition().add(d));
        boolean stopped = d.horizontalDistance() < .33;
        mc.options.keyUp.setDown(!stopped);
        return stopped && mc.player.getDeltaMovement().horizontalDistance() < .025;
    }

    private void next(Phase value) { age = 0; phase = value; }

    private void capture(Minecraft mc, String name) {
        Screenshot.grab(mc.gameDirectory, "orchard-" + name + ".png", mc.getMainRenderTarget(), ignored -> {});
        pictures++;
    }

    private void select(Minecraft mc) {
        var command = active.action();
        var fruit = FRUIT[active.branch()];
        // Target the lowest cherry through the new lower selection, under the ordinary branch box.
        var point = active.gain() == 4 ? Vec3.atLowerCornerOf(fruit).add(.5, 3.0 / 16, 3.0 / 16)
                : Vec3.atCenterOf(fruit).add(0, command == PLANT ? .51 : .07, 0);
        aim(mc, point);
        if (age < 7 || mc.player.getInventory().selected != command.hand || !mc.player.onGround()) return;
        if (active.gain() == 2 || active.gain() == 4) capture(mc, active.name() + "-before");
        cue = "-";
        ripe = false;
        server(mc, owner -> { observer.begin(owner, active); return true; });
        if (command.use() || command == REMOVE) {
            check(mc.hitResult instanceof BlockHitResult && mc.hitResult.getType() == HitResult.Type.BLOCK,
                    "No visible branch " + mc.hitResult);
            var hit = (BlockHitResult) mc.hitResult;
            if (active.gain() == 2 || active.gain() == 4)
                check(hit.getDirection() == Direction.NORTH, "Need the north face of the branch");
            if (active.gain() == 4) {
                double height = (hit.getLocation().y - fruit.getY()) * 16;
                check(height >= 2 && height < 4, "Did not target the added lower fruit");
                System.out.println("POLLEN_HIT name=" + active.name() + " height=" + height);
            }
            check(hit.getBlockPos().equals(command == PLANT ? fruit.above() : fruit)
                    && (command != PLANT || hit.getDirection() == Direction.DOWN), "Wrong ray " + hit);
            if (command == REMOVE) {
                check(mc.gameMode.startDestroyBlock(fruit, hit.getDirection()), "Cannot break ripe branch");
                mc.gameMode.stopDestroyBlock();
            } else {
                var result = mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, hit);
                if (result.shouldSwing()) mc.player.swing(InteractionHand.MAIN_HAND);
            }
        } else if (command == REPLACE) {
            var menu = mc.player.inventoryMenu;
            check(mc.player.containerMenu == menu, "Unexpected menu");
            mc.gameMode.handleInventoryMouseClick(menu.containerId, 36 + BRUSH, SPARE, ClickType.SWAP, mc.player);
        }
        next(Phase.OBSERVE);
    }

    private void advance(Minecraft mc) {
        var p = mc.player;
        switch (phase) {
            case PREPARE -> {
                OrchardModels.inspect(mc);
                server(mc, owner -> { observer.setup(owner); return true; });
                next(Phase.START);
            }
            case START -> {
                aim(mc, new Vec3(8.5, 101.7, 8.5));
                if (age < 20 || !p.onGround()) return;
                check(p.position().distanceToSqr(HOME) < .5, "Bad standing position");
                if (age == 20) mc.getToasts().clear();
                if (age < 23) return;
                capture(mc, "begin");
                next(Phase.HOMEWARD);
            }
            case HOMEWARD -> {
                if (!approach(mc, HOME)) return;
                active = steps.sequence.poll();
                if (active == null) {
                    next(Phase.FINISH);
                    return;
                }
                mc.getToasts().clear();
                KeyMapping.click(mc.options.keyHotbarSlots[active.action().hand].getKey());
                next(active.gain() == 4 ? Phase.SOUTH : active.gain() == 2 ? Phase.NORTH : Phase.SELECT);
            }
            case SOUTH -> {
                var fruit = FRUIT[active.branch()];
                if (approach(mc, new Vec3(fruit.getX() + .5, 100, 9.85))) next(Phase.PORTRAIT);
            }
            case PORTRAIT -> {
                var fruit = FRUIT[active.branch()];
                aim(mc, Vec3.atCenterOf(fruit));
                if (age < 35) return;
                check(mc.hitResult instanceof BlockHitResult hit && hit.getBlockPos().equals(fruit)
                        && hit.getDirection() == Direction.SOUTH && marked(mc.level.getBlockState(fruit)),
                        "Need the south face of the bonus cluster");
                capture(mc, active.name() + "-south");
                next(Phase.CROSS);
            }
            case CROSS -> {
                if (approach(mc, HOME)) next(Phase.NORTH);
            }
            case NORTH -> {
                if (approach(mc, new Vec3(8.5, 100, 6.9))) next(Phase.DETAIL);
            }
            case DETAIL -> {
                var fruit = FRUIT[active.branch()];
                if (approach(mc, new Vec3(fruit.getX() + .5, 100, 7.15))) next(Phase.SELECT);
            }
            case SELECT -> select(mc);
            case OBSERVE -> {
                check(!p.isUsingItem(), "Unexpected prolonged item use");
                if (active.action() == SUN && !ripe) {
                    if (!server(mc, observer::ripe)) return;
                    ripe = true;
                    age = 0;
                }
                if (age < 10) return;
                expected = server(mc, owner -> observer.finish(owner, cue));
                var client = mc.level.getBlockState(FRUIT[active.branch()]);
                check(age(client) + (marked(client) ? 4 : 0) == active.after(), "Unsynchronized crop " + client);
                if (active.action() != GROW && active.action() != PLANT || active.name().equals("plant3"))
                    capture(mc, active.name());
                next(active.most() > 0 ? Phase.GATHER : Phase.HOMEWARD);
            }
            case GATHER -> {
                if (p.getInventory().countItem(item("dew_cherries")) == expected) {
                    mc.options.keyUp.setDown(false);
                    if (server(mc, observer::read).loose() == 0) next(Phase.HOMEWARD);
                    return;
                }
                var target = server(mc, observer::groundFruit);
                if (target != null) {
                    if (age == 1 || age % 30 == 0)
                        System.out.println("POLLEN_PATH name=" + active.name() + " age=" + age
                                + " player=" + p.position() + " fruit=" + target);
                    approach(mc, target);
                } else mc.options.keyUp.setDown(false);
            }
            case FINISH -> {
                aim(mc, new Vec3(8.5, 101.7, 8.5));
                if (age == 28) capture(mc, "final");
                if (age < 40) return;
                server(mc, owner -> { observer.complete(owner); return true; });
                closed = true;
                System.out.println("POLLEN_PASS mode=" + MODE + " owner=" + p.getUUID() + " images=" + pictures);
                mc.stop();
            }
        }
    }
}
