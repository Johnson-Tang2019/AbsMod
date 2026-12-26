package test.local.absfield;

import static test.local.absfield.BladeField.*;

import com.abyssredemption.absmod.combat.BladeAttackExecutor;
import com.abyssredemption.absmod.spirit.BladeSoulService;
import com.abyssredemption.absmod.spirit.BladeSoulStore;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.phys.EntityHitResult;
import net.minecraft.world.phys.HitResult;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.entity.player.SweepAttackEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** Disposable local practice range. The cue packet never sets damage, poses, timers or attack state. */
@Mod(value = "absfield", dist = Dist.DEDICATED_SERVER)
public final class BladeFieldServer {
    private static final BlockPos CENTER = new BlockPos(0, 91, 0);
    private static final boolean EDGE_TEST = FRESH_TEST && Boolean.getBoolean("absmod.edgeSwap");
    private final Set<String> ready = new HashSet<>();
    private int ticks, expected = JOIN, hits, overall;
    private boolean ended;
    private Scene scene;
    private ServerPlayer player;
    private Mob dummy;
    private Mob nearby;
    private int sweeps, secondaryHits;
    private float secondaryDamage;
    private float before;
    private ItemStack weapon = ItemStack.EMPTY;
    private ItemStack replacement = ItemStack.EMPTY;
    private BladeFieldEdge edge;
    private BladeFieldWindup windupEdge;
    private final BladeFieldInput input = RELEASE_CHECK ? new BladeFieldInput() : null;

    public BladeFieldServer() {
        receive = this::approval;
        // Edge and release probes run after the normal-priority combat tick has dispatched the swing.
        NeoForge.EVENT_BUS.addListener(EDGE_TEST || RELEASE_CHECK ? EventPriority.LOWEST : EventPriority.NORMAL,
                ServerTickEvent.Post.class, this::server);
        if (SWEEP_CHECK) NeoForge.EVENT_BUS.addListener((SweepAttackEvent event) -> {
            if (event.getEntity() != player || event.getTarget() != dummy || !scene.sweepTarget()) return;
            float power = player.getAttackStrengthScale(.5F);
            System.out.println("BLADE_SWEEP " + scene + " tick=" + player.level().getGameTime()
                    + " strength=" + power + " vanilla=" + event.isVanillaSweep() + " sweeping=" + event.isSweeping());
            if (power == 1 && event.isVanillaSweep() && event.isSweeping()) ++sweeps;
        });
        NeoForge.EVENT_BUS.addListener((LivingDamageEvent.Post event) -> {
            if (event.getEntity() == nearby && event.getSource().getEntity() == player && event.getNewDamage() > 0) {
                ++secondaryHits;
                secondaryDamage += event.getNewDamage();
                System.out.println("BLADE_SECONDARY " + scene + " tick=" + player.level().getGameTime()
                        + " amount=" + event.getNewDamage() + " remaining=" + nearby.getHealth());
            }
            if (event.getEntity() == dummy && event.getSource().getEntity() == player && event.getNewDamage() > 0) {
                ++hits;
                System.out.println("BLADE_HIT " + scene + " tick=" + player.level().getGameTime()
                        + " count=" + hits + " amount=" + event.getNewDamage() + " remaining=" + dummy.getHealth());
            }
        });
    }

    private void approval(Player from, int code) {
        if (windupEdge != null && code < JOIN) {
            check(expected == Scene.INTERRUPT.begin(), "unexpected windup report");
            windupEdge.received(from, code);
            return;
        }
        String name = from.getScoreboardName();
        check(code == expected && (name.equals(DUELIST) || (PAIR && name.equals(VIEWER))) && ready.add(name),
                "out of order cue " + code + " from " + name + " expected " + expected);
    }

    private void server(ServerTickEvent.Post event) {
        if (ended) return;
        var server = event.getServer();
        try {
            check(server.isDedicatedServer() && server.getPort() == PORT
                    && server.getWorldData().getLevelName().equals("absmod-blade-" + RUN)
                    && ++ticks < 10000, "wrong server or timeout");
            if (input != null && scene != null && expected == scene.begin()) input.observe(server, scene);
            if (edge != null) edge.observe();
            if (windupEdge != null) windupEdge.observe();
            if (ready.size() != (PAIR ? 2 : 1)) return;
            ready.clear();
            if (expected == JOIN) {
                player = server.getPlayerList().getPlayerByName(DUELIST);
                check(player != null && player.gameMode.getGameModeForPlayer() == GameType.SURVIVAL, "survival player");
                if (PAIR) server.getPlayerList().getPlayerByName(VIEWER).setGameMode(GameType.SPECTATOR);
                for (var peer : server.getPlayerList().getPlayers())
                    BladeDelay.install(peer.connection.getConnection(), peer.getScoreboardName());
                platform(server);
                server.getCommands().performPrefixedCommand(server.createCommandSourceStack(),
                        "absmod combat probe " + DUELIST + " true");
                prepare(SWAP_TEST ? Scene.STAGE_SWAP : Scene.START);
            } else if (expected == scene.setup()) {
                var aim = BladeAttackExecutor.pick(player);
                check(player.getMainHandItem() == weapon && player.getInventory().selected == 0, "weapon changed early");
                if (scene == Scene.COVER) check(aim.getType() == HitResult.Type.BLOCK, "no blocking wall");
                else if (dummy != null) check(aim instanceof EntityHitResult h && h.getEntity() == dummy,
                        "server missed training target " + scene + " " + aim);
                else check(aim.getType() == HitResult.Type.MISS, "expected air " + scene);
                if (EDGE_TEST && scene == Scene.FRESH_SWAP) edge = new BladeFieldEdge(player);
                expected = scene.begin();
            } else {
                finish();
                for (var peer : server.getPlayerList().getPlayers())
                    BladeDelay.report(peer.connection.getConnection(), scene);
                Scene last = FRESH_TEST ? Scene.FRESH_SWAP : SWAP_TEST ? Scene.HISTORY_SWAP
                        : SWEEP_CHECK ? Scene.VANILLA : WINDUP_CHECK ? Scene.INTERRUPT : Scene.SWAP;
                if (scene == last) {
                    int count = scene.ordinal() + 1 - (SWAP_TEST ? Scene.STAGE_SWAP.ordinal() : 0);
                    System.out.println("BLADE_SERVER_PASS scenes=" + count + " hits=" + overall
                            + " peers=" + readyCount() + " id=" + RUN);
                    ended = true;
                    server.halt(false);
                    return;
                }
                prepare(Scene.values()[scene.ordinal() + 1]);
            }
            for (var p : server.getPlayerList().getPlayers()) PacketDistributor.sendToPlayer(p, new Cue(expected));
        } catch (Throwable fail) {
            System.out.println("BLADE_FAIL server " + fail);
            fail.printStackTrace();
            ended = true;
            server.halt(false);
        }
    }

    private int readyCount() { return PAIR ? 2 : 1; }

    private void prepare(Scene next) throws ReflectiveOperationException {
        scene = next;
        expected = scene.setup();
        hits = sweeps = secondaryHits = 0;
        secondaryDamage = 0;
        var level = player.serverLevel();
        if (nearby != null) {
            nearby.discard();
            nearby = null;
        }
        if (dummy != null) {
            dummy.discard();
            dummy = null;
        }
        level.setDayTime(scene == Scene.DARK || scene.heavy() ? 12600 : 2350);
        for (int y = 0; y <= 2; ++y) {
            level.setBlockAndUpdate(CENTER.offset(0, y, 1), (scene == Scene.COVER ? Blocks.BEDROCK : Blocks.AIR).defaultBlockState());
        }
        player.teleportTo(level, .5, 91, .5, 0, 7);
        windupEdge = null;
        if (PAIR) {
            var spectator = player.server.getPlayerList().getPlayerByName(VIEWER);
            if (WINDUP_EDGE && scene == Scene.INTERRUPT) windupEdge = new BladeFieldWindup(player, spectator);
            else spectator.teleportTo(level, 3.6, 92.25, 4.4, 136, 12);
        }
        player.getInventory().selected = 0;
        weapon = scene == Scene.VANILLA ? new ItemStack(Items.DIAMOND_SWORD)
                : BuiltInRegistries.ITEM.getOptional(ResourceLocation.fromNamespaceAndPath("absmod", scene.blade))
                .orElseThrow().getDefaultInstance();
        if (!scene.swapProbe() && scene != Scene.START && scene != Scene.COVER && scene != Scene.VANILLA) {
            BladeSoulService.initialize(BladeSoulStore.forInitialization(player.server), weapon, player.getUUID());
        }
        if (!LEGACY && scene.rank > 0) {
            var mastery = Class.forName("com.abyssredemption.absmod.growth.WeaponMastery");
            Object result = mastery.getMethod("imprint", ItemStack.class, int.class, int.class)
                    .invoke(null, weapon, scene.rank, scene.art);
            check(Boolean.TRUE.equals(result), "unable to imprint " + scene);
        }
        scene.verifyMastery(weapon);
        player.getInventory().setItem(0, weapon);
        replacement = scene.swapProbe() ? BladeFieldSwap.replacement(scene, weapon)
                : scene == Scene.SWAP ? new ItemStack(Items.DIAMOND_SWORD) : ItemStack.EMPTY;
        player.getInventory().setItem(1, replacement);
        player.setItemInHand(net.minecraft.world.InteractionHand.OFF_HAND, scene.glass() ? new ItemStack(Items.GLASS) : ItemStack.EMPTY);
        player.inventoryMenu.broadcastFullState();
        if (scene.target()) {
            // Vanilla health, no scripted damage. Resistance III leaves the Warden alive at 20 stacks.
            dummy = scene == Scene.FLOW ? EntityType.WARDEN.create(level) : EntityType.IRON_GOLEM.create(level);
            check(dummy != null, "target creation");
            dummy.moveTo(.5, 91, 3.04, 180, 0);
            dummy.setYHeadRot(180);
            dummy.setYBodyRot(180);
            dummy.setNoAi(true);
            dummy.setSilent(true);
            if (scene == Scene.FLOW)
                dummy.addEffect(new MobEffectInstance(MobEffects.DAMAGE_RESISTANCE, 1200, 2, false, false));
            check(level.addFreshEntity(dummy) && dummy.getHealth() == dummy.getMaxHealth(), "fresh target");
        }
        if (scene.sweepTarget()) {
            // Outside the aim ray but inside the sword sweep box and the player's reach.
            nearby = EntityType.COW.create(level);
            check(nearby != null, "sweep target");
            nearby.moveTo(-.95, 91, 2.75, 180, 0);
            nearby.setNoAi(true);
            nearby.setSilent(true);
            check(level.addFreshEntity(nearby) && nearby.getHealth() == nearby.getMaxHealth()
                    && !nearby.getBoundingBox().intersects(dummy.getBoundingBox()), "invalid secondary");
        }
        before = dummy == null ? 0 : dummy.getHealth();
        System.out.println("BLADE_SETUP " + scene + " item=" + scene.blade + " start=" + before
                + " mastery=" + (LEGACY ? "none" : scene.rank + "/" + scene.art));
    }

    private void finish() {
        float loss = before - (dummy == null ? 0 : dummy.getHealth());
        int wear = weapon.getDamageValue();
        System.out.println("BLADE_RESULT " + scene + " hits=" + hits + " healthLoss=" + loss + " wear=" + wear
                + " side=" + player.getMainArm() + " slot=" + player.getInventory().selected);
        check(player.isAlive() && player.getMainArm().name().equals(scene.left() ? "LEFT" : "RIGHT"), "hand " + scene);
        check(hits == wear, "durability " + scene);
        if (scene == Scene.START) check(hits >= 2 && loss > 0, "primary hold");
        else if (scene == Scene.FLOW) check(hits >= 20 && loss > 0, "sustained hits " + hits);
        else if (scene == Scene.HEAVY) check(hits == 1 && loss > 0, "heavy must land once");
        else if (scene == Scene.VANILLA) check(hits == 1 && loss == 7 && player.getMainHandItem().is(Items.DIAMOND_SWORD),
                "diamond sword damage");
        else check(hits == 0 && loss == 0, "unexpected damage " + scene);
        if (scene.sweepTarget()) {
            float secondaryLoss = nearby.getMaxHealth() - nearby.getHealth();
            System.out.println("BLADE_SPLASH " + scene + " fullSweeps=" + sweeps + " hits=" + secondaryHits
                    + " healthLoss=" + secondaryLoss);
            check(sweeps >= 1 && secondaryHits > 0 && secondaryDamage > 0
                    && Math.abs(secondaryDamage - secondaryLoss) < .001, "missing sweep damage " + scene);
            if (scene == Scene.VANILLA) check(sweeps == 1 && secondaryHits == 1 && secondaryLoss == 1,
                    "vanilla sweep strength");
        }
        if (scene == Scene.SWAP) check(player.getMainHandItem().is(Items.DIAMOND_SWORD), "missing vanilla switch");
        if (scene.swapProbe()) check(player.getInventory().selected == 1 && player.getMainHandItem() == replacement
                && player.getInventory().getItem(0) == weapon && replacement.getDamageValue() == 0, "swap not applied");
        if (scene == Scene.FRESH_SWAP) BladeFieldSwap.checkFreshPair(weapon, replacement);
        if (edge != null) check(edge.crossed(), "missing observer boundary crossing");
        if (windupEdge != null) check(windupEdge.exited(), "incomplete windup boundary test");
        if (scene == Scene.INTERRUPT) {
            check(player.getInventory().selected == 0 && player.getMainHandItem() == weapon
                    && dummy.isAlive() && dummy.getHealth() == dummy.getMaxHealth(), "interruption changed target or blade");
        }
        overall += hits;
    }

    private static void platform(MinecraftServer server) {
        ServerLevel level = server.overworld();
        level.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
        level.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server);
        level.getGameRules().getRule(GameRules.RULE_WEATHER_CYCLE).set(false, server);
        level.setWeatherParameters(20000, 0, false, false);
        for (int x = -12; x <= 12; x++) for (int z = -12; z <= 12; z++) {
            int edge = Math.max(Math.abs(x), Math.abs(z));
            var ground = CENTER.offset(x, -1, z);
            var tile = edge == 11 ? Blocks.PINK_TERRACOTTA : edge >= 10 ? Blocks.CHERRY_PLANKS
                    : edge == 8 ? Blocks.QUARTZ_PILLAR : (x + z) % 3 == 0 ? Blocks.SMOOTH_QUARTZ : Blocks.QUARTZ_BRICKS;
            level.setBlockAndUpdate(ground, tile.defaultBlockState());
            if (edge != 12) continue;
            boolean post = (x + z) % 6 == 0;
            level.setBlockAndUpdate(ground.above(), (post ? Blocks.STRIPPED_CHERRY_LOG : Blocks.CHERRY_FENCE).defaultBlockState());
            if (post) level.setBlockAndUpdate(ground.above(2), Blocks.PEARLESCENT_FROGLIGHT.defaultBlockState());
        }
        for (int x : new int[]{-9, 9}) for (int z : new int[]{-8, 8}) {
            var base = CENTER.offset(x, 0, z);
            int height = (x * z < 0) ? 6 : 4;
            for (int y = 0; y < height; y++) level.setBlockAndUpdate(base.above(y), Blocks.CHERRY_LOG.defaultBlockState());
            for (int i = -3; i <= 3; i++) for (int j = -3; j <= 3; j++) for (int k = -1; k <= 2; k++) {
                if (i * i + j * j + 3 * k * k + ((i * j + x) & 3) > 12 || (k < 0 && i == 0 && j == 0)) continue;
                level.setBlockAndUpdate(base.offset(i, height + k, j),
                        Blocks.CHERRY_LEAVES.defaultBlockState().setValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT, true));
            }
        }
    }
}
