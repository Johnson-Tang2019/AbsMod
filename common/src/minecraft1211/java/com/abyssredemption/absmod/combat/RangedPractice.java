package com.abyssredemption.absmod.combat;

import com.abyssredemption.absmod.item.BlossomBowItem;
import com.abyssredemption.absmod.item.BlossomStaffItem;
import com.abyssredemption.absmod.mixin.RangedTeleportAccessor;
import com.abyssredemption.absmod.spirit.BladeAdvancements;
import java.util.Map;
import java.util.Objects;
import java.util.WeakHashMap;
import java.util.function.BiConsumer;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;

import static com.abyssredemption.absmod.combat.RangedRules.*;

/** Observes the verified practice events. No raycasts, target positions, item writes or simulated hits. */
public final class RangedPractice {
    public static final int OFF = 0, BOW = 1, STAFF = 2;
    public static final int MIDDLE_RANGE = MIDDLE, FAR_RANGE = FAR, FOLD_DISTANCE = STEP;
    public static final int ARCHERY_TICKS = RANGE_WINDOW, APPROACH_TICKS = CLOSE_WINDOW;
    public static final int SIDE_TICKS = FOLD_WINDOW, RETURN_TICKS = REVERSE_WINDOW;
    private static final int REFRESH = 5, ARROW_LIFETIME = 1200;
    private static final Map<ServerPlayer, Session> SESSIONS = new WeakHashMap<>();
    private static BiConsumer<ServerPlayer, Snapshot> updates = (owner, state) -> {};

    private RangedPractice() {}

    /** Bow distances are blocks. The staff amount is tenths of a block, left negative, right positive. */
    public record Snapshot(int role, int amount, int ticks, int mask, int extraTicks) {
        public static final Snapshot EMPTY = new Snapshot(OFF, 0, 0, 0, 0);
    }

    public static void bindUpdates(BiConsumer<ServerPlayer, Snapshot> sender) {
        updates = Objects.requireNonNull(sender);
    }

    /** A token is shared by all arrows from one tick. At most one eligible impact can consume it. */
    static final class Release {
        final long tick;
        boolean used;
        final Object epoch;
        Release(long tick, Object epoch) {
            this.tick = tick;
            this.epoch = epoch;
        }
    }

    private static final class Session {
        final ResourceKey<Level> dimension;
        final int teleport;
        final Object epoch = new Object();
        Release release;
        TechniqueTrials.Step anchor;
        Bow bow = Bow.EMPTY;
        Fold fold = Fold.EMPTY;
        long activity;
        int lastRole;
        long sent = -1;
        Snapshot prior = Snapshot.EMPTY;

        Session(ServerPlayer player, long now) {
            dimension = player.level().dimension();
            teleport = marker(player).absmod$rangedTeleport();
            activity = now;
        }

        boolean current(ServerPlayer player, long now) {
            return player.level().dimension() == dimension && allowed(player)
                    && teleport == marker(player).absmod$rangedTeleport() && within(activity, now, ARROW_LIFETIME);
        }

        Snapshot view(ServerPlayer player, int role, long now) {
            if (role == BOW) {
                int mask = bow.visibleMask(now);
                int extra = bow.closeTicks(now);
                if (mask != 0 || extra > 0) return new Snapshot(BOW, bow.range(), bow.rangeTicks(now), mask, extra);
            } else if (role == STAFF) {
                int last = fold.direction(now);
                int remaining = fold.reverseTicks(now);
                if (anchor != null && within(anchor.tick(), now, FOLD_WINDOW)) {
                    return new Snapshot(STAFF, tenths(anchor.side(player.position())),
                            left(anchor.tick(), now, FOLD_WINDOW), last, remaining);
                }
                if (last != 0) {
                    boolean recent = fold.justFolded(now);
                    int result = !recent ? 0 : fold.reversed() ? FOLDED | REVERSED : FOLDED;
                    return new Snapshot(STAFF, recent ? fold.distance() : 0, 0, last | result, remaining);
                }
            }
            return Snapshot.EMPTY;
        }
    }

    private static RangedTeleportAccessor marker(ServerPlayer player) {
        return (RangedTeleportAccessor) player.connection;
    }

    private static boolean allowed(ServerPlayer player) {
        return TechniqueTrials.participant(player) && player.server.isSameThread()
                && player.containerMenu == player.inventoryMenu && player.inventoryMenu.getCarried().isEmpty()
                && marker(player).absmod$rangedPending() == null;
    }

    private static Session session(ServerPlayer player, long now, boolean create) {
        var state = SESSIONS.get(player);
        if (state != null && !state.current(player, now)) {
            forget(player);
            state = null;
        }
        if (state == null && create && allowed(player)) {
            state = new Session(player, now);
            SESSIONS.put(player, state);
        }
        return state;
    }

    static Release released(ServerPlayer player) {
        long now = player.level().getGameTime();
        var state = session(player, now, true);
        if (state == null) return null;
        state.activity = now;
        if (state.release == null || state.release.tick != now) state.release = new Release(now, state.epoch);
        return state.release;
    }

    static void hit(ServerPlayer player, Release release, double distance) {
        if (release == null || release.used) return;
        release.used = true;
        long now = player.level().getGameTime();
        var state = session(player, now, false);
        if (state == null || state.epoch != release.epoch || !within(release.tick, now, ARROW_LIFETIME)) return;
        var next = state.bow.add(now, distance);
        if (next == state.bow) return;
        state.bow = next;
        state.lastRole = BOW;
        state.activity = now;
        if (band(distance) == MIDDLE_BIT) BladeAdvancements.award(player, "ranged/middle");
        if (next.closedIn()) BladeAdvancements.award(player, "ranged/close_in");
        if (next.mask() == COMPLETE) BladeAdvancements.award(player, "ranged/all_ranges");
        send(player, state, now, true);
    }

    static void anchor(ServerPlayer player, TechniqueTrials.Step step) {
        var state = session(player, step.tick(), true);
        if (state == null) return;
        state.anchor = step;
        state.lastRole = STAFF;
        state.activity = step.tick();
        send(player, state, step.tick(), true);
    }

    static void folded(ServerPlayer player, TechniqueTrials.Step prior, double signed) {
        long now = player.level().getGameTime();
        var state = session(player, now, false);
        if (state == null || state.anchor != prior) return;
        state.anchor = null;
        if (now <= prior.tick() || !within(prior.tick(), now, FOLD_WINDOW)) return;
        var next = state.fold.add(now, signed);
        if (next == state.fold) return;
        state.fold = next;
        state.lastRole = STAFF;
        state.activity = now;
        BladeAdvancements.award(player, next.side() == LEFT_BIT ? "ranged/left" : "ranged/right");
        if (next.reversed()) BladeAdvancements.award(player, "ranged/reverse");
        send(player, state, now, true);
    }

    private static int held(ItemStack stack) {
        if (stack.getItem() instanceof BlossomBowItem) return BOW;
        if (stack.getItem() instanceof BlossomStaffItem) return STAFF;
        return OFF;
    }

    private static Snapshot visible(ServerPlayer player, Session state, long now) {
        int main = held(player.getMainHandItem()), off = held(player.getOffhandItem());
        int role = main == state.lastRole || off == state.lastRole ? state.lastRole : main != OFF ? main : off;
        return state.view(player, role, now);
    }

    /** Observers can inspect only this connection's live measurements. Reading never grants progress. */
    public static Snapshot snapshot(ServerPlayer player, int role) {
        var state = SESSIONS.get(player);
        long now = player.level().getGameTime();
        return state == null || !state.current(player, now) ? Snapshot.EMPTY : state.view(player, role, now);
    }

    public static Snapshot snapshot(ServerPlayer player) {
        var state = SESSIONS.get(player);
        long now = player.level().getGameTime();
        return state == null || !state.current(player, now) ? Snapshot.EMPTY : visible(player, state, now);
    }

    private static void send(ServerPlayer player, Session state, long now, boolean hit) {
        if (state.sent == now || !hit && state.sent >= 0 && now - state.sent < REFRESH) return;
        var view = visible(player, state, now);
        if (view.equals(state.prior)) return;
        state.sent = now;
        state.prior = view;
        updates.accept(player, view);
    }

    public static void tick(ServerPlayer player) {
        if (!SESSIONS.containsKey(player)) return;
        long now = player.level().getGameTime();
        var state = session(player, now, false);
        if (state != null) send(player, state, now, false);
    }

    public static void forget(ServerPlayer player) {
        var state = SESSIONS.remove(player);
        if (state != null && state.prior.role() != OFF && player.connection != null
                && player.connection.isAcceptingMessages()) updates.accept(player, Snapshot.EMPTY);
    }

    public static void clear() { SESSIONS.clear(); }
}
