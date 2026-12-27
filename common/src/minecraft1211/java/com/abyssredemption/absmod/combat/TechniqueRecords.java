package com.abyssredemption.absmod.combat;

import com.abyssredemption.absmod.combat.BlossomRelay.Role;
import com.abyssredemption.absmod.spirit.BladeAdvancements;
import java.lang.ref.WeakReference;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import javax.annotation.Nullable;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;

/** Personal bests for complete trials only. No weapon, opponent or unfinished relay is serialized. */
public final class TechniqueRecords {
    private static final String ROOT = "absmod:technique_records";
    private static final ResourceLocation GUN = ResourceLocation.parse("tacz:modern_kinetic_gun");
    public static final int RELAY_TICKS = 180 * 20;
    private static final Map<ServerPlayer, Relay> LIVE = new WeakHashMap<>();

    private TechniqueRecords() {}

    public enum Trend { NONE, BETTER, SAME, WORSE }

    /** Durations use ticks. Ranges use whole horizontal blocks. A missing value is -1, never zero. */
    public record Score(Role role, int count, int last, int best, int previous, int priorBest) {
        private static Score empty(Role role) { return new Score(role, 0, -1, -1, -1, -1); }

        private int better(int a, int b) {
            return role == Role.BLADE || role == Role.GUN ? Math.min(a, b) : Math.max(a, b);
        }

        private Trend compare(int baseline) {
            if (count < 2) return Trend.NONE;
            if (last == baseline) return Trend.SAME;
            return last == better(last, baseline) ? Trend.BETTER : Trend.WORSE;
        }

        public Trend lastTrend() { return compare(previous); }
        public Trend bestTrend() { return compare(priorBest); }

        private Score append(int value) {
            int next = count == Integer.MAX_VALUE ? count : count + 1;
            return new Score(role, next, value, count == 0 ? value : better(value, best), last, best);
        }

        private boolean consistent() {
            if (count < 1 || !TechniqueTrials.validResult(role, last)) return false;
            if (count == 1) return best == last && previous == -1 && priorBest == -1;
            return TechniqueTrials.validResult(role, previous) && TechniqueTrials.validResult(role, priorBest)
                    && (count > 2 || previous == priorBest) && better(previous, priorBest) == priorBest
                    && best == better(last, priorBest);
        }

        @Nullable
        private static Score read(Role role, CompoundTag row) {
            if (row.size() != 5 || !row.contains("count", Tag.TAG_INT) || !row.contains("last", Tag.TAG_INT)
                    || !row.contains("best", Tag.TAG_INT) || !row.contains("previous", Tag.TAG_INT)
                    || !row.contains("prior_best", Tag.TAG_INT)) return null;
            var value = new Score(role, row.getInt("count"), row.getInt("last"), row.getInt("best"),
                    row.getInt("previous"), row.getInt("prior_best"));
            return value.consistent() ? value : null;
        }

        private CompoundTag encode() {
            var row = new CompoundTag();
            row.putInt("count", count);
            row.putInt("last", last);
            row.putInt("best", best);
            row.putInt("previous", previous);
            row.putInt("prior_best", priorBest);
            return row;
        }
    }

    /** An active relay can have zero remaining ticks on its inclusive deadline. */
    public record Snapshot(boolean available, Map<Role, Score> scores, Set<Role> passed,
                           Set<Role> active, int remainingTicks, boolean gunAvailable) {
        public Snapshot {
            scores = Map.copyOf(scores);
            passed = Set.copyOf(passed);
            active = Set.copyOf(active);
        }

        public Score score(Role role) { return scores.get(role); }
    }

    private static String key(Role role) { return role.name().toLowerCase(Locale.ROOT); }

    /** Reject unknown future schemas as a unit. An absent role is distinct from a malformed role. */
    @Nullable
    private static Map<Role, Score> read(ServerPlayer owner) {
        var root = owner.getPersistentData();
        if (root.contains(Player.PERSISTED_NBT_TAG) && !root.contains(Player.PERSISTED_NBT_TAG, Tag.TAG_COMPOUND))
            return null;
        var data = root.getCompound(Player.PERSISTED_NBT_TAG);
        if (data.contains(ROOT) && !data.contains(ROOT, Tag.TAG_COMPOUND)) return null;
        var rows = data.getCompound(ROOT);
        var scores = new EnumMap<Role, Score>(Role.class);
        int recognized = 0;
        for (var role : Role.values()) {
            String name = key(role);
            var score = Score.empty(role);
            if (rows.contains(name)) {
                recognized++;
                score = Score.read(role, rows.getCompound(name));
                if (score == null) return null;
            }
            scores.put(role, score);
        }
        return recognized == rows.size() ? scores : null;
    }

    private record Relay(WeakReference<ServerPlayer> owner, ResourceKey<Level> dimension, int start, Set<Role> roles) {
        int remaining(int now) {
            int elapsed = now - start;
            return elapsed < 0 || elapsed > RELAY_TICKS ? -1 : RELAY_TICKS - elapsed;
        }
    }

    @Nullable
    private static Relay current(ServerPlayer owner, int now) {
        var relay = LIVE.get(owner);
        return relay != null && relay.owner.get() == owner && relay.dimension == owner.level().dimension()
                && relay.remaining(now) >= 0 ? relay : null;
    }

    /** Server-thread projection only. It never creates a score or starts, extends or completes a relay. */
    public static Snapshot snapshot(ServerPlayer owner) {
        var scores = read(owner);
        boolean available = scores != null;
        var passed = EnumSet.noneOf(Role.class);
        if (!available) scores = new EnumMap<>(Role.class);
        for (var role : Role.values()) {
            if (!available) scores.put(role, Score.empty(role));
            if (TechniqueTrials.passed(owner, role)) passed.add(role);
        }
        int now = owner.server.getTickCount();
        var relay = available && TechniqueTrials.participant(owner) ? current(owner, now) : null;
        return new Snapshot(available, scores, passed, relay == null ? Set.of() : relay.roles,
                relay == null ? 0 : relay.remaining(now), BuiltInRegistries.ITEM.containsKey(GUN));
    }

    static void clear(ServerPlayer player) {
        LIVE.remove(player);
    }

    /** Only distinct roles advance a live attempt. Neither repeats nor the second role move the deadline. */
    private static boolean advance(ServerPlayer owner, Role role) {
        int now = owner.server.getTickCount();
        var before = current(owner, now);
        if (before != null && before.roles.contains(role)) return false;
        var roles = before == null ? EnumSet.noneOf(Role.class) : EnumSet.copyOf(before.roles);
        roles.add(role);
        if (roles.size() == 3) {
            clear(owner);
            return true;
        }
        LIVE.put(owner, new Relay(new WeakReference<>(owner), owner.level().dimension(),
                before == null ? now : before.start, Set.copyOf(roles)));
        return false;
    }

    private static void stamp(ServerPlayer owner, String name) {
        String path = "technique_encore/" + name;
        var id = ResourceLocation.fromNamespaceAndPath("absmod", "progression/" + path);
        var goal = owner.server.getAdvancements().get(id);
        if (goal != null && goal.value().criteria().size() == 1 && goal.value().criteria().containsKey("complete")
                && !owner.getAdvancements().getOrStartProgress(goal).isDone()) BladeAdvancements.award(owner, path);
    }

    /** Only TechniqueTrials calls this after a disjoint set of accepted hits has passed its trial. */
    static void record(ServerPlayer owner, Role role, int value) {
        if (!TechniqueTrials.participant(owner) || !TechniqueTrials.validResult(role, value)) return;
        var scores = read(owner);
        if (scores == null) return;
        var score = scores.get(role).append(value);
        var root = owner.getPersistentData();
        var data = root.getCompound(Player.PERSISTED_NBT_TAG);
        var rows = data.getCompound(ROOT);
        rows.put(key(role), score.encode());
        data.put(ROOT, rows);
        root.put(Player.PERSISTED_NBT_TAG, data);

        boolean relay = advance(owner, role);
        // A restored datapack may have been missing this goal when the first result was recorded.
        stamp(owner, "start");
        if (score.count >= 2) stamp(owner, "repeat");
        boolean precise = switch (role) {
            case BLADE -> value <= 40;
            case BOW -> value >= 32;
            case STAFF -> value >= 4;
            case GUN -> false;
        };
        if (precise) stamp(owner, key(role));
        if (relay) stamp(owner, "relay");
    }
}
