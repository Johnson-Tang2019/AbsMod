package test.local.absfield;

import static test.local.absfield.EchoPartyTrial.*;

import com.abyssredemption.absmod.boss.NetherEchoes;
import com.abyssredemption.absmod.cat.CatJournalMenu;
import dev.ftb.mods.ftblibrary.icon.Color4I;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import dev.ftb.mods.ftbteams.data.PartyTeam;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** One local server, two real survival players, one shared FTB team. */
@Mod(value = "absfield", dist = Dist.DEDICATED_SERVER)
public final class EchoPartyServer {
    private static final String[] ECHO = {"lion", "scorpion", "phoenix", "trio", "exchange", "repeat"};
    private static final String[] TRAYS = {"seed", "chime", "harvest", "tint", "blossom", "harmony"};
    private final EchoPartyFight combat = new EchoPartyFight();
    private final EchoPartyHarvest harvest = new EchoPartyHarvest();
    private final EchoPartyGarden garden = new EchoPartyGarden();
    private final int[] flags = new int[2];
    private ServerPlayer a, b;
    private UUID team;
    private int position, age, together, settled;
    private boolean done, active;

    public EchoPartyServer() {
        var bus = NeoForge.EVENT_BUS;
        bus.addListener(this::tick);
        combat.listen(bus);
        bus.addListener(EventPriority.HIGHEST, PlayerInteractEvent.RightClickBlock.class, harvest::click);
        bus.addListener(EventPriority.HIGHEST, PlayerInteractEvent.RightClickBlock.class, garden::click);
    }

    private void tick(ServerTickEvent.Post event) {
        if (done) return;
        var server = event.getServer();
        try {
            if (a == null) {
                validate("server");
                check(server.isDedicatedServer() && server.getPort() == Integer.getInteger("absfield.port")
                        && server.getWorldData().getLevelName().equals("absmod-party-" + SESSION)
                        && server.getTickCount() < 6700, "Wrong world or login timeout");
                if (server.getPlayerCount() < 2 || ++together < 100) return;
                setup(server);
            }
            check(a.connection.isAcceptingMessages() && b.connection.isAcceptingMessages()
                    && a.isAlive() && b.isAlive() && server.getPlayerCount() == 2, "Lost player");
            var step = STEPS.get(position);
            check(++age < (step == Step.RIPE ? 3000 : 2400), "Step timeout " + step);
            if (!active) {
                prepare(step);
                mark(step, "start");
                active = true;
                return;
            }
            if (step.fight()) combat.update();
            if (step.garden()) garden.update();
            if (step.harvest() && !ready(step, "use") && ready(step, ALPHA + "-aim") && ready(step, BETA + "-aim"))
                mark(step, "use");
            if (!ready(step, ALPHA) || !ready(step, BETA) || ++settled < 24) return;
            if (!verify(step)) return;
            System.out.println("PAIR_STEP step=" + step + " tick=" + server.getTickCount());
            active = false;
            settled = age = 0;
            if (++position == STEPS.size()) {
                done = true;
                server.saveEverything(true, true, true);
                System.out.println("PAIR_PASS mode=" + MODE + " steps=" + position + " team=" + team);
                server.halt(false);
            }
        } catch (Throwable error) {
            done = true;
            System.out.println("PAIR_FAIL step=" + position + " age=" + age + " " + error);
            error.printStackTrace();
            server.halt(false);
        }
    }

    private void setup(MinecraftServer server) throws Exception {
        a = server.getPlayerList().getPlayerByName(ALPHA);
        b = server.getPlayerList().getPlayerByName(BETA);
        check(a != null && b != null && !a.getUUID().equals(b.getUUID()), "Player identity");
        var world = server.overworld();
        world.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
        world.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server);
        world.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, server);
        world.setDayTime(6000);
        for (var pos : BlockPos.betweenClosed(-10, 89, -10, 10, 89, 10))
            world.setBlockAndUpdate(pos, Blocks.SMOOTH_QUARTZ.defaultBlockState());
        var manager = FTBTeamsAPI.api().getManager();
        var party = (PartyTeam) manager.createPartyTeam(a, "Petal House", "", Color4I.WHITE);
        party.invite(a, List.of(b.getGameProfile()));
        party.join(b);
        team = party.getTeamId();
        for (var p : List.of(a, b)) {
            p.getInventory().clearContent();
            p.teleportTo(world, p == a ? 3.5 : -3.5, 90.125, .5, Set.of(), 0, 0);
            p.inventoryMenu.broadcastFullState();
            audit(p, "JOIN", 0, 0);
        }
        System.out.println("PAIR_TEAM team=" + team + " alpha=" + a.getUUID() + " beta=" + b.getUUID());
    }

    private void prepare(Step step) {
        if (step.fight()) combat.prepare(step, a, b);
        else if (step.harvest()) harvest.prepare(step, a, b);
        else if (step.garden()) garden.prepare(step, a, b);
        else if (step == Step.PREVIEW) {
            for (var p : List.of(a, b)) {
                p.teleportTo(p.server.overworld(), p == a ? 3.5 : -3.5, 90.125, .5, Set.of(), 0, -60);
                var pack = p.getInventory();
                check(pack.getItem(7).isEmpty() && pack.getItem(8).isEmpty() && p.getOffhandItem().isEmpty(),
                        "Trade slots occupied");
                pack.setItem(7, new ItemStack(Items.AMETHYST_SHARD, 4));
                pack.setItem(8, new ItemStack(item("field_guide")));
                p.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(item("rose_gold_ingot")));
                p.inventoryMenu.broadcastFullState();
            }
        }
    }

    private boolean verify(Step step) {
        if (step.fight()) {
            if (!combat.verify()) return false;
            flags[0] = switch (step) {
                case ASSIST -> 0;
                case LION -> 1;
                case SCORPION -> 3;
                default -> 15;
            };
        } else if (step.harvest()) {
            flags[harvest.verify()] |= step == Step.PLAIN ? 4 : 48;
        } else if (step.garden()) {
            garden.verify();
            if (step == Step.SOW) flags[0] |= 1;
            if (step == Step.TINT) flags[1] |= 8;
            if (step == Step.THIRD) flags[0] |= 2;
        } else if (step == Step.PREVIEW) {
            check(a.containerMenu instanceof CatJournalMenu && b.containerMenu instanceof CatJournalMenu
                    && !a.containerMenu.clickMenuButton(b, 9) && !b.containerMenu.clickMenuButton(a, 9),
                    "A different viewer could invoke a menu");
            for (var p : List.of(a, b)) {
                var state = NetherEchoes.preview(p, 0);
                check(state == (p == a ? NetherEchoes.Outcome.SUCCESS : NetherEchoes.Outcome.INCOMPLETE),
                        "Wrong preview " + state);
            }
        } else if (step == Step.CONFIRM) {
            check(a.containerMenu == a.inventoryMenu && b.containerMenu instanceof CatJournalMenu, "Trade response");
            flags[0] = 31;
        }
        if (!step.fight() && MODE.equals("echo")) {
            goods(a, step != Step.PREVIEW);
            goods(b, false);
        }
        audit(a, step.name(), flags[0], flags[0] | flags[1]);
        audit(b, step.name(), flags[1], flags[0] | flags[1]);
        return true;
    }

    private void goods(ServerPlayer p, boolean paid) {
        var pack = p.getInventory();
        check(pack.countItem(item("rose_gold_ingot")) == (paid ? 0 : 1)
                && pack.countItem(Items.AMETHYST_SHARD) == (paid ? 0 : 4)
                && pack.countItem(Items.ECHO_SHARD) == (paid ? 1 : 0)
                && p.getMainHandItem().is(item("field_guide")) && (paid ? p.getOffhandItem().isEmpty()
                : p.getOffhandItem().is(item("rose_gold_ingot"))), "Wrong payment or delivery");
    }

    private void audit(ServerPlayer p, String step, int own, int shared) {
        check(FTBTeamsAPI.api().getManager().getTeamForPlayer(p).orElseThrow().getTeamId().equals(team)
                && p.gameMode.getGameModeForPlayer() == GameType.SURVIVAL, "Wrong party or mode");
        var data = ServerQuestFile.INSTANCE.getTeamData(p).orElseThrow();
        int personal = 0, ftb = 0;
        boolean echo = MODE.equals("echo");
        for (int i = 0; i < 6; i++) {
            String key = echo ? "nether_echoes/" + ECHO[i] : "spring_tray/" + TRAYS[i];
            var node = p.server.getAdvancements().get(ResourceLocation.parse("absmod:progression/" + key));
            check(node != null, key);
            if (p.getAdvancements().getOrStartProgress(node).isDone()) personal |= 1 << i;
            if (data.getCompletedTime((echo ? 0x56D0715C110000D9L : 0x56D0715C110000DFL) + i).isPresent()) ftb |= 1 << i;
        }
        var seals = NetherEchoes.snapshot(p);
        int mask = echo && own < 31 ? own & 7 : 0;
        int rounds = echo && own == 31 ? 1 : 0;
        System.out.println("PAIR_STATE step=" + step + " player=" + p.getScoreboardName() + " personal=" + personal
                + " ftb=" + ftb + " mask=" + seals.mask() + " rounds=" + seals.rounds()
                + " shards=" + p.getInventory().countItem(Items.ECHO_SHARD));
        check(personal == own && ftb == shared && seals.valid() && seals.mask() == mask && seals.rounds() == rounds,
                "Wrong personal or party progress " + own + "/" + shared);
        if (!echo || p == b || own == 0)
            check(!p.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).contains("absmod:nether_echoes"),
                    "Unexpected echo data");
    }
}
