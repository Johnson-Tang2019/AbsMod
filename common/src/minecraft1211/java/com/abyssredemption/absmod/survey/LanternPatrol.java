package com.abyssredemption.absmod.survey;

import com.abyssredemption.absmod.combat.BlossomRelay.Role;
import com.abyssredemption.absmod.item.Petalweaver;
import com.abyssredemption.absmod.spirit.BladeAdvancements;
import java.util.ArrayList;
import java.util.Locale;
import java.util.Map;
import java.util.WeakHashMap;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.advancements.AdvancementHolder;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;

/** Optional personal fieldwork, driven only by successful waypoint use and confirmed mastery defeats. */
public final class LanternPatrol {
    private static final String ROOT = "absmod:lantern_patrols";
    private static final ResourceLocation LAMP = Petalweaver.id("cherry_blossom_lantern");
    private static final int RESTART_WINDOW = 200;
    private static final Map<ServerPlayer, Restart> RESTARTS = new WeakHashMap<>();
    private static final Map<ServerPlayer, Long> DUPLICATES = new WeakHashMap<>();

    private LanternPatrol() {}

    private enum Realm {
        OVERWORLD, NETHER, END;

        @Nullable
        static Realm of(ServerPlayer player) {
            return of(player.level().dimension());
        }

        @Nullable
        static Realm of(ResourceKey<Level> here) {
            if (here == Level.OVERWORLD) return OVERWORLD;
            if (here == Level.NETHER) return NETHER;
            if (here == Level.END) return END;
            return null;
        }

        String key() { return name().toLowerCase(Locale.ROOT); }
    }

    /** No coordinates, equipment references, or other players' records leave the service. */
    public record Snapshot(boolean active, Map<Direction, Role> roles, boolean hasLantern, boolean atCamp, boolean tooFar) {
        public Snapshot { roles = Map.copyOf(roles); }
        public int count() { return roles.size(); }
        public int distinctRoles() { return PatrolRoute.distinct(roles); }
    }

    public static Snapshot snapshot(ServerPlayer player) {
        var realm = Realm.of(player);
        var route = realm == null ? null : active(player, realm);
        boolean lamp = carriesLamp(player);
        if (route == null) return new Snapshot(false, Map.of(), lamp, false, false);
        var pos = player.blockPosition();
        return new Snapshot(true, route.roles(), lamp, route.atCamp(pos), route.tooFar(pos));
    }

    /** A journal can distinguish an absent route from an unreadable one without exposing a location. */
    public record Page(boolean available, boolean active, Map<Direction, Role> roles, boolean atCamp, int distance) {
        private static final Page EMPTY = new Page(true, false, Map.of(), false, -1);
        private static final Page UNAVAILABLE = new Page(false, false, Map.of(), false, -1);
        public Page { roles = Map.copyOf(roles); }
        public int count() { return roles.size(); }
        public int distinctRoles() { return PatrolRoute.distinct(roles); }
    }

    /** Read the player's ledger only. Round up the 3-D block distance so 3.1 never looks reportable. */
    public static Page book(ServerPlayer player, ResourceKey<Level> dimension) {
        var realm = Realm.of(dimension);
        var data = player.getPersistentData();
        if (realm == null || invalid(data, Player.PERSISTED_NBT_TAG)) return Page.UNAVAILABLE;
        var kept = data.getCompound(Player.PERSISTED_NBT_TAG);
        if (invalid(kept, ROOT)) return Page.UNAVAILABLE;
        var rows = kept.getCompound(ROOT);
        if (!rows.contains(realm.key())) return Page.EMPTY;
        var route = PatrolRoute.read(rows.getCompound(realm.key()));
        if (route == null || !route.home().equals(WaypointLedger.marked(player, dimension))) return Page.UNAVAILABLE;
        if (player.level().dimension() != dimension) return new Page(true, true, route.roles(), false, -1);
        var pos = player.blockPosition();
        int distance = (int) Math.ceil(Math.sqrt(pos.distSqr(route.home())));
        return new Page(true, true, route.roles(), route.atCamp(pos), distance);
    }

    private static boolean lamp(ItemStack stack) {
        return !stack.isEmpty() && LAMP.equals(BuiltInRegistries.ITEM.getKey(stack.getItem()));
    }

    private static boolean carriesLamp(ServerPlayer player) {
        if (lamp(player.getOffhandItem())) return true;
        for (var stack : player.getInventory().items) if (lamp(stack)) return true;
        return false;
    }

    private static boolean invalid(CompoundTag parent, String key) {
        return parent.contains(key) && !parent.contains(key, Tag.TAG_COMPOUND);
    }

    @Nullable
    private static PatrolRoute active(ServerPlayer player, Realm realm) {
        var kept = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG);
        if (!kept.contains(ROOT, Tag.TAG_COMPOUND)) return null;
        var row = kept.getCompound(ROOT).getCompound(realm.key());
        var route = PatrolRoute.read(row);
        return route != null && route.home().equals(WaypointLedger.marked(player)) ? route : null;
    }

    /** Preserve other realms and unknown siblings. No player data is allocated until the first successful start. */
    private static boolean save(ServerPlayer player, Realm realm, @Nullable PatrolRoute route) {
        var data = player.getPersistentData();
        if (invalid(data, Player.PERSISTED_NBT_TAG)) return false;
        var kept = data.getCompound(Player.PERSISTED_NBT_TAG);
        if (invalid(kept, ROOT)) return false;
        var rows = kept.getCompound(ROOT);
        var key = realm.key();
        if (rows.contains(key) && PatrolRoute.read(rows.getCompound(key)) == null) return false;
        if (route == null) rows.remove(key);
        else rows.put(key, route.encode());
        if (rows.isEmpty()) kept.remove(ROOT);
        else kept.put(ROOT, rows);
        data.put(Player.PERSISTED_NBT_TAG, kept);
        return true;
    }

    private static MutableComponent text(String key, Object... args) {
        return Component.translatable("patrol.absmod." + key, args);
    }

    private static void tell(ServerPlayer player, String key, Object... args) {
        player.sendSystemMessage(text(key, args).withStyle(ChatFormatting.LIGHT_PURPLE));
    }

    private static Component bearing(Direction direction) {
        return text("direction." + direction.getName());
    }

    private static Component missing(PatrolRoute route) {
        var result = Component.empty();
        for (var direction : PatrolRoute.COMPASS) {
            if (route.roles().containsKey(direction)) continue;
            if (!result.getSiblings().isEmpty()) result.append(text("separator"));
            result.append(bearing(direction));
        }
        return result;
    }

    private record Restart(Realm realm, PatrolRoute route, long issued) {
        boolean matches(Realm here, PatrolRoute current, long now) {
            return realm == here && route.equals(current) && now >= issued && now - issued <= RESTART_WINDOW;
        }
    }

    /** Called after the ordinary safety checks and waypoint write. Moving camp invalidates only this realm. */
    static void marked(ServerPlayer player, BlockPos home, @Nullable BlockPos previous) {
        var confirmation = RESTARTS.remove(player);
        var realm = Realm.of(player);
        if (realm == null) return;
        boolean start = lamp(player.getOffhandItem());
        var rows = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getCompound(ROOT);
        if (!start && !rows.contains(realm.key())) return;
        var prior = home.equals(previous) ? active(player, realm) : null;
        if (prior != null) {
            long now = WaypointLedger.now(player);
            if (!start) {
                if (!prior.roles().isEmpty() && player.getOffhandItem().is(Items.CHARCOAL) && carriesLamp(player)) {
                    RESTARTS.put(player, new Restart(realm, prior, now));
                    tell(player, "confirm", RESTART_WINDOW / 20);
                }
                return;
            }
            if (confirmation == null || !confirmation.matches(realm, prior, now)) {
                tell(player, "resume", prior.roles().size());
                progress(player, prior);
                return;
            }
        }
        boolean moved = rows.contains(realm.key()) && !home.equals(previous);
        if (!save(player, realm, start ? new PatrolRoute(home, Map.of()) : null)) {
            tell(player, "unavailable");
            return;
        }
        DUPLICATES.remove(player);
        if (moved) tell(player, "moved");
        if (start) tell(player, prior == null ? "start" : "restart");
    }

    /** Capture at death, before a queued commit could observe a different block, lamp or campaign. */
    @Nullable
    public static Credit capture(ServerPlayer player, BlockPos victim, Role role) {
        var realm = Realm.of(player);
        if (realm == null) return null;
        var route = active(player, realm);
        if (route == null || route.full() || route.tooFar(player.blockPosition()) || !carriesLamp(player)) return null;
        var direction = route.bearing(victim);
        return direction == null ? null : new Credit(player, role, realm, route.home(), direction);
    }

    public static final class Credit {
        private final ServerPlayer player;
        private final Role role;
        private final Realm realm;
        private final BlockPos home;
        private final Direction direction;
        private boolean spent;

        private Credit(ServerPlayer player, Role role, Realm realm, BlockPos home, Direction direction) {
            this.player = player;
            this.role = role;
            this.realm = realm;
            this.home = home;
            this.direction = direction;
        }

        /** Only the verified, deduplicated mastery commit calls this. Never infer a role from the player's new hand. */
        public void commit() {
            if (spent) return;
            spent = true;
            if (Realm.of(player) != realm || WaypointSite.user(player) != null) return;
            var route = active(player, realm);
            if (route == null || !route.home().equals(home) || route.full()) return;
            var updated = route.add(direction, role);
            if (updated == route) {
                long now = WaypointLedger.now(player);
                if (now >= DUPLICATES.getOrDefault(player, 0L)) {
                    DUPLICATES.put(player, now + 200);
                    tell(player, "duplicate", bearing(direction), missing(route));
                }
                return;
            }
            if (!save(player, realm, updated)) return;
            RESTARTS.remove(player);
            tell(player, "mark", bearing(direction), text("role." + role.name().toLowerCase(Locale.ROOT)),
                    updated.roles().size());
            if (updated.full()) tell(player, "ready");
        }
    }

    private static void progress(ServerPlayer player, PatrolRoute route) {
        if (route.full()) tell(player, "return");
        else tell(player, "missing", route.roles().size(), missing(route));
    }

    /** False preserves the original sample report when no current patrol is selected. */
    static boolean checkIn(ServerPlayer player, BlockPos home) {
        RESTARTS.remove(player);
        var realm = Realm.of(player);
        if (realm == null || !lamp(player.getOffhandItem())) return false;
        var route = active(player, realm);
        if (route == null || !route.home().equals(home)) return false;
        if (!route.full() || !route.atCamp(player.blockPosition())) progress(player, route);
        else finish(player, realm, route);
        return true;
    }

    @Nullable
    private static AdvancementHolder goal(ServerPlayer player, String key) {
        var holder = player.server.getAdvancements().get(Petalweaver.id("progression/patrol/" + key));
        return holder != null && holder.value().criteria().size() == 1
                && holder.value().criteria().containsKey("complete") ? holder : null;
    }

    private static void finish(ServerPlayer player, Realm realm, PatrolRoute route) {
        var tracker = player.getAdvancements();
        var keys = new ArrayList<String>();
        keys.add(realm.key());
        int distinct = PatrolRoute.distinct(route.roles());
        if (distinct == 1) keys.add("focus");
        if (distinct == PatrolRoute.GOAL) keys.add("relay");
        boolean all = true;
        for (var other : Realm.values()) {
            if (other == realm) continue;
            var test = goal(player, other.key());
            if (test == null) {
                tell(player, "unavailable");
                return;
            }
            if (!tracker.getOrStartProgress(test).isDone()) all = false;
        }
        if (all) keys.add("complete");
        var pending = new ArrayList<String>();
        for (var key : keys) {
            var holder = goal(player, key);
            if (holder == null) {
                tell(player, "unavailable");
                return;
            }
            if (!tracker.getOrStartProgress(holder).isDone()) pending.add(key);
        }
        // Consume the evidence first. A synchronous advancement subscriber cannot report the same patrol twice.
        if (!save(player, realm, null)) {
            tell(player, "unavailable");
            return;
        }
        for (var key : pending) {
            BladeAdvancements.award(player, "patrol/" + key);
            var holder = goal(player, key);
            if (holder == null || !tracker.getOrStartProgress(holder).isDone()) {
                var rows = player.getPersistentData().getCompound(Player.PERSISTED_NBT_TAG).getCompound(ROOT);
                if (Realm.of(player) == realm && route.home().equals(WaypointLedger.marked(player))
                        && !rows.contains(realm.key())) save(player, realm, route);
                tell(player, "unavailable");
                return;
            }
        }
        tell(player, pending.isEmpty() ? "repeat" : "completed", distinct);
    }
}
