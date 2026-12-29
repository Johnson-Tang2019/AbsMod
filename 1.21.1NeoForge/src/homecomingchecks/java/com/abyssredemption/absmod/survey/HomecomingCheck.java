package com.abyssredemption.absmod.survey;

import com.abyssredemption.absmod.combat.BlossomRelay.Role;
import java.util.List;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.world.entity.player.Player;

/** Check the personal route and real NBT without creating a player, level, registry or client. */
public final class HomecomingCheck {
    private static final UUID OWNER = UUID.randomUUID(), OTHER = UUID.randomUUID();
    private static final UUID FIRST = UUID.randomUUID(), SECOND = UUID.randomUUID();
    private static int checks, rejected;

    private static void check(boolean valid, String label) {
        if (!valid) throw new AssertionError(label);
        checks++;
    }

    private static CompoundTag page(CompoundTag root) {
        return root.getCompound(Player.PERSISTED_NBT_TAG).getCompound(HomecomingLedger.KEY);
    }

    private static HomecomingLedger save(CompoundTag root, HomecomingLedger expected, HomecomingLedger next, long time) {
        check(expected.replace(root, OWNER, time, next), "save");
        var reloaded = HomecomingLedger.read(root.copy(), OWNER, time);
        check(next.equals(reloaded), "reload " + next);
        check(!expected.replace(root, OWNER, time, next), "stale write");
        check(HomecomingLedger.read(root, OTHER, time) == null, "other owner");
        return reloaded;
    }

    private static void invalid(CompoundTag original, Consumer<CompoundTag> damage) {
        var root = original.copy();
        var before = HomecomingLedger.read(root, OWNER, 1000);
        damage.accept(root);
        var preserved = root.copy();
        check(HomecomingLedger.read(root, OWNER, 1000) == null, "invalid data accepted " + root);
        check(!before.replace(root, OWNER, 1000, before.finish(before.round(), 400, 500)), "overwrote newer data");
        check(root.equals(preserved), "invalid data changed");
        rejected++;
    }

    private static void protectedData(CompoundTag root) {
        invalid(root, n -> n.putLong(Player.PERSISTED_NBT_TAG, 1));
        invalid(root, n -> n.getCompound(Player.PERSISTED_NBT_TAG).putString(HomecomingLedger.KEY, "future"));
        invalid(root, n -> page(n).putInt("version", 2));
        invalid(root, n -> page(n).putInt("new_field", 1));
        invalid(root, n -> page(n).putUUID("owner", OTHER));
        invalid(root, n -> page(n).putString("role", "unknown"));
        invalid(root, n -> page(n).putInt("completions", -1));
        invalid(root, n -> page(n).putLong("best", 1));
        invalid(root, n -> page(n).putLong("last", 1));
        invalid(root, n -> page(n).putLong("started", -1));
        invalid(root, n -> page(n).putLong("started", 1001));
        invalid(root, n -> page(n).putLong("won", page(n).getLong("started")));
        invalid(root, n -> page(n).putLong("won", 1001));
        for (String key : List.of("version", "owner", "completions", "last", "best", "round", "weapon",
                "role", "started", "won")) {
            invalid(root, n -> page(n).putString(key, "wrong type"));
            if (!key.equals("won")) invalid(root, n -> page(n).remove(key));
        }
    }

    private static void play(Role role) {
        var root = new CompoundTag();
        var empty = HomecomingLedger.read(root, OWNER, 0);
        check(root.isEmpty() && empty.stage() == 0, "old save stays untouched");
        check(empty.victory(FIRST, role, 3) == empty && empty.finish(FIRST, 3, 5) == empty, "skipped sample");
        var saved = new CompoundTag();
        saved.putString("other:unrelated", "keep");
        root.put(Player.PERSISTED_NBT_TAG, saved);
        root.putInt("unrelated", 3);
        var first = save(root, empty, empty.sample(FIRST, role, 100, false), 100);
        check(first.stage() == 1 && first.started() == 100 && first.role() == role, "bound");
        check(first.sample(FIRST, role, 110, true) == first, "same weapon cannot reset timer");
        check(first.sample(SECOND, role, 110, false) == first, "accidental switch");
        check(first.finish(first.round(), 120, 150) == first, "early meal");
        check(first.victory(SECOND, role, 130) == first, "wrong weapon");
        check(first.victory(FIRST, role == Role.GUN ? Role.BLADE : Role.GUN, 130) == first, "wrong role");
        check(first.victory(FIRST, role, 100) == first, "impossible timing");
        var changed = save(root, first, first.sample(SECOND, role, 120, true), 120);
        check(!changed.round().equals(first.round()) && changed.started() == 120, "fresh summon required");
        check(!first.replace(root, OWNER, 180, first.victory(FIRST, role, 180)), "old duel");
        var won = save(root, changed, changed.victory(SECOND, role, 200), 200);
        check(won.stage() == 2 && won.victory(SECOND, role, 230) == won, "no repeat victory");
        check(won.sample(FIRST, role, 240, true) == won, "won trip preserved");
        check(won.finish(first.round(), 220, 300) == won, "other invitation");
        check(won.finish(won.round(), 199, 300) == won, "meal started before victory");
        check(won.finish(won.round(), 300, 300) == won, "instant meal");
        check(HomecomingLedger.read(root, OWNER, 190) == null, "world clock rollback");
        if (role == Role.BLADE) protectedData(root);
        var done = save(root, won, won.finish(won.round(), 220, 320), 320);
        check(done.stage() == 0 && done.completions() == 1 && done.last() == 200 && done.best() == 200,
                "first completion");
        check(done.finish(won.round(), 220, 321) == done && page(root).size() == 5, "one meal, one completion");
        var again = save(root, done, done.sample(SECOND, role, 500, false), 500);
        check(!again.round().equals(won.round()), "same original new run");
        var faster = save(root, again, again.victory(SECOND, role, 540), 540);
        var repeat = save(root, faster, faster.finish(faster.round(), 550, 600), 600);
        check(repeat.completions() == 2 && repeat.best() == 100 && repeat.last() == 100, "improved time");
        var third = save(root, repeat, repeat.sample(FIRST, role, 700, false), 700);
        var slower = save(root, third, third.victory(FIRST, role, 810), 810);
        var finalTrip = save(root, slower, slower.finish(slower.round(), 820, 920), 920);
        check(finalTrip.completions() == 3 && finalTrip.best() == 100 && finalTrip.last() == 220, "best retained");
        check(root.getInt("unrelated") == 3 && "keep".equals(root.getCompound(Player.PERSISTED_NBT_TAG)
                .getString("other:unrelated")), "neighbors retained");
    }

    public static void main(String[] args) {
        for (var role : Role.values()) play(role);
        check(Homecoming.seconds(0).equals("0.00") && Homecoming.seconds(21).equals("1.05")
                && Homecoming.seconds(1239).equals("61.95"), "time display");
        System.out.println("HOMECOMING OK roles=" + Role.values().length + " checks=" + checks
                + " malformedRowsRejected=" + rejected);
    }
}
