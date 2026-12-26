package test.local.absfield;

import com.abyssredemption.absmod.boss.GuardianJournal;
import com.abyssredemption.absmod.boss.GuardianKind;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.ftb.mods.ftblibrary.ui.IScreenWrapper;
import dev.ftb.mods.ftbquests.client.ClientQuestFile;
import dev.ftb.mods.ftbquests.client.gui.quests.QuestScreen;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;

/** Reopen a disposable test save without granting victories. Optional reward claims go through FTB itself. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class ReopenField {
    private final String world = System.getProperty("absmod.reopenField", "");
    private final String locale = System.getProperty("absmod.testLocale", "");
    private boolean opened;
    private boolean done;
    private int age;
    private QuestScreen screen;

    public ReopenField() {
        if (world.isBlank()) return;
        check(world.matches("absmod-guardians-[0-9]+"), "invalid test world");
        NeoForge.EVENT_BUS.addListener(this::tick);
    }

    private static void check(boolean valid, String detail) {
        if (!valid) throw new AssertionError(detail);
    }

    private static void checkServer(ServerPlayer player, JsonObject victories) {
        var quests = ServerQuestFile.INSTANCE;
        var team = quests.getTeamData(player).orElseThrow();
        for (var kind : GuardianKind.values()) {
            String id = kind.advancement();
            var advancement = player.server.getAdvancements().get(ResourceLocation.parse("absmod:progression/" + id));
            check(advancement != null && player.getAdvancements().getOrStartProgress(advancement).isDone(), id);
            check(team.isCompleted(quests.getQuest(Long.parseUnsignedLong(victories.get(id).getAsString(), 16))), id);
            var trophy = BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse("absmod:" + kind.trophy())).orElseThrow();
            check(player.getInventory().countItem(trophy) == 1, "wrong trophy count " + kind.trophy());
        }
        long finale = Long.parseUnsignedLong(victories.get("nine_guardians").getAsString(), 16);
        check(GuardianJournal.complete(player) && team.isCompleted(quests.getQuest(finale)), "incomplete finale");
        System.out.println("GUARDIAN_REOPEN 9/9 + finale, all rewards retained");
        String test = System.getProperty("absmod.testClaim", "off");
        if ("off".equals(test)) return;
        // The old guardian test world has completed the first school quest but left its level unclaimed.
        var reward = quests.getReward(0x3911000000000000L);
        var owner = player.getUUID();
        int before = player.experienceLevel;
        if ("claim".equals(test)) {
            check(team.isRewardReadyToClaim(owner, reward), "expected an unclaimed level");
            team.claimReward(player, reward, false);
            check(player.experienceLevel == before + 1, "first claim did not give one level");
        } else {
            check("replay".equals(test), "unexpected claim mode");
            check(player.experienceLevel == Integer.getInteger("absmod.testXp", -1), "level changed across upgrade");
        }
        check(team.isRewardClaimed(owner, reward) && !team.isRewardReadyToClaim(owner, reward),
                "missing reward claim");
        int paid = player.experienceLevel;
        var time = team.getRewardClaimTime(owner, reward).orElseThrow();
        team.claimReward(player, reward, false);
        check(player.experienceLevel == paid && team.getRewardClaimTime(owner, reward).orElseThrow().equals(time),
                "duplicate reward or changed claim time");
        System.out.println("FIELD_RESULT claim=" + test + " before=" + before + " paid=" + paid
                + " replay=" + player.experienceLevel + " timestamp=" + time.getTime());
    }

    private static void capture(Path root, JsonObject input) throws IOException {
        var file = ClientQuestFile.getInstance();
        var fields = new JsonObject();
        var links = new JsonObject();
        var gson = new Gson();
        for (var code : input.getAsJsonArray("chapters")) {
            var chapter = file.getChapter(Long.parseUnsignedLong(code.getAsString(), 16));
            fields.addProperty("chapter." + chapter.getCodeString() + ".title", chapter.getTitle().getString());
            for (var quest : chapter.getQuests()) {
                String key = "quest." + quest.getCodeString();
                fields.addProperty(key + ".title", quest.getTitle().getString());
                fields.add(key + ".quest_desc", gson.toJsonTree(quest.getDescription().stream()
                        .map(Component::getString).toList()));
                var limits = new JsonObject();
                for (var task : quest.getTasks()) {
                    String title = "task." + task.getCodeString() + ".title";
                    if (input.getAsJsonObject("titles").has(title)) fields.addProperty(title, task.getTitle().getString());
                    limits.addProperty(task.getCodeString(), task.getMaxProgress());
                }
                var meta = new JsonObject();
                meta.add("limits", limits);
                meta.add("dependencies", gson.toJsonTree(quest.streamDependencies().map(d -> d.getCodeString()).sorted().toList()));
                meta.add("tasks", gson.toJsonTree(quest.getTasks().stream().map(t -> t.getCodeString()).sorted().toList()));
                meta.add("rewards", gson.toJsonTree(quest.getRewards().stream().map(t -> t.getCodeString()).sorted().toList()));
                meta.addProperty("optional", quest.isOptional());
                links.add(quest.getCodeString(), meta);
            }
        }
        Files.writeString(root.resolve("rendered-quests.json"), gson.toJson(fields));
        Files.writeString(root.resolve("rendered-links.json"), gson.toJson(links));
        System.out.println("FIELD_RESULT loaded=" + links.size() + " fields=" + fields.size());
    }

    private void tick(ClientTickEvent.Post event) {
        if (done) return;
        var mc = Minecraft.getInstance();
        var root = mc.gameDirectory.toPath();
        try {
            if (!opened && mc.screen instanceof TitleScreen) {
                opened = true;
                check(locale.equals(mc.getLanguageManager().getSelected()), "wrong locale");
                var jar = ModList.get().getModFileById("absmod").getFile().getFilePath().toRealPath();
                check(jar.getParent().equals(root.resolve("mods").toRealPath()), "wrong JAR " + jar);
                check(Files.isRegularFile(root.resolve("saves").resolve(world).resolve("level.dat")), "copy missing");
                mc.options.pauseOnLostFocus = false;
                mc.getWindow().setWindowed(1320, 816);
                mc.createWorldOpenFlows().openWorld(world, () -> { throw new AssertionError("failed to reopen"); });
                return;
            }
            if (mc.player == null || mc.level == null || mc.getSingleplayerServer() == null) return;
            if (++age < 75) return;
            if (age == 75) {
                var input = JsonParser.parseString(Files.readString(root.resolve("expected.json"))).getAsJsonObject();
                var server = mc.getSingleplayerServer();
                server.submit(() -> checkServer(server.getPlayerList().getPlayers().getFirst(),
                        input.getAsJsonObject("victories"))).join();
                capture(root, input);
                screen = ClientQuestFile.openGui();
                return;
            }
            var file = ClientQuestFile.getInstance();
            boolean baseline = "claim".equals(System.getProperty("absmod.testClaim"));
            if (age == 78) screen.selectChapter(file.getChapter(baseline ? 0x3E00000000000000L : 0x1C4E810187B7DDC2L));
            if (age == 84) screen.viewQuest(file.getQuest(baseline ? 0x3E10000000000000L : 0x56D0715C11000046L));
            if (age == 102) {
                check(mc.screen instanceof IScreenWrapper wrapper && wrapper.getGui() == screen, "quest screen closed");
                Screenshot.grab(mc.gameDirectory, "temper.png", mc.getMainRenderTarget(), message -> {});
            }
            if (age == 121) {
                System.out.println("FIELD_PASS reopen locale=" + locale + " world=" + world);
                done = true;
                mc.stop();
            }
        } catch (Throwable error) {
            System.out.println("FIELD_FAIL " + error);
            error.printStackTrace();
            done = true;
            mc.stop();
        }
    }
}
