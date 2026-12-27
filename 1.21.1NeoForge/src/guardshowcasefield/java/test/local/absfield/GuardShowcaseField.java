package test.local.absfield;

import com.abyssredemption.absmod.client.BladeCalibrationScreen;
import com.abyssredemption.absmod.client.CombatVisuals;
import com.abyssredemption.absmod.client.ListeningGuardView;
import com.abyssredemption.absmod.client.MineralStepHud;
import com.abyssredemption.absmod.client.MineralStepScreen;
import com.abyssredemption.absmod.client.animation.BladeMotionPlayer;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.HumanoidArm;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;

/** One fresh local world. No command permissions, connection to a server, legacy saves or player profile. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class GuardShowcaseField {
    private record Action(String label, int delay, Predicate<Minecraft> run) {}
    private final String name = System.getProperty("absmod.showcase", "");
    private final String pack = System.getProperty("absmod.showcasePack", "");
    final HumanoidArm arm = Boolean.getBoolean("absmod.showcaseLeft") ? HumanoidArm.LEFT : HumanoidArm.RIGHT;
    private final ArrayDeque<Action> queue = new ArrayDeque<>();
    private final AtomicInteger writes = new AtomicInteger();
    private final ShowcaseCombat combat = new ShowcaseCombat();
    private boolean opened, live, done, filming;
    private String photo;
    private int delay, busy, frames, lastTick = -1;

    public GuardShowcaseField() {
        check(name.matches("absmod-showcase-[0-9]{13}"), "Bad showcase launch");
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::tick);
        NeoForge.EVENT_BUS.addListener(this::frame);
        new ShowcaseRoute(this, combat).schedule();
    }

    static void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }

    static boolean server(Minecraft mc, Predicate<ServerPlayer> task) {
        var game = mc.getSingleplayerServer();
        var id = mc.player.getUUID();
        return game.submit(() -> task.test(game.getPlayerList().getPlayer(id))).join();
    }

    void act(String label, int ticks, Consumer<Minecraft> action) {
        queue.add(new Action(label, ticks, mc -> { action.accept(mc); return true; }));
    }

    void step(String label, int ticks, Consumer<ServerPlayer> action) {
        act(label, ticks, mc -> server(mc, p -> { action.accept(p); return true; }));
    }

    void until(String label, Predicate<Minecraft> test) {
        queue.add(new Action(label, 0, test));
    }

    void slot(int index) {
        act("select " + index, 5, mc -> KeyMapping.click(mc.options.keyHotbarSlots[index].getKey()));
        until("selected " + index, mc -> mc.player.getInventory().selected == index);
    }

    void photo(String label) {
        act("queue " + label, 0, mc -> photo = label);
        until("capture " + label, mc -> photo == null);
    }

    void film(boolean start) {
        act(start ? "begin reel" : "end reel", start ? 6 : 2, mc -> {
            check(mc.screen == null && mc.options.getCameraType().isFirstPerson(), "Not in first person");
            pipeline(mc);
            filming = start;
        });
    }

    private void pipeline(Minecraft mc) {
        try {
            boolean enabled = !"none".equals(pack) && !"(off)".equals(pack);
            check(enabled == CombatVisuals.conservative() && !CombatVisuals.manualSoft(), "Wrong effect policy");
            if (!"none".equals(pack)) {
                var api = Class.forName("net.irisshaders.iris.api.v0.IrisApi");
                var iris = Class.forName("net.irisshaders.iris.Iris");
                check(Boolean.valueOf(enabled).equals(api.getMethod("isShaderPackInUse").invoke(api.getMethod("getInstance").invoke(null)))
                        && Boolean.FALSE.equals(iris.getMethod("isFallback").invoke(null))
                        && pack.equals(iris.getMethod("getCurrentPackName").invoke(null)), "Iris inactive or fallback");
            }
            check(mc.player.getMainArm() == arm && mc.getCameraEntity() == mc.player && !mc.options.hideGui,
                    "Viewer changed");
            System.out.println("SHOWCASE_PIPELINE " + pack + " enabled=" + enabled + " hand=" + arm.name());
        } catch (ReflectiveOperationException problem) {
            throw new AssertionError("Cannot verify local Iris", problem);
        }
    }

    private void frame(RenderFrameEvent.Post ignored) {
        var mc = Minecraft.getInstance();
        if (!live || done || mc.player == null || mc.getOverlay() != null || photo == null && !filming) return;
        int now = mc.player.tickCount;
        if (filming && (lastTick == now || mc.screen != null)) return;
        String filename = photo;
        if (filming) {
            filename = String.format(Locale.ROOT, "take-%03d", frames++);
            lastTick = now;
        }
        photo = null;
        Screenshot.grab(mc.gameDirectory, filename + ".png", mc.getMainRenderTarget(), msg -> writes.incrementAndGet());
        var blade = mc.player.getMainHandItem();
        boolean guard = ListeningGuardView.pose(mc.player, blade, .5F) != null;
        boolean cut = BladeMotionPlayer.pose(mc.player, .5F) != null;
        System.out.printf(Locale.ROOT, "SHOWCASE_FRAME %s tick=%d nanos=%d step=%d window=%d stance=%d answer=%d guard=%b cut=%b z=%.4f%n",
                filename, now, System.nanoTime(), MineralStepHud.cooldown(), MineralStepHud.duration(),
                ListeningGuardView.stance(), ListeningGuardView.answer(), guard, cut, mc.player.getZ());
    }

    private void tick(ClientTickEvent.Post ignored) {
        if (done) return;
        var mc = Minecraft.getInstance();
        try {
            var folder = mc.gameDirectory.toPath().toRealPath();
            var save = folder.resolve("saves").resolve(name);
            if (!opened && mc.screen instanceof TitleScreen) {
                check(folder.getParent().endsWith("forge18/guard-showcase")
                        && name.equals("absmod-showcase-" + folder.getFileName())
                        && Files.isRegularFile(folder.resolve("profile.json")) && Files.notExists(save)
                        && Files.notExists(folder.resolve("config/absmod-blade-view.json")), "Not an empty QA profile");
                check(mc.getLanguageManager().getSelected().equals(System.getProperty("absmod.showcaseLang")), "Locale");
                opened = true;
                mc.options.tutorialStep = TutorialSteps.NONE;
                mc.options.pauseOnLostFocus = false;
                mc.options.autoJump().set(false);
                mc.options.mainHand().set(arm);
                mc.getWindow().setWindowed(1280, 720);
                var rules = new GameRules();
                rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
                rules.getRule(GameRules.RULE_DOMOBLOOT).set(false, null);
                rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
                rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
                mc.createWorldOpenFlows().createFreshLevel(name, new LevelSettings(name, GameType.SURVIVAL, false,
                        Difficulty.EASY, false, rules, WorldDataConfiguration.DEFAULT), new WorldOptions(34811L, false, false),
                        ctx -> ctx.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT)
                                .value().createWorldDimensions(), new TitleScreen());
                return;
            }
            var game = mc.getSingleplayerServer();
            if (!opened || game == null || mc.level == null || mc.player == null || mc.player.tickCount < 50) return;
            if (!live && (mc.getOverlay() != null || mc.screen != null)) return;
            check(!game.isPublished() && game.getPlayerCount() == 1 && game.getWorldData().getLevelName().equals(name)
                    && game.getWorldPath(LevelResource.ROOT).toRealPath().equals(save), "Not the isolated world");
            live = true;
            if (!mc.isWindowActive()) mc.setWindowActive(true);
            mc.getToasts().clear();
            combat.healthy();
            if (delay > 0) { --delay; return; }
            check(++busy < 500, "Timeout at " + mc.screen);
            if (mc.getOverlay() != null || mc.screen != null && !(mc.screen instanceof MineralStepScreen)
                    && !(mc.screen instanceof BladeCalibrationScreen)) return;
            if (queue.isEmpty()) {
                if (writes.get() != frames + 3) return;
                check(!filming && frames >= 25 && photo == null, "Short take");
                server(mc, p -> { p.server.saveEverything(true, true, true); return true; });
                System.out.println("SHOWCASE_PASS frames=" + frames + " photos=" + writes.get());
                done = true;
                mc.stop();
                return;
            }
            if (queue.getFirst().run().test(mc)) {
                busy = 0;
                delay = queue.removeFirst().delay();
            }
        } catch (Throwable error) {
            done = true;
            System.out.println("SHOWCASE_FAIL " + (queue.isEmpty() ? "finish" : queue.getFirst().label()) + " " + error);
            error.printStackTrace();
            mc.stop();
        }
    }
}
