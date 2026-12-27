package test.local.absfield;

import static test.local.absfield.PatrolAudit.HOME;
import static test.local.absfield.PatrolField.check;
import static test.local.absfield.PatrolField.server;

import com.abyssredemption.absmod.combat.BlossomRelay.Role;
import com.abyssredemption.absmod.growth.WeaponMastery;
import com.abyssredemption.absmod.survey.FieldTemper;
import com.abyssredemption.absmod.survey.VeinOreBlock;
import net.minecraft.client.KeyMapping;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.protocol.game.ServerboundPlayerActionPacket.Action;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.projectile.AbstractArrow;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.EntityTickEvent;

/** Separate negative controls in a disposable patrol profile. No direct damage, kill or progression calls. */
final class FieldTemperGuards {
    private final PatrolField run;
    private int start, duration, paused;
    private ServerPlayer shooter;
    private AbstractArrow arrow;
    private PatrolBattle control;

    FieldTemperGuards(PatrolField run) { this.run = run; }

    private static FieldTemper.Snapshot phase(ServerPlayer p, FieldTemper.Phase phase) {
        var state = FieldTemper.snapshot(p);
        check(state != null && state.phase() == phase, "Unexpected guard state " + state);
        return state;
    }

    void wrongPick() {
        var pos = HOME.south(2);
        run.act("supply stone pick", 5, mc -> server(mc, p -> {
            check(p.getInventory().getItem(5).isEmpty(), "Guard slot occupied");
            p.getInventory().setItem(5, new ItemStack(Items.STONE_PICKAXE));
            p.inventoryMenu.broadcastFullState();
        }));
        run.slot(5);
        run.act("stone pick start", 0, mc -> server(mc, p -> {
            phase(p, FieldTemper.Phase.SEARCH);
            var level = p.serverLevel();
            var state = BuiltInRegistries.BLOCK.get(PatrolAudit.id("dawn_opal_ore"))
                    .defaultBlockState().setValue(VeinOreBlock.NATURAL, true);
            check(p.onGround() && p.canInteractWithBlock(pos, 0) && level.isEmptyBlock(pos)
                    && p.getMainHandItem().is(Items.STONE_PICKAXE) && level.setBlockAndUpdate(pos, state)
                    && !p.hasCorrectToolForDrops(state, level, pos), "Expected insufficient pick");
            duration = (int) Math.ceil(1.0 / state.getDestroyProgress(p, level, pos)) + 1;
            check(duration > 0 && duration < 250, "Bad stone pick duration");
            start = p.server.getTickCount();
            p.gameMode.handleBlockBreakAction(pos, Action.START_DESTROY_BLOCK, Direction.NORTH, level.getMaxBuildHeight(), 0);
        }));
        run.until("stone pick finish", mc -> {
            var game = mc.getSingleplayerServer();
            var id = mc.player.getUUID();
            return game.submit(() -> {
                if (game.getTickCount() - start < duration) return false;
                var p = game.getPlayerList().getPlayer(id);
                var level = p.serverLevel();
                p.gameMode.handleBlockBreakAction(pos, Action.STOP_DESTROY_BLOCK, Direction.NORTH, level.getMaxBuildHeight(), 0);
                check(level.isEmptyBlock(pos) && p.getMainHandItem().is(Items.STONE_PICKAXE)
                        && p.getMainHandItem().getDamageValue() > 0, "Stone pick did not break ore");
                phase(p, FieldTemper.Phase.SEARCH);
                p.getInventory().removeItemNoUpdate(5);
                p.inventoryMenu.broadcastFullState();
                System.out.println("CAL_GUARD wrongPick broken=true phase=SEARCH");
                return true;
            }).join();
        });
    }

    void duplicate() {
        run.act("mirror original identity", 6, mc -> server(mc, p -> {
            var state = phase(p, FieldTemper.Phase.RETURN);
            check(state.inRange() && state.holdingLens() && state.holdingWeapon() && p.getInventory().getItem(17).isEmpty(),
                    "Not ready for duplicate control");
            p.getInventory().setItem(17, p.getMainHandItem().copy());
            p.inventoryMenu.broadcastFullState();
            check(!phase(p, FieldTemper.Phase.RETURN).holdingWeapon(), "Duplicate accepted");
        }));
        run.act("crouch with duplicate", 30, mc -> mc.options.keyShift.setDown(true));
        run.act("reject duplicate", 0, mc -> server(mc, p -> {
            var state = phase(p, FieldTemper.Phase.RETURN);
            check(p.onGround() && p.isShiftKeyDown() && state.inRange() && state.holdingLens()
                    && !state.holdingWeapon() && state.settleTicks() == 0
                    && ItemStack.matches(p.getMainHandItem(), p.getInventory().getItem(17)), "Duplicate counted");
        }));
        run.act("release duplicate control", 7, PatrolField::release);
        run.act("remove controlled duplicate", 6, mc -> server(mc, p -> {
            check(!p.isShiftKeyDown() && ItemStack.matches(p.getMainHandItem(), p.getInventory().getItem(17)),
                    "Wrong duplicate");
            p.getInventory().removeItemNoUpdate(17);
            p.inventoryMenu.broadcastFullState();
            check(phase(p, FieldTemper.Phase.RETURN).holdingWeapon(), "Original not recognized");
            System.out.println("CAL_GUARD duplicate held=30 settle=0 restored=true");
        }));
    }

    /** Delay this one server projectile until the player mines. Leave trajectory and damage to the game. */
    private void pause(EntityTickEvent.Pre event) {
        if (shooter == null || !(event.getEntity() instanceof AbstractArrow shot)
                || shot.level().isClientSide() || shot.getOwner() != shooter) return;
        if (arrow == null) arrow = shot;
        if (arrow == shot) {
            paused++;
            event.setCanceled(true);
        }
    }

    void fireBeforeSample() {
        var test = new PatrolBattle.Fight("guardEarly", 0, Role.BOW, 0, 0, 6, 0);
        control = new PatrolBattle();
        NeoForge.EVENT_BUS.addListener(this::pause);
        run.act("separate guard bow", 6, mc -> server(mc, p -> {
            var inv = p.getInventory();
            check(inv.getItem(17).isEmpty() && inv.getItem(8).is(Items.ARROW) && inv.getItem(8).getCount() == 12,
                    "Guard supplies");
            var bow = PatrolAudit.item("blossom_bow").getDefaultInstance();
            check(WeaponMastery.imprint(bow, 1, 1), "Guard bow");
            inv.setItem(17, inv.removeItemNoUpdate(2));
            inv.setItem(2, bow);
            inv.getItem(8).grow(1);
            p.inventoryMenu.broadcastFullState();
        }));
        run.slot(2);
        run.act("guard shooting pad", 22, mc -> server(mc, p -> PatrolBattle.position(p, test)));
        run.act("guard target", 18, mc -> server(mc, p -> {
            phase(p, FieldTemper.Phase.SEARCH);
            control.spawn(p, test, true);
            shooter = p;
        }));
        run.until("guard target visible", mc -> mc.level.getEntity(control.targetId()) != null);
        run.act("guard draw", 24, mc -> {
            mc.options.keyUse.setDown(true);
            KeyMapping.click(mc.options.keyUse.getKey());
        });
        run.act("guard loose", 9, mc -> {
            check(mc.player.getTicksUsingItem() >= 20, "Undercharged guard bow");
            PatrolField.release(mc);
        });
        run.act("guard pre-sample flight", 0, mc -> server(mc, p -> {
            phase(p, FieldTemper.Phase.SEARCH);
            check(arrow != null && paused > 0 && arrow.isAlive() && arrow.getOwner() == p
                    && arrow.getPersistentData().getBoolean("absmod:full_draw")
                    && arrow.getPersistentData().hasUUID("absmod:mastery_weapon"), "No actual authorized arrow");
            System.out.println("CAL_GUARD launched phase=SEARCH delayed=true");
        }));
    }

    void resumeAfterSample() {
        run.slot(2);
        run.act("guard resume", 32, mc -> server(mc, p -> {
            check(phase(p, FieldTemper.Phase.DEFEAT).inRange() && arrow.isAlive() && paused > 10 && shooter == p,
                    "Delayed projectile lost");
            shooter = null;
            System.out.println("CAL_GUARD resumed phase=DEFEAT paused=" + paused);
        }));
        run.act("guard real kill", 5, mc -> server(mc, p -> {
            control.verify(p);
            var inv = p.getInventory();
            check(phase(p, FieldTemper.Phase.DEFEAT).inRange() && inv.countItem(Items.ARROW) == 12
                    && WeaponMastery.read(inv.getItem(2)).kills() == 1 && WeaponMastery.read(inv.getItem(17)).kills() == 0,
                    "Delayed kill changed trial");
            inv.setItem(2, inv.removeItemNoUpdate(17));
            p.inventoryMenu.broadcastFullState();
            System.out.println("CAL_GUARD early phase=DEFEAT mastery=1 arrows=12");
        }));
        run.slot(6);
    }
}
