package test.local.absfield;

import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.BackupConfirmScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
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
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

import static test.local.absfield.HoneChecks.*;

@Mod(value = "absfield", dist = Dist.CLIENT)
public final class HoneField {
    private final String world = System.getProperty("absmod.honeField", "");
    private final boolean reopen = Boolean.getBoolean("absmod.honeReopen");
    private final boolean compact = Boolean.getBoolean("absfield.compact");
    private final List<Component> responses = new ArrayList<>();
    private final HoneChecks audit = new HoneChecks();
    private boolean launched, done;
    private int age, step;

    public HoneField() {
        if (world.isBlank()) return;
        check(world.matches("absmod-hone-[0-9]+"), "invalid test world");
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
            if (!mc.isWindowActive()) mc.setWindowActive(true);
            mc.getToasts().clear();
            if (age % 12 == 0 && run(mc)) {
                System.out.println("HONE_STEP " + step + " tick=" + age);
                step++;
            }
        } catch (Throwable error) {
            done = true;
            release(mc);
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
        if (message.getContents() instanceof TranslatableContents t && t.getKey().startsWith("survey.absmod.hone."))
            responses.add(message);
    }

    private void signals(String... expected) {
        var actual = responses.stream().map(c -> (TranslatableContents) c.getContents())
                .map(t -> t.getKey().substring("survey.absmod.hone.".length())).toList();
        check(actual.equals(List.of(expected)), "unexpected responses " + actual);
        for (var c : responses) check(!c.getString().contains(".absmod."), "untranslated response " + c);
    }

    private void expect(Minecraft mc, String shot, String key, int... values) {
        signals(key);
        var response = responses.removeFirst();
        var args = ((TranslatableContents) response.getContents()).getArgs();
        check(args.length == values.length, "missing response details");
        for (int i = 0; i < values.length; i++)
            check(Integer.toString(values[i]).equals(args[i].toString()), "wrong amount " + response);
        System.out.println("HONE_RESULT " + shot + " " + response.getString());
        Screenshot.grab(mc.gameDirectory, "hone-" + shot + ".png", mc.getMainRenderTarget(), message -> {});
    }

    private static void click(Minecraft mc, boolean hold) {
        check(mc.screen == null && mc.hitResult.getType() == HitResult.Type.MISS && !mc.player.isUsingItem()
                && mc.player.getMainHandItem().is(item("ember_honing_file").getItem())
                && mc.player.isShiftKeyDown() == hold, "unexpected posture or aim");
        mc.options.keyUse.setDown(hold);
        KeyMapping.click(mc.options.keyUse.getKey());
    }

    private static void release(Minecraft mc) {
        mc.options.keyUse.setDown(false);
        mc.options.keyShift.setDown(false);
    }

    private void held(Minecraft mc) {
        signals();
        check(mc.player.isUsingItem() && mc.player.getUsedItemHand() == InteractionHand.MAIN_HAND,
                "use ended before release");
        release(mc);
    }

    private boolean run(Minecraft mc) {
        var path = mc.gameDirectory.toPath().resolve("hone-original.dat");
        if (reopen) {
            switch (step) {
                case 0 -> {
                    runServer(mc, p -> audit.reopen(p, path));
                    click(mc, false);
                }
                case 1 -> expect(mc, "reopen", "preview", 390, 780, 1561);
                case 2 -> {
                    runServer(mc, p -> audit.reopen(p, path));
                    pass(mc);
                }
            }
            return true;
        }
        switch (step) {
            case 0 -> runServer(mc, audit::setup);
            case 1 -> runServer(mc, audit::negative);
            case 2 -> {
                signals("unsupported", "full", "unsupported", "unsupported", "unsupported", "soul", "soul", "soul",
                        "soul", "unsupported", "soul", "mode", "missing");
                responses.clear();
                click(mc, false);
            }
            case 3 -> {
                expect(mc, "short", "short", 0, 390, 1561);
                runServer(mc, p -> {
                    audit.unchanged(p, 0);
                    audit.restock(p);
                });
            }
            case 4 -> click(mc, false);
            case 5 -> {
                expect(mc, "preview", "preview", 0, 390, 1561);
                runServer(mc, p -> audit.unchanged(p, 7));
                mc.options.keyShift.setDown(true);
            }
            case 6 -> click(mc, true);
            case 7 -> {
                expect(mc, "sword", "done", 390, 390, 1561);
                check(mc.player.getOffhandItem().getDamageValue() == 1171, "client sword out of sync");
                runServer(mc, audit::bound);
            }
            case 8 -> { }
            case 9 -> {
                held(mc);
                runServer(mc, audit::bound);
            }
            case 10 -> runServer(mc, audit::staff);
            case 11 -> mc.options.keyShift.setDown(true);
            case 12 -> click(mc, true);
            case 13 -> {
                expect(mc, "staff", "done", 192, 260, 768);
                check(mc.player.getOffhandItem().getDamageValue() == 508, "client staff out of sync");
                runServer(mc, audit::staffResult);
            }
            case 14 -> { }
            case 15 -> {
                held(mc);
                runServer(mc, audit::staffResult);
            }
            case 16, 17, 18, 19 -> { return server(mc, p -> audit.extra(p, step - 16)); }
            case 20 -> {
                signals("done", "wait", "done", "wait", "done", "wait", "done", "wait");
                runServer(mc, p -> audit.checkpoint(p, path));
            }
            case 21 -> pass(mc);
        }
        return true;
    }

    private void pass(Minecraft mc) {
        done = true;
        release(mc);
        System.out.println("FIELD_PASS hone=" + (reopen ? "reopen" : "initial") + " spent=6 original=1 damage=1171");
        mc.stop();
    }
}
