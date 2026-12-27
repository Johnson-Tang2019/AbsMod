package test.local.absfield;

import com.abyssredemption.absmod.client.ListeningGuardView;
import com.abyssredemption.absmod.client.MineralStepHud;
import com.abyssredemption.absmod.client.MineralStepScreen;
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
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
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

/** Standalone client QA. Only the disposable world created by listening_guard.py is accepted. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class GuardField {
    private record Action(String name, int delay, Predicate<Minecraft> task) {}
    private final String name = System.getProperty("absmod.guardField", "");
    private final boolean reopen = Boolean.getBoolean("absmod.guardRestore");
    private final ArrayDeque<Action> steps = new ArrayDeque<>();
    private int wait, busy;
    private String photo;
    private boolean opened, done, confirmation;

    public GuardField() {
        check(name.matches("absmod-guard-[0-9]{13}"), "Invalid listening guard session");
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::tick);
        NeoForge.EVENT_BUS.addListener(this::frame);
        var route = new GuardRoute(this);
        if (reopen) route.restore();
        else route.schedule();
    }

    static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    static boolean server(Minecraft mc, Predicate<ServerPlayer> task) {
        var game = mc.getSingleplayerServer();
        var id = mc.player.getUUID();
        return game.submit(() -> task.test(game.getPlayerList().getPlayer(id))).join();
    }

    void act(String label, int delay, Consumer<Minecraft> task) {
        steps.addLast(new Action(label, delay, mc -> { task.accept(mc); return true; }));
    }

    void until(String label, Predicate<Minecraft> task) {
        steps.addLast(new Action(label, 0, task));
    }

    void step(String label, int delay, Consumer<ServerPlayer> task) {
        act(label, delay, mc -> server(mc, p -> { task.accept(p); return true; }));
    }

    void slot(int index) {
        act("select " + index, 5, mc -> KeyMapping.click(mc.options.keyHotbarSlots[index].getKey()));
        until("selected " + index, mc -> mc.player.getInventory().selected == index);
    }

    static void release(Minecraft mc) {
        mc.options.keyUse.setDown(false);
        mc.options.keyAttack.setDown(false);
        mc.options.keyShift.setDown(false);
    }

    void photo(String label) { photoWhen(label, mc -> true); }

    void photoWhen(String label, Predicate<Minecraft> condition) {
        until("request " + label, mc -> {
            if (!condition.test(mc)) return false;
            photo = label;
            return true;
        });
        until("capture " + label, mc -> photo == null);
    }

    private void frame(RenderFrameEvent.Post event) {
        if (photo == null || done) return;
        var mc = Minecraft.getInstance();
        if (mc.getOverlay() != null || mc.screen != null && !(mc.screen instanceof MineralStepScreen)) return;
        Screenshot.grab(mc.gameDirectory, photo + ".png", mc.getMainRenderTarget(), ignored -> {});
        boolean posing = ListeningGuardView.pose(mc.player, mc.player.getMainHandItem(), .5F) != null;
        System.out.println("GUARD_FRAME " + photo + " camera=" + mc.options.getCameraType()
                + " stance=" + ListeningGuardView.stance() + " answer=" + ListeningGuardView.answer()
                + " remaining=" + ListeningGuardView.cooldown() + " step=" + MineralStepHud.cooldown()
                + " visual=" + posing);
        photo = null;
    }

    private void tick(ClientTickEvent.Post event) {
        if (done) return;
        var mc = Minecraft.getInstance();
        try {
            var folder = mc.gameDirectory.toPath().toRealPath();
            var save = folder.resolve("saves").resolve(name);
            if (!opened && mc.screen instanceof TitleScreen) {
                check(folder.getParent().endsWith("season32/listening-guard") && name.equals("absmod-guard-" + folder.getFileName())
                        && Files.isRegularFile(folder.resolve("profile.json")) && Files.exists(save) == reopen,
                        "Expected a clean listening guard session");
                check(mc.getLanguageManager().getSelected().equals(System.getProperty("absmod.guardLanguage")), "Wrong locale");
                opened = true;
                mc.options.tutorialStep = TutorialSteps.NONE;
                mc.options.pauseOnLostFocus = false;
                mc.options.autoJump().set(false);
                mc.getWindow().setWindowed(960, 720);
                if (reopen) {
                    check(save.toRealPath().equals(save) && Files.isRegularFile(folder.resolve("first.log")), "Unknown save");
                    mc.createWorldOpenFlows().openWorld(name, () -> { throw new AssertionError("Cannot reopen guard world"); });
                    return;
                }
                var rules = new GameRules();
                rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
                rules.getRule(GameRules.RULE_DOMOBLOOT).set(false, null);
                rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
                rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
                mc.createWorldOpenFlows().createFreshLevel(name, new LevelSettings(name, GameType.SURVIVAL,
                        false, Difficulty.EASY, false, rules, WorldDataConfiguration.DEFAULT),
                        new WorldOptions(32099L, false, false), lookup -> lookup.lookupOrThrow(Registries.WORLD_PRESET)
                                .getOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new TitleScreen());
                return;
            }
            if (opened && reopen && !confirmation && mc.screen instanceof BackupConfirmScreen screen) {
                check(save.toRealPath().equals(save) && Files.isRegularFile(folder.resolve("first.log")), "Unexpected save");
                confirmation = true;
                var text = Component.translatable("selectWorld.backupJoinConfirmButton").getString();
                screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                        .filter(b -> text.equals(b.getMessage().getString())).findFirst().orElseThrow().onPress();
                return;
            }
            var game = mc.getSingleplayerServer();
            if (!opened || game == null || mc.level == null || mc.player == null || mc.player.tickCount < (reopen ? 8 : 45)) return;
            check(!game.isPublished() && game.getPlayerCount() == 1 && game.getWorldData().getLevelName().equals(name)
                    && game.getWorldPath(LevelResource.ROOT).toRealPath().equals(save), "Outside the disposable world");
            if (mc.getOverlay() != null || mc.screen != null && !(mc.screen instanceof MineralStepScreen)) return;
            if (!mc.isWindowActive()) mc.setWindowActive(true);
            mc.getToasts().clear();
            if (wait > 0) { --wait; return; }
            if (steps.isEmpty()) {
                done = true;
                release(mc);
                check(photo == null, "Missing final capture");
                server(mc, p -> { p.server.saveEverything(true, true, true); return true; });
                System.out.println("GUARD_PASS");
                mc.stop();
                return;
            }
            var stage = steps.getFirst();
            check(++busy < 450, "Timeout " + stage.name());
            if (stage.task().test(mc)) {
                busy = 0;
                wait = stage.delay();
                steps.removeFirst();
            }
        } catch (Throwable error) {
            release(mc);
            done = true;
            System.out.println("GUARD_FAIL " + (steps.isEmpty() ? "exit" : steps.getFirst().name()) + " " + error);
            error.printStackTrace();
            mc.stop();
        }
    }
}
