package com.abyssredemption.absmod.landmark;

import com.abyssredemption.absmod.landmark.TreasureRules.Book;
import com.abyssredemption.absmod.landmark.TreasureRules.Phase;
import java.util.HashMap;
import java.util.Map;

import static com.abyssredemption.absmod.landmark.TreasureRules.*;

/** Production state machine and schema checks. No game, FTB, mock inventory or fabricated boss is used. */
public final class TreasureCheck {
    private static int orders;
    private static int choices;

    private static void check(boolean condition, String reason) {
        if (!condition) throw new AssertionError(reason);
    }

    private static Map<String, Integer> row(Book b) {
        return new HashMap<>(Map.of("version", 1, "selected", b.selected(), "riddles", b.riddles(),
                "traces", b.traces(), "attuned", b.attuned(), "cleared", b.cleared(), "revision", b.revision()));
    }

    private static Book advance(Book book) {
        int page = book.selected();
        Phase phase = book.phase(page);
        Book next = book.advance(page, phase, book);
        check(next.valid() && next.equals(restore(row(next))), "round trip");
        check(next.revision() == book.revision() + 1, "one revision");
        check(next.advance(page, phase, book).equals(next), "duplicate menu packet");
        return next;
    }

    private static Book toHunt(Book b, int index) {
        b = b.select(index);
        check(b.valid() && b.selected() == index, "select");
        for (Phase expected : new Phase[]{Phase.RIDDLE, Phase.TRACE, Phase.ATTUNE}) {
            check(b.phase(index) == expected, "ordered steps");
            check(!sameDuel(b, b, true, true), "early boss cannot count");
            check(b.advance(index, Phase.HUNT, b).equals(b), "cannot skip to win");
            b = advance(b);
        }
        return b;
    }

    private static Book defeat(Book started, Book now, boolean solo, boolean samePlayer) {
        if (!sameDuel(started, now, solo, samePlayer)) return now;
        return now.advance(started.selected(), Phase.HUNT, started);
    }

    private static void damaged(Book first) {
        for (var key : FIELDS) {
            var bad = row(first);
            bad.remove(key);
            check(restore(bad) == null, "missing " + key);
            bad.put(key, null);
            check(restore(bad) == null, "mistyped " + key);
            bad.put(key, Integer.MIN_VALUE);
            check(restore(bad) == null, "negative " + key);
        }
        var future = row(first);
        future.put("unknown", 8);
        check(restore(future) == null && future.get("unknown") == 8, "unknown tags preserved");
        var bad = row(first);
        bad.put("version", 2);
        check(restore(bad) == null, "future version");
        check(restore(Map.of()) == null, "empty malformed compound");
        check(!new Book(0, 64, 0, 0, 0, 10).valid(), "extra bit");
        check(!new Book(6, 1, 0, 0, 0, 2).valid(), "invalid selection");
        check(!new Book(-1, 0, 1, 0, 0, 2).valid(), "no silent reset");
        check(!new Book(0, 2, 1, 0, 0, 8).valid(), "trace without riddle");
        check(!new Book(0, 1, 1, 2, 0, 8).valid(), "ore without trace");
        check(!new Book(0, 1, 1, 1, 2, 8).valid(), "win without seal");
        check(!new Book(0, 1, 1, 1, 1, 4).valid(), "impossible revision");
        Book full = new Book(0, 1, 1, 1, 0, Integer.MAX_VALUE);
        check(full.valid() && full.select(1).equals(full) && full.advance(0, Phase.HUNT, full).equals(full),
                "revision overflow");
    }

    private static void fights() {
        Book first = toHunt(EMPTY, 0);
        damaged(first);
        check(EMPTY.select(-1).equals(EMPTY) && EMPTY.select(6).equals(EMPTY), "out of range");
        check(!sameDuel(first, null, true, true) && !sameDuel(null, first, true, true), "missing data");
        check(!sameDuel(EMPTY, first, true, true), "fight started before the seal");
        check(defeat(first, first, false, true).equals(first), "helper or failed solo");
        check(defeat(first, first, true, false).equals(first), "other player or rejoined session");
        Book other = toHunt(first, 1);
        check(other.attuned() == 3 && other.traces() == 3, "clues retained");
        check(defeat(first, other, true, true).equals(other), "other page, same hare");
        Book back = other.select(0);
        check(defeat(first, back, true, true).equals(back), "return to old page");
        check(defeat(other, back, true, true).equals(back), "stale boss callback");
        Book revived = restore(row(back));
        check(revived.equals(back) && revived.phase(0) == Phase.HUNT, "reopen and retry");
        check(defeat(back, revived, false, true).equals(back), "cancelled death");
        Book won = defeat(revived, revived, true, true);
        check(won.count() == 1 && won.phase(1) == Phase.HUNT, "only the active leaf");
        check(defeat(revived, won, true, true).equals(won) && defeat(won, won, true, true).equals(won),
                "same or later death cannot repeat a finished page");
        Book second = won.select(1);
        check(second.select(0).equals(second), "rereading must not change active leaf");
        check(defeat(second, second, true, true).count() == 2, "separate second fight");
        for (int stage = 0; stage < 4; stage++) {
            Book before = EMPTY.select(5);
            for (int i = 0; i < stage; i++) before = advance(before);
            Book switched = before.select(1).select(5);
            check(switched.phase(5) == before.phase(5), "resume incomplete clue");
            check(switched.advance(5, before.phase(5), before).equals(switched), "old click after switching back");
            check(switched.advance(1, before.phase(5), switched).equals(switched), "inactive leaf");
        }
    }

    private static void routes(Book current) {
        if (current.count() == 3 && current.mainEnding()) choices++;
        if (current.count() == LEAVES) {
            check(current.mainEnding() && current.epilogue(), "six-page ending");
            orders++;
            return;
        }
        for (int i = 0; i < LEAVES; i++) {
            if (current.phase(i) == Phase.DONE) continue;
            Book challenge = toHunt(current, i);
            Book next = advance(challenge);
            int mask = next.cleared();
            boolean solved = (mask & 3) != 0 && (mask & 12) != 0 && (mask & 48) != 0;
            check(next.mainEnding() == solved && next.epilogue() == (mask == ALL), "one per book");
            check((next.cleared() ^ current.cleared()) == 1 << i, "no side effects on other pages");
            routes(next);
        }
    }

    public static void main(String[] args) {
        check(turn(2, 1) == 0 && turn(0, -1) == 2, "circular seals");
        check(turn(0, 1) == turn(2, -1) && turn(1, -1) == turn(2, 1)
                && turn(1, 1) == turn(0, -1), "both directions");
        fights();
        routes(EMPTY);
        check(orders == 720 && choices == 48, "all completion orders and main-ending prefixes");
        System.out.println("TREASURE_RULES OK 720 orders / 48 main prefixes / stale fights / replays / malformed rows");
    }
}
