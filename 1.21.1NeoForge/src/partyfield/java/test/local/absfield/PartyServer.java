package test.local.absfield;

import com.abyssredemption.absmod.expedition.Expedition;
import com.google.gson.Gson;
import com.tacz.guns.api.event.common.GunFinishReloadEvent;
import com.tacz.guns.api.event.common.GunFirePostEvent;
import com.tacz.guns.api.event.common.GunReloadEvent;
import dev.ftb.mods.ftblibrary.icon.Color4I;
import dev.ftb.mods.ftbquests.quest.ServerQuestFile;
import dev.ftb.mods.ftbteams.api.FTBTeamsAPI;
import dev.ftb.mods.ftbteams.data.PartyTeam;
import java.util.Arrays;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Difficulty;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.AABB;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.EntityJoinLevelEvent;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;
import net.neoforged.neoforge.event.entity.living.LivingIncomingDamageEvent;
import net.neoforged.neoforge.event.entity.player.ArrowLooseEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** A dedicated, two-client arena. The external boss spawner owns every spawn. */
@Mod(value = "absfield", dist = Dist.DEDICATED_SERVER)
public final class PartyServer {
    static final boolean DARK = "dark4".equals(System.getProperty("absfield.profile"));
    static final BlockPos ORIGIN = new BlockPos(0, 91, 0);
    private static final AABB RANGE = new AABB(ORIGIN).inflate(25, 10, 25);
    private static final ResourceLocation SPAWNER = ResourceLocation.parse("twilightforest:minoshroom_boss_spawner");
    private static final long QUEST_ID = 0x56D0715C1100003CL;
    private static final Gson JSON = new Gson();
    private static final boolean SEPARATE = Boolean.getBoolean("absfield.separate");
    private final String[] matches = System.getProperty("absfield.matrix", "").split(",");
    private ServerPlayer[] players;
    private Fighter[] fighters;
    private int joined, step, round, wait, tick;
    private Mob boss;
    private long started, combatEnd;
    private int startedTick, endedTick;
    private String killer = "";
    private boolean failed;
    private int successfulPairs;

    public PartyServer() {
        NeoForge.EVENT_BUS.addListener(this::advance);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, LivingIncomingDamageEvent.class, this::incoming);
        NeoForge.EVENT_BUS.addListener(this::applied);
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, LivingDeathEvent.class, this::death);
        NeoForge.EVENT_BUS.addListener((GunFirePostEvent fire) -> {
            Fighter f = by(fire.getShooter());
            if (f != null && fighting()) f.fired(tick);
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, GunReloadEvent.class, event -> {
            Fighter f = by(event.getEntity());
            if (f != null && fighting() && !event.isCanceled()) f.reload(tick, false);
        });
        NeoForge.EVENT_BUS.addListener((GunFinishReloadEvent event) -> {
            Fighter f = by(event.getEntity());
            if (f != null && fighting()) f.reload(tick, true);
        });
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, ArrowLooseEvent.class, event -> {
            Fighter f = by(event.getEntity());
            if (f != null && fighting()) {
                System.out.println("PARTY_BOW round=" + (round + 1) + " tick=" + tick + " archer=" + f.name
                        + " charge=" + event.getCharge() + " canceled=" + event.isCanceled());
            }
        });
        NeoForge.EVENT_BUS.addListener((EntityJoinLevelEvent event) -> {
            if (event.getEntity() instanceof net.minecraft.world.entity.projectile.AbstractArrow a && fighting()) {
                Fighter f = by(a.getOwner());
                if (f != null) f.fired(tick);
            }
        });
    }

    private boolean fighting() {
        return step == 3 && boss != null && killer.isEmpty();
    }

    private Fighter by(Entity player) {
        if (fighters != null) for (var f : fighters) if (f.player == player) return f;
        return null;
    }

    private void incoming(LivingIncomingDamageEvent event) {
        if (!fighting() || event.getEntity() != boss) return;
        var f = by(event.getSource().getEntity());
        if (f != null) f.incoming(event, tick, boss);
    }

    private void applied(LivingDamageEvent.Post event) {
        if (!fighting()) return;
        if (event.getEntity() == boss) {
            var f = by(event.getSource().getEntity());
            if (f != null) f.applied(event, tick, boss);
        } else {
            var hurt = by(event.getEntity());
            if (hurt != null) hurt.received += event.getNewDamage();
        }
    }

    private void death(LivingDeathEvent event) {
        if (!fighting() || event.getEntity() != boss || event.isCanceled()) return;
        var f = by(event.getSource().getEntity());
        killer = f == null ? "unowned" : f.name;
        endedTick = tick;
        combatEnd = System.nanoTime();
    }

    private void advance(ServerTickEvent.Post event) {
        if (failed || step == 5) return;
        MinecraftServer server = event.getServer();
        tick = server.getTickCount();
        try {
            check(server.isDedicatedServer() && server.getPort() == Integer.getInteger("absfield.port", -1)
                    && server.getWorldData().getLevelName().equals("absmod-party-" + System.getProperty("absfield.session"))
                    && server.overworld().getDifficulty() == Difficulty.EASY, "isolated local server required");
            if (step == 0) {
                var a = server.getPlayerList().getPlayerByName("PetalAlpha");
                var b = server.getPlayerList().getPlayerByName("PetalBeta");
                if (a == null || b == null) {
                    check(tick < 7200, "client connection timeout");
                    return;
                }
                if (++joined < 105) return;
                players = new ServerPlayer[]{a, b};
                init(server);
                prepare();
                return;
            }
            for (var p : players) check(p.connection.isAcceptingMessages(), "player disconnected " + p.getScoreboardName());
            var world = server.overworld();
            ++wait;
            switch (step) {
                case 1 -> {
                    if (wait < 65) return;
                    check(world.isPositionEntityTicking(ORIGIN), "pad chunk not ticking");
                    check(world.setBlockAndUpdate(ORIGIN,
                            BuiltInRegistries.BLOCK.getOptional(SPAWNER).orElseThrow().defaultBlockState()), "spawner");
                    step = 2;
                    wait = 0;
                }
                case 2 -> {
                    List<Mob> mobs = world.getEntitiesOfClass(Mob.class, RANGE,
                            e -> Expedition.identify(e) == Expedition.MINOSHROOM && e.isAlive());
                    check(wait < 200, "no Minoshroom " + world.getBlockState(ORIGIN));
                    if (mobs.isEmpty()) return;
                    check(mobs.size() == 1, "multiple bosses");
                    boss = mobs.getFirst();
                    check(boss.getHealth() == boss.getMaxHealth() && boss.getHealth() == 120 && !boss.isNoAi(),
                            "expected full natural health and AI, got " + boss.getHealth() + "/" + boss.getMaxHealth());
                    started = System.nanoTime();
                    startedTick = tick;
                    step = 3;
                    wait = 0;
                    System.out.println("PARTY_START " + (round + 1) + " " + matches[round] + " boss="
                            + boss.getUUID() + " spawn=" + boss.position() + " hp=" + boss.getHealth());
                }
                case 3 -> {
                    for (var f : fighters) {
                        if (f.player.isAlive()) continue;
                        // Capture the last live inventory sample before death drops invalidate equipment readings.
                        var loss = new Loss(round + 1, matches[round], tick - startedTick, boss.getHealth(),
                                Arrays.stream(fighters).map(Fighter::result).toList());
                        System.out.println("PARTY_LOSS " + JSON.toJson(loss));
                        throw new IllegalStateException("casualty " + f);
                    }
                    for (var f : fighters) f.observe(boss, tick);
                    if (wait % 60 == 0) System.out.println("PARTY_TICK " + round + " t=" + wait + " hp="
                            + boss.getHealth() + " " + Arrays.toString(fighters));
                    check(wait <= 1800, "combat timeout " + boss.position() + " hp=" + boss.getHealth());
                    if (boss.isDeadOrDying()) {
                        check(!killer.isEmpty() && !killer.equals("unowned"), "no player kill");
                        step = 4;
                        wait = 0;
                    } else {
                        check(!boss.isRemoved(), "boss removed");
                    }
                }
                case 4 -> {
                    if (wait < 65 || !boss.isRemoved() && wait < 210) return;
                    result();
                    if (++round < matches.length) prepare();
                    else {
                        check(successfulPairs > 0 || Arrays.stream(matches).noneMatch(m -> m.contains("+")),
                                "no round with both players contributing");
                        System.out.println("PARTY_PASS rounds=" + round + " shared=" + !SEPARATE
                                + " bothContributed=" + successfulPairs);
                        step = 5;
                        server.halt(false);
                    }
                }
            }
        } catch (Throwable failure) {
            failed = true;
            System.out.println("PARTY_FAIL step=" + step + " round=" + round + " tick=" + tick + " " + failure);
            failure.printStackTrace();
            server.halt(false);
        }
    }

    private void init(MinecraftServer server) throws Exception {
        var level = server.overworld();
        level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server);
        level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, server);
        level.setDayTime(4500);
        level.setWeatherParameters(20000, 0, false, false);
        for (int x = -19; x <= 19; x++) for (int z = -19; z <= 19; z++) {
            var floor = ORIGIN.offset(x, -1, z);
            int edge = Math.max(Math.abs(x), Math.abs(z));
            Block tile = edge == 18 ? Blocks.CHERRY_PLANKS
                    : edge == 17 || edge == 10 ? Blocks.QUARTZ_BRICKS : Blocks.SMOOTH_QUARTZ;
            level.setBlockAndUpdate(floor, tile.defaultBlockState());
            if (edge == 19) for (int i = 1; i <= 4; i++) {
                boolean post = (x + z) % 5 == 0;
                Block block = post && i == 4 ? Blocks.PEARLESCENT_FROGLIGHT
                        : post ? Blocks.STRIPPED_CHERRY_LOG : i == 1 ? Blocks.CHERRY_PLANKS : Blocks.PINK_STAINED_GLASS;
                level.setBlockAndUpdate(floor.above(i), block.defaultBlockState());
            }
        }
        var a = players[0];
        var b = players[1];
        var manager = FTBTeamsAPI.api().getManager();
        if (!SEPARATE) {
            var party = (PartyTeam) manager.createPartyTeam(a, "Petal Survey", "", Color4I.WHITE);
            party.invite(a, List.of(b.getGameProfile()));
            party.join(b);
        }
        var first = manager.getTeamForPlayer(a).orElseThrow().getTeamId();
        var second = manager.getTeamForPlayer(b).orElseThrow().getTeamId();
        check(first.equals(second) == !SEPARATE, "FTB team membership");
        for (var p : players) check(!personal(p) && !ftb(p), "fresh advancement and FTB state");
        System.out.println("PARTY_TEAM " + first + "/" + second + " shared=" + !SEPARATE);
    }

    private static void clearArena(ServerLevel world) {
        // Loot chests and spent projectiles must not affect the next round. Never remove a living target.
        check(world.getEntitiesOfClass(Mob.class, RANGE, mob -> mob.isAlive()
                && Expedition.identify(mob) == Expedition.MINOSHROOM).isEmpty(), "live boss before round");
        // Twilight Forest deposits the victory chest one block below a valid restriction point.
        world.setBlockAndUpdate(ORIGIN.below(), Blocks.SMOOTH_QUARTZ.defaultBlockState());
        for (var pos : BlockPos.betweenClosed(ORIGIN.offset(-18, 0, -18), ORIGIN.offset(18, 3, 18)))
            if (!world.getBlockState(pos).isAir()) world.setBlockAndUpdate(pos, Blocks.AIR.defaultBlockState());
        world.getEntities((Entity) null, RANGE, e -> e instanceof ItemEntity || e instanceof ExperienceOrb
                || e instanceof Projectile).forEach(Entity::discard);
    }

    private void prepare() {
        var role = matches[round].split("\\+");
        var world = players[0].serverLevel();
        clearArena(world);
        fighters = new Fighter[role.length];
        for (int i = 0; i < players.length; i++) {
            if (i < fighters.length) {
                fighters[i] = new Fighter(players[i], role[i], i);
            } else {
                players[i].setGameMode(net.minecraft.world.level.GameType.SPECTATOR);
                players[i].teleportTo(world, 3, 96, -10, java.util.Set.of(), 15, 24);
            }
        }
        boss = null;
        killer = "";
        step = 1;
        wait = 0;
    }

    private void result() {
        String[] names = new String[2];
        boolean[] personal = new boolean[2], tasks = new boolean[2];
        for (int i = 0; i < players.length; i++) {
            var p = players[i];
            names[i] = p.getScoreboardName();
            personal[i] = personal(p);
            tasks[i] = ftb(p);
        }
        var results = Arrays.stream(fighters).map(Fighter::result).toList();
        double accounted = Arrays.stream(fighters).mapToDouble(f -> f.damage).sum();
        if (fighters.length == 2 && fighters[0].damage > 0 && fighters[1].damage > 0) successfulPairs++;
        var row = new Result(round + 1, matches[round], startedTick, endedTick - startedTick,
                (combatEnd - started) / 1_000_000, killer, !SEPARATE, names, personal, tasks, results);
        System.out.println("PARTY_RESULT " + JSON.toJson(row));
        check(Math.abs(accounted - 120) < .02, "unexplained HP loss " + accounted);
        for (Fighter fighter : fighters) {
            fighter.verifyArrows();
            fighter.verifyRefresh();
        }
        for (int i = 0; i < players.length; i++) {
            boolean winner = names[i].equals(killer);
            boolean expected = priorWins[i] || winner;
            check(personal[i] == expected, "personal last-hit credit " + names[i]);
            check(tasks[i] == (expected || !SEPARATE), "team task " + names[i]);
            priorWins[i] = expected;
        }
    }

    private final boolean[] priorWins = new boolean[2];

    private record Loss(int round, String match, int ticks, float remainingHealth, List<Fighter.Report> fighters) {}

    private record Result(int round, String match, int startTick, int ticks, long elapsedMillis, String killer,
                          boolean shared, String[] players, boolean[] personal, boolean[] ftb, List<Fighter.Report> fighters) {}

    private static boolean personal(ServerPlayer p) {
        return Expedition.MINOSHROOM.completed(p);
    }

    private static boolean ftb(ServerPlayer p) {
        var file = ServerQuestFile.INSTANCE;
        return file.getTeamData(p).orElseThrow().isCompleted(file.getQuest(QUEST_ID));
    }

    static void check(boolean ok, String label) {
        if (!ok) throw new IllegalStateException(label);
    }
}
