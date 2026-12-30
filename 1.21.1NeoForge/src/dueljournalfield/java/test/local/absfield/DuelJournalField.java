package test.local.absfield;

import static org.lwjgl.glfw.GLFW.*;

import com.abyssredemption.absmod.mixin.client.GuideBookAccessor;
import java.nio.file.Files;
import java.util.function.Consumer;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.BookViewScreen;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.InteractionHand;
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
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Reopen the same field guide through multiplayer game mode, then follow its actual synchronized pages. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class DuelJournalField {
    private enum Phase { PREPARE, USE, READ, CLOSE, END }
    private final String world = System.getProperty("absmod.duelJournal", "");
    private final String language = System.getProperty("absmod.testLocale", "");
    private final JournalStates test = new JournalStates();
    private Phase phase = Phase.PREPARE;
    private boolean launched, closed;
    private DuelPages pages;
    private int index, age, errors, rendered;

    public DuelJournalField() {
        check(world.matches("absmod-duel-journal-[0-9]{13}"), "Unexpected test world");
        NeoForge.EVENT_BUS.addListener(this::tick);
        NeoForge.EVENT_BUS.addListener(this::frame);
    }

    static void check(boolean ok, String reason) {
        if (!ok) throw new AssertionError(reason);
    }

    private void open(Minecraft mc) throws Exception {
        var root = mc.gameDirectory.toPath().toRealPath();
        check(root.endsWith("build/season47/duel-journal/" + world.substring(world.length()-13))
                && !Files.exists(root.resolve("saves").resolve(world))
                && !Files.exists(root.resolve("config/absmod-guide.json")), "Expected fresh profile");
        check(language.equals(mc.getLanguageManager().getSelected()), "Wrong locale");
        launched = true;
        mc.options.pauseOnLostFocus = false;
        mc.options.tutorialStep = net.minecraft.client.tutorial.TutorialSteps.NONE;
        mc.getWindow().setWindowed(960, 720);
        var rules = new GameRules();
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        mc.createWorldOpenFlows().createFreshLevel(world, new LevelSettings(world, GameType.SURVIVAL, false,
                Difficulty.EASY, false, rules, WorldDataConfiguration.DEFAULT), new WorldOptions(47043L, false, false),
                lookup -> lookup.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT)
                        .value().createWorldDimensions(), new TitleScreen());
    }

    private void frame(RenderFrameEvent.Post event) {
        if (Minecraft.getInstance().screen instanceof BookViewScreen book)
            rendered = ((GuideBookAccessor) book).absmod$getPage()+1;
    }

    private void tick(ClientTickEvent.Post event) {
        if (closed) return;
        var mc = Minecraft.getInstance();
        try {
            long window = mc.getWindow().getWindow();
            check(glfwGetWindowAttrib(window, GLFW_VISIBLE) == GLFW_FALSE
                    && glfwGetWindowAttrib(window, GLFW_FOCUSED) == GLFW_FALSE, "Expected hidden and unfocused client");
            if (!launched && mc.screen instanceof TitleScreen) open(mc);
            if (!launched || mc.player == null || mc.level == null || mc.getSingleplayerServer() == null
                    || mc.player.tickCount < 45 || index == 0 && phase == Phase.PREPARE && mc.screen != null) return;
            var game = mc.getSingleplayerServer();
            check(!game.isPublished() && game.getWorldData().getLevelName().equals(world)
                    && game.getPlayerCount() == 1 && !mc.player.isShiftKeyDown(), "Unexpected session");
            if (!mc.isWindowActive()) mc.setWindowActive(true);
            mc.getToasts().clear();
            check(++age < 420, "Page timeout");
            step(mc);
        } catch (Throwable problem) {
            closed = true;
            System.out.println("JOURNAL_FAIL sample=" + index + " phase=" + phase + " age=" + age + " " + problem);
            problem.printStackTrace();
            mc.stop();
        }
    }

    private static void server(Minecraft mc, Consumer<ServerPlayer> action) {
        var game = mc.getSingleplayerServer();
        var owner = mc.player.getUUID();
        game.submit(() -> action.accept(game.getPlayerList().getPlayer(owner))).join();
    }

    private void next(Phase state) {
        age = 0;
        phase = state;
    }

    private void step(Minecraft mc) {
        var all = JournalStates.Case.values();
        switch (phase) {
            case PREPARE -> {
                check(mc.screen == null, "Book did not close");
                if (age < 5) return;
                server(mc, p -> test.set(p, all[index]));
                mc.player.setXRot(-28);
                rendered = 0;
                pages = null;
                next(Phase.USE);
            }
            case USE -> {
                if (age < 10 || !mc.player.onGround()) return;
                check(mc.screen == null && mc.player.getMainHandItem().is(JournalStates.item("field_guide"))
                        && mc.player.getOffhandItem().is(JournalStates.item("cherry_crystal"))
                        && mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.MISS, "Unexpected book gesture");
                check(mc.gameMode.useItem(mc.player, InteractionHand.MAIN_HAND).consumesAction(), "Use rejected");
                next(Phase.READ);
            }
            case READ -> {
                if (!(mc.screen instanceof BookViewScreen book) || rendered == 0) return;
                if (pages == null) pages = new DuelPages(mc, book, all[index]);
                if (rendered != pages.page()) return;
                rendered = 0;
                if (pages.step()) {
                    errors += pages.errors;
                    next(Phase.CLOSE);
                }
            }
            case CLOSE -> {
                if (age < 6) return;
                check(mc.screen == null, "Book still open");
                server(mc, test::audit);
                next(++index < all.length ? Phase.PREPARE : Phase.END);
            }
            case END -> {
                if (age < 12) return;
                check(errors == 0 && !Files.exists(mc.gameDirectory.toPath().resolve("config/absmod-guide.json")),
                        errors + " layout errors or changed ordinary guide bookmarks");
                closed = true;
                System.out.println("JOURNAL_PASS locale=" + language + " cases=" + index + " owner=" + mc.player.getUUID());
                mc.stop();
            }
        }
    }
}
