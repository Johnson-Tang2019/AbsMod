package test.local.absfield;

import com.abyssredemption.absmod.commission.CommissionLedger.Result;
import com.abyssredemption.absmod.commission.CommissionMenu;
import dev.ftb.mods.ftblibrary.icon.Color4I;
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import dev.ftb.mods.ftbteams.data.PartyTeam;
import java.io.IOException;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

import static test.local.absfield.BoardTrial.*;

@Mod(value = "absfield", dist = Dist.DEDICATED_SERVER)
public final class BoardServer {
    private BoardAccounts a, b;
    private BoardTea tea;
    private Mob target;
    private boolean done, started;
    private int position, age, together, settled;

    public BoardServer() {
        validate("server");
        NeoForge.EVENT_BUS.addListener(this::tick);
    }

    private void tick(ServerTickEvent.Post event) {
        if (done) return;
        var server = event.getServer();
        try {
            check(server.isDedicatedServer() && server.getPort() == Integer.getInteger("absfield.port", -1)
                    && server.getWorldData().getLevelName().equals("absmod-party-" + SESSION), "not test world");
            if (a == null) {
                var alpha = server.getPlayerList().getPlayerByName(ALPHA);
                var beta = server.getPlayerList().getPlayerByName(BETA);
                check(server.getTickCount() < 7200, "login timeout");
                if (alpha == null || beta == null || ++together < 100) return;
                a = new BoardAccounts(alpha);
                b = new BoardAccounts(beta);
                setup(server);
            }
            check(a.p.connection.isAcceptingMessages() && b.p.connection.isAcceptingMessages(), "lost client");
            var stage = STEPS.get(position);
            check(++age < 750, "timeout " + stage);
            if (!started) {
                if (!prepare(stage)) return;
                mark("server", stage);
                started = true;
                return;
            }
            if (!ready(ALPHA, stage) || !ready(BETA, stage)) return;
            if (++settled < (stage == Step.TAKE ? 42 : 10)) return;
            if (!verify(stage)) return;
            System.out.println("BOARD_STEP " + RUN + " " + stage + " tick=" + server.getTickCount());
            age = settled = 0;
            started = false;
            if (++position == STEPS.size()) {
                done = true;
                server.saveEverything(true, true, true);
                System.out.println("BOARD_PASS " + RUN + " alpha=31 beta=3 shared=31 hunt=0/1 paper=2/7");
                server.halt(false);
            }
        } catch (Throwable error) {
            done = true;
            System.out.println("BOARD_FAIL server=" + RUN + " step=" + position + " age=" + age + " " + error);
            error.printStackTrace();
            server.halt(false);
        }
    }

    private void setup(MinecraftServer server) throws Exception {
        if (!REOPEN) {
            var world = server.overworld();
            world.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
            world.getGameRules().getRule(GameRules.RULE_DOMOBLOOT).set(false, server);
            world.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server);
            world.setDayTime(4000);
            for (var pos : BlockPos.betweenClosed(-10, 89, -8, 10, 89, 12))
                world.setBlockAndUpdate(pos, Blocks.SMOOTH_QUARTZ.defaultBlockState());
            var manager = FTBTeamsAPI.api().getManager();
            var party = (PartyTeam) manager.createPartyTeam(a.p, "Petal House", "", Color4I.WHITE);
            party.invite(a.p, List.of(b.p.getGameProfile()));
            party.join(b.p);
            for (var player : List.of(a, b)) {
                player.tasks(0, 0);
                check(player.ledger().isEmpty(), "dirty orders");
                player.kit();
            }
        } else {
            a.checkpoint();
            b.checkpoint();
        }
        check(a.team().equals(b.team()) && !a.p.getUUID().equals(b.p.getUUID()), "missing shared team");
        System.out.println("BOARD_TEAM " + RUN + " " + a.team());
    }

    private boolean prepare(Step stage) {
        if (stage.cast()) {
            var user = stage == Step.B1 ? b.p : a.p;
            if (user.getCooldowns().isOnCooldown(user.getOffhandItem().getItem())) return false;
            var world = user.serverLevel();
            target = EntityType.HUSK.create(world);
            target.moveTo(user.getX(), 90, user.getZ() + 4, 180, 0);
            target.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
            target.setPersistenceRequired();
            target.setHealth(1);
            check(!target.isNoAi() && world.addFreshEntity(target), "no assisted target");
        } else if (stage == Step.RETURN) {
            a.swapStaff();
            b.swapStaff();
        } else if (stage == Step.TABLE_READY) {
            tea = new BoardTea(a.p, b.p);
        } else if (stage == Step.TAKE) {
            tea.invite(0);
        } else if (stage == Step.SIP) {
            tea.invite(1);
        }
        return true;
    }

    private void opening() {
        for (var user : List.of(a, b)) {
            user.tasks(1, 1);
            user.goods(false, false, false);
        }
        check(!a.menu().clickMenuButton(b.p, 0) && !b.menu().clickMenuButton(a.p, 1), "foreign viewer");
    }

    private boolean verify(Step stage) throws IOException {
        if (stage.cast()) {
            check(target.isDeadOrDying(), "staff missed " + stage);
            a.points(stage == Step.B1 ? 4 : stage.expected());
            b.points(stage == Step.B1 ? 1 : 0);
            System.out.println("BOARD_HIT step=" + stage + " alpha=" + a.ledger().getInt("HuntPoints")
                    + " beta=" + b.ledger().getInt("HuntPoints"));
            return true;
        }
        switch (stage) {
            case OPEN -> {
                if (REOPEN) {
                    a.checkpoint();
                    b.checkpoint();
                } else opening();
            }
            case PREVIEW -> opening();
            case KITCHEN -> {
                for (var user : List.of(a, b)) {
                    user.goods(true, false, false);
                    user.tasks(3, 3);
                    check(user.menu().result() == Result.SUCCESS && user.menu().receipt() == (user.alpha ? 0 : 1)
                            && user.ledger().getInt("kitchen") == 1, "duplicate selection");
                }
                long gap = Math.abs(a.ledger().getLong("kitchen_ready") - b.ledger().getLong("kitchen_ready"));
                System.out.println("BOARD_CONCURRENT serverTickGap=" + gap + " choices=left/right paid=1/1");
                check(gap <= 10, "concurrent requests too far apart");
            }
            case WORKSHOP -> {
                a.goods(true, true, false);
                b.goods(true, true, false);
                check(a.menu().result() == Result.SUCCESS && b.menu().result() == Result.MISSING, "wrong materials");
                a.tasks(7, 7);
                b.tasks(3, 7);
            }
            case CLOSE -> {
                check(a.p.containerMenu == a.p.inventoryMenu && b.p.containerMenu == b.p.inventoryMenu, "board open");
                a.swapStaff();
                b.swapStaff();
            }
            case RETURN -> {
                check(a.menu().progress() == 4 && b.menu().progress() == 1, "shared hunt");
                a.tasks(7, 7);
                b.tasks(3, 7);
            }
            case HUNT -> {
                check(a.menu().result() == Result.SUCCESS && b.menu().result() == Result.MISSING, "hunt reward");
                a.checkEnd();
                b.checkEnd();
            }
            case JOURNEY, DETAIL, LEAVE -> {
                a.checkEnd();
                b.checkEnd();
            }
            case REPLAY -> {
                check(a.menu().receipt() == -1 && b.menu().result() == Result.MISSING, "earlier choice accepted");
                a.checkpoint();
                b.checkpoint();
            }
            case EARLY -> {
                for (var user : List.of(a, b)) {
                    check(user.menu().result() == Result.WAIT, "time gate bypass");
                    user.checkpoint();
                }
                System.out.println("BOARD_REPLAY stale=false early=false inventory=exact");
            }
            case TABLE_READY -> { }
            case TAKE -> tea.checkCup(false);
            case SIP -> {
                if (!teaReady()) return false;
                tea.checkCup(true);
                tea.recall();
            }
            case FINISH -> {
                a.checkpoint();
                b.checkpoint();
            }
            default -> throw new AssertionError(stage);
        }
        return true;
    }

    private boolean teaReady() {
        return a.p.getInventory().countItem(net.minecraft.world.item.Items.BUCKET) == 1;
    }
}
