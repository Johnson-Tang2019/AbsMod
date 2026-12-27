package test.local.absfield;

import com.abyssredemption.absmod.client.CatJournalScreen;
import com.abyssredemption.absmod.client.SpiritGameScreen;
import java.nio.file.Files;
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
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

import static test.local.absfield.TeaChecks.check;

@Mod(value = "absfield", dist = Dist.CLIENT)
public final class TeaField {
    private final String world = System.getProperty("absmod.teaField", "");
    private final boolean reopen = Boolean.getBoolean("absmod.teaReopen");
    private final boolean compact = Boolean.getBoolean("absfield.compact");
    private final TeaChecks tea = new TeaChecks();
    private boolean launched, done;
    private int age, step;

    public TeaField() {
        if (world.isBlank()) return;
        check(world.matches("absmod-tea-[0-9]+"), "invalid test world");
        NeoForge.EVENT_BUS.addListener(this::tick);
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
        mc.createWorldOpenFlows().createFreshLevel(world, new LevelSettings(world, GameType.SURVIVAL,
                false, Difficulty.EASY, false, rules, WorldDataConfiguration.DEFAULT),
                new WorldOptions(1919L, false, false),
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
            check(++age < 1400, "timeout");
            mc.getToasts().clear();
            if (age % 10 == 0 && run(mc)) {
                System.out.println("TEA_STEP " + step + " tick=" + age);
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

    private static CatJournalScreen panel(Minecraft mc) {
        check(mc.screen instanceof CatJournalScreen, "expected bell page");
        return (CatJournalScreen) mc.screen;
    }

    private static void click(Minecraft mc, int x, int y) {
        var screen = panel(mc);
        check(screen.mouseClicked((screen.width - 308) / 2 + x, (screen.height - 214) / 2 + y, 0),
                "bell click failed " + x + "/" + y);
    }

    private static void photo(Minecraft mc, String name) {
        Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), message -> {});
    }

    private static void notes(Minecraft mc, String name, String progress, boolean active) {
        var parts = panel(mc).getTitle().getSiblings();
        String heading = parts.get(0).getString();
        check(heading.contains(progress) && heading.contains("April") && !heading.contains("tea.absmod"), heading);
        String key = active ? "remaining" : "invite";
        check(parts.get(1).getContents() instanceof net.minecraft.network.chat.contents.TranslatableContents summary
                && summary.getKey().equals("tea.absmod.notes." + key), "wrong note status");
        photo(mc, name);
    }

    private boolean run(Minecraft mc) {
        if (reopen) {
            switch (step) {
                case 0 -> { return server(mc, tea::reopen); }
                case 1 -> click(mc, 45, 50);
                case 2 -> click(mc, 243, 195);
                case 3 -> notes(mc, "tea-reopen", "4/4", false);
                case 4 -> runServer(mc, tea::recall);
                case 5 -> pass(mc);
            }
            return true;
        }
        switch (step) {
            case 0 -> runServer(mc, tea::prepare);
            case 1 -> { }
            case 2 -> runServer(mc, tea::invite);
            case 3 -> { return server(mc, p -> tea.served(p, 1)); }
            case 4 -> runServer(mc, tea::rematch);
            case 5 -> { return server(mc, p -> tea.served(p, 2)); }
            case 6 -> runServer(mc, tea::isolate);
            case 7 -> { return server(mc, p -> tea.served(p, 3)); }
            case 8 -> runServer(mc, tea::journal);
            case 9 -> click(mc, 45, 50);
            case 10 -> {
                photo(mc, "tea-partner");
                click(mc, 243, 195);
            }
            case 11 -> {
                notes(mc, "tea-three", "3/4", true);
                click(mc, 44, 122);
            }
            case 12 -> {
                photo(mc, "tea-recipe-new");
                click(mc, 45, 173);
            }
            case 13 -> click(mc, 45, 98);
            case 14 -> {
                photo(mc, "tea-recipe-tried");
                click(mc, 45, 173);
            }
            case 15 -> click(mc, 143, 173);
            case 16 -> {
                notes(mc, "tea-refresh", "3/4", true);
                click(mc, 243, 173);
            }
            case 17 -> click(mc, 45, 74);
            case 18 -> {
                check(mc.screen instanceof SpiritGameScreen, "game not opened");
                photo(mc, "tea-game");
                runServer(mc, tea::guiGame);
            }
            case 19 -> {
                photo(mc, "tea-finished");
                runServer(mc, tea::lastFlavor);
            }
            case 20 -> { return server(mc, p -> tea.served(p, 4)); }
            case 21 -> runServer(mc, tea::expire);
            case 22 -> { return server(mc, p -> tea.served(p, 5)); }
            case 23 -> { return server(mc, tea::save); }
            case 24 -> click(mc, 45, 50);
            case 25 -> click(mc, 243, 195);
            case 26 -> notes(mc, "tea-complete", "4/4", true);
            case 27 -> runServer(mc, tea::checkpoint);
            case 28 -> pass(mc);
        }
        return true;
    }

    private void pass(Minecraft mc) {
        done = true;
        System.out.println("FIELD_PASS tea=" + (reopen ? "reopen" : "initial")
                + " tastes=4 cups=5 buckets=5 affection=1 game=GOMOKU ftb=2");
        mc.stop();
    }
}
