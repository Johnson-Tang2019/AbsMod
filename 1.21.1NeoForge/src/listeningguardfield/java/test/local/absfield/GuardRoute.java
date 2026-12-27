package test.local.absfield;

import static test.local.absfield.GuardField.check;
import static test.local.absfield.GuardField.server;
import static test.local.absfield.GuardLedger.ready;
import static test.local.absfield.GuardStrike.Case.*;

import com.abyssredemption.absmod.client.ListeningGuardView;
import com.abyssredemption.absmod.growth.ListeningGuard;
import com.abyssredemption.absmod.growth.MineralSteps;
import net.minecraft.client.CameraType;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;

/** Press the use binding: the vanilla item event, client intent and all combat verdicts belong to the actual mod. */
final class GuardRoute {
    private final GuardField run;
    private final GuardLedger ledger = new GuardLedger();
    private final GuardStrike hit = new GuardStrike();
    private final GuardCalibration field;
    private final GuardReload reload = new GuardReload();

    GuardRoute(GuardField run) {
        this.run = run;
        this.field = new GuardCalibration(run);
    }

    void schedule() {
        run.step("observation post", 20, ledger::setup);
        run.until("land", mc -> mc.player.onGround() && mc.player.blockPosition().equals(GuardLedger.HOME));
        field.calibrate(this);
        reject("offhand", 0);
        field.swap(4);
        reject("untempered", 2);
        reject("dark", 3);
        run.slot(0);
        run.step("carry a test duplicate", 5, p -> {
            check(p.getInventory().getItem(16).isEmpty(), "Unexpected duplicate slot contents");
            p.getInventory().setItem(16, p.getMainHandItem().copy());
            p.inventoryMenu.broadcastFullState();
        });
        reject("duplicate", 0);
        run.step("remove test duplicate", 205, p -> {
            check(ItemStack.matches(p.getMainHandItem(), p.getInventory().getItem(16)), "Test copy changed");
            p.getInventory().removeItemNoUpdate(16);
            p.inventoryMenu.broadcastFullState();
            ledger.verify(p, "invalid", 0, 1);
        });

        run.photo("01-first-idle");
        attempt(HOLD, "02-first-guard", null);
        state("held", 1, 1);
        camera(CameraType.THIRD_PERSON_BACK);
        run.photo("03-back-idle");
        attempt(SIDE, "04-back-guard", null);
        state("side", 1, 1);
        camera(CameraType.THIRD_PERSON_FRONT);
        run.photo("05-front-idle");
        attempt(REAR, "06-front-guard", null);
        state("rear", 1, 1);
        camera(CameraType.FIRST_PERSON);
        attempt(PROJECTILE, null, null);
        state("arrow", 1, 1);
        attempt(LATE, null, null);
        state("late", 1, 1);

        // The first successful hit may be paid entirely from legitimate golden-apple absorption.
        run.slot(8);
        run.act("eat apple", 34, GuardRoute::press);
        run.act("release apple", 5, GuardField::release);
        run.step("golden hearts", 0, p -> check(p.getAbsorptionAmount() > 0 && p.getMainHandItem().isEmpty(), "No absorption"));
        run.slot(0);
        attempt(SWITCH, null, "07-first-deflect");
        run.slot(1);
        run.slot(0);
        run.step("lost the original opportunity", 0, p -> check(ListeningGuard.snapshot(p).answerTicks() == 0, "Swap retained answer"));
        kill("switched", true);
        state("switched", 3, 2);

        attempt(DECOY, null, null);
        kill("decoy", false);
        run.step("original attacker still lives", 0, p ->
                check(ListeningGuard.snapshot(p).answerTicks() > 0, "Other victim consumed answer"));
        state("decoy", 3, 3);
        field.dawn();
        attempt(NIGHT, "08-linked-guard", "09-linked-deflect");
        run.step("step plus night", 0, p -> ledger.verify(p, "linked", 27, 3));
        kill("answer", true);
        run.step("step and guard finished", 0, p -> check(ListeningGuard.snapshot(p).answerTicks() == 0
                && MineralSteps.snapshot(p).durationTicks() == 0, "Expected both windows spent"));
        run.photo("10-answer");
        state("answer", 31, 4);
        camera(CameraType.THIRD_PERSON_BACK);
        attempt(AGAIN, null, "11-back-deflect");
        state("steady", 63, 4);
        run.until("expire all windows", mc -> ListeningGuardView.answer() == 0 && ListeningGuardView.cooldown() == 0
                && server(mc, p -> ListeningGuard.snapshot(p).answerTicks() == 0 && ListeningGuard.snapshot(p).cooldownTicks() == 0));
        run.step("end", 1, p -> {
            hit.healthy();
            ledger.verify(p, "final", 63, 4);
        });
        if (Boolean.getBoolean("absmod.guardApproach")) {
            camera(CameraType.THIRD_PERSON_FRONT);
            camera(CameraType.FIRST_PERSON);
            run.step("unassisted husk", 0, p -> {
                hit.retire();
                ledger.restoreKnockback(p);
                reload.spawn(p);
            });
            run.until("enemy approaches", mc -> {
                if (!server(mc, reload::near)) return false;
                press(mc);
                return true;
            });
            run.act("release approach", 0, GuardField::release);
            run.until("AI direct hit", mc -> server(mc, reload::struck));
            run.step("frozen save and unchanged mastery", 0, p -> {
                reload.frozen(p);
                ledger.verify(p, "saved", 63, 4);
            });
        }
    }

    void restore() {
        run.act("login state", 0, mc -> {
            int client = ListeningGuardView.cooldown();
            check(ListeningGuardView.stance() == 0 && ListeningGuardView.answer() == 0, "Restored client posture");
            server(mc, p -> {
                reload.inspect(p, client);
                ledger.restored(p);
                return true;
            });
        });
        run.until("cooldown elapsed", mc -> ListeningGuardView.cooldown() == 0 && server(mc, reload::cooled));
        run.step("no new rewards", 0, ledger::restored);
    }

    private static void press(Minecraft mc) {
        mc.options.keyUse.setDown(true);
        KeyMapping.click(mc.options.keyUse.getKey());
    }

    private void camera(CameraType type) {
        run.act("toggle camera", 10, mc -> KeyMapping.click(mc.options.keyTogglePerspective.getKey()));
        run.act("check view", 1, mc -> check(mc.options.getCameraType() == type, "Wrong view " + type));
    }

    private void reject(String label, int slot) {
        run.slot(slot);
        run.act("press " + label, 0, GuardRoute::press);
        run.act("release " + label, 6, GuardField::release);
        run.step("check " + label, 0, p -> {
            var state = ListeningGuard.snapshot(p);
            check(ready(p) == 0 && state.stanceTicks() == 0 && state.cooldownTicks() == 0 && state.answerTicks() == 0,
                    "Should not raise " + label);
            System.out.println("GUARD_REJECT " + label);
        });
    }

    void kill(String label, boolean original) {
        run.step("prepare " + label, 3, p -> hit.target(p, original));
        run.until("aim " + label, mc -> mc.hitResult instanceof EntityHitResult target && target.getEntity().getId() == hit.targetId());
        run.act("attack " + label, 2, mc -> mc.options.keyAttack.setDown(true));
        run.act("release " + label, 9, GuardField::release);
        run.step("verify " + label, 0, p -> hit.verifyKill(p, label));
    }

    private void state(String label, int mask, int points) {
        run.step("state " + label, 1, p -> {
            hit.healthy();
            ledger.verify(p, label, mask, points);
            hit.clear();
        });
    }

    private void attempt(GuardStrike.Case plan, String raised, String parry) {
        run.until("recover for " + plan, mc -> ListeningGuardView.cooldown() == 0
                && server(mc, p -> p.onGround() && p.invulnerableTime == 0 && ListeningGuard.snapshot(p).cooldownTicks() == 0));
        run.step("arm " + plan, 4, p -> hit.start(p, plan));
        run.act("use " + plan, 0, mc -> {
            check(mc.screen == null && mc.player.getOffhandItem().isEmpty() && !mc.options.keyUse.isDown()
                    && mc.hitResult != null && mc.hitResult.getType() != HitResult.Type.BLOCK, "Bad use " + plan);
            press(mc);
        });
        if (plan != HOLD) run.act("tap release " + plan, 0, GuardField::release);
        if (raised != null) run.photoWhen(raised, mc -> {
            hit.healthy();
            return ListeningGuardView.stance() > 0 && ListeningGuardView.stance() <= 3;
        });
        if (parry != null) run.photoWhen(parry, mc -> {
            hit.healthy();
            return ListeningGuardView.answer() > 0 && ListeningGuardView.answer() <= 58;
        });
        if (plan == HOLD) {
            run.act("sustain use past cooldown", 51, mc -> check(mc.options.keyUse.isDown(), "Use released"));
            run.act("release hold", 1, GuardField::release);
        }
        run.act("catch up " + plan, 10, GuardField::release);
        run.step("verdict " + plan, 2, hit::finish);
    }
}
