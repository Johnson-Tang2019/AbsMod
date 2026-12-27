package test.local.absfield;

import static com.abyssredemption.absmod.growth.BladeColor.*;
import static com.abyssredemption.absmod.network.BladeSwingStyle.*;

import com.abyssredemption.absmod.client.BladeColorScreen;
import com.abyssredemption.absmod.client.BladeColorSelection;
import com.abyssredemption.absmod.growth.BladeColor;
import com.abyssredemption.absmod.network.BladeSwingStyle;
import java.util.HashSet;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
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

/** Exercise the actual table, right click, palette, combat and reload flows on one disposable save. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class BladeColorField {
    private record Step(String name, int delay, Predicate<Minecraft> task) {}
    private final String name = System.getProperty("absmod.bladeColorField", "");
    private final boolean reopen = Boolean.getBoolean("absmod.bladeColorReopen");
    private final boolean compact = Boolean.getBoolean("absfield.compact");
    private final ColorChecks audit = new ColorChecks();
    private final ColorCuts effects = new ColorCuts();
    private final ArrayDeque<Step> steps = new ArrayDeque<>();
    private final Set<String> shots = new HashSet<>();
    private final AtomicInteger written = new AtomicInteger();
    private boolean opened, backup, done;
    private int busy, wait;
    private String shot;

    public BladeColorField() {
        check(name.matches("absmod-blade-color-[0-9]{13}"), "Expected a blade-color test world");
        var bus = NeoForge.EVENT_BUS;
        // Queue outside the gap between the combat and Curios Post listeners.
        // Both consumers must see the same input edge on the next tick.
        bus.addListener(net.neoforged.bus.api.EventPriority.LOWEST, this::tick);
        bus.addListener(this::frame);
        bus.addListener(audit::damage);
        bus.addListener(effects::orbit);
        act("setup", 45, mc -> server(mc, p -> audit.setup(p, reopen)));
        act("bind", 5, effects::bind);
        if (reopen) second();
        else first();
        steps.addLast(new Step("write images", 2, mc -> written.get() == shots.size()));
        act("save", 20, mc -> {
            check(mc.screen == null && shot == null && mc.player.onGround(), "Expected an idle player");
            server(mc, p -> {
                check(p.containerMenu == p.inventoryMenu, "Menu still open");
                p.server.saveEverything(true, true, true);
            });
            System.out.println("COLOR_PASS reopen=" + reopen + " frames=" + shots.size());
        });
        act("close", 0, mc -> {
            done = true;
            System.out.println("COLOR_CLOSED");
            mc.stop();
        });
    }

    private void first() {
        // Hold the last ingredient during the actual workbench interaction.
        slot(8);
        server("craft", audit::craft);
        state("crafted", ORIGINAL, 0);
        menu("01-locked", ORIGINAL, ORIGINAL, 0);
        fight("02-base", ORIGINAL, NORMAL);
        attune(0, ORIGINAL, 1);
        menu("03-dawn", ORIGINAL, DAWN, 1);
        fight("04-dawn", DAWN, NORMAL);
        attune(1, DAWN, 3);
        menu("05-ember", DAWN, EMBER, 3);
        fight("06-ember", EMBER, NORMAL);
        attune(2, EMBER, 15);
        menu("07-tide", EMBER, TIDE, 15);
        fight("08-tide", TIDE, NORMAL);
        menu("09-cycle", TIDE, AURORA, 15);
        fight("10-cycle", AURORA, NORMAL);
        fight("11-dark", AURORA, DARK);
        fight("12-impact", AURORA, HEAVY_IMPACT);
        state("saved", AURORA, 15);
    }

    private void second() {
        state("reloaded", AURORA, 15);
        fight("13-reloaded", AURORA, NORMAL);
        menu("14-previous", AURORA, AURORA, 15);
        menu("15-restored", AURORA, ORIGINAL, 15);
        fight("16-restored", ORIGINAL, NORMAL);
        state("cleared", ORIGINAL, 15);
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

    private void slot(int slot) {
        act("slot " + slot, 9, mc -> {
            check(mc.screen == null, "Cannot select while in a menu");
            KeyMapping.click(mc.options.keyHotbarSlots[slot].getKey());
        });
    }

    private void state(String label, BladeColor chosen, int mask) {
        act("state " + label, 6, mc -> {
            check(BladeColorSelection.current(mc) == chosen, "Live selection " + label);
            server(mc, p -> audit.checkState(p, label, chosen, mask, false));
        });
    }

    private void use(boolean sneak) {
        if (sneak) act("sneak", 6, mc -> mc.options.keyShift.setDown(true));
        act("use", 9, mc -> {
            check(mc.screen == null && mc.player.onGround() && mc.player.isShiftKeyDown() == sneak
                    && mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.MISS, "Use must target air");
            KeyMapping.click(mc.options.keyUse.getKey());
            System.out.println("COLOR_USE " + (sneak ? "attune" : "palette"));
        });
        if (sneak) act("release", 6, mc -> mc.options.keyShift.setDown(false));
    }

    private void swap() {
        act("swap", 10, mc -> KeyMapping.click(mc.options.keySwapOffhand.getKey()));
    }

    private void attune(int index, BladeColor selected, int mask) {
        slot(index + 3);
        swap();
        steps.addLast(new Step("cooldown", 1, mc -> {
            var game = mc.getSingleplayerServer();
            var id = mc.player.getUUID();
            return game.submit(() -> ColorChecks.ready(game.getPlayerList().getPlayer(id))).join();
        }));
        use(true);
        swap();
        server("attuned", p -> audit.checkState(p, "tune-" + (index + 1), selected, mask, true));
    }

    private void menu(String label, BladeColor current, BladeColor choice, int mask) {
        slot(0);
        use(false);
        steps.addLast(new Step("waiting for " + label, 7, mc -> mc.screen instanceof BladeColorScreen));
        act("check " + label, 2, mc -> {
            check(!compact || mc.screen.width == 320 && mc.screen.height == 240, "Not compact");
            ColorControls.checkRows(mc, label + "-before", current, mask);
            server(mc, p -> audit.before(p, choice));
        });
        if (current != choice)
            act("click " + label, 10, mc -> ColorControls.click(mc, 250, 39 + 25 * choice.id()));
        act("confirm " + label, 2, mc -> {
            ColorControls.checkRows(mc, label, choice, mask);
            server(mc, p -> audit.after(p, choice, current != choice));
            shot = label;
        });
        steps.addLast(new Step("actual frame " + label, 1, mc -> shot == null));
        act("close menu", 9, mc -> ColorControls.click(mc, 252, 203));
        state(label, choice, mask);
    }

    private void fight(String label, BladeColor color, BladeSwingStyle style) {
        slot(style == NORMAL ? 1 : 2);
        int count = style == NORMAL ? 5 : 1;
        server("target", audit::target);
        act("camera " + label, 12, mc -> effects.aim(mc, label, color, style, count));
        act("strike " + label, 1, effects::strike);
        steps.addLast(new Step("finish " + label, 5, effects::complete));
        act("recover", 16, mc -> {
            effects.stop(mc);
            server(mc, p -> audit.retire(p, label, count));
        });
    }

    private void frame(RenderFrameEvent.Post event) {
        if (!opened || done) return;
        var mc = Minecraft.getInstance();
        if (mc.getOverlay() != null || mc.player == null || mc.level == null) return;
        try {
            var label = shot == null ? effects.frame(mc) : shot;
            if (label == null) return;
            check(shots.add(label), "Duplicate shot " + label);
            Screenshot.grab(mc.gameDirectory, label + ".png", mc.getMainRenderTarget(), ignored -> written.incrementAndGet());
            System.out.println("COLOR_FRAME " + label);
            shot = null;
        } catch (Throwable ex) {
            done = true;
            mc.options.keyAttack.setDown(false);
            System.out.println("COLOR_FAIL frame " + ex);
            ex.printStackTrace();
            mc.stop();
        }
    }

    private void tick(ClientTickEvent.Post event) {
        if (done) return;
        var mc = Minecraft.getInstance();
        try {
            var folder = mc.gameDirectory.toPath().toRealPath();
            var save = folder.resolve("saves").resolve(name);
            if (!opened && mc.screen instanceof TitleScreen) {
                check(folder.getParent().endsWith("forge18/blade-color") && name.equals("absmod-blade-color-" + folder.getFileName())
                        && Files.isRegularFile(folder.resolve("profile.json")) && Files.exists(save) == reopen,
                        "Expected an isolated test profile");
                check(mc.getLanguageManager().getSelected().equals(System.getProperty("absmod.bladeColorLanguage")), "Wrong language");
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
                    rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
                    rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
                    mc.createWorldOpenFlows().createFreshLevel(name, new LevelSettings(name, GameType.SURVIVAL,
                            false, Difficulty.EASY, false, rules, WorldDataConfiguration.DEFAULT),
                            new WorldOptions(26019L, false, false), lookup -> lookup.lookupOrThrow(Registries.WORLD_PRESET)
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
            if (mc.screen != null && !(mc.screen instanceof BladeColorScreen)) {
                if (++busy >= 100) throw new AssertionError("Unexpected menu " + mc.screen);
                return;
            }
            if (!mc.isWindowActive()) mc.setWindowActive(true);
            mc.getToasts().clear();
            effects.ensure();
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
            mc.options.keyAttack.setDown(false);
            System.out.println("COLOR_FAIL " + (steps.isEmpty() ? "exit" : steps.getFirst().name()) + " " + error);
            error.printStackTrace();
            mc.stop();
        }
    }
}
