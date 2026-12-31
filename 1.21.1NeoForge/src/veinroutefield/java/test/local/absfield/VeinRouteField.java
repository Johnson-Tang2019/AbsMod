package test.local.absfield;

import java.nio.file.Files;
import java.io.IOException;
import java.util.concurrent.TimeUnit;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.BackupConfirmScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import net.minecraft.client.gui.screens.inventory.CraftingScreen;
import net.minecraft.client.gui.screens.inventory.AbstractFurnaceScreen;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.HitResult;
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

import static test.local.absfield.RouteWorkshop.*;
import static test.local.absfield.RouteRun.*;

@Mod(value = "absfield", dist = Dist.CLIENT)
public final class VeinRouteField {
    private final String world = System.getProperty("absmod.veinrouteField", "");
    private final boolean reopen = Boolean.getBoolean("absmod.veinrouteReopen");
    private final boolean compact = Boolean.getBoolean("absfield.compact");
    private final RoutePages pages = new RoutePages();
    private final RouteWorkshop workshop = new RouteWorkshop();
    private boolean launched, done;
    private int age, step, since;

    public VeinRouteField() {
        if (world.isBlank()) return;
        check(world.matches("absmod-veinroute-[0-9]+"), "invalid test world");
        NeoForge.EVENT_BUS.addListener(this::tick);
        JourneyEventProbe.register();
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
                false, Difficulty.PEACEFUL, false, rules, WorldDataConfiguration.DEFAULT),
                new WorldOptions(2020L, false, false),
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
            check(++age < 2400 && age - since < 660, "route step timeout");
            if (!mc.isWindowActive()) mc.setWindowActive(true);
            mc.getToasts().clear();
            if (age % 10 == 0 && run(mc)) {
                System.out.println("ROUTE_STEP " + step + " tick=" + age + " screen=" + mc.screen);
                since = age;
                step++;
            }
        } catch (Throwable error) {
            done = true;
            mc.options.keyUse.setDown(false);
            System.out.println("FIELD_FAIL step=" + step + " tick=" + age + " screen=" + mc.screen + " error=" + error);
            error.printStackTrace();
            mc.stop();
        }
    }

    private static boolean server(Minecraft mc, Predicate<ServerPlayer> action) {
        var server = mc.getSingleplayerServer();
        var id = mc.player.getUUID();
        return server.submit(() -> action.test(server.getPlayerList().getPlayer(id))).orTimeout(24, TimeUnit.SECONDS).join();
    }

    private static void runServer(Minecraft mc, Consumer<ServerPlayer> action) {
        server(mc, p -> { action.accept(p); return true; });
    }

    private long nextTone;

    private boolean run(Minecraft mc) throws IOException {
        if (reopen && step == 0) step = 20;
        switch (step) {
            case 0 -> runServer(mc, RouteRun::setup);
            case 1 -> runServer(mc, p -> prepare(p, LENS));
            case 2 -> {
                check(mc.screen instanceof CraftingScreen, "lens recipe screen");
                pages.photo(mc, "craft");
                runServer(mc, p -> {
                    finish(p, LENS);
                    use(p, LENS, false);
                    progress(p, 1);
                });
            }
            case 3 -> runServer(mc, RouteRun::opal);
            case 4 -> runServer(mc, p -> {
                check(p.onGround() && p.blockPosition().equals(HOME), "not standing on the home pad");
                use(p, FINDER, true);
                progress(p, 3);
                travel(p, Level.NETHER);
            });
            case 5 -> {
                if (mc.screen != null || mc.level.dimension() != Level.NETHER) return false;
                runServer(mc, p -> {
                    silver(p);
                    travel(p, Level.OVERWORLD);
                });
            }
            case 6 -> {
                if (mc.screen != null || mc.level.dimension() != Level.OVERWORLD) return false;
                runServer(mc, workshop::light);
            }
            case 7 -> {
                if (!server(mc, workshop::cooked)) return false;
                runServer(mc, p -> {
                    progress(p, 4);
                    showFurnace(p, 2);
                });
            }
            case 8 -> {
                check(mc.screen instanceof AbstractFurnaceScreen<?>, "furnace not open");
                pages.photo(mc, "smelt");
                runServer(mc, p -> {
                    unload(p, 2);
                    progress(p, 5);
                    showFurnace(p, 7);
                });
            }
            case 9 -> {
                check(mc.screen instanceof AbstractFurnaceScreen<?>, "blast furnace not open");
                pages.photo(mc, "blast");
                runServer(mc, p -> {
                    unload(p, 7);
                    for (int i = 0; i < 10; i++) if (i != 2 && i != 7) unload(p, i);
                    progress(p, 5);
                });
            }
            case 10 -> runServer(mc, RouteRun::hone);
            case 11 -> runServer(mc, p -> travel(p, Level.END));
            case 12 -> {
                if (mc.screen != null || mc.level.dimension() != Level.END) return false;
                runServer(mc, p -> {
                    tide(p);
                    travel(p, Level.OVERWORLD);
                });
            }
            case 13 -> {
                if (mc.screen != null || mc.level.dimension() != Level.OVERWORLD) return false;
                runServer(mc, RouteRun::pack);
            }
            case 14 -> {
                if (mc.screen != null || !mc.player.onGround()) return false;
                check(mc.player.blockPosition().equals(CAMP) && mc.hitResult.getType() == HitResult.Type.MISS
                        && mc.player.getMainHandItem().is(item(SHUTTLE).getItem()), "not ready to channel");
                mc.options.keyUse.setDown(true);
                KeyMapping.click(mc.options.keyUse.getKey());
            }
            case 15 -> {
                check(mc.player.isUsingItem(), "shuttle not active");
                pages.photo(mc, "shuttle");
            }
            case 16 -> {
                if (!mc.player.blockPosition().equals(HOME)) {
                    check(mc.player.isUsingItem(), "shuttle interrupted");
                    return false;
                }
                mc.options.keyUse.setDown(false);
                runServer(mc, RouteRun::returned);
            }
            case 17, 18, 19 -> {
                return server(mc, p -> {
                    long now = p.server.overworld().getGameTime();
                    if (now < nextTone) return false;
                    tune(p, step - 17);
                    nextTone = now + 100;
                    return true;
                });
            }
            case 20 -> {
                if (!server(mc, p -> team(p, true))) return false;
                runServer(mc, p -> {
                    progress(p, 12);
                    board(p);
                });
            }
            case 21 -> {
                check(!compact || mc.screen.width == 320 && mc.screen.height == 240, "window size");
                System.out.println("FIELD_LAYOUT " + mc.getLanguageManager().getSelected() + " "
                        + mc.screen.width + "x" + mc.screen.height + " compact=" + compact);
                RoutePages.click(mc, "open");
            }
            case 22 -> RoutePages.click(mc, "chapter.4");
            case 23 -> {
                pages.stamps(mc, 4);
                RoutePages.click(mc, "chapter.5");
            }
            case 24 -> {
                pages.stamps(mc, 5);
                RoutePages.click(mc, "chapter.6");
            }
            case 25 -> {
                pages.stamps(mc, 6);
                RoutePages.click(mc, "chapter.7");
            }
            case 26 -> {
                pages.stamps(mc, 7);
                RoutePages.click(mc, "chapter.8");
            }
            case 27 -> {
                pages.stamps(mc, 8);
                RoutePages.click(mc, "chapter.9");
            }
            case 28 -> {
                pages.stamps(mc, 9);
                RoutePages.click(mc, "chapter.10");
            }
            case 29 -> {
                pages.stamps(mc, 10);
                RoutePages.click(mc, "chapter.11");
            }
            case 30 -> {
                pages.stamps(mc, 11);
                RoutePages.click(mc, "chapter.12");
            }
            case 31 -> {
                pages.stamps(mc, 12);
                RoutePages.click(mc, "chapter.13");
            }
            case 32 -> {
                pages.stamps(mc, 13);
                RoutePages.click(mc, "chapter.14");
            }
            case 33 -> {
                pages.stamps(mc, 14);
                RoutePages.click(mc, "chapter.15");
            }
            case 34 -> {
                pages.stamps(mc, 15);
                RoutePages.click(mc, "chapter.16");
            }
            case 35 -> {
                pages.stamps(mc, 16);
                RoutePages.click(mc, "chapter.17");
            }
            case 36 -> {
                pages.stamps(mc, 17);
                RoutePages.click(mc, "chapter.18");
            }
            case 37 -> {
                pages.stamps(mc, 18);
                RoutePages.click(mc, "chapter.19");
            }
            case 38 -> {
                pages.stamps(mc, 19);
                RoutePages.click(mc, "chapter.20");
            }
            case 39 -> {
                pages.stamps(mc, 20);
                RoutePages.click(mc, "chapter.21");
            }
            case 40 -> {
                pages.stamps(mc, 21);
                mc.screen.onClose();
            }
            case 41 -> runServer(mc, RouteRun::guide);
            case 42 -> pages.book(mc);
            case 43 -> {
                pages.page(mc, 129);
                check(((BookViewScreen) mc.screen).setPage(139), "page 140");
            }
            case 44 -> {
                pages.page(mc, 140);
                check(((BookViewScreen) mc.screen).setPage(145), "page 146");
            }
            case 45 -> {
                pages.page(mc, 146);
                check(((BookViewScreen) mc.screen).setPage(151), "page 152");
            }
            case 46 -> {
                pages.page(mc, 152);
                check(((BookViewScreen) mc.screen).setPage(157), "page 158");
            }
            case 47 -> {
                pages.page(mc, 158);
                check(((BookViewScreen) mc.screen).setPage(165), "page 166");
            }
            case 48 -> {
                pages.page(mc, 166);
                check(((BookViewScreen) mc.screen).setPage(171), "page 172");
            }
            case 49 -> {
                pages.page(mc, 172);
                check(((BookViewScreen) mc.screen).setPage(177), "page 178");
            }
            case 50 -> {
                pages.page(mc, 178);
                check(((BookViewScreen) mc.screen).setPage(183), "page 184");
            }
            case 51 -> {
                pages.page(mc, 184);
                check(((BookViewScreen) mc.screen).setPage(189), "page 190");
            }
            case 52 -> {
                pages.page(mc, 190);
                check(((BookViewScreen) mc.screen).setPage(195), "page 196");
            }
            case 53 -> {
                pages.page(mc, 196);
                check(((BookViewScreen) mc.screen).setPage(201), "page 202");
            }
            case 54 -> {
                pages.page(mc, 202);
                check(((BookViewScreen) mc.screen).setPage(207), "page 208");
            }
            case 55 -> {
                pages.page(mc, 208);
                check(((BookViewScreen) mc.screen).setPage(213), "page 214");
            }
            case 56 -> {
                pages.page(mc, 214);
                check(((BookViewScreen) mc.screen).setPage(219), "page 220");
            }
            case 57 -> {
                pages.page(mc, 220);
                check(((BookViewScreen) mc.screen).setPage(225), "page 226");
            }
            case 58 -> {
                pages.page(mc, 226);
                check(((BookViewScreen) mc.screen).setPage(231), "page 232");
            }
            case 59 -> {
                pages.page(mc, 232);
                check(((BookViewScreen) mc.screen).setPage(237), "page 238");
            }
            case 60 -> {
                pages.page(mc, 238);
                mc.screen.onClose();
            }
            case 61 -> pages.openQuests();
            case 62 -> pages.selectChapter();
            case 63 -> pages.details();
            case 64 -> {
                pages.record(mc);
                mc.screen.onClose();
                if (mc.screen != null) mc.setScreen(null);
            }
            case 65 -> {
                var path = mc.gameDirectory.toPath().resolve("route-balance.json");
                runServer(mc, p -> {
                    checkpoint(p, path, reopen);
                    JourneyEventProbe.verify(p, reopen);
                });
            }
            case 66 -> {
                done = true;
                System.out.println("FIELD_PASS veinroute=" + (reopen ? "reopen" : "initial")
                        + " personal=12 ftb=12 forced=0 locale=" + mc.getLanguageManager().getSelected());
                mc.stop();
            }
        }
        return true;
    }
}
