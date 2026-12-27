package test.local.absfield;

import static test.local.absfield.ReserveField.check;

import com.abyssredemption.absmod.growth.MasteryCombat;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerEvent;

/** One world, one weapon per tested identity and one cold restart. Real menu services and battle callbacks only. */
final class ReserveRoute {
    private static final String EMPTY = "1:0:0:0,1:0:0:0,2:0:0:0,1:0:0:0";
    private static final String FULL = "1:3:11:1,2:2:5:5,2:1:5:2,1:0:0:0";
    private final ReserveField run;
    private final ReserveBattle battle;
    private final ReserveMenus menu;
    private ReserveChecks proof;
    private long savedDeadline = -1;

    ReserveRoute(ReserveField run) {
        this.run = run;
        battle = new ReserveBattle(run);
        menu = new ReserveMenus(run);
    }

    private void clock(PlayerEvent.PlayerLoggedInEvent event) {
        if (event.getEntity() instanceof ServerPlayer p) {
            var data = p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
            long now = p.server.overworld().getGameTime();
            savedDeadline = data.getLong("absmod:mastery_ready");
            int left = MasteryCombat.cooldownTicks(p);
            System.out.println("RESERVE_LOGIN ready=" + savedDeadline + " now=" + now + " left=" + left);
        }
    }

    private void snap(String label, int bits, String record, String left) {
        run.step("ledger " + label, 0, p -> proof.snapshot(p, label, bits, record, left));
    }

    void schedule(boolean reopen) {
        proof = new ReserveChecks(reopen);
        if (reopen) NeoForge.EVENT_BUS.addListener(this::clock);
        battle.observe();
        run.step("player", 15, proof::attach);
        run.until("ground", mc -> mc.player.onGround());
        if (reopen) {
            run.step("saved timer", 1, p -> check(savedDeadline > 0 && MasteryCombat.cooldownTicks(p)
                    == Math.clamp(savedDeadline - p.server.overworld().getGameTime(), 0, 200), "Wrong saved clock"));
            snap("cold", 63, FULL, "0,0,0,0");
            menu.restored();
            snap("readOnly", 63, FULL, "0,0,0,0");
            battle.quiet();
            return;
        }
        snap("empty", 0, EMPTY, "1,1,0,1");
        menu.invalid();
        snap("denied", 0, EMPTY, "1,1,2,1");
        menu.install(1, 3, "02-fit");
        String fit = "1:3:6:0,1:0:0:0,2:0:0:0,1:0:0:0";
        snap("fit", 1, fit, "1,1,1,1");
        run.step("transfer copies", 1, p -> ReserveTransferProbe.check(p, p.getInventory().getItem(1)));
        snap("transfer", 1, fit, "1,1,1,1");
        menu.install(1, 3, "03-refill");
        menu.full();
        snap("refilled", 5, "1:3:12:0,1:0:0:0,2:0:0:0,1:0:0:0", "1,1,0,1");
        menu.install(2, 2, "05-tide");
        menu.install(3, 1, "06-dawn");
        snap("ready", 5, "1:3:12:0,1:2:6:0,2:1:6:0,1:0:0:0", "0,0,0,1");

        battle.wound();
        battle.encounter("cancel-primary", 2, 0, 18);
        snap("cancel-primary", 5, "1:3:12:0,1:2:6:1,2:1:6:0,1:0:0:0", "0,0,0,1");
        battle.encounter("primary", 2, 1, 20);
        run.photo("07-primary");
        snap("primary", 5, "1:3:12:0,1:2:6:2,2:1:6:0,1:0:0:0", "0,0,0,1");
        battle.encounter("cooldown", 2, 0, 20);
        snap("cooldown", 5, "1:3:12:0,1:2:6:3,2:1:6:0,1:0:0:0", "0,0,0,1");
        battle.idle();
        battle.encounter("tide", 2, 2, 20);
        run.photo("08-tide");
        snap("tide", 39, "1:3:12:0,1:2:5:4,2:1:6:0,1:0:0:0", "0,0,0,1");
        menu.change();
        snap("changed", 39, "1:3:12:0,2:2:5:4,2:1:6:0,1:0:0:0", "0,0,0,0");

        battle.idle();
        battle.drink();
        battle.encounter("dormant", 2, 0, 20);
        snap("dormant", 39, "1:3:12:0,2:2:5:5,2:1:6:0,1:0:0:0", "0,0,0,0");
        battle.wound();
        battle.encounter("cancel-dawn", 3, 0, 18);
        snap("cancel-dawn", 39, "1:3:12:0,2:2:5:5,2:1:6:1,1:0:0:0", "0,0,0,0");
        battle.encounter("dawn", 3, 1, 20);
        run.photo("10-dawn");
        snap("dawn", 47, "1:3:12:0,2:2:5:5,2:1:5:2,1:0:0:0", "0,0,0,0");
        battle.idle();
        battle.encounter("ember", 1, 3, 20);
        run.photo("11-ember");
        snap("ember", 63, FULL, "0,0,0,0");
        battle.quiet();
    }
}
