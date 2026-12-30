package test.local.absfield;

import static org.lwjgl.glfw.GLFW.*;

import dev.ftb.mods.ftblibrary.ui.IScreenWrapper;
import dev.ftb.mods.ftbquests.client.ClientQuestFile;
import dev.ftb.mods.ftbquests.client.gui.quests.QuestScreen;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import dev.ftb.mods.ftbquests.quest.TeamData;
import java.nio.file.Files;
import java.util.UUID;
import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.screens.BackupConfirmScreen;
import net.minecraft.client.gui.screens.TitleScreen;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.WorldDataConfiguration;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.levelgen.presets.WorldPresets;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.ModList;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.ItemEntityPickupEvent;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;
import net.neoforged.neoforge.event.tick.PlayerTickEvent;

/** Observe FTB's own checks, without submitting tasks, granting advancements or claiming rewards. */
@Mod(value = "absfield", dist = Dist.CLIENT)
public final class AlloyUnlockField {
    private static final long ALLOY = 0x79667ABB4706871AL, TASK = 0x1240299B47BFBFA8L;
    private static final long PAW = 0x0D575533E7E4BE32L, BLADE = 0x10D294E7E7DE7BAAL, ORE = 0x71E0E638CC9A9003L;
    private final String mode = System.getProperty("absmod.alloyMode", "");
    private final String world = System.getProperty("absmod.alloyWorld", "");
    private final UUID owner = UUID.fromString(System.getProperty("absmod.alloyPlayer"));
    private final boolean fresh = mode.equals("fresh");
    private final boolean legacy = mode.equals("legacy");
    private final boolean completed = mode.equals("completed");
    private final int expected = Integer.getInteger("absmod.alloyCount");
    private final MineAndSmelt fixture = new MineAndSmelt();
    private int ticks, pickups, smelts, frames;
    private boolean opened, confirmed, closed;
    private String previous;
    private volatile Throwable failure;
    private volatile boolean ready;
    private QuestScreen screen;

    public AlloyUnlockField() {
        check(world.matches("absmod-(supply|guardians|alloy)-[0-9]{13}"), "Unexpected world");
        check(mode.matches("legacy|stock|spent|completed|fresh|reopen"), "Unexpected case");
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(this::tick);
        bus.addListener(this::observe);
        bus.addListener((ItemEntityPickupEvent.Post e) -> {
            if (e.getPlayer() instanceof ServerPlayer && e.getOriginalStack().is(item("rose_gold_ingot"))) pickups++;
        });
        bus.addListener((PlayerEvent.ItemSmeltedEvent e) -> {
            if (e.getEntity() instanceof ServerPlayer && e.getSmelting().is(item("rose_gold_ingot"))) smelts++;
        });
    }

    static net.minecraft.world.item.Item item(String name) {
        return BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse("absmod:" + name)).orElseThrow();
    }

    static void check(boolean value, String message) {
        if (!value) throw new IllegalStateException(message);
    }

    static boolean earned(ServerPlayer p, String name) {
        var holder = p.server.getAdvancements().get(ResourceLocation.parse("absmod:progression/" + name));
        check(holder != null, "Unknown advancement " + name);
        return p.getAdvancements().getOrStartProgress(holder).isDone();
    }

    private void checkTeam(TeamData team) {
        check(team.getTeamId().equals(owner), "Unexpected team");
        check(team.getProgress(TASK) == (legacy ? 0 : 1), "Wrong alloy progress");
        check(team.getCompletedTime(ALLOY).isPresent() == !legacy
                && team.getCompletedTime(TASK).isPresent() == !legacy, "Unexpected task or quest status");
        if (!completed) check(team.getCompletedTime(PAW).isEmpty() && team.getCompletedTime(BLADE).isEmpty()
                && team.getCompletedTime(ORE).isPresent(), "Wrong ore, paw or blade progress");
    }

    private void observe(PlayerTickEvent.Post event) {
        if (!(event.getEntity() instanceof ServerPlayer p) || failure != null || ready) return;
        try {
            check(owner.equals(p.getUUID()) && !p.server.isPublished() && p.server.getPlayerCount() == 1
                    && p.gameMode.getGameModeForPlayer() == GameType.SURVIVAL, "Unexpected test player");
            var file = ServerQuestFile.INSTANCE;
            if (file == null) return;
            var team = file.getTeamData(p).orElse(null);
            if (team == null) return;
            ticks++;
            var quest = file.getQuest(ALLOY);
            int count = p.getInventory().countItem(item("rose_gold_ingot"));
            boolean personal = earned(p, "rose_alloy");
            boolean done = team.isCompleted(quest);
            String state = "ingots=" + count + " personal=" + personal + " progress=" + team.getProgress(TASK)
                    + " alloy=" + done + " paw=" + team.isCompleted(file.getQuest(PAW))
                    + " ore=" + team.isCompleted(file.getQuest(ORE)) + " pickups=" + pickups + " smelts=" + smelts;
            if (!state.equals(previous)) System.out.println("ALLOY_STATE tick=" + ticks + " " + state);
            previous = state;
            check(pickups == 0 && (fresh || smelts == 0), "Unexpected ingot pickup or extraction");
            if (!completed) check(!earned(p, "paw_crystal") && !earned(p, "normal_stage_1"), "Blade or paw unlocked");
            if (fresh) {
                if (!fixture.tick(p, ticks, personal, done, team.isCompleted(file.getQuest(ORE)))) return;
            } else {
                check(personal && count == expected, "Personal advancement or inventory changed");
                if (ticks < 125) return;
            }
            if (!legacy && !done && ticks < 450) return;
            check(personal && count == expected && done == !legacy && smelts == (fresh ? 1 : 0), "Unexpected final " + state);
            checkTeam(team);
            System.out.println("ALLOY_FINAL tick=" + ticks + " " + state + " team=" + team.getTeamId()
                    + " timestamp=" + team.getCompletedTime(ALLOY).map(java.util.Date::getTime).orElse(0L));
            ready = true;
        } catch (Throwable error) {
            failure = error;
        }
    }

    private void open(Minecraft mc) throws Exception {
        var base = mc.gameDirectory.toPath().toRealPath();
        var save = base.resolve("saves").resolve(world);
        var jar = ModList.get().getModFileById("absmod").getFile().getFilePath().toRealPath();
        check(base.getParent().endsWith("season46/alloy-qa") && base.getFileName().toString().matches("[0-9]{13}")
                && Files.isRegularFile(base.resolve("alloy.json")) && jar.getParent().equals(base.resolve("mods"))
                && mc.getLanguageManager().getSelected().equals("zh_cn"), "Expected isolated profile");
        opened = true;
        mc.options.pauseOnLostFocus = false;
        mc.getWindow().setWindowed(1320, 816);
        if (fresh) {
            check(!Files.exists(save) && world.equals("absmod-alloy-" + base.getFileName()), "World already present");
            var rules = new GameRules();
            rules.getRule(GameRules.RULE_DOMOBSPAWNING).set(false, null);
            mc.createWorldOpenFlows().createFreshLevel(world, new LevelSettings(world, GameType.SURVIVAL, false,
                    Difficulty.EASY, false, rules, WorldDataConfiguration.DEFAULT), new WorldOptions(46101L, false, false),
                    lookup -> lookup.lookupOrThrow(Registries.WORLD_PRESET).getOrThrow(WorldPresets.FLAT)
                            .value().createWorldDimensions(), new TitleScreen());
        } else {
            check(save.toRealPath().equals(save) && Files.isRegularFile(save.resolve("playerdata").resolve(owner + ".dat")),
                    "Missing closed copy");
            mc.createWorldOpenFlows().openWorld(world, () -> { throw new IllegalStateException("Could not reopen"); });
        }
    }

    private void tick(ClientTickEvent.Post event) {
        if (closed) return;
        var mc = Minecraft.getInstance();
        try {
            long window = mc.getWindow().getWindow();
            check(glfwGetWindowAttrib(window, GLFW_VISIBLE) == GLFW_FALSE
                    && glfwGetWindowAttrib(window, GLFW_FOCUSED) == GLFW_FALSE, "Expected hidden unfocused client");
            if (failure != null) throw failure;
            if (!opened && mc.screen instanceof TitleScreen) {
                open(mc);
                return;
            }
            if (opened && !fresh && !confirmed && mc.screen instanceof BackupConfirmScreen prompt) {
                confirmed = true;
                String text = Component.translatable("selectWorld.backupJoinConfirmButton").getString();
                prompt.children().stream().filter(Button.class::isInstance).map(Button.class::cast)
                        .filter(b -> text.equals(b.getMessage().getString())).findFirst().orElseThrow().onPress();
                return;
            }
            if (!opened || mc.player == null || mc.level == null || !ready || mc.player.tickCount < 50) return;
            if (screen == null && mc.screen != null) return;
            if (!mc.isWindowActive()) mc.setWindowActive(true);
            var file = ClientQuestFile.getInstance();
            var quest = file.getQuest(ALLOY);
            int frame = ++frames;
            if (frame == 12) {
                checkTeam(file.selfTeamData);
                var deps = quest.streamDependencies().map(q -> q.getCodeString()).toList();
                check(deps.equals(legacy ? java.util.List.of("0D575533E7E4BE32") : java.util.List.of())
                        && quest.getTasks().size() == 1
                        && quest.getTasks().iterator().next().getCodeString().equals("1240299B47BFBFA8"),
                        "Unexpected client quest graph");
                System.out.println("ALLOY_CLIENT done=" + file.selfTeamData.isCompleted(quest) + " dependencies=" + deps);
                screen = ClientQuestFile.openGui();
            }
            if (frame == 16) screen.selectChapter(quest.getQuestChapter());
            if (frame == 24) screen.viewQuest(quest);
            if (frame == 46) {
                check(mc.screen instanceof IScreenWrapper wrap && wrap.getGui() == screen, "Quest book closed");
                Screenshot.grab(mc.gameDirectory, "alloy.png", mc.getMainRenderTarget(), ignored -> {});
            }
            if (frame == 66) {
                closed = true;
                System.out.println("FIELD_PASS alloy mode=" + mode + " world=" + world);
                mc.stop();
            }
        } catch (Throwable error) {
            closed = true;
            System.out.println("FIELD_FAIL alloy " + error);
            error.printStackTrace();
            mc.stop();
        }
    }
}
