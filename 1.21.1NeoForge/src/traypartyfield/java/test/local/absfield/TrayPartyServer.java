package test.local.absfield;

import static test.local.absfield.TrayParty.*;

import com.abyssredemption.absmod.block.BlossomSpringBlock;
import com.abyssredemption.absmod.garden.GardenTimer;
import com.abyssredemption.absmod.garden.SpringCrystalTray;
import dev.ftb.mods.ftblibrary.icon.Color4I;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import dev.ftb.mods.ftbteams.data.PartyTeam;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.player.PlayerInteractEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Prepare one survival bank. All paid changes and all maturation come from normal play. */
@Mod(value = "absfield", dist = Dist.DEDICATED_SERVER)
public final class TrayPartyServer {
    private static final boolean FIXED_DELAY = Boolean.getBoolean("absfield.fixedDelay");
    private final int[] ages = new int[16];
    private MinecraftServer server;
    private ServerPlayer a, b;
    private UUID team;
    private TrayDelay inboundA, inboundB;
    private Step step;
    private int index, connected, time, settle;
    private boolean done, kicked, offline, online;

    public TrayPartyServer() {
        NeoForge.EVENT_BUS.addListener(this::tick);
        NeoForge.EVENT_BUS.addListener(EventPriority.HIGHEST, PlayerInteractEvent.RightClickBlock.class, this::click);
    }

    private void tick(ServerTickEvent.Post event) {
        if (done) return;
        try {
            server = event.getServer();
            if (a == null) {
                validate("server");
                check(server.isDedicatedServer() && server.getPort() == Integer.getInteger("absfield.port")
                        && server.getWorldData().getLevelName().equals("absmod-party-" + SESSION)
                        && server.getTickCount() < 6000, "Wrong server or login timeout");
                if (server.getPlayerCount() < 2 || ++connected < 80) return;
                setup();
                return;
            }
            growth();
            if (step == null) {
                step = Step.values()[index];
                time = settle = 0;
                for (var p : List.of(a, b)) {
                    p.teleportTo(server.overworld(), step.x + .5, 100.05, p == a ? 10.9 : 6.1,
                            Set.of(), p == a ? 180 : 0, 30);
                }
                System.out.println("PAIR_BEGIN step=" + step + " tick=" + server.getTickCount()
                        + " world=" + server.overworld().getGameTime() + " x=" + step.x + " offset=" + step.offset
                        + " crop=" + crop(server.overworld().getBlockState(step.pos())));
                mark(step, "start");
                return;
            }
            check(++time < (step == Step.GROW ? 2600 : 1200), "Step timeout " + step);
            if (step == Step.REJOIN && !rejoin()) return;
            check(a.isAlive() && b.isAlive() && a.connection.isAcceptingMessages()
                    && b.connection.isAcceptingMessages() && server.getPlayerCount() == 2, "Unexpected departure");
            if (step == Step.GROW && ages[13] == 3 && !ready(step, "ripe")) mark(step, "ripe");
            if (ready(step, A + "-aim") && ready(step, B + "-aim") && !ready(step, "use")) {
                if (step.synchronizedUse() && !FIXED_DELAY) {
                    long floor = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(425);
                    inboundA.releaseAfter(floor);
                    inboundB.releaseAfter(floor);
                }
                System.out.println("NET_GATE step=" + step + " tick=" + server.getTickCount()
                        + " wall=" + System.currentTimeMillis() + " floorMs=" + (step.synchronizedUse() && !FIXED_DELAY ? 425 : 0));
                mark(step, "use");
            }
            if (!ready(step, A) || !ready(step, B) || ++settle < 8) return;
            snapshot(step.name());
            System.out.println("PAIR_STEP step=" + step + " tick=" + server.getTickCount()
                    + " world=" + server.overworld().getGameTime() + " crop=" + crop(server.overworld().getBlockState(step.pos())));
            if (step == Step.END) {
                inboundA.report(step);
                inboundB.report(step);
                server.saveEverything(true, true, true);
                System.out.println("PAIR_PASS mode=trayparty steps=" + (index + 1) + " team=" + team);
                done = true;
                server.halt(false);
            }
            step = null;
            index++;
        } catch (Throwable error) {
            done = true;
            System.out.println("PAIR_FAIL step=" + step + " time=" + time + " " + error);
            error.printStackTrace();
            server.halt(false);
        }
    }

    private void setup() throws com.mojang.brigadier.exceptions.CommandSyntaxException {
        a = server.getPlayerList().getPlayerByName(A);
        b = server.getPlayerList().getPlayerByName(B);
        check(a != null && b != null && !a.getUUID().equals(b.getUUID()), "Wrong participants");
        inboundA = TrayDelay.install(a.connection.getConnection(), A);
        inboundB = TrayDelay.install(b.connection.getConnection(), B);
        var world = server.overworld();
        world.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
        world.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server);
        world.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, server);
        world.setDayTime(6000);
        for (var pos : BlockPos.betweenClosed(-3, 99, 0, 18, 99, 15))
            world.setBlockAndUpdate(pos, Blocks.SMOOTH_QUARTZ.defaultBlockState());
        world.setBlockAndUpdate(bank(1).below(), Blocks.BUDDING_AMETHYST.defaultBlockState());
        world.setBlockAndUpdate(bank(1), Blocks.AMETHYST_CLUSTER.defaultBlockState());
        for (int x : TRAYS) {
            var pos = bank(x);
            var water = pos.below().east();
            world.setBlockAndUpdate(water.below(), block("blossom_spring_stone").defaultBlockState());
            world.setBlockAndUpdate(water, Blocks.WATER.defaultBlockState());
            world.setBlockAndUpdate(pos, block("spring_crystal_tray").defaultBlockState());
        }
        var party = (PartyTeam) FTBTeamsAPI.api().getManager().createPartyTeam(a, "Petal House", "", Color4I.WHITE);
        party.invite(a, List.of(b.getGameProfile()));
        party.join(b);
        team = party.getTeamId();
        for (var p : List.of(a, b)) {
            var pack = p.getInventory();
            pack.clearContent();
            pack.setItem(2, new ItemStack(Items.AMETHYST_SHARD, 8));
            pack.setItem(3, new ItemStack(item("fragrant_cherry_blossom"), 4));
            pack.setItem(4, new ItemStack(Items.BRUSH));
            pack.setItem(5, new ItemStack(Items.COPPER_INGOT));
            p.setItemInHand(InteractionHand.OFF_HAND, new ItemStack(Items.STICK));
            p.inventoryMenu.broadcastFullState();
        }
        System.out.println("PAIR_TEAM team=" + team + " alpha=" + a.getUUID() + " beta=" + b.getUUID());
        snapshot("JOIN");
    }

    private boolean rejoin() {
        if (!kicked) {
            if (time < 15 || !ready(step, B + "-logout")) return false;
            inboundB.report(step);
            System.out.println("PAIR_LEAVE tick=" + server.getTickCount() + " uuid=" + b.getUUID() + " bag=" + bag(b));
            b.connection.disconnect(Component.literal("Local reconnect test"));
            kicked = true;
            return false;
        }
        if (online) return true;
        var next = server.getPlayerList().getPlayerByName(B);
        if (next == null) {
            if (!offline) System.out.println("PAIR_OFFLINE tick=" + server.getTickCount() + " players=" + server.getPlayerCount());
            offline = true;
            return false;
        }
        if (!offline || next == b || !next.connection.isAcceptingMessages()) return false;
        check(next.getUUID().equals(b.getUUID()), "Rejoined with a different identity");
        b = next;
        inboundB = TrayDelay.install(b.connection.getConnection(), B);
        System.out.println("PAIR_RETURN tick=" + server.getTickCount() + " uuid=" + b.getUUID() + " bag=" + bag(b));
        online = true;
        return true;
    }

    private void growth() {
        var world = server.overworld();
        for (int x : TRAYS) {
            var pos = bank(x);
            var water = pos.below().east();
            check(water.equals(BlossomSpringBlock.springFor(world, water, water)) && world.isEmptyBlock(pos.above())
                    && world.getBlockEntity(pos) instanceof GardenTimer, "Missing heat, air or tray " + x);
            var s = world.getBlockState(pos);
            int age = s.getValue(SpringCrystalTray.AGE);
            if (age == ages[x]) continue;
            ages[x] = age;
            int remaining = ((GardenTimer) world.getBlockEntity(pos)).remaining(world);
            System.out.println("NET_GROW x=" + x + " age=" + age + " world=" + world.getGameTime()
                    + " remaining=" + remaining + " crop=" + crop(s));
        }
    }

    private void snapshot(String label) {
        int drops = server.overworld().getEntitiesOfClass(ItemEntity.class, new AABB(-3, 90, 0, 18, 108, 15)).size();
        for (var p : List.of(a, b)) {
            check(FTBTeamsAPI.api().getManager().getTeamForPlayer(p).orElseThrow().getTeamId().equals(team)
                    && p.gameMode.getGameModeForPlayer() == GameType.SURVIVAL, "Wrong team or mode");
            var data = ServerQuestFile.INSTANCE.getTeamData(p).orElseThrow();
            int mask = 0, shared = 0;
            for (int i = 0; i < GOALS.length; i++) {
                var node = server.getAdvancements().get(ResourceLocation.parse("absmod:progression/" + GOALS[i]));
                check(node != null, GOALS[i]);
                if (p.getAdvancements().getOrStartProgress(node).isDone()) mask |= 1 << i;
                if (data.getCompletedTime(0x56D0715C110000DFL + i).isPresent()) shared |= 1 << i;
            }
            check(drops == 0 && p.getOffhandItem().is(Items.STICK) && p.getInventory().getItem(4).is(Items.BRUSH)
                    && p.getInventory().getItem(5).is(Items.COPPER_INGOT) && p.getInventory().getItem(8).isEmpty(),
                    "Drops or tools changed");
            System.out.println("NET_SNAPSHOT step=" + label + " player=" + p.getScoreboardName() + " bag=" + bag(p)
                    + " drops=" + drops + " slot=" + p.getInventory().selected + " personal=" + mask + " shared=" + shared);
        }
    }

    private void click(PlayerInteractEvent.RightClickBlock event) {
        if (a == null || !(event.getEntity() instanceof ServerPlayer p)) return;
        var pos = event.getPos();
        var target = event.getHitVec().getLocation().subtract(pos.getCenter());
        var state = p.level().getBlockState(pos);
        var hit = SpringCrystalTray.side(target.x, target.z);
        boolean valid = step != null && pos.equals(step.pos()) && (p == a || p == b)
                && event.getHand() == InteractionHand.MAIN_HAND && step.action(p == a).matches(p)
                && p.isShiftKeyDown() == (step == Step.LISTEN) && (step == Step.LISTEN || event.getFace() == Direction.UP);
        System.out.println("NET_USE step=" + step + " player=" + p.getScoreboardName() + " x=" + pos.getX()
                + " tick=" + server.getTickCount() + " world=" + p.level().getGameTime()
                + " wall=" + System.currentTimeMillis() + " valid=" + valid + " slot=" + p.getInventory().selected
                + " hit=" + hit + " crop=" + crop(state) + " bag=" + bag(p));
        if (!valid) System.out.println("PAIR_FAIL unexpected use");
    }
}
