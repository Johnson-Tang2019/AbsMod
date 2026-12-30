package com.abyssredemption.absmod.combat;

import com.abyssredemption.absmod.boss.DuelChallenge;
import com.abyssredemption.absmod.combat.BlossomRelay.Role;
import com.abyssredemption.absmod.growth.WeaponMastery;
import com.abyssredemption.absmod.growth.WeaponPaths;
import com.abyssredemption.absmod.item.Petalweaver;
import com.abyssredemption.absmod.mixin.RangedTeleportAccessor;
import java.lang.ref.WeakReference;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.function.ToIntBiFunction;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

/** Observes only real Petalweaver shots. The optional platform bridge owns TaCZ types and ammo reads. */
public final class GunPractice {
    private static final String[] GOALS = {"tempo", "switch", "loop", "reload", "follow", "reserve"};
    private static final Map<ServerPlayer, Session> SESSIONS = new WeakHashMap<>();
    private static ToIntBiFunction<ServerPlayer, ItemStack> reader;

    private GunPractice() {}

    /** A negative ammo count means the current main hand does not support this practice. */
    public record Snapshot(boolean available, int ammo, int switchTicks, int loopTicks,
                           int startTicks, boolean pending, int followTicks) {}

    public static void bindAmmunition(ToIntBiFunction<ServerPlayer, ItemStack> source) {
        reader = Objects.requireNonNull(source);
    }

    private static final class Session {
        final GunRules.Run run = new GunRules.Run();
        final ResourceKey<Level> dimension;
        final int teleport, slot;
        final WeakReference<ItemStack> original;
        final UUID identity;
        final WeaponPaths.Path path;
        long activity;

        Session(ServerPlayer player, UUID identity, WeaponPaths.Path path, long now) {
            dimension = player.level().dimension();
            teleport = marker(player).absmod$rangedTeleport();
            slot = player.getInventory().selected;
            original = new WeakReference<>(player.getMainHandItem());
            this.identity = identity;
            this.path = path;
            activity = now;
        }

        boolean current(ServerPlayer player, long now) {
            var stack = player.getMainHandItem();
            return now >= activity && now - activity <= GunRules.RELOAD_LIMIT
                    && slot == player.getInventory().selected && original.get() == stack
                    && dimension == player.level().dimension() && allowed(player)
                    && teleport == marker(player).absmod$rangedTeleport()
                    && identified(stack, identity) && path.equals(WeaponPaths.identify(stack));
        }
    }

    private static RangedTeleportAccessor marker(ServerPlayer player) {
        return (RangedTeleportAccessor) player.connection;
    }

    private static boolean allowed(ServerPlayer player) {
        return reader != null && player.server.isSameThread() && TechniqueTrials.participant(player)
                && player.containerMenu == player.inventoryMenu && player.inventoryMenu.getCarried().isEmpty()
                && marker(player).absmod$rangedPending() == null;
    }

    private static boolean identified(ItemStack stack, UUID identity) {
        var record = stack.get(WeaponMastery.COMPONENT);
        return record != null && record.id().equals(identity);
    }

    private static Session current(ServerPlayer player, long now) {
        var session = SESSIONS.get(player);
        if (session != null && !session.current(player, now)) {
            forget(player);
            return null;
        }
        return session;
    }

    static GunRules.Bullet fired(ServerPlayer player, UUID identity) {
        long now = player.level().getGameTime();
        var session = current(player, now);
        var stack = player.getMainHandItem();
        if (!allowed(player) || !identified(stack, identity) || reader.applyAsInt(player, stack) < 0) {
            forget(player);
            return null;
        }
        if (session == null) {
            var path = WeaponPaths.identify(stack);
            if (path == null || path.role() != Role.GUN) return null;
            session = new Session(player, identity, path, now);
            SESSIONS.put(player, session);
        }
        session.activity = now;
        return session.run.shoot(now);
    }

    static void hit(ServerPlayer player, GunRules.Bullet bullet, UUID target) {
        if (bullet == null) return;
        long now = player.level().getGameTime();
        var session = current(player, now);
        if (session != null) award(player, session.run.hit(bullet, target, now));
    }

    public static void beginReload(ServerPlayer player, ItemStack gun) {
        long now = player.level().getGameTime();
        var session = current(player, now);
        if (session == null || gun != player.getMainHandItem()) return;
        session.activity = now;
        int ammo = reader.applyAsInt(player, gun);
        session.run.begin(now, ammo);
        DuelChallenge.reload(player, gun, ammo, true, false);
    }

    public static void finishReload(ServerPlayer player, ItemStack gun) {
        long now = player.level().getGameTime();
        var session = current(player, now);
        if (session == null || gun != player.getMainHandItem()) return;
        session.activity = now;
        int ammo = reader.applyAsInt(player, gun);
        int result = session.run.finish(now, ammo);
        DuelChallenge.reload(player, gun, ammo, false, (result & GunRules.RELOAD) != 0);
        award(player, result);
    }

    /** Never award on a repeated hit. Advancement toasts and an explicitly pinned goal are the only feedback. */
    private static void award(ServerPlayer player, int goals) {
        for (int bit = 0; goals != 0 && bit < GOALS.length; bit++) {
            int flag = 1 << bit;
            if ((goals & flag) == 0) continue;
            goals &= ~flag;
            var entry = player.server.getAdvancements().get(Petalweaver.id("progression/gun_practice/" + GOALS[bit]));
            if (entry != null && entry.value().criteria().size() == 1 && entry.value().criteria().containsKey("complete")
                    && !player.getAdvancements().getOrStartProgress(entry).isDone()) {
                player.getAdvancements().award(entry, "complete");
            }
        }
    }

    /** Server-side personal projection. Never includes target positions, handles or even an entity ID. */
    public static Snapshot snapshot(ServerPlayer player) {
        long now = player.level().getGameTime();
        int ammo = allowed(player) ? reader.applyAsInt(player, player.getMainHandItem()) : -1;
        var session = SESSIONS.get(player);
        if (ammo < 0 || session == null || !session.current(player, now)) {
            return new Snapshot(reader != null, ammo, 0, 0, 0, false, 0);
        }
        var run = session.run;
        return new Snapshot(true, ammo, run.switchTicks(now), run.loopTicks(now),
                run.startTicks(now), run.pending(now), run.followTicks(now));
    }

    public static boolean watching(ServerPlayer player) { return SESSIONS.containsKey(player); }

    public static void tick(ServerPlayer player, boolean tactical) {
        long now = player.level().getGameTime();
        var session = current(player, now);
        if (session != null) session.run.observe(now, tactical);
    }

    public static void forget(ServerPlayer player) { SESSIONS.remove(player); }

    public static void clear() { SESSIONS.clear(); }
}
