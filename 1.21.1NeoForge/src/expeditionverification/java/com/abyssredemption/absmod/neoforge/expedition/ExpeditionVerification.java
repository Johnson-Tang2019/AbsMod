package com.abyssredemption.absmod.neoforge.expedition;

import com.abyssredemption.absmod.expedition.Expedition;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.TickTask;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.event.entity.living.LivingDeathEvent;

/** Development source set only. Run once on a fresh, disposable integrated test world. */
public final class ExpeditionVerification {
    private ExpeditionVerification() {}

    private static void check(boolean result, String description) {
        if (!result) {
            throw new IllegalStateException("Expedition verification: " + description);
        }
    }

    private static LivingEntity make(ServerPlayer player, Expedition route) {
        var type = BuiltInRegistries.ENTITY_TYPE.getOptional(route.target()).orElseThrow();
        var entity = type.create(player.serverLevel());
        check(entity instanceof LivingEntity, "Cannot create " + route.target());
        entity.moveTo(player.getX(), player.getY() + 4, player.getZ(), 0, 0);
        return (LivingEntity) entity;
    }

    private static void negativeCases(ServerPlayer player, Expedition route) {
        LivingEntity victim = make(player, route);
        check(Expedition.identify(victim) == route, "Wrong registry mapping " + route.target());
        if (route == Expedition.LICH) {
            var clone = make(player, route);
            var save = clone.saveWithoutId(new CompoundTag());
            save.putUUID("MasterLich", UUID.randomUUID());
            clone.load(save);
            check(Expedition.identify(clone) == null, "Lich double counted");
        }
        if (route == Expedition.WILDEN_BOSS) {
            victim.setHealth(0);
            check(!victim.isDeadOrDying(), "Chimera before final phase");
            var state = victim.saveWithoutId(new CompoundTag());
            state.putInt("phase", 3);
            victim.load(state);
        }
        victim.setHealth(0);
        check(victim.isDeadOrDying(), "Not in final phase " + route.target());
        var lateCancel = new LivingDeathEvent(victim, player.damageSources().playerAttack(player));
        ExpeditionEvents.onDeath(lateCancel);
        lateCancel.setCanceled(true);
        ExpeditionEvents.onDeath(new LivingDeathEvent(victim, player.damageSources().fall()));
        ExpeditionEvents.onDeath(new LivingDeathEvent(victim, player.damageSources().mobAttack(victim)));
    }

    private static void fatalBlow(ServerPlayer player, Expedition route) {
        var boss = make(player, route);
        if (route == Expedition.WILDEN_BOSS) {
            var state = boss.saveWithoutId(new CompoundTag());
            state.putInt("phase", 3);
            boss.load(state);
        }
        // Use the real subclass's death method. No structure, boss arena or natural spawn is required.
        boss.setHealth(0);
        check(boss.isDeadOrDying(), "Expected death state " + route.target());
        var source = switch (route.ordinal() % 3) {
            case 0 -> player.damageSources().playerAttack(player);
            case 1 -> player.damageSources().indirectMagic(player, player);
            default -> {
                var arrow = EntityType.ARROW.create(player.serverLevel());
                check(arrow != null, "Arrow unavailable");
                arrow.setOwner(player);
                yield player.damageSources().arrow(arrow, player);
            }
        };
        boss.die(source);
    }

    public static void run(ServerPlayer player) {
        var server = player.serverLevel().getServer();
        check(server.isSameThread() && player.isAlive(), "Requires a live player on the server thread");
        List<Expedition> loaded = new ArrayList<>();
        List<Expedition> falseCredits = new ArrayList<>();
        for (var route : Expedition.values()) {
            check(server.getAdvancements().get(route.advancement()) != null, "Missing " + route.advancement());
            check(!route.completed(player), "Use a fresh test player for " + route.advancement());
            if (route.available()) {
                loaded.add(route);
            }
        }
        var old = player.gameMode.getGameModeForPlayer();
        try {
            player.setGameMode(GameType.CREATIVE);
            check(!Expedition.eligible(player), "Creative player credited");
            player.setGameMode(GameType.SURVIVAL);
            check(Expedition.eligible(player), "Survival player disqualified");
            var warden = EntityType.WARDEN.create(player.serverLevel());
            check(warden != null && Expedition.identify(warden) == null, "Vanilla Warden matched");
            warden.setHealth(0);
            ExpeditionEvents.onDeath(new LivingDeathEvent(warden, player.damageSources().playerAttack(player)));
            for (var route : loaded) {
                negativeCases(player, route);
            }
            // Server tasks are FIFO. Inspect late cancellations before the actual deaths settle.
            server.tell(new TickTask(server.getTickCount(), () -> {
                for (var route : Expedition.values()) {
                    if (route.completed(player)) {
                        falseCredits.add(route);
                    }
                }
            }));
            for (var route : loaded) {
                fatalBlow(player, route);
            }
        } finally {
            player.setGameMode(old);
        }
        server.tell(new TickTask(server.getTickCount(), () -> {
            check(falseCredits.isEmpty(), "False credit before the kill " + falseCredits);
            for (var route : Expedition.values()) {
                check(route.completed(player) == route.available(), "Unexpected credit " + route.target());
            }
            System.out.println("EXPEDITION_PASS available=" + loaded.size() + "/" + Expedition.values().length
                    + " real_death_events=" + loaded);
        }));
    }
}
