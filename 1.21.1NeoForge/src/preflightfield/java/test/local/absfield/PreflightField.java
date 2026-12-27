package test.local.absfield;

import static test.local.absfield.PreflightPages.*;
import static test.local.absfield.PreflightScenario.*;

import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.ItemStack;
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
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Real client item use, vanilla book interactions and server-side guards in a fresh private world. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class PreflightField {
    private record Step(String label, int delay, Predicate<Minecraft> run) {}
    private final String world = System.getProperty("absmod.preflightField", "");
    private final String locale = System.getProperty("absmod.preflightLocale", "");
    private final ArrayDeque<Step> steps = new ArrayDeque<>();
    private final PreflightScenario server = new PreflightScenario();
    private final List<String> hints = new ArrayList<>();
    private boolean opened, done;
    private int delay, waiting;
    private PreflightPages reading;

    public PreflightField() {
        check(world.matches("absmod-preflight-[0-9]{13}") && List.of("zh_cn", "en_us").contains(locale), "Invalid field request");
        NeoForge.EVENT_BUS.addListener(this::tick);
        NeoForge.EVENT_BUS.addListener(this::hint);
        action("setup", 25, mc -> withOwner(mc, server::setup));
        for (var scene : Scene.values()) visit(scene);
        for (var altar : Altar.values()) {
            action("altar " + altar, 8, mc -> withOwner(mc, p -> server.attempt(p, altar)));
            action("hint " + altar, 2, mc -> check(hints.size() == altar.ordinal() + 1
                    && hints.getLast().equals("moonveil.absmod." + altar.hint), "Incorrect ritual hint " + altar + " " + hints));
        }
        action("summon", 10, mc -> withOwner(mc, server::summon));
        action("save", 35, mc -> {
            check(hints.size() == Altar.values().length + 1 && hints.getLast().equals("guardian.absmod.summon"),
                    "Missing positive ritual receipt " + hints);
            withOwner(mc, server::finish);
        });
        action("exit", 0, mc -> {
            done = true;
            System.out.println("PREFLIGHT_CLOSED");
            mc.stop();
        });
    }

    static void check(boolean ok, String reason) {
        if (!ok) throw new AssertionError(reason);
    }

    private static void withOwner(Minecraft mc, Consumer<ServerPlayer> action) {
        check(mc.screen == null, "Expected an active, unpaused world");
        var game = mc.getSingleplayerServer();
        var id = mc.player.getUUID();
        game.submit(() -> {
            var owner = game.getPlayerList().getPlayer(id);
            check(owner != null && owner.isAlive(), "Lost player");
            action.accept(owner);
        }).join();
    }

    private void hint(ClientChatReceivedEvent.System event) {
        if (event.getMessage().getContents() instanceof TranslatableContents contents
                && (contents.getKey().startsWith("moonveil.absmod.") || contents.getKey().equals("guardian.absmod.summon"))) {
            hints.add(contents.getKey());
            System.out.println("PREFLIGHT_HINT " + contents.getKey() + " " + event.getMessage().getString());
        }
    }

    private void action(String label, int delay, Consumer<Minecraft> action) {
        steps.addLast(new Step(label, delay, mc -> { action.accept(mc); return true; }));
    }

    private void visit(Scene scene) {
        action("prepare " + scene, 15, mc -> withOwner(mc, p -> server.prepare(p, scene)));
        action("use " + scene, 4, mc -> {
            withOwner(mc, p -> server.before(p, scene));
            var player = mc.player;
            check(player.getInventory().selected == 0 && player.getMainHandItem().is(item(GUIDE))
                    && player.getOffhandItem().is(scene.offhand()) && !player.isShiftKeyDown()
                    && mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.MISS, "Not ready " + scene);
            var before = player.getMainHandItem().copy();
            check(mc.gameMode.useItem(player, InteractionHand.MAIN_HAND).consumesAction(), "Book use rejected " + scene);
            check(ItemStack.matches(before, player.getMainHandItem()), "Client wrote a predicted book " + scene);
            System.out.println("PREFLIGHT_USE " + scene + " sameSlot=true predictedWrite=false");
        });
        steps.addLast(new Step("vanilla book " + scene, 5, mc -> {
            if (!(mc.screen instanceof BookViewScreen)) return false;
            reading = new PreflightPages(mc, scene);
            return true;
        }));
        switch (scene) {
            case DAY -> {
                photo(1, "guardian-index");
                follow(14);
                photo(14, "guardian-plan");
                follow(18);
                photo(18, "day");
                turnTo(19);
                photo(19, "other-realm");
                turnTo(18);
                follow(6);
                follow(18);
                follow(2);
                follow(1);
            }
            case SAME -> {
                follow(14);
                follow(23);
                photo(23, "same-drake");
                follow(14);
                action("review link", 6, mc -> {
                    if (reading.history()) click((BookViewScreen) mc.screen, 24);
                });
                history(24, "battle-log", 25);
                history(25, "first-empty", 34);
                history(34, "first-roles", 25);
                history(25, null, 24);
                history(24, null, 33);
                history(33, "last-empty", 42);
                history(42, "last-roles", 24);
            }
            case NIGHT, READY, FULL, PEACE, ADVENTURE -> {
                follow(6);
                follow(18);
                photo(18, scene.name().toLowerCase(java.util.Locale.ROOT));
            }
            case TRIPS -> {
                photo(1, "trips-index");
                follow(12);
                photo(12, "trips-plan");
                follow(13);
                turnTo(14);
                photo(14, "lich");
                turnTo(13);
                follow(12);
                follow(16);
                photo(16, "hydra");
                follow(5);
                follow(16);
                follow(12);
                follow(22);
                photo(22, "optional");
            }
            case REOPEN -> {
                follow(12);
                follow(18);
                photo(18, "missing-ashes");
                follow(12);
                follow(19);
                photo(19, "missing-offering");
            }
            case KIT -> {
                follow(12);
                follow(16);
                photo(16, "packed-meal");
                follow(12);
                follow(18);
                photo(18, "packed-ashes");
                follow(12);
                follow(19);
                photo(19, "packed-offering");
            }
            case BACK -> {
                follow(14);
                follow(15);
                photo(15, "back");
            }
        }
        action("close " + scene, 9, mc -> {
            check(mc.screen instanceof BookViewScreen && mc.player.getInventory().selected == 0, "Lost journal");
            mc.screen.onClose();
        });
        action("inspect " + scene, 2, mc -> withOwner(mc, p -> server.after(p, scene, reading.visible())));
    }

    private void history(int page, String name, int target) {
        action("history " + page, 6, mc -> {
            if (!reading.history()) return;
            if (name != null) capture(mc, page, name);
            click((BookViewScreen) mc.screen, target);
        });
    }

    private void follow(int target) {
        action("link " + target, 6, mc -> click((BookViewScreen) mc.screen, target));
    }

    private void turnTo(int target) {
        action("arrow " + target, 6, mc -> {
            var screen = (BookViewScreen) mc.screen;
            int from = current(screen);
            turn(screen, target);
            System.out.println("PREFLIGHT_ARROW " + from + " " + target);
        });
    }

    private void photo(int page, String name) {
        action("photo " + name, 2, mc -> capture(mc, page, name));
    }

    private static void capture(Minecraft mc, int page, String name) {
        check(current((BookViewScreen) mc.screen) == page, "Wrong visible page " + name);
        Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), ignored -> {});
        System.out.println("PREFLIGHT_VIEW " + name + " page=" + page);
    }

    private void tick(ClientTickEvent.Post event) {
        if (done) return;
        var mc = Minecraft.getInstance();
        try {
            if (!opened && mc.screen instanceof TitleScreen) {
                var folder = mc.gameDirectory.toPath().toRealPath();
                check(folder.getParent().endsWith("season22/preflight") && world.equals("absmod-preflight-" + folder.getFileName())
                        && Files.isRegularFile(folder.resolve("profile.json")) && !Files.exists(folder.resolve("saves").resolve(world))
                        && mc.options.languageCode.equals(locale), "Expected a fresh isolated profile");
                opened = true;
                mc.options.pauseOnLostFocus = false;
                mc.options.tutorialStep = TutorialSteps.NONE;
                mc.getWindow().setWindowed(1320, 816);
                var rules = new GameRules();
                rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
                rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
                rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
                mc.createWorldOpenFlows().createFreshLevel(world, new LevelSettings(world, GameType.SURVIVAL,
                        false, Difficulty.NORMAL, false, rules, WorldDataConfiguration.DEFAULT),
                        new WorldOptions(22004L, false, false), registry -> registry.lookupOrThrow(Registries.WORLD_PRESET)
                                .getOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new TitleScreen());
                return;
            }
            var game = mc.getSingleplayerServer();
            if (!opened || game == null || mc.player == null || mc.level == null || mc.player.tickCount < 50) return;
            check(!game.isPublished() && game.getPlayerCount() == 1 && world.equals(game.getWorldData().getLevelName())
                    && game.getWorldPath(LevelResource.ROOT).toRealPath().equals(
                    mc.gameDirectory.toPath().toRealPath().resolve("saves").resolve(world)), "Not the designated save");
            if (!mc.isWindowActive()) mc.setWindowActive(true);
            mc.getToasts().clear();
            mc.gui.getChat().clearMessages(false);
            if (delay > 0) { --delay; return; }
            var next = steps.getFirst();
            check(++waiting < 250, "Timeout " + next.label);
            if (next.run.test(mc)) {
                steps.removeFirst();
                delay = next.delay;
                waiting = 0;
            }
        } catch (Throwable error) {
            done = true;
            System.out.println("PREFLIGHT_FAIL " + (steps.isEmpty() ? "end" : steps.getFirst().label) + " " + error);
            error.printStackTrace();
            mc.stop();
        }
    }
}
