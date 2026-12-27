package test.local.absfield;

import com.abyssredemption.absmod.growth.MasteryCombat;
import com.abyssredemption.absmod.growth.WeaponMastery;
import com.abyssredemption.absmod.item.Petalweaver;
import com.google.gson.Gson;
import dev.ftb.mods.ftblibrary.icon.Color4I;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import dev.ftb.mods.ftbteams.data.PartyTeam;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.damagesource.DamageTypes;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Independent of the raid matrix. The server supplies equipment and targets, never damage or kill events. */
@Mod(value = "absfield", dist = Dist.DEDICATED_SERVER)
public final class MasteryParty {
    private static final long FIRST_QUEST = 0x56D0715C11000045L;
    private static final int[] WINNER = {0, 1, 0, 1};
    private final String[] matches = System.getProperty("absfield.matrix", "").split(",");
    private final boolean shared = !Boolean.getBoolean("absfield.separate");
    private final boolean feedback = Boolean.getBoolean("absfield.feedback");
    private final int[] kills = new int[2];
    private final long[] ready = new long[2];
    private final float[] damage = new float[2];
    private ServerPlayer[] players;
    private Husk target;
    private int joined, tick, round, start, next, active, ended;
    private float previous;
    private boolean finished;
    private String wrong;

    public MasteryParty() {
        if (!"mastery".equals(System.getProperty("absfield.profile"))) return;
        NeoForge.EVENT_BUS.addListener(this::advance);
        NeoForge.EVENT_BUS.addListener(this::impact);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, this::death);
    }

    private static void check(boolean ok, String details) {
        if (!ok) throw new IllegalStateException(details);
    }

    private static boolean progress(ServerPlayer player, String name) {
        var value = player.server.getAdvancements().get(Petalweaver.id("progression/tempering/" + name));
        check(value != null, "missing advancement " + name);
        return player.getAdvancements().getOrStartProgress(value).isDone();
    }

    private static boolean quest(ServerPlayer player) {
        var file = ServerQuestFile.INSTANCE;
        return file.getTeamData(player).orElseThrow().isCompleted(file.getQuest(FIRST_QUEST));
    }

    private void prepare(MinecraftServer server) throws Exception {
        var level = server.overworld();
        level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
        level.getGameRules().getRule(GameRules.RULE_NATURAL_REGENERATION).set(false, server);
        for (var pos : BlockPos.betweenClosed(-6, 89, -2, 6, 89, 10))
            level.setBlockAndUpdate(pos, Blocks.SMOOTH_QUARTZ.defaultBlockState());
        var manager = FTBTeamsAPI.api().getManager();
        if (shared) {
            var team = (PartyTeam)manager.createPartyTeam(players[0], "Mastery", "", Color4I.WHITE);
            team.invite(players[0], List.of(players[1].getGameProfile()));
            team.join(players[1]);
        }
        var first = manager.getTeamForPlayer(players[0]).orElseThrow().getTeamId();
        var second = manager.getTeamForPlayer(players[1]).orElseThrow().getTeamId();
        check(first.equals(second) == shared, "FTB team");
        for (int i = 0; i < 2; i++) {
            var player = players[i];
            check(!progress(player, "first") && !progress(player, "awaken") && !quest(player)
                    && MasteryCombat.cooldownTicks(player) == 0, "not a fresh world");
            player.setGameMode(GameType.SURVIVAL);
            player.teleportTo(level, i == 0 ? -2.5 : 3.5, 90, .5, Set.of(), 0, 0);
            player.setHealth(10);
            player.getInventory().clearContent();
            var staff = BuiltInRegistries.ITEM.getOptional(Petalweaver.id("blossom_staff")).orElseThrow().getDefaultInstance();
            check(WeaponMastery.imprint(staff, 3 - i, 1), "setup staff");
            player.getInventory().setItem(0, staff);
            if (feedback) {
                var bow = BuiltInRegistries.ITEM.getOptional(Petalweaver.id("blossom_bow")).orElseThrow().getDefaultInstance();
                check(WeaponMastery.imprint(bow, 2, 2), "setup alternate art");
                player.getInventory().setItem(1, bow);
            }
            player.inventoryMenu.broadcastFullState();
        }
        System.out.println("PARTY_TEAM shared=" + shared + " ids=" + first + "/" + second);
        next = tick + 45;
    }

    private void start(MinecraftServer server) {
        start = tick;
        ended = 0;
        damage[0] = damage[1] = 0;
        boolean assisted = round == 0 || round == 3;
        active = assisted ? 1 - WINNER[round] : WINNER[round];
        target = EntityType.HUSK.create(server.overworld());
        target.moveTo(.5, 90, 6.5, 180, 0);
        target.getAttribute(Attributes.MOVEMENT_SPEED).setBaseValue(0);
        target.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
        target.setHealth(previous = assisted ? 12 : 1);
        target.setCustomName(Component.literal(players[active].getScoreboardName()));
        check(!target.isNoAi() && server.overworld().addFreshEntity(target), "target setup");
        System.out.println("PARTY_START match=" + matches[round] + " hp=" + previous);
    }

    private void impact(LivingDamageEvent.Post event) {
        if (event.getEntity() != target) return;
        var source = event.getSource();
        if (!source.is(DamageTypes.INDIRECT_MAGIC) || source.getEntity() != players[active]
                || source.getDirectEntity() != players[active] || previous <= target.getHealth()) {
            wrong = "unexpected damage";
            return;
        }
        damage[active] += previous - target.getHealth();
        previous = target.getHealth();
        if (!target.isDeadOrDying()) {
            if (active == WINNER[round]) wrong = "unexpected nonlethal hit";
            target.setCustomName(null);
            next = tick + 12;
        }
    }

    private void death(LivingDeathEvent event) {
        if (event.getEntity() != target || event.isCanceled()) return;
        if (ended != 0 || event.getSource().getEntity() != players[WINNER[round]]) wrong = "wrong killer";
        ended = tick;
    }

    private record Member(String name, String role, float damage, int kills, int points, float health,
                          int cooldown, boolean personal, boolean awakened, boolean ftb) {}

    private record Result(int round, String match, int ticks, String killer, boolean shared, Member[] fighters) {}

    private void verify(MinecraftServer server) {
        kills[WINNER[round]]++;
        var row = new Member[2];
        long time = server.overworld().getGameTime();
        for (int i = 0; i < 2; i++) {
            var p = players[i];
            var stats = WeaponMastery.read(p.getMainHandItem());
            int remaining = MasteryCombat.cooldownTicks(p);
            row[i] = new Member(p.getScoreboardName(), "staff", damage[i], stats.kills(), stats.points(),
                    p.getHealth(), remaining, progress(p, "first"), progress(p, "awaken"), quest(p));
        }
        var result = new Result(round + 1, matches[round], ended - start, row[WINNER[round]].name(), shared, row);
        System.out.println("PARTY_RESULT " + new Gson().toJson(result));
        boolean assisted = round == 0 || round == 3;
        check(damage[WINNER[round]] > 0 && (damage[1 - WINNER[round]] > 0) == assisted
                && damage[0] + damage[1] == (assisted ? 12 : 1), "unaccounted damage");
        for (int i = 0; i < 2; i++) {
            var r = row[i];
            boolean earned = kills[i] > 0;
            check(r.kills == kills[i] && r.points == kills[i], "weapon history " + r.name);
            check(r.personal == earned && r.awakened == earned && r.ftb == (shared || earned), "progress " + r.name);
            check(r.health == (earned ? 13 - i : 10), "heal leaked or repeated " + r.name);
            if (earned && ready[i] == 0) ready[i] = time + r.cooldown;
            check(earned ? r.cooldown > 0 && time + r.cooldown == ready[i] : r.cooldown == 0,
                    "cooldown leaked or reset " + r.name);
        }
    }

    private void advance(ServerTickEvent.Post event) {
        if (finished) return;
        var server = event.getServer();
        tick = server.getTickCount();
        try {
            check(server.isDedicatedServer() && server.getPort() == Integer.getInteger("absfield.port", -1)
                    && server.getWorldData().getLevelName().equals("absmod-party-" + System.getProperty("absfield.session")),
                    "isolated server only");
            if (players == null) {
                var a = server.getPlayerList().getPlayerByName("PetalAlpha");
                var b = server.getPlayerList().getPlayerByName("PetalBeta");
                check(tick < 7200, "join timeout");
                if (a == null || b == null || ++joined < 105) return;
                players = new ServerPlayer[]{a, b};
                prepare(server);
                return;
            }
            for (var p : players) check(p.connection.isAcceptingMessages() && p.isAlive(), "lost player");
            check(wrong == null, wrong);
            if (round == WINNER.length) {
                if (server.overworld().getGameTime() < Math.max(ready[0], ready[1]) + 48) return;
                for (var player : players) {
                    var inventory = player.getInventory();
                    check(inventory.selected == 0 && MasteryCombat.cooldownTicks(player) == 0
                            && WeaponMastery.read(inventory.getItem(1)).kills() == 0, "recovery or swap");
                    inventory.setItem(1, net.minecraft.world.item.ItemStack.EMPTY);
                }
                finish(server);
                return;
            }
            if (target == null) {
                if (tick >= next) start(server);
                return;
            }
            check(tick - start < 160, "target timeout");
            if (ended == 0) {
                if (!target.hasCustomName() && tick >= next) {
                    active = WINNER[round];
                    target.setCustomName(Component.literal(players[active].getScoreboardName()));
                }
                return;
            }
            if (tick - ended < 24) return;
            verify(server);
            target = null;
            if (++round == WINNER.length && !feedback) finish(server);
        } catch (Throwable ex) {
            finished = true;
            System.out.println("PARTY_FAIL round=" + (round + 1) + " tick=" + tick + " " + ex);
            ex.printStackTrace();
            server.halt(false);
        }
    }

    private void finish(MinecraftServer server) {
        finished = true;
        System.out.println("PARTY_PASS mastery rounds=4 shared=" + shared);
        server.halt(false);
    }
}
