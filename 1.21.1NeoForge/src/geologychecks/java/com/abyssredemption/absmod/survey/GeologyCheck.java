package com.abyssredemption.absmod.survey;

import com.abyssredemption.absmod.survey.GeologyNotes.Family;
import com.abyssredemption.absmod.survey.GeologyNotes.Method;
import com.abyssredemption.absmod.survey.GeologyNotes.Ore;
import com.abyssredemption.absmod.survey.GeologyNotes.Signal;
import java.util.Map;

import static com.abyssredemption.absmod.survey.GeologyNotes.*;

/** Java 21 checks of the production strata, method, elevation and short echo rules. */
public final class GeologyCheck {
    private static final String MEADOW = "minecraft:meadow";
    private static final String CAVE = "minecraft:lush_caves";

    private static void check(boolean ok, String label) {
        if (!ok) throw new AssertionError(label);
    }

    private static void progress() {
        check(EMPTY.found() == 0 && EMPTY.marks() == 0 && EMPTY.depthGoal() == null, "blank notebook");
        var first = EMPTY.mine(Ore.STONE, 8, MEADOW, Method.FORTUNE, true);
        check(first.marks() == (FIRST | ECHO) && first.depthGoal().y() == -16, "opposite sample");
        var shallow = first.mine(Ore.DEEP, -15, CAVE, Method.PLAIN, false);
        check(shallow.span() == 23 && shallow.marks() == (FIRST | ECHO | LAYERS), "23 gap");
        var deep = shallow.mine(Ore.DEEP, -16, CAVE, Method.SILK, false);
        check(deep.span() == 24 && deep.marks() == 31 && deep.depthGoal() == null, "24 and two picks");
        var two = deep.mine(Ore.SILVER, 48, "minecraft:nether_wastes", Method.PLAIN, false);
        var all = two.mine(Ore.TIDE, 29, "minecraft:end_midlands", Method.PLAIN, false);
        check(two.worlds() == 2 && all.worlds() == 3 && all.found() == 4 && all.marks() == 63, "three worlds");
        check(all.entry(Ore.DEEP).last() == -16 && all.entry(Ore.DEEP).count() == 2, "last elevation");
        var other = first.mine(Ore.SILVER, 48, "minecraft:nether_wastes", Method.SILK, false);
        check(other.marks() == (FIRST | ECHO), "methods never combined across realms");
        check(Method.of(1, 3) == Method.SILK && Method.of(0, 1) == Method.FORTUNE
                && Method.of(0, 0) == Method.PLAIN, "effective method order");
        for (var a : Ore.values()) for (var b : Ore.values()) {
            for (var left : Method.values()) for (var right : Method.values()) {
                var notes = EMPTY.mine(a, 2, MEADOW, left, false).mine(b, 4, CAVE, right, false);
                boolean both = a.family() == b.family() && left != right && left != Method.PLAIN && right != Method.PLAIN;
                check(((notes.marks() & METHODS) != 0) == both, "method pairs");
                check(notes.found() == (a == b ? 1 : 2), "variant pairs");
                check(notes.worlds() == (a.family() == b.family() ? 1 : 2), "world pairs");
                check(notes.entry(b).biome().equals(CAVE), "biome follows actual last block");
            }
        }
    }

    private static int heights() {
        int cases = 0;
        // Natural veins can extend a few blocks below the placement band.
        for (int low = -51; low <= 64; low++) for (int high = low; high <= 64; high++) {
            var n = EMPTY.mine(Ore.STONE, high, MEADOW, Method.PLAIN, false)
                    .mine(Ore.DEEP, low, CAVE, Method.PLAIN, false);
            var goal = n.depthGoal();
            check(n.span() == high - low, "span order");
            check((goal == null) == (high - low >= SPAN), "hint only while incomplete");
            if (goal != null) {
                check(goal.y() >= -48 && goal.y() <= 64, "recommend plausible Y");
                check(goal.higher() ? goal.y() - low >= SPAN : high - goal.y() >= SPAN, "reachable goal");
                check((n.mine(Ore.STONE, goal.y(), MEADOW, Method.PLAIN, false).marks() & DEPTH) != 0, "goal succeeds");
            }
            cases++;
        }
        return cases;
    }

    private static int echoes() {
        var signal = new Signal(Family.OPAL, 100, -3, 6, -20);
        int cases = 0;
        for (int dx = -6; dx <= 6; dx++) for (int dy = -6; dy <= 6; dy++) for (int dz = -6; dz <= 6; dz++) {
            boolean expected = dx * dx + dy * dy + dz * dz <= 25;
            for (var world : Family.values()) {
                for (long now : new long[]{99, 100, 1300, 1301}) {
                    check(signal.matches(world, now, -3 + dx, 6 + dy, -20 + dz)
                            == (expected && now >= 100 && now <= 1300 && world == Family.OPAL), "echo boundary");
                    cases++;
                }
            }
        }
        check(!signal.matches(Family.OPAL, 102, Integer.MAX_VALUE, 6, Integer.MIN_VALUE), "integer overflow");
        return cases;
    }

    private static void invalid() {
        int max = Integer.MAX_VALUE;
        var row = new Entry(max, 21, 21, 21, MEADOW, max, 0, 0, max);
        var notes = new GeologyNotes(Map.of(Ore.STONE, row));
        check(notes.mine(Ore.STONE, 8, MEADOW, Method.SILK, true) == notes, "saturated counter");
        check(notes.mine(Ore.SILVER, 8, MEADOW, Method.SILK, true).entry(Ore.STONE).equals(row), "independent row");
        for (String id : new String[]{"", "bare", ":value", "ab:", "ABC:name", "a:x y", "a:" + "x".repeat(255)}) {
            check(EMPTY.mine(Ore.TIDE, 8, id, Method.PLAIN, false) == EMPTY, "bad biome");
        }
        check(EMPTY.mine(Ore.TIDE, 2048, CAVE, Method.PLAIN, false) == EMPTY, "invalid elevation");
        check(EMPTY.mine(Ore.TIDE, 1, CAVE, null, false) == EMPTY, "missing method");
        try {
            notes.entries().clear();
            throw new AssertionError("mutable book");
        } catch (UnsupportedOperationException expected) {
            // The read-only projection cannot mutate server records.
        }
    }

    public static void main(String[] args) {
        progress();
        invalid();
        System.out.println("GEOLOGY_RULES OK " + heights() + " heights / " + echoes()
                + " signals / 144 method pairs / invalid rows / saturation");
    }
}
