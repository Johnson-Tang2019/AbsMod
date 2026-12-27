package test.local.absfield;

import static com.abyssredemption.absmod.combat.BlossomRelay.Role.*;
import static com.abyssredemption.absmod.survey.FieldTemper.Phase.*;
import static test.local.absfield.PatrolAudit.HOME;
import static test.local.absfield.PatrolAudit.item;
import static test.local.absfield.PatrolField.check;
import static test.local.absfield.PatrolField.server;

import com.abyssredemption.absmod.combat.BlossomRelay.Role;
import com.abyssredemption.absmod.growth.WeaponMastery;
import com.abyssredemption.absmod.survey.FieldTemper;
import com.abyssredemption.absmod.survey.FieldTemper.Phase;
import com.abyssredemption.absmod.survey.VeinOreBlock;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import java.util.List;
import java.util.function.Consumer;
import net.minecraft.client.KeyMapping;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.HitResult;

/** Runs the calibration route against a release jar. The only artificial ore is on disposable sky pads. */
final class FieldTemperProbe {
    private static final List<String> STAMPS = List.of("sample", "defeat", "complete", "overworld", "nether", "end");
    private static final List<String> MINERALS = List.of("dawn_opal_ore", "ember_silver_ore", "star_tide_ore");
    private static final BlockPos NODE = HOME.south(2);
    private final PatrolField run;
    private int started, duration;

    FieldTemperProbe(PatrolField run) {
        this.run = run;
    }

    private void step(String label, int delay, Consumer<ServerPlayer> action) {
        run.act(label, delay, mc -> server(mc, action));
    }

    private void stage(String label, Phase phase, int mask) {
        step(label, 1, p -> {
            var state = FieldTemper.snapshot(p);
            check(phase == null ? state == null : state != null && state.phase() == phase
                    && state.remainingTicks() > 0 && state.remainingTicks() <= 6000, "Wrong phase " + label + " " + state);
            var file = ServerQuestFile.INSTANCE;
            var team = file.getTeamData(p).orElseThrow();
            int personal = 0, ftb = 0;
            for (int i = 0; i < STAMPS.size(); i++) {
                var id = PatrolAudit.id("progression/field_temper/" + STAMPS.get(i));
                var goal = p.server.getAdvancements().get(id);
                check(goal != null, "Missing goal " + id);
                if (p.getAdvancements().getOrStartProgress(goal).isDone()) personal |= 1 << i;
                var quest = file.getQuest(0x56D0715C1100008DL + i);
                check(quest != null && quest.getTasks().size() == 1, "Missing FTB " + id);
                var task = quest.getTasks().iterator().next();
                check(task.getCodeString().equals("%016X".formatted(0x56D0715C2200008DL + i))
                        && team.isCompleted(quest) == team.isCompleted(task), "Mismatched task " + id);
                if (team.isCompleted(task)) ftb |= 1 << i;
            }
            check(personal == mask && ftb == mask, label + " stamps " + personal + " quests " + ftb);
            System.out.println("CAL_STATE " + label + " phase=" + phase + " personal=" + personal + " ftb=" + ftb);
        });
    }

    private void toggle(String label, boolean hold) {
        run.slot(7);
        run.act("guide " + label, hold ? 27 : 7, mc -> {
            check(mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.MISS && mc.player.onGround()
                    && mc.player.getMainHandItem().is(item("field_guide")) && mc.player.getOffhandItem().is(item("vein_lens"))
                    && !mc.player.isUsingItem() && !mc.player.isShiftKeyDown(), "Expected free trial input " + label);
            if (hold) mc.options.keyUse.setDown(true);
            KeyMapping.click(mc.options.keyUse.getKey());
        });
        run.act("release " + label, 8, PatrolField::release);
    }

    private void mine(String path, boolean natural) {
        run.slot(6);
        step("break " + path, 0, p -> {
            var level = p.serverLevel();
            var ore = BuiltInRegistries.BLOCK.get(PatrolAudit.id(path));
            var state = ore.defaultBlockState().setValue(VeinOreBlock.NATURAL, natural);
            check(p.onGround() && p.canInteractWithBlock(NODE, 0) && level.isEmptyBlock(NODE)
                    && p.getMainHandItem().is(Items.DIAMOND_PICKAXE)
                    && level.setBlockAndUpdate(NODE, state) && p.hasCorrectToolForDrops(state, level, NODE), "Sample " + path);
            started = p.server.getTickCount();
            duration = (int) Math.ceil(1.0 / state.getDestroyProgress(p, level, NODE)) + 1;
            check(duration > 0 && duration < 150, "Sample duration");
            p.gameMode.handleBlockBreakAction(NODE, Action.START_DESTROY_BLOCK, Direction.NORTH, level.getMaxBuildHeight(), 0);
        });
        run.until("stop mining", mc -> {
            var game = mc.getSingleplayerServer();
            var id = mc.player.getUUID();
            return game.submit(() -> {
                if (game.getTickCount() - started < duration) return false;
                var p = game.getPlayerList().getPlayer(id);
                var level = p.serverLevel();
                if (!level.isEmptyBlock(NODE)) p.gameMode.handleBlockBreakAction(NODE, Action.STOP_DESTROY_BLOCK,
                        Direction.NORTH, level.getMaxBuildHeight(), 0);
                check(level.isEmptyBlock(NODE), "Break did not finish");
                System.out.println("CAL_MINE " + path + " natural=" + natural + " ticks=" + (game.getTickCount() - started));
                return true;
            }).join();
        });
        run.act("confirm harvest", 24, mc -> check(mc.screen == null, "Unexpected screen"));
    }

    private void settle(String label, int ticks, boolean sample) {
        run.act("crouch " + label, ticks, mc -> mc.options.keyShift.setDown(true));
        if (sample) {
            step("partial hold", 0, p -> {
                var s = FieldTemper.snapshot(p);
                check(s != null && s.settleTicks() > 0 && s.settleTicks() < 20, "No partial hold " + s);
                System.out.println("CAL_HOLD " + label + " ticks=" + s.settleTicks());
            });
            run.photo("06-partial");
        }
        run.act("stand " + label, 16, PatrolField::release);
    }

    private void fight(String key, int dimension, Role role, int x, int z, int west) {
        run.fight(key, dimension, role, x, 0, z, west, "", 0);
    }

    private void route(int world, Role role, int before, int after) {
        String label = role.name();
        run.camp(world, 0);
        toggle(label, false);
        stage("open" + label, SEARCH, before);
        run.photo("open-" + label);
        mine(MINERALS.get(world), true);
        stage("ore" + label, DEFEAT, before);
        fight("valid" + label, world, role, 10, 0, 0);
        stage("credit" + label, RETURN, before);
        run.photo("hit-" + label);
        run.camp(world, 0);
        settle(label, 26, false);
        stage("end" + label, null, after);
    }

    /** A single isolated blade attempt, with no later run that could hide missing credit. */
    private void boundary(String mode) {
        var edge = new FieldTemperEdge(mode);
        var clock = new FieldTemperClock(edge);
        stage("before", null, 0);
        step("prepare original blade", 8, p -> {
            check(WeaponMastery.imprint(p.getInventory().getItem(1), 1, 1), "Cannot temper edge blade");
            p.inventoryMenu.broadcastFullState();
            clock.arm(p);
        });
        toggle("edge", false);
        stage("open", SEARCH, 0);
        run.photo("edge-01-open");
        mine("deepslate_dawn_opal_ore", true);
        stage("sample", DEFEAT, 1);
        run.photo("edge-02-sampled");
        fight("validBLADE", 0, BLADE, 12, 0, 0);
        stage("kill", RETURN, 3);
        run.camp(0, 0);
        stage("ready", RETURN, 3);
        run.photo("edge-03-ready");
        step("sprint toward the deadline", 0, clock::checkPace);
        run.until("observe the return deadline", mc -> clock.completed(), 6800);
        // AdvancementTask polls every five player ticks in FTB Quests 2101.1.37.
        run.act("check client notice", 12, mc -> edge.checkNotices());
        stage("closed", null, edge.mask());
        run.photo("edge-04-closed");
        run.act("crouch again after closure", 28, mc -> mc.options.keyShift.setDown(true));
        step("no repeat credit", 1, edge::afterHold);
        run.act("release after closure", 12, PatrolField::release);
        stage("quiet", null, edge.mask());
        step("check unchanged mastery", 1, edge::finish);
        run.act("check no repeated notice", 1, mc -> edge.checkNotices());
        run.photo("edge-05-quiet");
    }

    void schedule(String edgeMode) {
        boolean guard = Boolean.getBoolean("absmod.fieldTemperGuardTest");
        boolean arrowGuard = Boolean.getBoolean("absmod.fieldTemperArrowTest");
        var controls = guard ? new FieldTemperGuards(run) : null;
        step("controlled equipment", 24, p -> {
            PatrolBattle.setup(p, true, true);
            p.getInventory().setItem(6, new ItemStack(Items.DIAMOND_PICKAXE));
            p.setItemSlot(EquipmentSlot.OFFHAND, item("vein_lens").getDefaultInstance());
            p.inventoryMenu.broadcastFullState();
        });
        run.camp(0, 0);
        if (!edgeMode.isEmpty()) {
            boundary(edgeMode);
            return;
        }
        toggle("untempered", false);
        stage("before", null, 0);
        step("prepare rank 1 controls", 8, p -> {
            for (int i = 1; i <= 4; i++)
                check(WeaponMastery.imprint(p.getInventory().getItem(i), 1, 1), "Cannot temper " + i);
            var spare = item("meow_blade").getDefaultInstance();
            check(WeaponMastery.imprint(spare, 1, 1), "Spare weapon");
            p.getInventory().setItem(0, spare);
            p.inventoryMenu.broadcastFullState();
        });
        toggle("long", true);
        stage("hold", SEARCH, 0);
        run.photo("01-active");
        if (Boolean.getBoolean("absmod.fieldTemperHudTest")) new FieldTemperHudProbe(run).schedule();
        toggle("stop", false);
        stage("cancel", null, 0);
        run.photo("02-cancel");
        if (Boolean.getBoolean("absmod.fieldTemperClockTest")) {
            var clock = new FieldTemperClock();
            step("observe server timer", 1, clock::arm);
            toggle("timeout", false);
            step("check timer pace", 0, clock::checkPace);
            run.until("expires on tick 6000", mc -> clock.completed(), 6800);
            stage("timedOut", null, 0);
        }
        toggle("travel", false);
        stage("leaving", SEARCH, 0);
        run.camp(1, 0);
        stage("abroad", null, 0);
        run.camp(0, 0);
        toggle("first", false);
        mine("dawn_opal_ore", false);
        stage("placed", SEARCH, 0);
        if (guard) controls.wrongPick();
        mine("ember_silver_ore", true);
        stage("foreign", SEARCH, 0);
        if (guard && arrowGuard) controls.fireBeforeSample();
        mine("deepslate_dawn_opal_ore", true);
        stage("sample", DEFEAT, 1);
        run.photo("03-sampled");
        if (guard && arrowGuard) controls.resumeAfterSample();
        fight("outsideTarget", 0, BOW, 36, 2, 8);
        stage("outsideTarget", DEFEAT, 1);
        fight("outsideOwner", 0, BOW, 0, -27, 0);
        stage("outsideOwner", DEFEAT, 1);
        fight("validBLADE", 0, BLADE, 12, 0, 0);
        stage("kill", RETURN, 3);
        run.photo("04-return");
        settle("far", 26, false);
        stage("far", RETURN, 3);
        run.camp(0, 0);
        run.slot(0);
        settle("spare", 24, false);
        stage("spare", RETURN, 3);
        run.photo("05-spare");
        run.swap(5);
        run.slot(1);
        settle("noLens", 24, false);
        stage("noLens", RETURN, 3);
        run.swap(5);
        run.slot(1);
        if (guard) controls.duplicate();
        settle("partial", 7, true);
        stage("reset", RETURN, 3);
        step("confirm reset", 1, p -> check(FieldTemper.snapshot(p).settleTicks() == 0, "Crouch not reset"));
        settle("clear", 26, false);
        stage("blade", null, 15);
        run.photo("07-clear");
        route(1, BOW, 15, 31);
        route(2, STAFF, 31, 63);
        route(0, GUN, 63, 63);
        run.photo("08-all");
        step("gear audit", 2, p -> {
            for (int i = 1; i <= 4; i++) {
                var gear = p.getInventory().getItem(i);
                var stats = WeaponMastery.read(gear);
                int kills = i == 2 ? 3 : 1;
                check(stats.rank() == 1 && stats.art() == 1 && stats.kills() == kills && stats.points() == kills,
                        "Weapon data " + i + " " + stats);
            }
            check(p.getInventory().countItem(Items.ARROW) == 9 && p.getOffhandItem().is(item("vein_lens"))
                    && p.getInventory().getItem(7).is(item("field_guide")), "Wrong final supplies");
            System.out.println("CAL_GEAR arrows=9 mastery=1,3,1,1");
        });
    }
}
