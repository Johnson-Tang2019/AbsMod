package test.local.absfield;

import static test.local.absfield.MineralStepField.check;
import static test.local.absfield.MineralStepField.server;
import static test.local.absfield.StepLedger.HOME;
import static test.local.absfield.StepLedger.item;

import com.abyssredemption.absmod.client.MineralStepHud;
import com.abyssredemption.absmod.growth.MineralSteps;
import com.abyssredemption.absmod.survey.FieldTemper;
import com.abyssredemption.absmod.survey.VeinOreBlock;
import net.minecraft.client.KeyMapping;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.HitResult;

/** Unlock the palette through actual solo trials. No awards, damage calls or step activation calls. */
final class StepRoute {
    private static final BlockPos NODE = HOME.south(2);
    private final MineralStepField run;
    private final StepControls menu;
    private final StepOpponent battle;
    private final StepLedger ledger = new StepLedger();
    private int started, duration;

    StepRoute(MineralStepField run) {
        this.run = run;
        menu = new StepControls(run);
        battle = new StepOpponent(run);
    }

    void schedule(boolean reopen) {
        run.act("read step binding", 0, StepControls::bindings);
        run.step("attach", 5, p -> ledger.attach(p, reopen));
        if (reopen) {
            run.until("reopen state", mc -> MineralStepHud.mode() == 1 && MineralStepHud.duration() == 0);
            run.act("read live recovery", 0, mc -> {
                int hud = MineralStepHud.cooldown();
                server(mc, p -> {
                    System.out.println("STEP_CLIENT time=" + StepLedger.time(p) + " cd="
                            + MineralSteps.snapshot(p).cooldownTicks() + " hud=" + hud);
                    return true;
                });
            });
            run.until("recovery ends naturally", mc -> MineralStepHud.mode() == 1 && MineralStepHud.cooldown() == 0
                    && MineralStepHud.duration() == 0 && server(mc, p -> MineralSteps.snapshot(p).cooldownTicks() == 0));
            run.photo("21-reopen");
            run.step("untouched on reopen", 1, p -> ledger.gear(p, true));
            menu.open("22-retained", 1, 7);
            menu.close();
            run.step("retained marks", 1, p -> ledger.state(p, "reopen", 63, 63));
            return;
        }
        pad(0);
        run.step("fresh", 1, p -> ledger.state(p, "fresh", 0, 0));
        menu.open("01-locked", 0, 0);
        menu.locked();
        menu.close();
        run.slot(1);
        reject("off", false);
        trial(0, "dawn_opal_ore", "02-overworld", 1, 15);
        trial(1, "ember_silver_ore", "03-nether", 3, 31);
        trial(2, "star_tide_ore", "04-end", 7, 63);
        menu.choose("05-dawn", 1, true);
        menu.close();
        pad(0);
        rejectInvalidGear();

        // Use an independently tempered replica of the same item type after the first dash.
        move("06-forward", 1, 1, 0);
        run.slot(0);
        battle.fight("otherBlade", 0, true);
        run.step("no credit for replica", 0, p -> ledger.state(p, "otherBlade", 63, 3));
        reject("switched", true);
        menu.open("07-switch", 1, 7);
        menu.choose("08-ember", 2, false);
        menu.close();
        run.slot(2);
        reject("changedStyle", true);

        pad(0);
        run.act("let the cooldown notice finish", 44, MineralStepField::release);
        move("09-left", 2, 2, 1);
        battle.fight("bow", 2, true);
        run.step("one real follow-up", 1, p -> ledger.state(p, "bow", 63, 39));
        menu.open("10-after-bow", 2, 7);
        menu.choose("11-tide", 3, true);
        menu.close();
        pad(0);
        move("12-leap", 3, 3, -1);
        battle.fight("staff", 3, true);
        run.step("three styles", 1, p -> ledger.state(p, "staff", 63, 63));
        menu.open("13-disable", 3, 7);
        menu.choose("14-off", 0, true);
        menu.choose("15-backstep", 2, true);
        menu.close();

        pad(0);
        move("16-gun", 2, 4, 0);
        battle.fight("gun", 4, true);
        run.step("same gun", 1, p -> ledger.state(p, "gun", 63, 63));
        menu.open("17-change", 2, 7);
        menu.choose("18-blade", 1, false);
        menu.close();
        pad(0);
        move("19-blade", 1, 1, 0);
        battle.fight("originalBlade", 1, true);
        run.step("same blade", 1, p -> ledger.state(p, "blade", 63, 63));

        // Save during a new pursuit. Reopen must retain only selection and recovery.
        pad(0);
        move("20-save", 1, 1, 0);
        run.step("saved owner", 0, p -> ledger.gear(p, false));
    }

    private void pad(int realm) {
        var world = realm == 0 ? Level.OVERWORLD : realm == 1 ? Level.NETHER : Level.END;
        run.step("controlled station " + realm, 20, p -> StepLedger.station(p, realm));
        run.until("land " + realm, mc -> mc.level.dimension() == world && mc.player.onGround()
                && mc.player.blockPosition().equals(HOME));
    }

    private void trial(int realm, String ore, String photo, int mask, int marks) {
        run.swap();
        if (realm != 0) pad(realm);
        run.slot(7);
        run.act("begin " + ore, 6, mc -> {
            check(mc.hitResult != null && mc.hitResult.getType() == HitResult.Type.MISS
                    && mc.player.getOffhandItem().is(item(StepLedger.LENS)), "Expected trial lens");
            KeyMapping.click(mc.options.keyUse.getKey());
        });
        run.act("release " + ore, 7, MineralStepField::release);
        phase(FieldTemper.Phase.SEARCH);
        mine(ore);
        phase(FieldTemper.Phase.DEFEAT);
        run.slot(1);
        battle.fight("trial" + realm, 1, false);
        phase(FieldTemper.Phase.RETURN);
        run.act("settle " + ore, 27, mc -> mc.options.keyShift.setDown(true));
        run.act("release trial", 12, MineralStepField::release);
        run.step("trial stamp", 1, p -> ledger.state(p, "trial" + realm, marks, 0));
        run.swap();
        menu.open(photo, 0, mask);
        if (realm < 2) menu.close();
    }

    private void phase(FieldTemper.Phase step) {
        run.step("check " + step, 1, p -> {
            var state = FieldTemper.snapshot(p);
            check(state != null && state.phase() == step && state.holdingLens(), "Wrong trial stage " + state);
            System.out.println("STEP_TRIAL " + state.ore() + " " + step);
        });
    }

    private void mine(String path) {
        run.slot(6);
        run.step("break " + path, 0, p -> {
            var level = p.serverLevel();
            var ore = BuiltInRegistries.BLOCK.get(StepLedger.id(path));
            var state = ore.defaultBlockState().setValue(VeinOreBlock.NATURAL, true);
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
                System.out.println("STEP_MINE " + path + " natural=true ticks=" + (game.getTickCount() - started));
                return true;
            }).join();
        });
        run.act("confirm harvest", 24, mc -> check(mc.screen == null, "Unexpected screen"));
    }

    private void rejectInvalidGear() {
        run.slot(0);
        reject("untempered", false);
        run.step("prepare spare blade", 6, p -> ledger.temper(p, 0));
        run.slot(1);
        run.step("duplicate in test backpack", 5, p -> {
            check(p.getInventory().getItem(17).isEmpty(), "Occupied duplicate slot");
            p.getInventory().setItem(17, p.getMainHandItem().copy());
            p.inventoryMenu.broadcastFullState();
        });
        reject("duplicate", false);
        run.step("remove test duplicate", 6, p -> {
            check(ItemStack.matches(p.getMainHandItem(), p.getInventory().getItem(17)), "Duplicate changed");
            p.getInventory().removeItemNoUpdate(17);
            p.inventoryMenu.broadcastFullState();
            for (int i = 0; i < 2; ++i) {
                var cell = HOME.south().above(i);
                check(p.level().isEmptyBlock(cell) && p.level().setBlockAndUpdate(cell, Blocks.CHERRY_PLANKS.defaultBlockState()),
                        "Failed to place collision fixture");
            }
        });
        reject("blocked", false);
        run.step("remove only the test obstacle", 5, p -> {
            for (int i = 0; i < 2; ++i) {
                var cell = HOME.south().above(i);
                check(p.level().getBlockState(cell).is(Blocks.CHERRY_PLANKS) && p.level().removeBlock(cell, false),
                        "Missing collision fixture");
            }
        });
        run.act("jump", 0, mc -> mc.options.keyJump.setDown(true));
        run.until("leave ground", mc -> !mc.player.onGround() && mc.player.getDeltaMovement().y > .1);
        run.act("in air", 0, mc -> mc.options.keyJump.setDown(false));
        reject("airborne", false);
        run.until("return to ground", mc -> mc.player.onGround());
        run.step("no rejected progress", 60, p -> ledger.state(p, "invalid", 63, 0));
    }

    private void reject(String reason, boolean recovering) {
        run.act("step " + reason, 0, mc -> StepControls.key(mc, true));
        run.act("release step", 6, mc -> StepControls.key(mc, false));
        run.step("reject " + reason, 0, p -> ledger.blocked(p, reason, recovering));
    }

    private void move(String label, int mode, int slot, int side) {
        run.slot(slot);
        if (slot == 4) run.act("finish TaCZ draw", 65, MineralStepField::release);
        run.until("recover " + label, mc -> MineralStepHud.mode() == mode && MineralStepHud.cooldown() == 0
                && server(mc, p -> MineralSteps.snapshot(p).cooldownTicks() == 0));
        run.step("ready " + label, 1, p -> ledger.prepare(p, mode, slot));
        run.act("press " + label, 0, mc -> {
            mc.options.keyLeft.setDown(side > 0);
            mc.options.keyRight.setDown(side < 0);
            StepControls.key(mc, true);
        });
        run.act("release step " + label, 0, mc -> StepControls.key(mc, false));
        run.act("release direction", 0, MineralStepField::release);
        run.until("confirmation " + label, mc -> MineralStepHud.mode() == mode && MineralStepHud.cooldown() > 95
                && MineralStepHud.duration() > 35);
        run.photo(label);
        run.act("real motion " + label, 3, MineralStepField::release);
        run.step("observe " + label, 0, p -> ledger.moved(p, label, mode, side));
    }
}
