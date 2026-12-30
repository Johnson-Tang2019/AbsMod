package test.local.absfield;

import static org.lwjgl.glfw.GLFW.*;

import com.abyssredemption.absmod.client.CatJournalScreen;
import java.nio.file.Files;
import java.util.function.Function;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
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
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;
import test.local.absfield.OrchardPlot.Moment;

/** Exercise the real handbook, garden, meal and menu packets in a fresh, private survival world. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class OrchardJournalField {
    private enum Phase { SETUP, SELECT, GARDEN, REVIEW, EAT, FINISH, USE, READ, INVALIDATE, RECHECK, CLOSE, NEXT, END }
    private final String world = System.getProperty("absmod.orchardJournal", "");
    private final String locale = System.getProperty("absmod.testLocale", "");
    private final OrchardPlot plot = new OrchardPlot();
    private Moment moment = Moment.EMPTY;
    private OrchardPages pages;
    private Phase phase = Phase.SETUP, after;
    private boolean started, closed;
    private int age, slot, step, rendered = -1;

    public OrchardJournalField() {
        check(world.matches("absmod-orchard-journal-[0-9]{13}"), "Unexpected test world");
        NeoForge.EVENT_BUS.addListener(this::tick);
        NeoForge.EVENT_BUS.addListener(this::frame);
    }

    static void check(boolean ok, String what) {
        if (!ok) throw new AssertionError(what);
    }

    private void open(Minecraft mc) throws Exception {
        var root = mc.gameDirectory.toPath().toRealPath();
        check(root.endsWith("build/season48/orchard-journal/" + world.substring(world.length() - 13))
                && !Files.exists(root.resolve("saves").resolve(world))
                && !Files.exists(root.resolve("config/absmod-guide.json")), "Expected a fresh test profile");
        check(locale.equals(mc.getLanguageManager().getSelected()), "Wrong locale");
        started = true;
        mc.options.pauseOnLostFocus = false;
        mc.options.tutorialStep = net.minecraft.client.tutorial.TutorialSteps.NONE;
        mc.getWindow().setWindowed(960, 720);
        var rules = new GameRules();
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        rules.getRule(GameRules.RULE_RANDOMTICKING).set(0, null);
        mc.createWorldOpenFlows().createFreshLevel(world, new LevelSettings(world, GameType.SURVIVAL, false,
                Difficulty.EASY, false, rules, WorldDataConfiguration.DEFAULT), new WorldOptions(48064L, false, false),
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
                    && glfwGetWindowAttrib(window, GLFW_FOCUSED) == GLFW_FALSE, "Expected an unfocused hidden client");
            if (!started && mc.screen instanceof TitleScreen) open(mc);
            if (!started || mc.level == null || mc.player == null || mc.getSingleplayerServer() == null
                    || mc.player.tickCount < 50 || phase == Phase.SETUP && mc.screen != null) return;
            var game = mc.getSingleplayerServer();
            check(!game.isPublished() && game.getWorldData().getLevelName().equals(world)
                    && game.getPlayerCount() == 1 && !mc.player.isShiftKeyDown(), "Unexpected session");
            if (!mc.isWindowActive()) mc.setWindowActive(true);
            mc.getToasts().clear();
            check(++age < 220, "Client timeout");
            advance(mc);
        } catch (Throwable problem) {
            closed = true;
            System.out.println("PLOT_FAIL phase=" + phase + " moment=" + moment + " age=" + age + " " + problem);
            problem.printStackTrace();
            mc.stop();
        }
    }

    private static <T> T server(Minecraft mc, Function<ServerPlayer, T> action) {
        var game = mc.getSingleplayerServer();
        var owner = mc.player.getUUID();
        return game.submit(() -> action.apply(game.getPlayerList().getPlayer(owner))).join();
    }

    private void next(Phase target) {
        age = 0;
        phase = target;
    }

    private void select(Minecraft mc, int target, Phase then) {
        slot = target;
        after = then;
        if (slot != mc.player.getInventory().selected) KeyMapping.click(mc.options.keyHotbarSlots[slot].getKey());
        next(Phase.SELECT);
    }

    private void aim(Minecraft mc) {
        var player = mc.player;
        if (after != Phase.GARDEN) {
            player.setXRot(-55);
            player.setYRot(180);
            return;
        }
        var delta = Vec3.atCenterOf(branch()).subtract(player.getEyePosition());
        player.setXRot((float) -Math.toDegrees(Math.atan2(delta.y, delta.horizontalDistance())));
        player.setYRot((float) Math.toDegrees(Math.atan2(-delta.x, delta.z)));
    }

    private BlockPos branch() {
        return step == 0 ? OrchardPlot.SOURCE : OrchardPlot.TARGET;
    }

    private static void swapFruit(Minecraft mc) {
        // Holding use after the drink could otherwise start eating the offhand fruit.
        var player = mc.player;
        check(player.containerMenu == player.inventoryMenu, "Expected closed journal");
        mc.gameMode.handleInventoryMouseClick(player.inventoryMenu.containerId, 21, 40, ClickType.SWAP, player);
    }

    private void advance(Minecraft mc) {
        var player = mc.player;
        var main = InteractionHand.MAIN_HAND;
        switch (phase) {
            case SETUP -> {
                server(mc, p -> { plot.setup(p); return true; });
                select(mc, 0, Phase.USE);
            }
            case SELECT -> {
                aim(mc);
                if (age >= 10 && player.getInventory().selected == slot && player.isInWater()) next(after);
            }
            case GARDEN -> {
                check(mc.hitResult instanceof BlockHitResult && mc.hitResult.getType() == HitResult.Type.BLOCK
                        && ((BlockHitResult) mc.hitResult).getBlockPos().equals(branch()), "Wrong fruit " + mc.hitResult);
                var result = mc.gameMode.useItemOn(player, main, (BlockHitResult) mc.hitResult);
                check(result.consumesAction(), "Branch use rejected " + step);
                next(Phase.REVIEW);
            }
            case REVIEW -> {
                if (age < 8) return;
                server(mc, p -> { plot.garden(p, step, moment == Moment.SECOND); return true; });
                if (++step == 5) select(mc, 0, Phase.USE);
                else select(mc, step == 1 ? 1 : step < 4 ? 2 : 3, Phase.GARDEN);
            }
            case EAT -> {
                check(mc.hitResult.getType() == HitResult.Type.MISS && player.getOffhandItem().isEmpty(),
                        "Expected open sky and empty offhand");
                mc.options.keyUse.setDown(true);
                check(mc.gameMode.useItem(player, main).consumesAction() && player.isUsingItem(), "Food use rejected");
                next(Phase.FINISH);
            }
            case FINISH -> {
                if (player.isUsingItem()) return;
                mc.options.keyUse.setDown(false);
                check(age >= 25, "Item use cut short");
                swapFruit(mc);
                select(mc, 0, Phase.USE);
            }
            case USE -> {
                if (age < 6) return;
                check(mc.screen == null && mc.hitResult.getType() == HitResult.Type.MISS, "Expected open sky");
                int now = server(mc, p -> plot.sample(p, moment, true));
                System.out.println("PLOT_OPEN moment=" + moment + " mask=" + moment.mask + " seconds=" + now);
                pages = new OrchardPages(moment);
                rendered = -1;
                check(mc.gameMode.useItem(player, main).consumesAction(), "Handbook rejected");
                next(Phase.READ);
            }
            case READ -> {
                if (!(mc.screen instanceof CatJournalScreen screen) || rendered < 0 || rendered == pages.lastId
                        || rendered != screen.getMenu().containerId || age < (pages.waitForClock() ? 30 : 3)) return;
                int now = server(mc, p -> plot.sample(p, moment, false));
                rendered = -1;
                if (pages.inspect(mc, screen, now)) next(moment == Moment.FULL ? Phase.INVALIDATE : Phase.CLOSE);
                else next(Phase.READ);
            }
            case INVALIDATE -> {
                server(mc, p -> { plot.moveCherries(p, pages.lastId, false); return true; });
                OrchardPages.click((CatJournalScreen) mc.screen, 1);
                next(Phase.RECHECK);
            }
            case RECHECK -> {
                if (age < 20) return;
                check(mc.screen instanceof CatJournalScreen s && s.getMenu().containerId == pages.lastId,
                        "Stale hand opened a new page");
                server(mc, p -> { plot.moveCherries(p, pages.lastId, true); return true; });
                System.out.println("PLOT_STALE blocked=true");
                next(Phase.CLOSE);
            }
            case CLOSE -> {
                if (age < 4) return;
                check(mc.screen instanceof CatJournalScreen, "Missing closing page");
                mc.screen.onClose();
                next(Phase.NEXT);
            }
            case NEXT -> {
                if (age < 10) return;
                check(mc.screen == null, "Book did not close");
                server(mc, p -> plot.sample(p, moment, false));
                if (moment == Moment.NORMAL) next(Phase.END);
                else if (moment == Moment.FULL) {
                    moment = Moment.NORMAL;
                    mc.options.guiScale().set(2);
                    mc.resizeDisplay();
                    select(mc, 0, Phase.USE);
                } else {
                    moment = Moment.values()[moment.ordinal() + 1];
                    step = 0;
                    if (moment.active) select(mc, 1, Phase.GARDEN);
                    else {
                        swapFruit(mc);
                        select(mc, moment == Moment.SIP ? 4 : 5, Phase.EAT);
                    }
                }
            }
            case END -> {
                if (age < 25) return;
                check(!Files.exists(mc.gameDirectory.toPath().resolve("config/absmod-guide.json")),
                        "Changed handbook bookmarks");
                closed = true;
                System.out.println("PLOT_PASS locale=" + locale + " owner=" + player.getUUID());
                mc.stop();
            }
        }
    }
}
