package test.local.absfield;

import dev.ftb.mods.ftbquests.client.ClientQuestFile;
import dev.ftb.mods.ftbquests.client.gui.quests.QuestScreen;
import dev.ftb.mods.ftbquests.quest.Quest;
import dev.ftb.mods.ftbquests.quest.task.ItemTask;
import dev.ftb.mods.ftblibrary.ui.Panel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.StringJoiner;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.client.tutorial.TutorialSteps;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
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
    private static final int[] IDS = {0x00, 0x01, 0x03, 0x16, 0x20, 0x1A0, 0x1A1, 0x1A2, 0x4A, 0x7B, 0x7C, 0x8D, 0x8E, 0x8F, 0x90, 0x91, 0x92,
            0x93, 0x94, 0x95, 0x96, 0x97, 0x98, 0x99, 0x9A, 0x9B, 0x9C, 0x9D, 0x9E,
            0x9F, 0xA0, 0xA1, 0xA2, 0xA3, 0xA4,
            0xA5, 0xA6, 0xA7, 0xA8, 0xA9, 0xAA,
            0xAB, 0xAC, 0xAD, 0xAE, 0xAF, 0xB0,
            0xB1, 0xB2, 0xB3, 0xB4, 0xB5, 0xB6,
            0xB7, 0xB8, 0xB9, 0xBA, 0xBB, 0xBC,
            0xBD, 0xBE, 0xBF, 0xC0, 0xC1, 0xC2,
            0xC3, 0xC4, 0xC5, 0xC6, 0xC7, 0xC8,
            0xC9, 0xCA, 0xCB, 0xCC, 0xCD, 0xCE,
            0xCF, 0xD0, 0xD1, 0xD2,
            0xD3, 0xD4, 0xD5, 0xD6, 0xD7, 0xD8,
            0xD9, 0xDA, 0xDB, 0xDC, 0xDD, 0xDE,
            0x4C, 0xDF, 0xE0, 0xE1, 0xE2, 0xE3, 0xE4, 0x1A3,
            0xD01, 0xD02, 0xD03};

    private long[] all;
    private boolean bottom;

    private long questId(int index) {
        if (all != null) return all[index];
        return switch (IDS[index]) {
            case 0x00 -> 0x5093C5A19DFEFCB0L;
            case 0x01 -> 0x2EE6DAB584A476BCL;
            case 0x1A0 -> 0x2C65ACFCEBE608D6L;
            case 0x1A1 -> 0x79667ABB4706871AL;
            case 0x1A2 -> 0x71E0E638CC9A9003L;
            case 0x1A3 -> 0x0D575533E7E4BE32L;
            case 0xD01 -> 0x3CA0000000000000L;
            case 0xD02 -> 0x1600000000000001L;
            case 0xD03 -> 0x3E60000000000000L;
            default -> GROUP + IDS[index];
        };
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
        var root = Path.of(System.getProperty("absmod.questRoot")).toRealPath();
        check(dir.getParent().equals(root) && root.endsWith("quest-visual")
                && world.equals("absmod-quest-visual-" + dir.getFileName()) && Files.notExists(dir.resolve("saves").resolve(world))
                && Files.isRegularFile(dir.resolve("profile.json")), "Not a new isolated profile");
        check(mc.getLanguageManager().getSelected().equals(System.getProperty("absmod.questLanguage", "zh_cn")), "Wrong locale");
        if (Boolean.getBoolean("absmod.questAll")) {
            all = Files.readAllLines(dir.resolve("all-panels.txt")).stream()
                    .mapToLong(id -> Long.parseUnsignedLong(id, 16)).toArray();
            check(all.length > 0, "Missing panel list");
            Files.createDirectories(dir.resolve("bottom").resolve("screenshots"));
        }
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

    /** Read the actual synced goals on the same tick as their visible panel. */
    private static void targets(Minecraft mc, Quest quest, String label) {
        var targets = new StringJoiner(",");
        for (var task : quest.getTasksAsList()) {
            if (task instanceof ItemTask item) {
                targets.add(BuiltInRegistries.ITEM.getKey(item.getItemStack().getItem()) + "*" + task.getMaxProgress());
            } else {
                var tag = new CompoundTag();
                task.writeData(tag, mc.level.registryAccess());
                if (tag.contains("dimension")) {
                    targets.add(tag.getString("dimension"));
                } else if (tag.contains("entity")) {
                    targets.add(tag.getString("entity") + "*" + task.getMaxProgress());
                } else {
                    targets.add(tag.getString("advancement") + "/" + tag.getString("criterion"));
                }
            }
        }
        var data = new CompoundTag();
        quest.writeData(data, mc.level.registryAccess());
        System.out.printf(Locale.ROOT, "QUEST_TARGET %s %016X %016X %s deps=%d mode=%s%n", label,
                quest.getChapter().id, quest.id, targets, data.getList("dependencies", Tag.TAG_STRING).size(),
                data.getString("dependency_requirement"));
    }

    private Panel content() {
        try {
            var field = screen.viewQuestPanel.getClass().getDeclaredField("panelContent");
            field.setAccessible(true);
            return (Panel) field.get(screen.viewQuestPanel);
        } catch (ReflectiveOperationException failure) {
            throw new AssertionError(failure);
        }
    }

    private String contentSize() {
        var area = content();
        return area.getWidth() + "x" + area.getHeight() + " content=" + area.getContentHeight();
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
            int count = all == null ? IDS.length : all.length;
            int interval = all == null ? 26 : 6;
            int index = (time - 26) / interval, moment = (time - 26) % interval;
            if (index == count) {
                if (moment == 0) mc.screen.onClose();
                if (moment == (all == null ? 18 : 5)) {
                    check(captured == count && mc.player.getInventory().isEmpty(), "Unexpected progress or photos");
                    done = true;
                    System.out.println("QUEST_VISUAL_PASS panels=" + captured);
                    mc.stop();
                }
                return;
            }
            long id = questId(index);
            var quest = ClientQuestFile.getInstance().getQuest(id);
            check(quest != null && quest.id == id && mc.screen != null, "Missing quest " + id);
            if (moment == 0 && !screen.isChapterSelected(quest.getChapter())) screen.selectChapter(quest.getChapter());
            if (moment == 1) screen.questPanel.scrollTo(quest.getX(), quest.getY());
            if (moment == (all == null ? 6 : 2)) screen.viewQuest(quest);
            if (moment == (all == null ? 19 : 4)) {
                check(screen.isViewingQuest() && screen.getViewedQuest().id == id, "Different quest");
                check(screen.isChapterSelected(quest.getChapter()), "Wrong chapter");
                String label = all == null ? String.format(Locale.ROOT, "%02X", IDS[index])
                        : String.format(Locale.ROOT, "%016X", id);
                String name = quest.getTitle().getString();
                targets(mc, quest, label);
                System.out.println("QUEST_VIEW " + label + " gui=" + mc.screen.width + "x" + mc.screen.height
                        + " box=" + screen.viewQuestPanel.getWidth() + "x" + screen.viewQuestPanel.getHeight()
                        + " body=" + contentSize() + " name=" + name);
                for (var line : quest.getDescription()) {
                    var text = line.getString();
                    if (all != null) text = text.replace("\\", "\\\\").replace("\n", "\\n").replace("\r", "\\r");
                    System.out.println("QUEST_LINE " + label + " " + text);
                }
                pending = "quest-" + label;
                frames = 0;
            }
            if (moment == (all == null ? 22 : 5)) screen.closeQuest();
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
        var panel = content();
        int overflow = panel.getContentHeight() - panel.getHeight();
        if (!bottom) {
            check(all == null || panel.getScrollY() == 0, "Not at start of " + pending);
            Screenshot.grab(mc.gameDirectory, pending + ".png", mc.getMainRenderTarget(), ignored -> {});
            System.out.println("QUEST_PHOTO " + pending);
            if (all != null && overflow > 0) {
                check(panel.movePanelScroll(0, panel.getContentHeight()), "Scroll refused on " + pending);
                bottom = true;
                frames = 0;
                return;
            }
        } else {
            check(overflow > 0 && panel.getScrollY() == overflow, "Scroll failed on " + pending);
            Screenshot.grab(new java.io.File(mc.gameDirectory, "bottom"), pending + ".png",
                    mc.getMainRenderTarget(), ignored -> {});
            System.out.println("QUEST_SCROLL " + pending + " start=0 end=" + overflow);
            bottom = false;
        }
        pending = null;
        ++captured;
    }
}
