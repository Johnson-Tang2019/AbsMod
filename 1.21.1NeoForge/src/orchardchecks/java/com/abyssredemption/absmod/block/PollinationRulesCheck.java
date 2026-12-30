package com.abyssredemption.absmod.block;

import com.abyssredemption.absmod.block.PollinationRules.Step;
import net.minecraft.core.BlockPos;

/** Exercise the same slot, timing, position and replacement rules as the server, without launching a world. */
public final class PollinationRulesCheck {
    private record Token(int id) {}
    private static final Token OWNER = new Token(3), BRUSH = new Token(5);
    private static final BlockPos ROOT = new BlockPos(-1, 70, -17);

    private static void check(boolean ok, String description) {
        if (!ok) throw new AssertionError(description);
    }

    private static int choices() {
        int cases = 0;
        for (BlockPos origin : new BlockPos[] {ROOT, new BlockPos(0, -40, 0),
                new BlockPos(-29_900_001, 55, 29_900_017)}) {
            for (int age = 0; age <= 3; age++) for (boolean done : new boolean[] {false, true}) {
                Step fresh = age == 3 ? Step.RIPE : done ? Step.ALREADY : age == 0 ? Step.COLLECT : Step.NEED_BUD;
                check(PollinationRules.choose(null, origin, age, done) == fresh, "wrong entry point");
                for (int x = -9; x <= 9; x++) for (int y = -9; y <= 9; y++) for (int z = -9; z <= 9; z++) {
                    int squared = x * x + y * y + z * z;
                    Step expected = squared == 0 ? Step.CANCEL : age == 3 ? Step.RIPE : done ? Step.ALREADY
                            : squared <= 64 ? Step.POLLINATE : Step.TOO_FAR;
                    Step actual = PollinationRules.choose(origin, origin.offset(x, y, z), age, done);
                    check(actual == expected, "age, mark, or 3D distance");
                    cases++;
                }
            }
        }
        return cases;
    }

    private static int timing() {
        int count = 0;
        for (long start : new long[] {0, Integer.MAX_VALUE - 1L, 1L << 40, Long.MAX_VALUE - 1200}) {
            for (int slot = 0; slot < 9; slot++) {
                var trace = new PollinationRules.Pollen<>(ROOT, BRUSH, slot, start);
                for (int ticks = -1; ticks <= 1201; ticks++) {
                    long now = start + ticks;
                    check(trace.active(BRUSH, slot, now) == (ticks >= 0 && ticks <= 1200), "invalid time");
                    check(!trace.active(BRUSH, (slot + 1) % 9, now), "moved original brush");
                    check(!trace.active(new Token(5), slot, now), "substituted an identical brush");
                    check(!trace.active(null, slot, now), "missing brush");
                    count++;
                }
            }
        }
        return count;
    }

    private static void ownership() {
        var sameName = new Token(3);
        var third = new Token(4);
        var original = ROOT.mutable();
        var other = ROOT.offset(1, 0, 1);
        var tickets = new PollinationRules<Token, Token>();
        tickets.collect(OWNER, BRUSH, 1, 10, original);
        original.setY(78);
        check(ROOT.equals(tickets.get(OWNER).source()), "source followed mutable position");
        check(tickets.get(sameName) == null, "session shared by player value");
        tickets.collect(sameName, BRUSH, 1, 10, other);
        tickets.collect(third, BRUSH, 4, 20, ROOT);
        check(PollinationRules.choose(tickets.get(OWNER).source(), other, 2, false) == Step.POLLINATE,
                "valid target");
        check(tickets.get(OWNER).active(BRUSH, 1, 1210), "a preview spent the load");
        tickets.removeBranch(ROOT);
        check(tickets.get(OWNER) == null && tickets.get(third) == null && tickets.get(sameName) != null,
                "destroyed or re-hung source");
        tickets.collect(OWNER, BRUSH, 1, 15, ROOT);
        tickets.collect(third, BRUSH, 3, 32, ROOT.offset(-4, -6, -2));
        tickets.unload(-1, -2);
        check(tickets.get(OWNER) == null && tickets.get(third) == null && tickets.get(sameName) != null,
                "unloaded negative chunk or unaffected neighbor");
        tickets.collect(OWNER, BRUSH, 1, 20, ROOT);
        tickets.clear(sameName);
        check(tickets.get(OWNER) != null && tickets.get(sameName) == null, "logout or dimension change");
        tickets.clear();
        check(tickets.get(OWNER) == null, "server stop");
    }

    private static int transitions() {
        int cases = 0;
        for (int oldAge = 0; oldAge <= 3; oldAge++) for (int age = 0; age <= 3; age++) {
            for (boolean old : new boolean[] {false, true}) for (boolean next : new boolean[] {false, true}) {
                boolean preserves = old == next && age >= oldAge;
                check(PollinationRules.replaces(oldAge, old, age, next) != preserves, "changed source lifetime");
                cases++;
            }
        }
        return cases;
    }

    public static void main(String[] args) {
        ownership();
        System.out.println("POLLINATION_RULES_OK choices=" + choices() + " times=" + timing()
                + " transitions=" + transitions() + " slots=9 owners=3");
    }
}
