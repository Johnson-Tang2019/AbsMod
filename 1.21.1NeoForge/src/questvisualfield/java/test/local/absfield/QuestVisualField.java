package test.local.absfield;

import dev.ftb.mods.ftbquests.client.ClientQuestFile;
import dev.ftb.mods.ftbquests.client.gui.quests.QuestScreen;
import dev.ftb.mods.ftblibrary.ui.Panel;
import java.nio.file.Files;
import java.util.Locale;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.registries.Registries;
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
import net.neoforged.neoforge.client.event.RenderFrameEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Inspect the actual installed FTB panels in a new single-player profile. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class QuestVisualField {
    private static final long CHAPTER = 0x1C4E810187B7DDC2L;
    private static final long GROUP = 0x56D0715C11000000L;
    private static final int[] IDS = {0x01, 0x16, 0x4A, 0x7B, 0x7C, 0x8D, 0x8E, 0x8F, 0x90, 0x91, 0x92, 0x93, 0x94, 0x95, 0x96, 0x97, 0x98, 0x99, 0x9A, 0x9B, 0x9C, 0x9D, 0x9E,
            0x9F, 0xA0, 0xA1, 0xA2, 0xA3, 0xA4,
            0xA5, 0xA6, 0xA7, 0xA8, 0xA9, 0xAA,
            0xAB, 0xAC, 0xAD, 0xAE, 0xAF, 0xB0,
            0xB1, 0xB2, 0xB3, 0xB4, 0xB5, 0xB6,
            0xB7, 0xB8, 0xB9, 0xBA, 0xBB, 0xBC,
            0xBD, 0xBE, 0xBF, 0xC0, 0xC1, 0xC2,
            0xC3, 0xC4, 0xC5, 0xC6, 0xC7, 0xC8};
    private static long questId(int index) {
        return IDS[index] == 1 ? 0x2EE6DAB584A476BCL : GROUP + IDS[index];
    }

    private final String world = System.getProperty("absmod.questVisual", "");
    private final boolean wide = Boolean.getBoolean("absmod.questWide");
    private boolean opened, done;
    private QuestScreen screen;
    private int time, frames, captured, waiting;
    private String pending;

    public QuestVisualField() {
        if (!world.matches("absmod-quest-visual-[0-9]{13}")) return;
        NeoForge.EVENT_BUS.addListener(this::tick);
        NeoForge.EVENT_BUS.addListener(this::frame);
    }

    private static void check(boolean okay, String message) {
        if (!okay) throw new AssertionError(message);
    }

    private void start(Minecraft mc) throws Exception {
        var dir = mc.gameDirectory.toPath().toRealPath();
        check(dir.getParent().endsWith("build/field/quest-visual")
                && world.equals("absmod-quest-visual-" + dir.getFileName()) && Files.notExists(dir.resolve("saves").resolve(world))
                && Files.isRegularFile(dir.resolve("profile.json")), "Not a new isolated profile");
        check(mc.getLanguageManager().getSelected().equals(System.getProperty("absmod.questLanguage", "zh_cn")), "Wrong locale");
        opened = true;
        mc.options.pauseOnLostFocus = false;
        mc.options.tutorialStep = TutorialSteps.NONE;
        mc.getWindow().setWindowed(wide ? 1650 : 1320, wide ? 1050 : 816);
        var rules = new GameRules();
        rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
        mc.createWorldOpenFlows().createFreshLevel(world, new LevelSettings(world, GameType.SURVIVAL,
                false, Difficulty.PEACEFUL, false, rules, WorldDataConfiguration.DEFAULT),
                new WorldOptions(301234L, false, false), lookup -> lookup.lookupOrThrow(Registries.WORLD_PRESET)
                        .getOrThrow(WorldPresets.FLAT).value().createWorldDimensions(), new TitleScreen());
    }

    private String contentSize() {
        try {
            var field = screen.viewQuestPanel.getClass().getDeclaredField("panelContent");
            field.setAccessible(true);
            var area = (Panel) field.get(screen.viewQuestPanel);
            return area.getWidth() + "x" + area.getHeight() + " content=" + area.getContentHeight();
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            return "unknown";
        }
    }

    private void tick(ClientTickEvent.Post event) {
        if (done) return;
        var mc = Minecraft.getInstance();
        try {
            if (!opened && mc.screen instanceof TitleScreen) {
                start(mc);
                return;
            }
            var game = mc.getSingleplayerServer();
            if (!opened || game == null || mc.level == null || mc.player == null || mc.player.tickCount < 80) return;
            check(!game.isPublished() && game.getPlayerCount() == 1 && world.equals(game.getWorldData().getLevelName()),
                    "Wrong world");
            if (mc.getOverlay() != null || pending != null) {
                check(++waiting < 240, "Waiting for an unobstructed frame");
                return;
            }
            waiting = 0;
            mc.getToasts().clear();
            if (!mc.isWindowActive()) mc.setWindowActive(true);
            ++time;
            if (time == 1) screen = ClientQuestFile.openGui();
            if (time == 10) screen.selectChapter(ClientQuestFile.getInstance().getChapter(CHAPTER));
            if (time == 15) screen.addZoom((16 - screen.getZoom()) / 4.0);
            if (time < 26) return;
            int index = (time - 26) / 26, moment = (time - 26) % 26;
            if (index == IDS.length) {
                if (moment == 0) mc.screen.onClose();
                if (moment == 18) {
                    check(captured == IDS.length && mc.player.getInventory().isEmpty(), "Unexpected progress or photos");
                    done = true;
                    System.out.println("QUEST_VISUAL_PASS panels=" + captured);
                    mc.stop();
                }
                return;
            }
            long id = questId(index);
            var quest = ClientQuestFile.getInstance().getQuest(id);
            check(quest != null && quest.id == id && mc.screen != null, "Missing quest " + id);
            if (moment == 1) screen.questPanel.scrollTo(quest.getX(), quest.getY());
            if (moment == 6) screen.viewQuest(quest);
            if (moment == 19) {
                check(screen.isViewingQuest() && screen.getViewedQuest().id == id, "Different quest");
                String label = String.format(Locale.ROOT, "%02X", IDS[index]);
                String name = quest.getTitle().getString();
                System.out.println("QUEST_VIEW " + label + " gui=" + mc.screen.width + "x" + mc.screen.height
                        + " box=" + screen.viewQuestPanel.getWidth() + "x" + screen.viewQuestPanel.getHeight()
                        + " body=" + contentSize() + " name=" + name);
                for (var line : quest.getDescription())
                    System.out.println("QUEST_LINE " + label + " " + line.getString());
                pending = "quest-" + label;
                frames = 0;
            }
            if (moment == 22) screen.closeQuest();
        } catch (Throwable failure) {
            done = true;
            System.out.println("QUEST_VISUAL_FAIL tick=" + time + " " + failure);
            failure.printStackTrace();
            mc.stop();
        }
    }

    private void frame(RenderFrameEvent.Post event) {
        var mc = Minecraft.getInstance();
        if (done || pending == null || mc.getOverlay() != null || ++frames < 6) return;
        if (mc.screen == null || !screen.isViewingQuest()
                || screen.getViewedQuest().id != questId(captured)) return;
        Screenshot.grab(mc.gameDirectory, pending + ".png", mc.getMainRenderTarget(), ignored -> {});
        System.out.println("QUEST_PHOTO " + pending);
        pending = null;
        ++captured;
    }
}
