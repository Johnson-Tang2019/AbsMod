package com.abyssredemption.absmod.survey;

import com.abyssredemption.absmod.combat.BlossomRelay.Role;
import java.util.Locale;
import java.util.UUID;
import javax.annotation.Nullable;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.Tag;
import net.minecraft.world.entity.player.Player;

/** Only the active trip and two times survive. Encounter and meal tickets never enter the save. */
record HomecomingLedger(int completions, long best, long last, @Nullable UUID round, @Nullable UUID weapon,
                        @Nullable Role role, long started, long won) {
    static final String KEY = "absmod:homecoming";
    private static final int FORMAT = 1;
    private static final HomecomingLedger EMPTY = new HomecomingLedger(0, 0, 0, null, null, null, -1, -1);

    int stage() { return round == null ? 0 : won < 0 ? 1 : 2; }

    HomecomingLedger sample(UUID id, Role path, long now, boolean switching) {
        if (stage() == 2 || stage() == 1 && (!switching || weapon.equals(id))) return this;
        return new HomecomingLedger(completions, best, last, UUID.randomUUID(), id, path, now, -1);
    }

    HomecomingLedger victory(UUID id, Role path, long now) {
        if (stage() != 1 || !weapon.equals(id) || role != path || now <= started) return this;
        return new HomecomingLedger(completions, best, last, round, weapon, role, started, now);
    }

    HomecomingLedger finish(UUID invitation, long invited, long now) {
        if (stage() != 2 || !round.equals(invitation) || invited < won || now <= invited) return this;
        long time = now - started;
        int total = completions == Integer.MAX_VALUE ? completions : completions + 1;
        long record = completions == 0 ? time : Math.min(best, time);
        return new HomecomingLedger(total, record, time, null, null, null, -1, -1);
    }

    /** Reject unknown fields, bad times and records copied from another player without rewriting them. */
    @Nullable
    static HomecomingLedger read(CompoundTag root, UUID owner, long now) {
        if (now < 0) return null;
        if (!root.contains(Player.PERSISTED_NBT_TAG)) return EMPTY;
        if (!root.contains(Player.PERSISTED_NBT_TAG, Tag.TAG_COMPOUND)) return null;
        var saved = root.getCompound(Player.PERSISTED_NBT_TAG);
        if (!saved.contains(KEY)) return EMPTY;
        if (!saved.contains(KEY, Tag.TAG_COMPOUND)) return null;
        var data = saved.getCompound(KEY);
        if (!data.contains("version", Tag.TAG_INT) || data.getInt("version") != FORMAT
                || !data.hasUUID("owner") || !owner.equals(data.getUUID("owner"))
                || !data.contains("completions", Tag.TAG_INT) || !data.contains("best", Tag.TAG_LONG)
                || !data.contains("last", Tag.TAG_LONG)) return null;
        int total = data.getInt("completions");
        long best = data.getLong("best"), last = data.getLong("last");
        if (total < 0 || best < 0 || best > last || last > now
                || (total == 0 ? last != 0 : best == 0) || total == 1 && best != last) return null;
        if (data.size() == 5)
            return total == 0 ? null : new HomecomingLedger(total, best, last, null, null, null, -1, -1);
        if (!data.hasUUID("round") || !data.hasUUID("weapon") || !data.contains("role", Tag.TAG_STRING)
                || !data.contains("started", Tag.TAG_LONG)) return null;
        long started = data.getLong("started");
        if (started < last || started > now) return null;
        long won = -1;
        if (data.size() == 10 && data.contains("won", Tag.TAG_LONG)) {
            won = data.getLong("won");
            if (won <= started || won > now) return null;
        } else if (data.size() != 9) return null;
        for (var path : Role.values()) {
            if (path.name().toLowerCase(Locale.ROOT).equals(data.getString("role")))
                return new HomecomingLedger(total, best, last, data.getUUID("round"), data.getUUID("weapon"),
                        path, started, won);
        }
        return null;
    }

    boolean replace(CompoundTag root, UUID owner, long now, HomecomingLedger next) {
        if (equals(next) || !equals(read(root, owner, now))) return false;
        var data = new CompoundTag();
        data.putInt("version", FORMAT);
        data.putUUID("owner", owner);
        data.putInt("completions", next.completions);
        data.putLong("best", next.best);
        data.putLong("last", next.last);
        if (next.round != null) {
            data.putUUID("round", next.round);
            data.putUUID("weapon", next.weapon);
            data.putString("role", next.role.name().toLowerCase(Locale.ROOT));
            data.putLong("started", next.started);
            if (next.won >= 0) data.putLong("won", next.won);
        }
        var saved = root.getCompound(Player.PERSISTED_NBT_TAG);
        saved.put(KEY, data);
        root.put(Player.PERSISTED_NBT_TAG, saved);
        return true;
    }
}
