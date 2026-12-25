package com.abyssredemption.absmod.neoforge;

import com.abyssredemption.absmod.arena.CherryArena;
import com.abyssredemption.absmod.item.Petalweaver;
import com.tacz.guns.api.event.common.GunFirePostEvent;
import com.tacz.guns.api.item.IGun;
import com.tacz.guns.api.item.builder.AmmoItemBuilder;
import com.tacz.guns.api.item.builder.GunItemBuilder;
import com.tacz.guns.api.item.gun.FireMode;
import com.tacz.guns.util.DefaultGunAttachments;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Husk;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LeavesBlock;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.common.NeoForge;
import net.neoforged.neoforge.event.tick.ServerTickEvent;

/** Dedicated-server verification of independent operators, projectile count, ammo and court rules. */
@Mod(value = "absmod", dist = Dist.DEDICATED_SERVER)
public final class ArsenalPeerServer {
    private int age, connected, damageEvents, fired, before;
    private final java.util.Map<Integer, Float> hits = new java.util.HashMap<>();
    private Husk target;
    private final MoonveilPeers trial = new MoonveilPeers();
    private final TrailPeerChecks trails = Boolean.getBoolean("absmod.trailPeers") ? new TrailPeerChecks() : null;

    public ArsenalPeerServer() {
        NeoForge.EVENT_BUS.addListener(this::tick);
        NeoForge.EVENT_BUS.addListener((GunFirePostEvent event) -> {
            if (event.getShooter() instanceof ServerPlayer) fired++;
        });
        NeoForge.EVENT_BUS.addListener((net.neoforged.neoforge.event.entity.living.LivingDamageEvent.Post event) -> {
            // TaCZ applies normal and armor-ignoring damage separately for the same projectile.
            if (event.getEntity() == target && event.getNewDamage() > 0
                    && event.getSource().getDirectEntity() instanceof com.tacz.guns.entity.EntityKineticBullet bullet) {
                hits.merge(bullet.getId(), event.getNewDamage(), Float::sum);
                damageEvents++;
            }
        });
    }

    private static boolean has(ServerPlayer p, String path) {
        var entry = p.server.getAdvancements().get(Petalweaver.id("progression/" + path));
        return p.getAdvancements().getOrStartProgress(entry).isDone();
    }

    private static int rounds(ServerPlayer p) {
        var gun = p.getMainHandItem();
        return IGun.getIGunOrNull(gun).getCurrentAmmoCount(gun);
    }

    private static void require(boolean ok, String label) {
        if (!ok) throw new IllegalStateException("Arsenal peers: " + label);
    }

    private void tick(ServerTickEvent.Post event) {
        var server = event.getServer();
        require(++age < 3900, "timeout " + connected);
        var shooter = server.getPlayerList().getPlayerByName("PetalOwner");
        var viewer = server.getPlayerList().getPlayerByName("PetalGuest");
        if (shooter == null || viewer == null) return;
        if (trails != null) {
            trails.tick(shooter, viewer);
            return;
        }
        ++connected;
        var world = server.overworld();
        if (connected == 1) {
            world.setDayTime(4400);
            world.setWeatherParameters(6000, 0, false, false);
            for (int x = -8; x <= 7; ++x) for (int z = -7; z <= 13; ++z) {
                var floor = new BlockPos(x, 129, z);
                world.setBlockAndUpdate(floor, Blocks.SMOOTH_QUARTZ.defaultBlockState());
                if (x == -7 || x == 6 || z == 12) {
                    world.setBlockAndUpdate(floor.above(), Blocks.CHERRY_PLANKS.defaultBlockState());
                    world.setBlockAndUpdate(floor.above(2), Blocks.CHERRY_LEAVES.defaultBlockState()
                            .setValue(LeavesBlock.PERSISTENT, true));
                }
            }
            shooter.setGameMode(GameType.SURVIVAL);
            viewer.setGameMode(GameType.SURVIVAL);
            shooter.teleportTo(world, .5, 130, .5, Set.of(), 0, 4);
            viewer.teleportTo(world, 2.8, 130, .89, Set.of(), 96, 7);
            target = EntityType.HUSK.create(world);
            target.moveTo(.5, 130, 9.5, 180, 0);
            target.setBaby(false);
            target.setNoAi(true);
            target.setPersistenceRequired();
            target.getAttribute(Attributes.MAX_HEALTH).setBaseValue(1024);
            target.getAttribute(Attributes.ARMOR).setBaseValue(0);
            target.getAttribute(Attributes.KNOCKBACK_RESISTANCE).setBaseValue(1);
            target.setHealth(1024);
            world.addFreshEntity(target);
            System.out.println("PETAL_CONNECTED PetalOwner/PetalGuest");
        }
        if (connected == 46) {
            var key = Petalweaver.id("blossom_gun_stage_9");
            var gun = GunItemBuilder.create().setId(key).setCount(1)
                    .putAllVirtualAttachment(DefaultGunAttachments.defaults(key))
                    .setAmmoCount(40).setFireMode(FireMode.AUTO).build(world.registryAccess());
            shooter.setItemInHand(InteractionHand.MAIN_HAND, gun);
            shooter.getInventory().add(AmmoItemBuilder.create().setId(Petalweaver.AMMO).setCount(64).build());
            viewer.setItemInHand(InteractionHand.MAIN_HAND, Items.PINK_PETALS.getDefaultInstance());
        }
        if (connected == 216) {
            float damage = 1024 - target.getHealth();
            System.out.println("PETAL_PEER_SHOTS fired=" + fired + " hits=" + hits.size() + " parts=" + damageEvents + " damage=" + damage
                    + " magazine=" + rounds(shooter) + " reserve=" + shooter.getInventory().getItem(1).getCount());
            require(fired >= 5 && hits.size() <= fired && hits.size() >= 4
                    && hits.values().stream().allMatch(sum -> Math.abs(sum - 7.7) < .01)
                    && Math.abs(damage - 7.7*hits.size()) < .1,
                    "each projectile resolves once");
            require(rounds(shooter) == 40 && shooter.getInventory().getItem(1).getCount() == 64-fired, "reload budget");
            require(has(shooter, "petal_hit") && has(shooter, "petal_reload"), "shooter progress");
            require(!has(viewer, "petal_hit") && !has(viewer, "petal_reload")
                    && viewer.getMainHandItem().is(Items.PINK_PETALS), "observer isolation");
            var court = server.getLevel(CherryArena.DIMENSION);
            CherryArena.prepare(court);
            shooter.teleportTo(court, .5, CherryArena.FLOOR, 34.5, Set.of(), 180, 0);
            before = fired;
        }
        if (connected == 310) {
            require(shooter.level().dimension() == CherryArena.DIMENSION && fired == before && rounds(shooter) == 40,
                    "melee court");
            target.discard();
        }
        if (connected >= 310 && trial.tick(shooter, viewer)) {
            System.out.println("PETAL_PEERS_PASS independent players, reload, court, shot count=" + fired);
            shooter.connection.disconnect(Component.literal("PETAL_DONE"));
            viewer.connection.disconnect(Component.literal("PETAL_DONE"));
            server.halt(false);
        }
    }
}
