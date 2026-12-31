package test.local.absfield;

import static org.lwjgl.glfw.GLFW.*;

import dev.ftb.mods.ftbquests.client.ClientQuestFile;
import dev.ftb.mods.ftbquests.client.gui.quests.QuestScreen;
import java.nio.file.Files;
import java.util.ArrayDeque;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.gui.screens.inventory.CraftingScreen;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.Registries;
import net.minecraft.world.Difficulty;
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
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Craft the two original swords in order, with one ordinary smithing-table interaction between them. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class PawGateField {
    static final BlockPos TABLE = new BlockPos(7, 100, 8);
    static final BlockPos SMITH = new BlockPos(9, 100, 8);
    private final String world = System.getProperty("absmod.pawGate", "");
    private final String locale = System.getProperty("absmod.pawLanguage", "zh_cn");
    private final PawGateAudit audit = new PawGateAudit();
    private record Step(String label, int delay, Predicate<Minecraft> action) {}
    private final ArrayDeque<Step> steps = new ArrayDeque<>();
    private boolean opening, running, done;
    private int age, photos;
    private QuestScreen screen;

    public PawGateField() {
        check(world.matches("absmod-paw-gate-[0-9]{13}"), "Unexpected world");
        NeoForge.EVENT_BUS.addListener(this::tick);
    }

    static void check(boolean passed, String message) {
        if (!passed) throw new IllegalStateException(message);
    }

    private void open(Minecraft mc) throws Exception {
        var base = mc.gameDirectory.toPath().toRealPath();
        var jar = ModList.get().getModFileById("absmod").getFile().getFilePath().toRealPath();
        check(base.endsWith("build/season50/paw-gate/" + world.substring(world.length() - 13))
                && jar.getParent().equals(base.resolve("mods"))
                && Files.isRegularFile(base.resolve("paw-gate.json"))
                && !Files.exists(base.resolve("saves").resolve(world))
                && (locale.equals("zh_cn") || locale.equals("en_us"))
                && mc.getLanguageManager().getSelected().equals(locale), "Expected a private fresh profile");
        opening = true;
        mc.options.pauseOnLostFocus = false;
        mc.options.tutorialStep = net.minecraft.client.tutorial.TutorialSteps.NONE;
        mc.getWindow().setWindowed(1320, 816);
        var rules = new GameRules();
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        rules.getRule(GameRules.RULE_DAYLIGHT).set(false, null);
        rules.getRule(GameRules.RULE_WEATHER_CYCLE).set(false, null);
        mc.createWorldOpenFlows().createFreshLevel(world, new LevelSettings(world, GameType.SURVIVAL, false,
                Difficulty.EASY, false, rules, WorldDataConfiguration.DEFAULT), new WorldOptions(50053L, false, false),
                lookup -> lookup.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT)
                        .value().createWorldDimensions(), new TitleScreen());
    }

    private void step(String label, int delay, Consumer<Minecraft> action) {
        steps.add(new Step(label, delay, mc -> { action.accept(mc); return true; }));
    }

    private void until(String label, Predicate<Minecraft> action) {
        steps.add(new Step(label, 1, action));
    }

    private void photo(String name) {
        step(name, 7, mc -> {
            Screenshot.grab(mc.gameDirectory, name + ".png", mc.getMainRenderTarget(), ignored -> {});
            System.out.println("PAW_FRAME " + name);
            photos++;
        });
    }

    private void select(int slot) {
        step("hotbar " + slot, 3, mc -> {
            if (mc.player.getInventory().selected != slot) KeyMapping.click(mc.options.keyHotbarSlots[slot].getKey());
        });
        until("selected " + slot, mc -> mc.player.getInventory().selected == slot && audit.selected == slot);
    }

    private void point(BlockPos block) {
        var target = new Vec3(block.getX() + .5, block.getY() + 1, block.getZ() + .5);
        step("aim " + block, 5, mc -> {
            var direction = target.subtract(mc.player.getEyePosition());
            mc.player.setYRot((float) Math.toDegrees(Math.atan2(-direction.x, direction.z)));
            mc.player.setXRot((float) -Math.toDegrees(Math.atan2(direction.y, direction.horizontalDistance())));
        });
        until("crosshair " + block, mc -> mc.hitResult instanceof BlockHitResult hit
                && hit.getType() == HitResult.Type.BLOCK && hit.getBlockPos().equals(block)
                && hit.getDirection() == Direction.UP && hit.getLocation().distanceTo(target) < .03);
    }

    private static void click(Minecraft mc, int index, int button) {
        mc.gameMode.handleInventoryMouseClick(mc.player.containerMenu.containerId, index, button, ClickType.PICKUP, mc.player);
    }

    private void craft(boolean dark) {
        String item = dark ? "dark_meow_blade" : "meow_blade";
        int[] ingredients = dark ? new int[]{10, 11, 11, 11, 11, 12} : new int[]{13, 14, 14, 14, 14, 15, 16};
        select(7);
        point(TABLE);
        step("open workbench", 3, mc -> KeyMapping.click(mc.options.keyUse.getKey()));
        until("crafting screen", mc -> mc.screen instanceof CraftingScreen);
        for (int i = 0; i < ingredients.length; i++) {
            int from = ingredients[i], to = i + 1;
            step("ingredient " + to, 3, mc -> {
                var menu = mc.player.containerMenu;
                check(menu.getCarried().isEmpty() && menu.getSlot(from).hasItem() && !menu.getSlot(to).hasItem(),
                        "Unexpected ingredients");
                click(mc, from, 0);
                click(mc, to, 1);
                if (!menu.getCarried().isEmpty()) click(mc, from, 0);
            });
        }
        until("take " + item, mc -> mc.player.containerMenu.getSlot(0).getItem().is(PawGateAudit.item(item)));
        photo(dark ? "01-dark-recipe" : "05-normal-recipe");
        step("take " + item, 3, mc -> {
            click(mc, 0, 0);
            click(mc, dark ? 37 : 45, 0);
        });
        until("inventory " + item, mc -> mc.player.getInventory().getItem(dark ? 0 : 8).is(PawGateAudit.item(item))
                && mc.player.containerMenu.getCarried().isEmpty());
        step("close workbench", 5, mc -> mc.screen.onClose());
        until("closed workbench", mc -> mc.screen == null);
    }

    private void quest(String name, int personal) {
        step("client and server " + name, 10, mc -> audit.confirm(mc, name, personal));
        step("open FTB", 3, mc -> screen = ClientQuestFile.openGui());
        step("select chapter", 8, mc -> {
            var target = ClientQuestFile.getInstance().getQuest(PawGateAudit.PAW);
            screen.selectChapter(target.getQuestChapter());
            screen.questPanel.scrollTo(target.getX(), target.getY());
        });
        step("inspect paw quest", 7, mc -> screen.viewQuest(ClientQuestFile.getInstance().getQuest(PawGateAudit.PAW)));
        until("quest visible", mc -> screen.isViewingQuest() && screen.getViewedQuest().id == PawGateAudit.PAW);
        step("read localized objective", 3, mc -> {
            var target = screen.getViewedQuest();
            System.out.println("PAW_TITLE " + name + " " + target.getTitle().getString());
            for (var line : target.getDescription()) System.out.println("PAW_TEXT " + name + " " + line.getString());
        });
        photo(name);
        step("close quest details", 4, mc -> screen.closeQuest());
        step("close quest book", 4, mc -> mc.screen.onClose());
        until("closed FTB", mc -> mc.screen == null);
    }

    private void route() {
        step("ingredients", 1, audit::prepare);
        step("stand", 32, mc -> check(mc.player.onGround(), "Player not standing"));
        craft(true);
        until("dark only", mc -> audit.personal == 1 && audit.quests == 1);
        select(0);
        point(SMITH);
        photo("02-before-engraving");
        step("engrave", 4, mc -> {
            check(mc.screen == null && mc.player.getMainHandItem().is(PawGateAudit.item("dark_meow_blade"))
                    && mc.player.getOffhandItem().getCount() == 1, "Wrong hands");
            KeyMapping.click(mc.options.keyUse.getKey());
        });
        until("obtained paw", mc -> audit.personal == 3 && audit.engraved > 0 && mc.player.getOffhandItem().isEmpty());
        photo("03-engraved");
        until("observe dark-only gate", mc -> audit.now - audit.engraved >= 140);
        quest("04-dark-only", 3);
        craft(false);
        until("normal unlock", mc -> audit.personal == 7 && audit.normal > 0 && (audit.quests & 4) != 0);
        until("automatic reassessment", mc -> audit.now - audit.normal >= 180);
        quest("06-both", 7);
        step("finish", 16, mc -> {
            audit.confirm(mc, "final", 7);
            done = true;
            System.out.println("FIELD_PASS paw_gate world=" + world + " photos=" + photos);
            mc.stop();
        });
    }

    private void tick(ClientTickEvent.Post event) {
        if (done) return;
        var mc = Minecraft.getInstance();
        try {
            long window = mc.getWindow().getWindow();
            check(glfwGetWindowAttrib(window, GLFW_VISIBLE) == GLFW_FALSE
                    && glfwGetWindowAttrib(window, GLFW_FOCUSED) == GLFW_FALSE, "Expected hidden client");
            if (audit.failure != null) throw audit.failure;
            if (!opening && mc.screen instanceof TitleScreen) open(mc);
            var game = mc.getSingleplayerServer();
            if (!opening || game == null || mc.level == null || mc.player == null || mc.player.tickCount < 75) return;
            check(!game.isPublished() && game.getPlayerCount() == 1 && world.equals(game.getWorldData().getLevelName()),
                    "Wrong world");
            if (!mc.isWindowActive()) mc.setWindowActive(true);
            mc.getToasts().clear();
            if (!running) {
                if (mc.screen != null) return;
                running = true;
                route();
            }
            var step = steps.getFirst();
            check(++age < 460, "Timeout " + step.label() + " at " + mc.screen);
            if (age >= step.delay() && step.action().test(mc)) {
                steps.removeFirst();
                age = 0;
            }
        } catch (Throwable error) {
            done = true;
            System.out.println("FIELD_FAIL paw_gate " + error);
            error.printStackTrace();
            mc.stop();
        }
    }
}
