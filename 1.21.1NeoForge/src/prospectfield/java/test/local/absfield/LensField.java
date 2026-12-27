package test.local.absfield;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.BackupConfirmScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ChestMenu;
import net.minecraft.world.level.Level;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

import static test.local.absfield.LensChecks.*;

@Mod(value = "absfield", dist = Dist.CLIENT)
public final class LensField {
    private final String world = System.getProperty("absmod.prospectField", "");
    private final boolean reopen = Boolean.getBoolean("absmod.prospectReopen");
    private final boolean compact = Boolean.getBoolean("absfield.compact");
    private final List<Component> responses = new ArrayList<>();
    private long lock;
    private boolean launched, done;
    private int age, step;

    public LensField() {
        if (world.isBlank()) return;
        check(world.matches("absmod-prospect-[0-9]+"), "invalid test world");
        NeoForge.EVENT_BUS.addListener(this::tick);
        NeoForge.EVENT_BUS.addListener(this::message);
    }

    private void open(Minecraft mc) {
        check(Files.exists(mc.gameDirectory.toPath().resolve("saves").resolve(world)) == reopen, "unexpected save");
        check(mc.getLanguageManager().getSelected().equals(System.getProperty("absmod.testLocale")), "locale");
        launched = true;
        mc.options.pauseOnLostFocus = false;
        mc.options.tutorialStep = net.minecraft.client.tutorial.TutorialSteps.NONE;
        mc.getWindow().setWindowed(compact ? 960 : 1320, compact ? 720 : 816);
        if (reopen) {
            mc.createWorldOpenFlows().openWorld(world, () -> { throw new AssertionError("test save missing"); });
            return;
        }
        var rules = new GameRules();
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        rules.getRule(GameRules.RULE_MOBGRIEFING).set(false, null);
        mc.createWorldOpenFlows().createFreshLevel(world, new LevelSettings(world, GameType.SURVIVAL,
                false, Difficulty.EASY, false, rules, WorldDataConfiguration.DEFAULT),
                new WorldOptions(2012L, false, false),
                lookup -> lookup.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT)
                        .value().createWorldDimensions(), new TitleScreen());
    }

    private void tick(ClientTickEvent.Post event) {
        if (done) return;
        var mc = Minecraft.getInstance();
        try {
            if (!launched && mc.screen instanceof TitleScreen) open(mc);
            if (reopen && launched && mc.screen instanceof BackupConfirmScreen warning
                    && warning.getTitle().equals(Component.translatable("selectWorld.backupQuestion.experimental"))) {
                for (var child : List.copyOf(warning.children())) {
                    if (child instanceof Button button && button.getMessage().getString()
                            .equals(Component.translatable("selectWorld.backupJoinSkipButton").getString())) {
                        button.onPress();
                        return;
                    }
                }
            }
            if (!launched || mc.player == null || mc.level == null || mc.getSingleplayerServer() == null
                    || mc.player.tickCount < 40 || age == 0 && mc.screen != null) return;
            var server = mc.getSingleplayerServer();
            check(!server.isPublished() && server.getWorldData().getLevelName().equals(world)
                    && server.getPlayerCount() == 1, "wrong world");
            check(++age < 2000, "timeout");
            mc.getToasts().clear();
            if (age % 15 == 0 && run(mc)) {
                System.out.println("LENS_STEP " + step + " tick=" + age);
                step++;
            }
        } catch (Throwable error) {
            done = true;
            System.out.println("FIELD_FAIL step=" + step + " tick=" + age + " screen=" + mc.screen + " error=" + error);
            error.printStackTrace();
            mc.stop();
        }
    }

    private static boolean server(Minecraft mc, Predicate<ServerPlayer> action) {
        var server = mc.getSingleplayerServer();
        var id = mc.player.getUUID();
        return server.submit(() -> action.test(server.getPlayerList().getPlayer(id))).join();
    }

    private static void runServer(Minecraft mc, Consumer<ServerPlayer> action) {
        server(mc, p -> { action.accept(p); return true; });
    }

    private void message(ClientChatReceivedEvent.System event) {
        var message = event.getMessage();
        if (message.getContents() instanceof TranslatableContents t && t.getKey().startsWith("survey.absmod.lens."))
            responses.add(message);
    }

    private static void photo(Minecraft mc, String name) {
        Screenshot.grab(mc.gameDirectory, "lens-" + name + ".png", mc.getMainRenderTarget(), message -> {});
    }

    // Inspect the received component rather than reconstructing a signal from server state.
    private void expect(Minecraft mc, String shot, String expected) {
        check(responses.size() == 1, "expected one response for " + expected + ", saw " + responses);
        var response = responses.removeFirst();
        var translated = (TranslatableContents) response.getContents();
        var actual = new StringBuilder(translated.getKey().substring("survey.absmod.lens.".length()));
        for (var part : translated.getArgs()) {
            if (part instanceof Component c && c.getContents() instanceof TranslatableContents nested)
                actual.append(" ").append(nested.getKey().substring(nested.getKey().lastIndexOf('.') + 1));
            else if (translated.getKey().endsWith(".wait") && part.toString().matches("[1-5]"))
                actual.append(" seconds");
            else throw new AssertionError("unexpected signal detail " + part);
        }
        check(expected.contentEquals(actual) && response.getSiblings().isEmpty(), "expected " + expected + ", saw " + response);
        check(!response.getString().contains(".absmod."), "translation missing " + response);
        System.out.println("LENS_RESULT " + actual + " / " + response.getString());
        if (shot != null) photo(mc, shot);
    }

    private static void click(Minecraft mc) {
        check(mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND).consumesAction(), "lens not handled");
    }

    private static boolean scan(Minecraft mc, ResourceKey<Level> dimension, String target) {
        if (mc.screen != null || mc.level.dimension() != dimension) return false;
        if (!server(mc, p -> {
            check(p.level().dimension() == dimension && p.blockPosition().equals(dimension == Level.OVERWORLD ? HOME : REMOTE),
                    "player drifted " + p.blockPosition());
            filter(p, target);
            return p.server.overworld().getGameTime() >= deadline(p);
        })) return false;
        click(mc);
        return true;
    }

    private boolean run(Minecraft mc) throws IOException {
        var saved = mc.gameDirectory.toPath().resolve("lens-deadline.txt");
        if (reopen) {
            switch (step) {
                case 0 -> {
                    lock = Long.parseLong(Files.readString(saved));
                    runServer(mc, p -> {
                        filter(p, "dawn_opal_ore");
                        check(deadline(p) == lock && awarded(p), "missing saved progress or cooldown");
                        surface(p);
                    });
                }
                case 1 -> { return scan(mc, Level.OVERWORLD, "dawn_opal_ore"); }
                case 2 -> {
                    expect(mc, "surface", "signal dawn_opal_ore northeast level near");
                    runServer(mc, p -> travel(p, true));
                }
                case 3 -> { return scan(mc, Level.NETHER, ""); }
                case 4 -> {
                    expect(mc, "ember", "signal ember_silver_ore northeast below far");
                    runServer(mc, p -> use(p, true));
                }
                case 5 -> {
                    expect(mc, null, "mode ember_silver_ore");
                    runServer(mc, p -> {
                        filter(p, "ember_silver_ore");
                        travel(p, false);
                    });
                }
                case 6 -> { return scan(mc, Level.END, ""); }
                case 7 -> {
                    expect(mc, "tide", "signal star_tide_ore south above middle");
                    runServer(mc, p -> use(p, true));
                }
                case 8 -> {
                    expect(mc, null, "mode star_tide_ore");
                    runServer(mc, p -> {
                        filter(p, "star_tide_ore");
                        home(p);
                    });
                }
                case 9 -> { return scan(mc, Level.OVERWORLD, ""); }
                case 10 -> {
                    expect(mc, "return", "signal cherry_ore southeast level near");
                    runServer(mc, LensChecks::checkHome);
                }
                case 11 -> pass(mc);
            }
            return true;
        }
        switch (step) {
            case 0 -> runServer(mc, LensChecks::setup);
            case 1 -> mc.gameMode.useItemOn(mc.player, InteractionHand.MAIN_HAND, top(HOME.south(2)));
            case 2 -> {
                check(mc.screen != null && mc.player.containerMenu instanceof ChestMenu, "chest did not open");
                check(responses.isEmpty() && server(mc, p -> deadline(p) == 0), "chest or offhand ran a scan");
                photo(mc, "chest");
                mc.player.closeContainer();
            }
            case 3 -> { return scan(mc, Level.OVERWORLD, ""); }
            case 4 -> {
                expect(mc, "quiet", "quiet auto");
                runServer(mc, p -> {
                    lock = deadline(p);
                    check(lock > p.server.overworld().getGameTime() && !awarded(p), "unexpected empty search result");
                    var inventory = p.getInventory();
                    var first = inventory.getItem(0);
                    inventory.setItem(0, inventory.getItem(1));
                    inventory.setItem(1, first);
                });
                click(mc);
            }
            case 5 -> {
                expect(mc, "wait", "wait auto seconds");
                runServer(mc, p -> {
                    check(deadline(p) == lock, "spare lens extended or reset cooldown");
                    oldOres(p);
                    use(p, true);
                });
            }
            case 6 -> expect(mc, "mode", "mode cherry_ore");
            case 7 -> { return scan(mc, Level.OVERWORLD, "cherry_ore"); }
            case 8 -> {
                expect(mc, "cherry", "signal cherry_ore west above middle");
                runServer(mc, p -> {
                    check(!awarded(p), "creative advancement");
                    p.setGameMode(GameType.ADVENTURE);
                    use(p, true);
                });
            }
            case 9 -> expect(mc, null, "mode rose_gold_ore");
            case 10 -> { return scan(mc, Level.OVERWORLD, "rose_gold_ore"); }
            case 11 -> {
                expect(mc, "rose", "signal rose_gold_ore east below near");
                runServer(mc, p -> {
                    check(awarded(p), "no adventure advancement");
                    p.setGameMode(GameType.SURVIVAL);
                    prepareDeep(p);
                    use(p, true);
                });
            }
            case 12 -> expect(mc, null, "mode dawn_opal_ore");
            case 13 -> { return scan(mc, Level.OVERWORLD, "dawn_opal_ore"); }
            case 14 -> {
                expect(mc, "deep", "signal dawn_opal_ore north below near");
                runServer(mc, p -> {
                    filter(p, "dawn_opal_ore");
                    lock = deadline(p);
                    p.server.saveEverything(true, true, true);
                });
                Files.writeString(saved, Long.toString(lock));
            }
            case 15 -> pass(mc);
        }
        return true;
    }

    private void pass(Minecraft mc) {
        done = true;
        System.out.println("FIELD_PASS prospect=" + (reopen ? "reopen" : "initial") + " saved=" + lock);
        mc.stop();
    }
}
