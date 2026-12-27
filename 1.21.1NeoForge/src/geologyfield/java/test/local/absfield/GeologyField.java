package test.local.absfield;

import com.abyssredemption.absmod.client.CatJournalScreen;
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
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.storage.LevelResource;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Standalone client QA. Only the disposable world created by geology.py is accepted. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class GeologyField {
    private record Action(String name, int delay, Predicate<Minecraft> task) {}
    private final String name = System.getProperty("absmod.geologyField", "");
    private final boolean reopen = Boolean.getBoolean("absmod.geologyReopen");
    private final ArrayDeque<Action> steps = new ArrayDeque<>();
    private int wait, busy;
    private String photo;
    private boolean opened, confirmation, done;

    public GeologyField() {
        check(name.equals("absmod-ores-1798356492826"), "Invalid geology source");
        NeoForge.EVENT_BUS.addListener(this::tick);
        NeoForge.EVENT_BUS.addListener(this::frame);
        new GeologyRoute(this).schedule(reopen);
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
        mc.options.keyUp.setDown(false);
    }

    void photo(String label) {
        act("request " + label, 0, mc -> photo = label);
        until("capture " + label, mc -> photo == null);
    }

    private void frame(RenderFrameEvent.Post event) {
        if (photo == null || done) return;
        var mc = Minecraft.getInstance();
        if (mc.getOverlay() != null || mc.screen != null && !(mc.screen instanceof CatJournalScreen)) return;
        Screenshot.grab(mc.gameDirectory, photo + ".png", mc.getMainRenderTarget(), ignored -> {});
        System.out.println("GEOLOGY_FRAME " + photo);
        photo = null;
    }

    private void tick(ClientTickEvent.Post event) {
        if (done) return;
        var mc = Minecraft.getInstance();
        try {
            var folder = mc.gameDirectory.toPath().toRealPath();
            var save = folder.resolve("saves").resolve(name);
            if (!opened && mc.screen instanceof TitleScreen) {
                check(folder.getParent().endsWith("season38/geology")
                        && folder.getFileName().toString().equals(System.getProperty("absmod.geologySession"))
                        && Files.isRegularFile(folder.resolve("origin.json"))
                        && Files.isRegularFile(folder.resolve("profile.json")) && Files.isDirectory(save),
                        "Expected a clean geology session");
                check(mc.getLanguageManager().getSelected().equals(System.getProperty("absmod.geologyLanguage")), "Wrong locale");
                opened = true;
                mc.options.tutorialStep = TutorialSteps.NONE;
                mc.options.pauseOnLostFocus = false;
                mc.options.autoJump().set(false);
                mc.getWindow().setWindowed(960, 720);
                check(save.toRealPath().equals(save) && Files.isRegularFile(folder.resolve(reopen ? "first.log" : "origin.json")),
                        "Unknown geology world");
                mc.createWorldOpenFlows().openWorld(name, () -> { throw new AssertionError("Cannot open geology world"); });
                return;
            }
            if (opened && !confirmation && mc.screen instanceof BackupConfirmScreen screen) {
                check(save.toRealPath().equals(save) && Files.isRegularFile(folder.resolve(reopen ? "first.log" : "origin.json")), "Unexpected save");
                confirmation = true;
                var text = Component.translatable("selectWorld.backupJoinConfirmButton").getString();
                screen.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                        .filter(b -> text.equals(b.getMessage().getString())).findFirst().orElseThrow().onPress();
                return;
            }
            var game = mc.getSingleplayerServer();
            if (!opened || game == null || mc.level == null || mc.player == null || mc.player.tickCount < 45) return;
            check(!game.isPublished() && game.getPlayerCount() == 1 && game.getWorldData().getLevelName().equals(name)
                    && game.getWorldPath(LevelResource.ROOT).toRealPath().equals(save), "Outside the disposable world");
            if (mc.getOverlay() != null || mc.screen != null && !(mc.screen instanceof CatJournalScreen)) return;
            if (!mc.isWindowActive()) mc.setWindowActive(true);
            mc.getToasts().clear();
            if (wait > 0) { --wait; return; }
            if (steps.isEmpty()) {
                done = true;
                release(mc);
                check(photo == null, "Missing final capture");
                server(mc, p -> { p.server.saveEverything(true, true, true); return true; });
                System.out.println("GEOLOGY_PASS reopen=" + reopen);
                mc.stop();
                return;
            }
            var stage = steps.getFirst();
            check(++busy < 1500, "Timeout " + stage.name());
            if (stage.task().test(mc)) {
                busy = 0;
                wait = stage.delay();
                steps.removeFirst();
            }
        } catch (Throwable error) {
            release(mc);
            done = true;
            System.out.println("GEOLOGY_FAIL " + (steps.isEmpty() ? "exit" : steps.getFirst().name()) + " " + error);
            error.printStackTrace();
            mc.stop();
        }
    }
}
