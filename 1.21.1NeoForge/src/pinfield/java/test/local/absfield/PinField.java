package test.local.absfield;

import static test.local.absfield.PinState.*;

import com.abyssredemption.absmod.commission.JourneyLog;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.BackupConfirmScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraft.world.phys.HitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Two real game starts, one isolated player, no direct writes to any tracked goal. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class PinField {
    private record Step(String name, int delay, Predicate<Minecraft> task) {}
    private final String name = System.getProperty("absmod.pinField", "");
    private final boolean reopen = Boolean.getBoolean("absmod.pinReopen");
    private final boolean compact = Boolean.getBoolean("absfield.compact");
    private final PinUi ui = new PinUi();
    private final PinViews frames = new PinViews();
    private final ArrayDeque<Step> steps = new ArrayDeque<>();
    private boolean opened, backup, done;
    private int signals, busy, wait;

    public PinField() {
        check(name.matches("absmod-pin-[0-9]{13}"), "Expected a new pin session");
        NeoForge.EVENT_BUS.addListener(this::tick);
        NeoForge.EVENT_BUS.addListener(this::signal);
        act("layout", 0, mc -> PinUi.checkLayout());
        if (reopen) second();
        else first();
        steps.addLast(new Step("read screenshots", 0, mc -> frames.audit()));
        act("save", 20, mc -> {
            check(signals == (reopen ? 1 : 0), "Unexpected survey signals");
            server(mc, p -> p.server.saveEverything(true, true, true));
            System.out.println("PIN_PASS reopen=" + reopen + " signals=" + signals);
        });
        act("close", 0, mc -> {
            done = true;
            System.out.println("PIN_CLOSED");
            mc.stop();
        });
    }

    private void first() {
        act("prepare", 36, mc -> server(mc, PinState::setup));
        verify("empty", NONE, false, false);
        photo("01-idle", false);
        open();
        verify("board", NONE, true, false);
        act("reward preview", 4, mc -> {
            PinUi.preview(mc, false);
            PinUi.click(mc, 206, 161);
            PinUi.preview(mc, true);
        });
        click(244, 12);
        for (int i = 0; i < JourneyLog.PAGES.size(); ++i) {
            int page = i;
            act("chapter " + i, 2, mc -> ui.recordActions(mc, page));
        }
        // Exercise both sides of the extended action boundary through the real menu.
        tab(21);
        select(127, false);
        verify("tint", 127, true, false);
        select(128, false);
        verify("chime", 128, true, false);
        replay(383);
        verify("extended-stale", 128, true, false);
        select(128, true);
        verify("extended-clear", NONE, true, false);
        select(131, false);
        verify("harmony", 131, true, false);
        select(131, true);
        verify("last-clear", NONE, true, false);
        tab(0);
        closed(0);
        verify("completed", NONE, true, false);
        tab(4);
        select(SIGNAL, false);
        verify("signal", SIGNAL, true, false);
        photo("02-signal", false);
        detail(SIGNAL, "03-129", SIGNAL, false);
        replay(128 + SIGNAL);
        verify("repeated", SIGNAL, true, false);
        select(OPAL, false);
        verify("opal", OPAL, true, false);
        replay(256 + SIGNAL);
        verify("stale", OPAL, true, false);
        tab(6);
        select(DRAW, false);
        verify("draw", DRAW, true, false);
        photo("04-draw", false);
        detail(DRAW, "05-141", DRAW, false);
        select(DRAW, true);
        verify("cancel", NONE, true, false);
        click(244, 12);
        act("back to board", 2, mc -> PinUi.preview(mc, false));
        close();
        verify("untracked", NONE, false, false);
        photo("06-cancel", false);
        open();
        click(244, 12);
        tab(6);
        select(DRAW, false);
        close();
        verify("tracked", DRAW, false, false);
        photo("07-hud", true);
        act("F1 hide", 10, mc -> PinUi.f1(mc, true));
        verify("hidden", DRAW, false, false);
        photo("08-hidden", false);
        act("F1 show", 10, mc -> PinUi.f1(mc, false));
        verify("shown", DRAW, false, false);
        photo("09-shown", true);
        act("enter Nether", 55, mc -> server(mc, p -> PinState.travel(p, p.server.getLevel(Level.NETHER))));
        verify("nether", DRAW, false, false);
        photo("10-nether", true);
        act("leave Nether", 55, mc -> server(mc, p -> PinState.travel(p, p.server.overworld())));
        verify("home", DRAW, false, false);
        open();
        click(244, 12);
        tab(4);
        select(SIGNAL, false);
        close();
        verify("saved", SIGNAL, false, false);
        photo("11-saved", true);
    }

    private void second() {
        verify("reopen", SIGNAL, false, false);
        photo("12-restored", true);
        open();
        click(244, 12);
        tab(4);
        verify("restored", SIGNAL, true, false);
        close();
        slot(1);
        verify("ready", SIGNAL, false, false);
        photo("13-ready", true);
        use("vein_lens");
        verify("cleared", NONE, false, true);
        photo("14-cleared", false);
        slot(0);
        open();
        click(244, 12);
        tab(4);
        verify("earned", NONE, true, true);
        photo("15-earned", false);
        closed(SIGNAL);
        verify("refused", NONE, true, true);
        detail(SIGNAL, "16-129", NONE, true);
        close();
        verify("final", NONE, false, true);
    }

    static void check(boolean ok, String message) {
        if (!ok) throw new AssertionError(message);
    }

    private static void server(Minecraft mc, Consumer<ServerPlayer> action) {
        var game = mc.getSingleplayerServer();
        var owner = mc.player.getUUID();
        game.submit(() -> action.accept(game.getPlayerList().getPlayer(owner))).join();
    }

    private void act(String label, int after, Consumer<Minecraft> action) {
        steps.addLast(new Step(label, after, mc -> { action.accept(mc); return true; }));
    }

    private void verify(String label, int expected, boolean menu, boolean finished) {
        act(label, 3, mc -> {
            if (menu) PinUi.board(mc);
            else check(mc.screen == null, "Unexpected screen");
            PinUi.status(mc, label, expected);
            server(mc, p -> PinState.verify(p, label, expected, !label.equals("empty"), finished, menu));
        });
    }

    private void use(String path) {
        act("use " + path, 32, mc -> {
            check(mc.screen == null && mc.player.onGround() && !mc.player.isShiftKeyDown()
                    && mc.player.getMainHandItem().is(net.minecraft.core.registries.BuiltInRegistries.ITEM
                    .getOptional(id(path)).orElseThrow()) && mc.player.getOffhandItem().is(Items.PAPER)
                    && mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.MISS, "Expected main hand air use");
            KeyMapping.click(mc.options.keyUse.getKey());
            System.out.println("PIN_USE " + path);
        });
    }

    private void open() { use("field_guide"); }

    private void slot(int slot) {
        act("slot " + slot, 42, mc -> {
            check(mc.screen == null, "Cannot change hotbar in a menu");
            KeyMapping.click(mc.options.keyHotbarSlots[slot].getKey());
            System.out.println("PIN_SLOT " + slot);
        });
    }

    private void close() {
        act("close board", 24, mc -> PinUi.board(mc).onClose());
    }

    private void click(int x, int y) {
        act("click " + x + "/" + y, 5, mc -> PinUi.click(mc, x, y));
    }

    private void tab(int page) {
        act("chapter " + (page + 1), 5, mc -> ui.tab(mc, page));
    }

    private void select(int index, boolean remove) {
        act("select " + index, 30, mc -> PinUi.select(mc, index, remove));
    }

    private void closed(int index) {
        act("closed " + index, 6, mc -> PinUi.closed(mc, index));
        replay(PinUi.wire(index, false));
    }

    private void replay(int action) {
        act("repeat " + action, 22, mc -> PinUi.replay(mc, action));
    }

    private void detail(int index, String shot, int expected, boolean finished) {
        click(110, 63 + 23 * (index % 6));
        act("check " + shot, 2, mc -> PinUi.detail(mc, index));
        verify(shot, expected, true, finished);
        photo(shot, false);
        click(236, 202);
        tab(index / 6);
    }

    private void photo(String label, boolean visible) {
        act("capture " + label, 4, mc -> frames.capture(mc, label, visible));
    }

    private void signal(ClientChatReceivedEvent.System event) {
        if (event.getMessage().getContents() instanceof TranslatableContents text
                && text.getKey().equals("survey.absmod.lens.signal")) {
            ++signals;
            System.out.println("PIN_SIGNAL " + event.getMessage().getString());
        }
    }

    private void tick(ClientTickEvent.Post event) {
        if (done) return;
        var mc = Minecraft.getInstance();
        try {
            var folder = mc.gameDirectory.toPath().toRealPath();
            var save = folder.resolve("saves").resolve(name);
            if (!opened && mc.screen instanceof TitleScreen) {
                check(folder.getParent().endsWith("season23/pin") && name.equals("absmod-pin-" + folder.getFileName())
                        && Files.isRegularFile(folder.resolve("profile.json")) && Files.exists(save) == reopen,
                        "Expected an isolated test profile");
                check(mc.getLanguageManager().getSelected().equals(System.getProperty("absmod.pinLanguage")), "Wrong language");
                opened = true;
                mc.options.tutorialStep = TutorialSteps.NONE;
                mc.options.pauseOnLostFocus = false;
                mc.getWindow().setWindowed(compact ? 960 : 1320, compact ? 720 : 816);
                if (reopen) {
                    check(save.toRealPath().equals(save) && Files.isRegularFile(folder.resolve("first.log")),
                            "Expected the initial test save");
                    mc.createWorldOpenFlows().openWorld(name, () -> { throw new AssertionError("Cannot reopen test save"); });
                } else {
                    var rules = new GameRules();
                    rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
                    mc.createWorldOpenFlows().createFreshLevel(name, new LevelSettings(name, GameType.SURVIVAL,
                            false, Difficulty.PEACEFUL, false, rules, WorldDataConfiguration.DEFAULT),
                            new WorldOptions(23019L, false, false), lookup -> lookup.lookupOrThrow(Registries.WORLD_PRESET)
                                    .getOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new TitleScreen());
                }
                return;
            }
            if (reopen && opened && !backup && mc.screen instanceof BackupConfirmScreen dialog) {
                check(save.toRealPath().equals(save) && Files.isRegularFile(folder.resolve("first.log")), "Not a test copy");
                String message = Component.translatable("selectWorld.backupJoinConfirmButton").getString();
                var button = dialog.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                        .filter(b -> message.equals(b.getMessage().getString())).findFirst().orElseThrow();
                backup = true;
                button.onPress();
                return;
            }
            var game = mc.getSingleplayerServer();
            if (!opened || game == null || mc.level == null || mc.player == null || mc.player.tickCount < 50) return;
            check(!game.isPublished() && game.getPlayerCount() == 1 && name.equals(game.getWorldData().getLevelName())
                    && game.getWorldPath(LevelResource.ROOT).toRealPath().equals(save), "Not the disposable solo world");
            if (mc.screen != null && !(mc.screen instanceof com.abyssredemption.absmod.client.CommissionScreen)) return;
            if (!mc.isWindowActive()) mc.setWindowActive(true);
            mc.getToasts().clear();
            if (wait > 0) { --wait; return; }
            var step = steps.getFirst();
            check(++busy < 300, "Timeout " + step.name());
            if (step.task().test(mc)) {
                steps.removeFirst();
                busy = 0;
                wait = step.delay();
            }
        } catch (Throwable error) {
            done = true;
            System.out.println("PIN_FAIL " + (steps.isEmpty() ? "exit" : steps.getFirst().name()) + " " + error);
            error.printStackTrace();
            mc.stop();
        }
    }
}
