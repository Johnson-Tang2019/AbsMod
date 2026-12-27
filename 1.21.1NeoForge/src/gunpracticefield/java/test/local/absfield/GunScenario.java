package test.local.absfield;

import static test.local.absfield.GunPracticeField.check;
import static test.local.absfield.GunPracticeField.server;

import com.abyssredemption.absmod.combat.GunPractice;
import com.tacz.guns.api.client.gameplay.IClientPlayerGunOperator;
import com.tacz.guns.api.entity.ShootResult;
import com.tacz.guns.client.input.ReloadKey;
import net.minecraft.client.Minecraft;
import org.lwjgl.glfw.GLFW;

/** The three-role control does not load this adapter or any TaCZ symbols. */
final class GunScenario {
    private final GunPracticeField run;
    private final GunLedger ledger;
    private final GunRange range = new GunRange();

    GunScenario(GunPracticeField run, GunLedger ledger) {
        this.run = run;
        this.ledger = ledger;
    }

    void schedule(boolean reopen) {
        if (reopen) {
            run.until("saved targets", mc -> server(mc, range::restore));
            run.step("no pending opportunity", 10, p -> ledger.state(p, "cold", 63, 23, true));
            run.photo("13-restored");
            return;
        }
        run.step("supplies", 12, range::setup);
        run.until("dry ground", mc -> mc.player.onGround());

        // The spare weapon has exactly three rounds left after the first shot. Interrupt its first reload.
        select(1);
        run.step("check spare", 0, p -> ledger.state(p, "spare", 0, 4, true));
        fire("control", 1, 0, 8, 3, 64, "01-control");
        reload(true);
        run.slot(2);
        run.step("interrupted", 43, p -> ledger.state(p, "interrupted", 0, -1, true));
        run.step("no transfer", 0, p -> {
            range.status("interrupted", 8, 3, 64, 1);
            ledger.state(p, "cancel", 0, -1, true);
        });
        run.photo("02-interrupted");

        select(0);
        run.step("check ready", 0, p -> ledger.state(p, "start", 0, 8, true));
        run.photo("03-start");
        fire("open", 2, 0, 7, 3, 64, "04-first");
        fire("tempo", 3, 1, 6, 3, 64, "05-tempo");
        fire("switch", 4, 3, 5, 3, 64, "06-other");
        fire("loop", 5, 7, 4, 3, 64, "07-loop");
        fire("repeat", 6, 7, 3, 3, 64, "08-low");
        reload(false);
        run.act("reload pose", 4, GunPracticeField::release);
        run.photo("09-reload");
        run.until("wait for actual completion", mc -> server(mc, range::finished));
        // The loader emits the reload callback inside a player tick. Let FTB process it before checking both stores.
        run.act("deliver reload awards", 6, GunPracticeField::release);
        run.step("rounds transferred", 1, p -> {
            range.status("loaded", 24, 3, 43, 6);
            ledger.state(p, "loaded", 47, 24, true);
        });
        run.photo("10-ready");
        fire("follow", 7, 63, 23, 3, 43, "11-follow");
        run.step("no repeated grant", 5, p -> {
            range.status("saved", 23, 3, 43, 7);
            ledger.state(p, "saved", 63, 23, true);
            var row = GunPractice.snapshot(p);
            check(row.startTicks() > 0 && row.followTicks() == 0 && !row.pending(), "No active practice before restart");
        });
        run.photo("12-saved");
    }

    private void select(int slot) {
        run.slot(slot);
        run.act("wait for draw", 39, GunPracticeField::release);
    }

    private void fire(String name, int round, int expected, int main, int spare, int reserve, String frame) {
        run.act("aim " + name, 3, mc -> {
            mc.player.setYRot((float) Math.toDegrees(Math.atan2(round == 4 ? -2 : 2, 7)));
            mc.player.setXRot(0);
        });
        // Flight costs one tick at this range. The 1.21.1 FTB AdvancementTask polls every five ticks.
        run.act("fire " + name, 7, mc -> {
            var result = IClientPlayerGunOperator.fromLocalPlayer(mc.player).shoot();
            check(result == ShootResult.SUCCESS, "TaCZ rejected " + name + " " + result);
        });
        run.step("hit " + name, 1, p -> {
            range.status(name, main, spare, reserve, round);
            ledger.state(p, name, expected, round == 1 ? spare : main, true);
            var row = GunPractice.snapshot(p);
            check(row.startTicks() > 0 && row.switchTicks() > 0 && row.followTicks() == 0
                    && !row.pending() && (row.loopTicks() > 0) == (round == 4 || round == 5), "Wrong hit window " + row);
        });
        run.photo(frame);
    }

    private void reload(boolean control) {
        run.act("R press", 0, mc -> key(mc, GLFW.GLFW_PRESS));
        run.act("R release", 0, mc -> key(mc, GLFW.GLFW_RELEASE));
        run.until("observe tactical state", mc -> server(mc, p -> range.loading(p, control)));
    }

    private static void key(Minecraft mc, int action) {
        int key = ReloadKey.RELOAD_KEY.getKey().getValue();
        check(key == GLFW.GLFW_KEY_R, "Different reload key");
        if (action == GLFW.GLFW_PRESS) System.out.println("GUN_PRACTICE_KEY reload=" + key);
        mc.keyboardHandler.keyPress(mc.getWindow().getWindow(), key, 0, action, 0);
    }
}
