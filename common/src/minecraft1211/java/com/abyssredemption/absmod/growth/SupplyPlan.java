package com.abyssredemption.absmod.growth;

import com.abyssredemption.absmod.combat.BlossomRelay.Role;
import com.abyssredemption.absmod.growth.WeaponPaths.Path;
import com.abyssredemption.absmod.item.BladeRoute;
import java.util.List;
import java.util.Locale;
import javax.annotation.Nullable;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;

/** One personal, explicitly selected bill. The source is a route and tier, never a live weapon or its identity. */
public final class SupplyPlan {
    private static final String KEY = "absmod:supply_plan";
    private static final ResourceLocation GUN = ResourceLocation.parse("tacz:modern_kinetic_gun");
    private static final int INVALID = -1, NONE = 0;

    private SupplyPlan() {}

    public enum Status { NONE, ACTIVE, READY, UNAVAILABLE, INVALID }

    public record Selection(Path source, boolean convert, int target) {
        public Selection {
            if (!valid(source, convert, target)) throw new IllegalArgumentException("Unreachable supply plan");
        }

        private CompoundTag encode() {
            var row = new CompoundTag();
            row.putString("role", source.role().name().toLowerCase(Locale.ROOT));
            row.putString("route", source.route().getSerializedName());
            row.putInt("stage", source.stage());
            row.putBoolean("convert", convert);
            row.putInt("target", target);
            return row;
        }

        /** A 12-bit menu value, never written to disk. Zero means no selection. */
        int value() {
            int role = switch (source.role()) {
                case BLADE -> 0;
                case BOW -> 1;
                case STAFF -> 2;
                case GUN -> 3;
            };
            return (role << 10) | (source.route() == BladeRoute.DARK ? 512 : 0)
                    | (source.stage() << 5) | (convert ? 16 : 0) | target;
        }
    }

    public record Line(Item item, int required, int available) {
        public int missing() { return Math.max(0, required - available); }
    }

    /** READY describes inventory only. Bond, the mirror and every real upgrade remain separate checks. */
    public record Snapshot(Status status, @Nullable Selection selection, List<Line> lines,
                           int requiredBond, boolean needsMirror) {
        public Snapshot { lines = List.copyOf(lines); }

        public int missingKinds() {
            int kinds = 0;
            for (var line : lines) if (line.missing() > 0) kinds++;
            return kinds;
        }
    }

    private static final Snapshot EMPTY = new Snapshot(Status.NONE, null, List.of(), 0, false);
    private static final Snapshot BROKEN = new Snapshot(Status.INVALID, null, List.of(), 0, false);

    static boolean valid(@Nullable Path source, boolean convert, int target) {
        return source != null && source.role() != null && source.route() != null
                && source.route().accepts(source.stage()) && source.reaches(convert, target);
    }

    @Nullable
    private static Selection unpack(int value) {
        if (value <= 0 || value > 4095) return null;
        Role role = switch (value >>> 10) {
            case 0 -> Role.BLADE;
            case 1 -> Role.BOW;
            case 2 -> Role.STAFF;
            default -> Role.GUN;
        };
        var source = new Path(role, (value & 512) != 0 ? BladeRoute.DARK : BladeRoute.NORMAL, (value >>> 5) & 15);
        boolean convert = (value & 16) != 0;
        int target = value & 15;
        return valid(source, convert, target) ? new Selection(source, convert, target) : null;
    }

    /** Invalid or newer records stay intact. No inferred defaults for missing fields or unknown paths. */
    static int read(CompoundTag row) {
        if (row.size() != 5 || !row.contains("stage", Tag.TAG_INT) || !row.contains("target", Tag.TAG_INT)
                || !row.contains("convert", Tag.TAG_BYTE) || (row.getByte("convert") & ~1) != 0) return INVALID;
        var role = switch (row.getString("role")) {
            case "blade" -> Role.BLADE;
            case "bow" -> Role.BOW;
            case "staff" -> Role.STAFF;
            case "gun" -> Role.GUN;
            default -> null;
        };
        var route = switch (row.getString("route")) {
            case "normal" -> BladeRoute.NORMAL;
            case "dark" -> BladeRoute.DARK;
            default -> null;
        };
        if (role == null || route == null) return INVALID;
        var source = new Path(role, route, row.getInt("stage"));
        boolean turn = row.getBoolean("convert");
        int target = row.getInt("target");
        return valid(source, turn, target) ? new Selection(source, turn, target).value() : INVALID;
    }

    static int current(ServerPlayer player) {
        var data = player.getPersistentData();
        if (!data.contains(Player.PERSISTED_NBT_TAG)) return NONE;
        if (!data.contains(Player.PERSISTED_NBT_TAG, Tag.TAG_COMPOUND)) return INVALID;
        var saved = data.getCompound(Player.PERSISTED_NBT_TAG);
        return saved.contains(KEY) ? read(saved.getCompound(KEY)) : NONE;
    }

    /** Only the owner's open menus may call this with their last synchronized selection. */
    static boolean update(ServerPlayer player, int expected, @Nullable Selection replacement) {
        if (expected < 0 || current(player) != expected || !player.isAlive() || player.isSpectator()
                || player.server.getPlayerList().getPlayer(player.getUUID()) != player) return false;
        if (replacement == null ? expected == NONE : expected == replacement.value()) return false;
        var data = player.getPersistentData();
        var saved = data.getCompound(Player.PERSISTED_NBT_TAG);
        if (replacement == null) saved.remove(KEY);
        else saved.put(KEY, replacement.encode());
        data.put(Player.PERSISTED_NBT_TAG, saved);
        return true;
    }

    /** Match the workshop preview exactly. Do not query the offhand, armor or nested containers. */
    static int count(Inventory inventory, Item item) {
        int count = 0;
        for (var stack : inventory.items) if (stack.is(item)) count += stack.getCount();
        return count;
    }

    /** Read on demand from player data and the existing live recipe tables. No identity or progression writes. */
    public static Snapshot snapshot(ServerPlayer player) {
        return inspect(current(player), player.getInventory());
    }

    static Snapshot inspect(int value, Inventory inventory) {
        if (value == NONE) return EMPTY;
        var chosen = unpack(value);
        if (chosen == null) return BROKEN;
        if (chosen.source().role() == Role.GUN && !BuiltInRegistries.ITEM.containsKey(GUN))
            return new Snapshot(Status.UNAVAILABLE, chosen, List.of(), 0, false);
        var bill = new UpgradePlan(chosen.source(), chosen.convert(), chosen.target());
        var lines = bill.costs(true).stream().map(cost ->
                new Line(cost.item(), cost.count(), count(inventory, cost.item()))).toList();
        if (lines.isEmpty()) return BROKEN;
        var status = lines.stream().anyMatch(line -> line.missing() > 0) ? Status.ACTIVE : Status.READY;
        return new Snapshot(status, chosen, lines, bill.requiredBond(), bill.needsMirror());
    }
}
