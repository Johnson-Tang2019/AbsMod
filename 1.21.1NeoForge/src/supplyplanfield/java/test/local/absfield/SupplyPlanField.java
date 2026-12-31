package test.local.absfield;

import static test.local.absfield.SupplyChecks.Bill.*;
import test.local.absfield.SupplyChecks.Bill;

import com.abyssredemption.absmod.client.CommissionScreen;
import com.abyssredemption.absmod.client.SupplyPlanScreen;
import com.abyssredemption.absmod.client.TemperingScreen;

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
import net.minecraft.world.phys.HitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Two real game starts, one isolated player, no direct writes to any tracked goal. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class SupplyPlanField {
    private record Step(String name, int delay, Predicate<Minecraft> task) {}
    private final String name = System.getProperty("absmod.supplyPlanField", "");
    private final boolean reopen = Boolean.getBoolean("absmod.supplyPlanReopen");
    private final boolean compact = Boolean.getBoolean("absfield.compact");
    private final SupplyChecks audit = new SupplyChecks();
    private final ArrayDeque<Step> steps = new ArrayDeque<>();
    private final SupplyViews frames = new SupplyViews();
    private boolean opened, backup, done;
    private int busy, wait;
    private String shot;

    public SupplyPlanField() {
        check(name.matches("absmod-supply-plan-[0-9]{13}"), "Expected a supply-plan test world");
        NeoForge.EVENT_BUS.addListener(this::tick);
        NeoForge.EVENT_BUS.addListener(this::frame);
        act("setup", 32, mc -> server(mc, p -> {
            if (!reopen) {
                SupplyChecks.setup(p);
                p.teleportTo(p.serverLevel(), p.getX(), p.getY(), p.getZ(), 0, -20);
            }
            audit.remember(p);
        }));
        if (reopen) second();
        else first();
        steps.addLast(new Step("inspect shots", 0, mc -> frames.audit()));
        act("save", 25, mc -> {
            check(mc.screen == null && shot == null && mc.player.onGround(), "Expected safe shutdown");
            server(mc, p -> {
                check(p.containerMenu == p.inventoryMenu, "Menu still open");
                p.server.saveEverything(true, true, true);
            });
            System.out.println("SUP_LIST_PASS reopen=" + reopen);
        });
        act("close", 0, mc -> {
            done = true;
            System.out.println("SUP_LIST_CLOSED");
            mc.stop();
        });
    }

    private void first() {
        state("old", NONE, false);
        guide();
        view("empty", NONE, false, false, 1);
        photo("01-empty");
        click(248, 199);
        temper();
        server("unopened", audit::unopened);
        route();
        click(50, 198);
        server("original", audit::original);
        click(50, 198);
        click(50, 198);
        click(106, 97);
        state("preview", NONE, false);
        photo("02-step");
        keep(BLADE);
        server("replayed", audit::replay);
        state("kept", BLADE, false);
        photo("03-kept");
        click(233, 198);
        hud("04-missing", BLADE, false);
        guide();
        server("stale overview", audit::rememberClear);
        view("split", BLADE, false, false, 1);
        photo("05-split");
        click(240, 36);
        view("filtered", BLADE, false, true, 1);
        photo("06-filter");
        server("take samples", p -> audit.refill(p, true));
        view("ready", BLADE, true, false, 1);
        state("ready", BLADE, false);
        photo("07-ready");
        click(248, 199);
        hud("08-ready", BLADE, true);
        guide();
        server("stow samples", p -> audit.refill(p, false));
        view("depleted", BLADE, false, false, 1);
        click(248, 199);
        server("substitute", p -> audit.replace(p, true));
        state("upgraded", BLADE, false);
        server("restore", p -> audit.replace(p, false));
        pin(true);
        pin(false);
        temper();
        route();
        click(50, 198);
        click(142, 97);
        state("beforeSum", BLADE, false);
        click(246, 97);
        state("summed", BLADE, true);
        keep(NINE);
        server("stale", audit::stale);
        state("nine", NINE, true);
        click(233, 198);
        guide();
        view("first", NINE, false, false, 1);
        photo("11-nine");
        click(186, 199);
        view("next", NINE, false, false, 2);
        act("page down", 6, mc -> SupplyControls.page(mc, true));
        view("last", NINE, false, false, 3);
        photo("12-last");
        act("wheel", 6, mc -> SupplyControls.wheel(mc, 1));
        view("wheel", NINE, false, false, 2);
        act("page up", 6, mc -> SupplyControls.page(mc, false));
        view("back", NINE, false, false, 1);
        click(248, 199);
        temper();
        route();
        click(50, 198);
        click(278, 43);
        server("switched", audit::switched);
        click(278, 43);
        select(STAFF, "staff");
        click(278, 43);
        select(GUN, "gun");
        photo("13-gun");
        click(171, 199);
        state("removed", NONE, true);
        click(18, 43);
        click(18, 43);
        select(BOW, "bow");
        click(233, 198);
        guide();
        view("dark", BOW, false, false, 1);
        photo("14-dark");
        click(248, 199);
        state("saved", BOW, true);
        hud("15-bow", BOW, false);
    }

    private void second() {
        state("restored", BOW, true);
        hud("16-restored", BOW, false);
        guide();
        view("restored", BOW, false, false, 1);
        photo("17-restored");
        click(51, 199);
        view("cleared", NONE, false, false, 1);
        photo("18-cleared");
        click(248, 199);
        state("cleared", NONE, true);
        hud("19-final", NONE, false);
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

    private void server(String label, Consumer<ServerPlayer> action) {
        act(label, 12, mc -> server(mc, action));
    }

    private void state(String label, Bill bill, boolean viewed) {
        server(label, p -> audit.checkPlan(p, label, bill, viewed, false));
    }

    private void slot(int slot) {
        act("slot " + slot, 9, mc -> {
            check(mc.screen == null, "Cannot select while in a menu");
            KeyMapping.click(mc.options.keyHotbarSlots[slot].getKey());
        });
    }

    private void open(int index, Class<?> type) {
        slot(index);
        boolean sneak = index == 0;
        if (sneak) act("sneak", 5, mc -> mc.options.keyShift.setDown(true));
        act("use " + type.getSimpleName(), 6, mc -> {
            check(mc.screen == null && mc.player.onGround() && mc.player.getInventory().selected == index
                    && mc.player.isShiftKeyDown() == sneak && mc.hitResult != null
                    && mc.hitResult.getType() == HitResult.Type.MISS, "Wrong stance");
            KeyMapping.click(mc.options.keyUse.getKey());
            System.out.println("SUP_LIST_OPEN " + type.getSimpleName());
        });
        steps.addLast(new Step("waiting " + type.getSimpleName(), 9, mc -> {
            mc.options.keyShift.setDown(false);
            if (!type.isInstance(mc.screen)) return false;
            check(!compact || mc.screen.width == 320 && mc.screen.height == 240, "Not the compact view");
            return true;
        }));
    }

    private void temper() { open(0, TemperingScreen.class); }
    private void guide() { open(5, SupplyPlanScreen.class); }
    private void route() { click(270, 73); }
    private void click(int x, int y) {
        act("click " + x + "/" + y, 12, mc -> SupplyControls.click(mc, x, y));
    }

    private void keep(Bill bill) {
        click(126, 199);
        act("saved " + bill, 4, mc -> SupplyControls.kept(mc, bill));
    }

    private void select(Bill bill, String name) {
        if (bill.convert) click(41, 165);
        click(50, 198);
        click(106, 97);
        keep(bill);
        state(name, bill, true);
    }

    private void swapPaper() {
        slot(6);
        act("swap", 10, mc -> KeyMapping.click(mc.options.keySwapOffhand.getKey()));
    }

    private void pin(boolean track) {
        swapPaper();
        open(5, CommissionScreen.class);
        click(244, 12);
        act("survey chapter", 12, SupplyControls::openSurvey);
        act("survey signal", 12, mc -> SupplyControls.toggleSignal(mc, track));
        act("close", 15, mc -> mc.screen.onClose());
        swapPaper();
        slot(5);
        String label = track ? "pinned" : "unpinned";
        server(label, p -> audit.checkPlan(p, label, BLADE, false, track));
        hud(track ? "09-pin" : "10-return", BLADE, false);
    }

    private void view(String name, Bill bill, boolean ready, boolean filter, int page) {
        act("list " + name, 4, mc -> SupplyControls.view(mc, name, bill, ready, filter, page));
    }

    private void hud(String label, Bill bill, boolean ready) {
        act("HUD refresh", 44, mc -> check(mc.screen == null, "Menu still open"));
        act("HUD " + label, 4, mc -> SupplyControls.hud(mc, label, bill, ready));
        photo(label);
    }

    private void photo(String label) {
        act("request " + label, 0, mc -> shot = label);
        steps.addLast(new Step("frame " + label, 0, mc -> shot == null));
    }

    private void frame(RenderFrameEvent.Post event) {
        if (done || shot == null) return;
        var mc = Minecraft.getInstance();
        if (mc.getOverlay() != null) return;
        if (mc.screen == null) frames.capture(mc, shot, !shot.equals("19-final"));
        else Screenshot.grab(mc.gameDirectory, shot + ".png", mc.getMainRenderTarget(), ignored -> {});
        System.out.println("SUP_LIST_FRAME " + shot);
        shot = null;
    }

    private void tick(ClientTickEvent.Post event) {
        if (done) return;
        var mc = Minecraft.getInstance();
        try {
            var folder = mc.gameDirectory.toPath().toRealPath();
            var save = folder.resolve("saves").resolve(name);
            if (!opened && mc.screen instanceof TitleScreen) {
                check(folder.getParent().endsWith("season25/supply-plan") && name.equals("absmod-supply-plan-" + folder.getFileName())
                        && Files.isRegularFile(folder.resolve("profile.json")) && Files.exists(save) == reopen,
                        "Expected an isolated test profile");
                check(mc.getLanguageManager().getSelected().equals(System.getProperty("absmod.supplyPlanLanguage")), "Wrong language");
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
                            new WorldOptions(25019L, false, false), lookup -> lookup.lookupOrThrow(Registries.WORLD_PRESET)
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
            if (mc.getOverlay() != null) return;
            if (mc.screen != null && !(mc.screen instanceof CommissionScreen || mc.screen instanceof TemperingScreen
                    || mc.screen instanceof SupplyPlanScreen)) {
                if (++busy >= 100) throw new AssertionError("Unexpected menu " + mc.screen);
                return;
            }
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
            mc.options.keyShift.setDown(false);
            System.out.println("SUP_LIST_FAIL " + (steps.isEmpty() ? "exit" : steps.getFirst().name()) + " " + error);
            error.printStackTrace();
            mc.stop();
        }
    }
}
