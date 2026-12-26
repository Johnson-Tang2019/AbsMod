package test.local.absfield;

import static test.local.absfield.BladeField.*;

import com.abyssredemption.absmod.growth.WeaponMastery;
import com.abyssredemption.absmod.spirit.BladeSoulComponents;
import com.abyssredemption.absmod.spirit.BladeSoulReference;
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
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameRules;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.EventPriority;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.entity.living.LivingDamageEvent;
import net.neoforged.neoforge.event.tick.ServerTickEvent;
import net.neoforged.neoforge.network.PacketDistributor;

/** Move only the wielder. A live Nether target catches any automatic restart during the held-key test. */
@Mod(value = "absfield", dist = Dist.DEDICATED_SERVER)
public final class BladeTravelServer {
    private static final int FLOOR = 90;
    private final Set<String> ready = new HashSet<>();
    private ServerPlayer player;
    private Mob target;
    private ItemStack first, second;
    private WeaponMastery.Record firstRecord, secondRecord;
    private BladeSoulReference firstSoul, secondSoul;
    private int phase = JOIN, clock, hits, lastHit;
    private boolean ended;

    public BladeTravelServer() {
        receive = this::reply;
        NeoForge.EVENT_BUS.addListener(EventPriority.LOWEST, ServerTickEvent.Post.class, this::tick);
        NeoForge.EVENT_BUS.addListener((LivingDamageEvent.Post event) -> {
            if (player == null || event.getSource().getEntity() != player || event.getNewDamage() <= 0) return;
            check(event.getEntity() == target && phase == hits * 2 + 1, "unscheduled damage at stage " + phase);
            lastHit = clock + 1;
            ++hits;
            System.out.println("TRAVEL_HIT stage=" + phase + " tick=" + player.level().getGameTime()
                    + " damage=" + event.getNewDamage() + " world=" + player.level().dimension().location());
        });
    }

    private void reply(Player sender, int code) {
        String peer = sender.getScoreboardName();
        check(code == phase && (DUELIST.equals(peer) || VIEWER.equals(peer)) && ready.add(peer), "bad cue " + code);
    }

    private void tick(ServerTickEvent.Post event) {
        if (ended) return;
        var server = event.getServer();
        try {
            check(PAIR && server.isDedicatedServer() && server.getPort() == PORT
                    && server.getWorldData().getLevelName().equals("absmod-blade-" + RUN)
                    && ++clock < 10000, "unexpected instance or timeout");
            if (phase == JOIN) {
                if (ready.size() != 2) return;
                prepare(server);
                begin(server, 0);
            } else if (phase == 1 || phase == 3) {
                if (hits * 2 != phase + 1 || clock < lastHit + 2) return;
                checkInventory(false);
                check(first.getDamageValue() == hits && second.getDamageValue() == 0, "initial damage mismatch");
                boolean returning = phase == 3;
                move(returning ? server.overworld() : server.getLevel(Level.NETHER), returning);
                begin(server, phase + 1);
            } else if (ready.size() == 2) {
                checkInventory(phase >= 4);
                if (phase == 5) {
                    check(hits == 3 && first.getDamageValue() == 2 && second.getDamageValue() == 1, "wrong damage");
                    for (var p : server.getPlayerList().getPlayers())
                        BladeDelay.report(p.connection.getConnection(), Scene.START);
                    System.out.println("BLADE_SERVER_PASS travel hits=3 wear=2/1 retained=2 session=" + RUN);
                    ended = true;
                    server.halt(false);
                } else {
                    check(hits == phase / 2 && target.getHealth() == target.getMaxHealth(), "foreign target damage");
                    begin(server, phase + 1);
                }
            }
        } catch (Throwable error) {
            System.out.println("BLADE_FAIL server " + error);
            error.printStackTrace();
            ended = true;
            server.halt(false);
        }
    }

    private void begin(MinecraftServer server, int next) {
        ready.clear();
        phase = next;
        System.out.println("BLADE_SETUP travel stage=" + next + " level=" + player.level().dimension().location());
        for (var peer : server.getPlayerList().getPlayers()) PacketDistributor.sendToPlayer(peer, new Cue(next));
    }

    private void prepare(MinecraftServer server) {
        player = server.getPlayerList().getPlayerByName(DUELIST);
        var watcher = server.getPlayerList().getPlayerByName(VIEWER);
        check(player != null && watcher != null && player.gameMode.getGameModeForPlayer() == GameType.SURVIVAL, "players");
        for (var p : server.getPlayerList().getPlayers())
            BladeDelay.install(p.connection.getConnection(), p.getScoreboardName());
        watcher.setGameMode(GameType.SPECTATOR);
        server.getCommands().performPrefixedCommand(server.createCommandSourceStack(), "absmod combat probe " + DUELIST + " true");
        server.getGameRules().getRule(GameRules.RULE_DOMOBSPAWNING).set(false, server);
        server.getGameRules().getRule(GameRules.RULE_DAYLIGHT).set(false, server);
        platform(server.overworld());
        platform(server.getLevel(Level.NETHER));
        first = blade();
        second = blade();
        firstRecord = first.get(WeaponMastery.COMPONENT);
        secondRecord = second.get(WeaponMastery.COMPONENT);
        firstSoul = first.get(BladeSoulComponents.REFERENCE);
        secondSoul = second.get(BladeSoulComponents.REFERENCE);
        check(!firstRecord.id().equals(secondRecord.id()) && firstSoul != null && secondSoul != null
                && !firstSoul.equals(secondSoul), "identity collision");
        player.getInventory().selected = 0;
        move(server.overworld(), false);
        watcher.teleportTo(server.overworld(), 3.6, 92.25, 4.4, 136, 12);
    }

    private ItemStack blade() {
        var weapon = BuiltInRegistries.ITEM.getOptional(ResourceLocation.parse("absmod:meow_blade_stage_9"))
                .orElseThrow().getDefaultInstance();
        BladeSoulService.initialize(BladeSoulStore.forInitialization(player.server), weapon, player.getUUID());
        check(WeaponMastery.imprint(weapon, 3, 2), "imprint");
        return weapon;
    }

    private void move(ServerLevel destination, boolean swap) {
        if (target != null) target.discard();
        player.teleportTo(destination, .5, FLOOR + 1, .5, 0, 7);
        check(player.serverLevel() == destination, "transfer failed");
        if (phase != JOIN) checkInventory(false);
        if (phase == JOIN || swap) {
            player.getInventory().setItem(0, swap ? second : first);
            player.getInventory().setItem(1, swap ? first : second);
        }
        player.inventoryMenu.broadcastFullState();
        target = EntityType.IRON_GOLEM.create(destination);
        check(target != null, "training golem");
        target.moveTo(.5, FLOOR + 1, 3.04, 180, 0);
        target.setNoAi(true);
        target.setSilent(true);
        check(destination.addFreshEntity(target) && target.getHealth() == target.getMaxHealth(), "target spawn");
    }

    private void checkInventory(boolean swapped) {
        var inventory = player.getInventory();
        check(player.isAlive() && inventory.selected == 0 && player.getMainHandItem() == (swapped ? second : first)
                && inventory.getItem(1) == (swapped ? first : second), "wrong slot");
        check(firstRecord.equals(first.get(WeaponMastery.COMPONENT))
                && secondRecord.equals(second.get(WeaponMastery.COMPONENT)), "lost mastery");
        check(firstSoul.equals(first.get(BladeSoulComponents.REFERENCE))
                && secondSoul.equals(second.get(BladeSoulComponents.REFERENCE)), "lost soul reference");
        int count = 0;
        for (int i = 0; i < inventory.getContainerSize(); ++i)
            if (inventory.getItem(i).is(first.getItem())) count += inventory.getItem(i).getCount();
        check(count == 2 && first.getCount() == 1 && second.getCount() == 1, "lost or duplicated weapon");
    }

    private static void platform(ServerLevel level) {
        check(level != null, "missing destination");
        boolean enclosed = level.dimension() == Level.NETHER;
        for (int x = -7; x <= 7; x++) for (int z = -7; z <= 7; z++) {
            int radius = Math.max(Math.abs(x), Math.abs(z));
            for (int y = 0; y <= 7; ++y) {
                var block = y == 0 ? (radius == 6 ? Blocks.CHERRY_PLANKS : Blocks.SMOOTH_QUARTZ)
                        : enclosed && (radius == 7 || y == 7) ? Blocks.PINK_TERRACOTTA : Blocks.AIR;
                if (radius == 6 && (x + z) % 3 == 0 && y < 4 && y > 0)
                    block = y == 3 ? Blocks.PEARLESCENT_FROGLIGHT : Blocks.CHERRY_FENCE;
                level.setBlock(new BlockPos(x, FLOOR + y, z), block.defaultBlockState(), 2);
            }
        }
    }
}
