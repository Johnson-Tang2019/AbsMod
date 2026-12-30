package test.local.absfield;

import static org.lwjgl.glfw.GLFW.*;

import com.abyssredemption.absmod.boss.DuelChallenge;
import com.abyssredemption.absmod.boss.DuelRecords;
import com.abyssredemption.absmod.boss.GuardianEncounter;
import com.abyssredemption.absmod.boss.GuardianJournal;
import com.abyssredemption.absmod.client.DuelHintHud;
import com.abyssredemption.absmod.combat.GunPractice;
import com.abyssredemption.absmod.network.DuelHintPayload.Cue;
import dev.ftb.mods.ftblibrary.ui.IScreenWrapper;
import dev.ftb.mods.ftbquests.client.ClientQuestFile;
import dev.ftb.mods.ftbquests.client.gui.quests.QuestScreen;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import dev.ftb.mods.ftbquests.quest.TeamData;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.BackupConfirmScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.GameType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/** Reopen an unmodified copy. Learn the scores from the loaded server, never from a fixture. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class DuelReopenField {
    private record Entry(String key, int suffix, int page) {
        long quest() { return 0x56D0715C11000000L + suffix; }
        long task() { return 0x56D0715C22000000L + suffix; }
    }

    private static final List<Entry> ENTRIES = List.of(new Entry("hare_draw", 0xD1, 44),
            new Entry("wing_cast", 0xD2, 45), new Entry("fox_reload", 0xD0, 46),
            new Entry("hart_return", 0xCF, 47));
    private final String world = System.getProperty("absmod.duelReopen", "");
    private final List<Entry> wins = new ArrayList<>();
    private volatile Throwable problem;
    private volatile boolean ready;
    private volatile int observations;
    private boolean opened, closed, confirmed;
    private int frames;
    private QuestScreen screen;

    public DuelReopenField() {
        if (world.isBlank()) return;
        check(world.matches("absmod-duel-reopen-[0-9]{13}"), "unexpected world");
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(this::server);
        bus.addListener(this::client);
        bus.addListener((net.neoforged.neoforge.event.entity.living.LivingDamageEvent.Post event) -> {
            if (event.getEntity() instanceof GuardianEncounter && event.getNewDamage() > 0)
                problem = new AssertionError("unexpected guardian fight");
        });
    }

    private static void check(boolean ok, String why) {
        if (!ok) throw new AssertionError(why);
    }

    private static Object observe(Class<?> type, String key) throws ReflectiveOperationException {
        var field = type.getDeclaredField(key);
        field.setAccessible(true);
        return field.get(null);
    }

    private static void credit(TeamData team, Entry entry, boolean earned, String side) {
        long quest = team.getCompletedTime(entry.quest()).map(java.util.Date::getTime).orElse(0L);
        long task = team.getCompletedTime(entry.task()).map(java.util.Date::getTime).orElse(0L);
        long progress = team.getProgress(entry.task());
        check((quest > 0) == earned && (task > 0) == earned && progress == (earned ? 1 : 0), entry.key);
        System.out.println("DUEL_REOPEN_TEAM side=" + side + " id=" + entry.key + " quest=" + quest
                + " task=" + task + " progress=" + progress + " owner=" + team.getTeamId());
    }

    private void server(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer player) || problem != null) return;
        try {
            check(!player.server.isPublished() && player.server.getPlayerCount() == 1
                    && player.gameMode.getGameModeForPlayer() == GameType.SURVIVAL, "unexpected game mode");
            check(((Map<?, ?>) observe(DuelChallenge.class, "ACTIVE")).isEmpty()
                    && !GunPractice.watching(player), "live window survived restart");
            ++observations;
            if (ready || observations < 65) return;
            for (var level : player.server.getAllLevels()) for (var entity : level.getAllEntities())
                check(!(entity instanceof GuardianEncounter), "guardian survived restart");
            var server = ServerQuestFile.INSTANCE;
            var team = server.getTeamData(player).orElseThrow();
            check(team.getTeamId().equals(player.getUUID()), "unexpected solo team");
            var ledger = player.getPersistentData().getCompound("PlayerPersisted").copy();
            var pages = GuardianJournal.pages(player);
            check(pages.size() == 47, "wrong journal length");
            for (var entry : ENTRIES) {
                var row = DuelRecords.snapshot(player, entry.key);
                check(DuelRecords.readable(player, entry.key), "unreadable " + entry.key);
                boolean done = row.wins() > 0;
                if (done) wins.add(entry);
                var advancement = player.server.getAdvancements().get(ResourceLocation.parse(
                        "absmod:progression/duel/" + entry.key));
                check(advancement != null && player.getAdvancements().getOrStartProgress(advancement).isDone() == done,
                        "personal advancement " + entry.key);
                check(team.isCompleted(server.getQuest(entry.quest())) == done, "team quest " + entry.key);
                credit(team, entry, done, "server");
                String title = Component.translatable("guide.absmod.duel.title." + entry.key).getString();
                String text = pages.get(entry.page - 1).raw().getString();
                check(pages.get(42).raw().getString().contains((done ? "+ " : "- ") + title)
                        && text.startsWith(title + "\n"), "wrong journal row " + entry.key);
                if (done) {
                    check(text.contains(Component.translatable("guide.absmod.duel.wins", row.wins()).getString())
                            && text.contains(Component.translatable("guide.absmod.duel.best", row.best()).getString())
                            && text.contains(Component.translatable("guide.absmod.duel.last", row.last()).getString()),
                            "wrong journal result " + entry.key);
                } else check(text.contains(Component.translatable("guide.absmod.duel.empty").getString()), "false score");
                System.out.println("DUEL_REOPEN_SCORE id=" + entry.key + " wins=" + row.wins()
                        + " best=" + row.best() + " last=" + row.last() + " page=" + entry.page);
            }
            check(!wins.isEmpty() && ledger.equals(player.getPersistentData().getCompound("PlayerPersisted")),
                    "missing or mutated records");
            ready = true;
        } catch (Throwable error) {
            problem = error;
        }
    }

    private void client(ClientTickEvent.Post event) {
        if (closed) return;
        var mc = Minecraft.getInstance();
        try {
            long handle = mc.getWindow().getWindow();
            check(glfwGetWindowAttrib(handle, GLFW_VISIBLE) == GLFW_FALSE
                    && glfwGetWindowAttrib(handle, GLFW_FOCUSED) == GLFW_FALSE, "client not hidden");
            if (problem != null) throw problem;
            if (!opened && mc.screen instanceof TitleScreen) {
                opened = true;
                var root = mc.gameDirectory.toPath().toRealPath();
                var jar = ModList.get().getModFileById("absmod").getFile().getFilePath().toRealPath();
                var save = root.resolve("saves").resolve(world);
                check(root.endsWith("build/season47/duel-reopen/" + world.substring(world.length() - 13))
                        && jar.getParent().equals(root.resolve("mods")) && save.equals(save.toRealPath())
                        && Files.isRegularFile(save.resolve("level.dat")), "unexpected copy or mod directory");
                mc.getWindow().setWindowed(1280, 800);
                mc.createWorldOpenFlows().openWorld(world, () -> { throw new AssertionError("failed to reopen"); });
                return;
            }
            if (opened && !confirmed && mc.screen instanceof BackupConfirmScreen prompt) {
                confirmed = true;
                String label = Component.translatable("selectWorld.backupJoinConfirmButton").getString();
                prompt.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                        .filter(button -> label.equals(button.getMessage().getString())).findFirst().orElseThrow().onPress();
                return;
            }
            if (mc.player == null || mc.level == null) return;
            check(observe(DuelHintHud.class, "cue") == Cue.OFF, "stale HUD");
            if (!ready || screen == null && mc.screen != null) return;
            // Allow FTB's UI to progress in the invisible test client. Native focus stays off.
            if (!mc.isWindowActive()) mc.setWindowActive(true);
            var file = ClientQuestFile.getInstance();
            if (screen == null) {
                for (var entry : ENTRIES) {
                    check(file.selfTeamData.isCompleted(file.getQuest(entry.quest())) == wins.contains(entry),
                            "client quest " + entry.key);
                    credit(file.selfTeamData, entry, wins.contains(entry), "client");
                }
                screen = ClientQuestFile.openGui();
                return;
            }
            int n = frames / 30, age = frames++ % 30;
            if (n >= wins.size()) {
                System.out.println("DUEL_REOPEN_PASS owner=" + mc.player.getUUID() + " completed=" + wins.size()
                        + " observations=" + observations + " hidden=true active=0 guns=0 hints=0");
                closed = true;
                mc.stop();
                return;
            }
            var entry = wins.get(n);
            var quest = file.getQuest(entry.quest());
            if (age == 3) screen.selectChapter(quest.getChapter());
            if (age == 5) screen.questPanel.scrollTo(quest.getX(), quest.getY());
            if (age == 9) screen.viewQuest(quest);
            if (age == 20) {
                check(mc.screen instanceof IScreenWrapper wrapper && wrapper.getGui() == screen
                        && screen.isChapterSelected(quest.getChapter()) && screen.getViewedQuest().id == quest.id,
                        "different quest screen");
                Screenshot.grab(mc.gameDirectory, entry.key + ".png", mc.getMainRenderTarget(), message -> {});
                System.out.println("DUEL_REOPEN_VIEW id=" + entry.key + " title=" + quest.getTitle().getString());
            }
            if (age == 26) screen.closeQuest();
        } catch (Throwable error) {
            System.out.println("DUEL_REOPEN_FAIL " + error);
            error.printStackTrace();
            closed = true;
            mc.stop();
        }
    }
}
