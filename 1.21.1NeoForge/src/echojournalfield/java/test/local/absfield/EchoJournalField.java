package test.local.absfield;

import static org.lwjgl.glfw.GLFW.*;

import com.abyssredemption.absmod.client.CatJournalScreen;
import java.nio.file.Files;
import java.util.function.Consumer;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.BackupConfirmScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.minecraft.world.phys.HitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.ClientChatReceivedEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;

/** A fixture world or a separate copy of verified evidence. Never open a caller-supplied world path. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class EchoJournalField {
    private enum Phase { PREPARE, HANDS, OPEN, READ, REVIEW, END }
    private final String world = System.getProperty("absmod.echoJournal", "");
    private final String locale = System.getProperty("absmod.testLocale", "");
    private final String mode = System.getProperty("absmod.echoMode", "");
    private final EchoCase[] cases = EchoCase.suite(mode);
    private final EchoCabinet audit = new EchoCabinet();
    private Phase phase = Phase.PREPARE;
    private EchoPages pages;
    private int index, age, rendered = -1;
    private boolean started, closed, confirmed;

    public EchoJournalField() {
        check(world.matches("absmod-echo-journal-[0-9]{13}") && (mode.equals("boundary")
                || cases.length == 1 && !cases[0].seeded()), "Unexpected test mode or name");
        NeoForge.EVENT_BUS.addListener(this::tick);
        NeoForge.EVENT_BUS.addListener(this::frame);
        NeoForge.EVENT_BUS.addListener((ClientChatReceivedEvent.System event) -> {
            if (pages != null) pages.notice(event);
        });
    }

    static void check(boolean ok, String reason) {
        if (!ok) throw new AssertionError(reason);
    }

    private void start(Minecraft mc) throws Exception {
        var root = mc.gameDirectory.toPath().toRealPath();
        check(root.endsWith("build/season49/echo-journal/" + world.substring(world.length() - 13))
                && !Files.exists(root.resolve("config/absmod-guide.json"))
                && locale.equals(mc.getLanguageManager().getSelected()), "Wrong profile or locale");
        var save = root.resolve("saves").resolve(world);
        started = true;
        mc.options.pauseOnLostFocus = false;
        mc.options.tutorialStep = net.minecraft.client.tutorial.TutorialSteps.NONE;
        mc.getWindow().setWindowed(960, 720);
        if (!cases[0].seeded()) {
            check(save.toRealPath().equals(save) && Files.isRegularFile(root.resolve("source.json"))
                    && Files.isRegularFile(save.resolve("level.dat")), "Missing sealed copy");
            mc.createWorldOpenFlows().openWorld(world, () -> { throw new AssertionError("Cannot load copy"); });
            return;
        }
        check(!Files.exists(save), "Fresh fixture required");
        var rules = new GameRules();
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        mc.createWorldOpenFlows().createFreshLevel(world, new LevelSettings(world, GameType.SURVIVAL, false,
                Difficulty.EASY, false, rules, WorldDataConfiguration.DEFAULT), new WorldOptions(49067L, false, false),
                lookup -> lookup.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT)
                        .value().createWorldDimensions(), new TitleScreen());
    }

    private void frame(RenderFrameEvent.Post event) {
        if (Minecraft.getInstance().screen instanceof CatJournalScreen screen) rendered = screen.getMenu().containerId;
    }

    private void tick(ClientTickEvent.Post event) {
        if (closed) return;
        var mc = Minecraft.getInstance();
        try {
            long window = mc.getWindow().getWindow();
            check(glfwGetWindowAttrib(window, GLFW_VISIBLE) == GLFW_FALSE
                    && glfwGetWindowAttrib(window, GLFW_FOCUSED) == GLFW_FALSE, "Expected an invisible client");
            if (!started && mc.screen instanceof TitleScreen) start(mc);
            if (started && !confirmed && !cases[0].seeded() && mc.screen instanceof BackupConfirmScreen prompt) {
                confirmed = true;
                String label = Component.translatable("selectWorld.backupJoinConfirmButton").getString();
                prompt.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                        .filter(button -> label.equals(button.getMessage().getString())).findFirst().orElseThrow().onPress();
                return;
            }
            if (!started || mc.getSingleplayerServer() == null || mc.level == null || mc.player == null
                    || mc.player.tickCount < 65 || index == 0 && phase == Phase.PREPARE && mc.screen != null) return;
            var game = mc.getSingleplayerServer();
            check(!game.isPublished() && game.getPlayerCount() == 1 && mc.player.isAlive() && !mc.player.isShiftKeyDown(),
                    "Expected one live local player");
            if (!mc.isWindowActive()) mc.setWindowActive(true);
            mc.getToasts().clear();
            check(++age < 180, "Menu timeout " + mc.screen);
            advance(mc);
        } catch (Throwable problem) {
            closed = true;
            System.out.println("ECHO_FAIL phase=" + phase + " case=" + index + " age=" + age + " " + problem);
            problem.printStackTrace();
            mc.stop();
        }
    }

    private static void server(Minecraft mc, Consumer<ServerPlayer> task) {
        var game = mc.getSingleplayerServer();
        var owner = mc.player.getUUID();
        game.submit(() -> task.accept(game.getPlayerList().getPlayer(owner))).join();
    }

    private void next(Phase target) {
        phase = target;
        age = 0;
    }

    private void advance(Minecraft mc) {
        var player = mc.player;
        var sample = cases[Math.min(index, cases.length - 1)];
        switch (phase) {
            case PREPARE -> {
                check(mc.screen == null, "Expected a closed menu");
                server(mc, p -> audit.prepare(p, sample));
                pages = new EchoPages(sample);
                player.setXRot(-72);
                next(Phase.HANDS);
            }
            case HANDS -> {
                if (age < 8) return;
                if (sample == EchoCase.RELAY) {
                    check(player.getOffhandItem().isEmpty() && player.getInventory().getItem(5).is(EchoCabinet.item("field_guide"))
                            && player.getInventory().getItem(6).is(EchoCabinet.item("rose_gold_ingot")), "Expected supplied items");
                    mc.gameMode.handleInventoryMouseClick(player.inventoryMenu.containerId, 42, 40, ClickType.SWAP, player);
                }
                int slot = sample.seeded() ? 0 : sample == EchoCase.LEGACY ? 2 : 5;
                if (player.getInventory().selected != slot) KeyMapping.click(mc.options.keyHotbarSlots[slot].getKey());
                next(Phase.OPEN);
            }
            case OPEN -> {
                if (age < 10) return;
                check(mc.screen == null && player.getMainHandItem().is(EchoCabinet.item("field_guide"))
                        && player.getOffhandItem().is(EchoCabinet.item("rose_gold_ingot"))
                        && mc.hitResult.getType() == HitResult.Type.MISS, "Incorrect opening gesture");
                server(mc, audit::begin);
                rendered = -1;
                check(mc.gameMode.useItem(player, InteractionHand.MAIN_HAND).consumesAction(), "Handbook use rejected");
                next(Phase.READ);
            }
            case READ -> {
                if (!(mc.screen instanceof CatJournalScreen screen) || rendered < 0 || rendered == pages.lastMenu
                        || rendered != screen.getMenu().containerId || age < 4) return;
                int menu = rendered;
                rendered = -1;
                server(mc, p -> audit.page(p, menu, pages.page(), pages.ready()));
                int action = pages.inspect(mc, screen);
                if (pages.navigate(screen, action)) {
                    next(Phase.READ);
                    return;
                }
                if (action < 0) screen.onClose();
                else {
                    if (sample.changeHands() || sample.changeTerms()) server(mc, audit::alter);
                    pages.confirm(mc, screen);
                }
                next(sample.changeTerms() && action >= 0 ? Phase.READ : Phase.REVIEW);
            }
            case REVIEW -> {
                if (age < 15) return;
                check(mc.screen == null && player.containerMenu == player.inventoryMenu, "Expected exchange menu to close");
                server(mc, audit::finish);
                next(++index == cases.length ? Phase.END : Phase.PREPARE);
            }
            case END -> {
                if (age < 30) return;
                check(!Files.exists(mc.gameDirectory.toPath().resolve("config/absmod-guide.json")), "Bookmarks changed");
                closed = true;
                System.out.println("ECHO_PASS mode=" + mode + " cases=" + index + " locale=" + locale + " owner=" + player.getUUID());
                mc.stop();
            }
        }
    }
}
