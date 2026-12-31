"""Check the natural unload gap, the frozen region and both crops after return."""
from concurrent.futures import ThreadPoolExecutor, wait
import shutil

import run
from verify import check, records


def launch(base, world, client, props):
    # The player has moved to region (1, 0). Copy the evicted region only after a
    # deadline passes with no resident chunk. The verifier also checks the save event.
    source = base / "saves" / world / "region/r.0.0.mca"
    target, log = base / "unloaded.mca", base / "qa.log"
    with ThreadPoolExecutor(max_workers=1) as pool:
        process = pool.submit(run.launch_client, base, *client, props, 440)
        while not wait([process], timeout=1).done:
            if target.exists() or not log.is_file():
                continue
            data = log.read_bytes()
            if b"TRAY_ABSENT tick=" in data and b"TRAY_TRAVEL event=return" not in data:
                shutil.copyfile(source, target)
        return process.result()


def frozen(path, lines):
    from spring_tray_check import TRAY, first_chunk, region
    chunk = first_chunk(path)
    stamp = chunk["LastUpdate"]
    trays = region(path, True)
    rows = records(lines, "TRAY_DISK")
    check(len(rows) == 2 and set(trays) == {"7", "9"}, "Incomplete unload snapshot")
    for x, row in zip((7, 9), rows):
        tray = trays[str(x)]
        check(tray["age"] == "1" and tray["notes"] == "0" and tray["tinted"] == "false",
              "Crop changed before leaving")
        queue = [t for t in chunk["block_ticks"] if t["i"] == TRAY and (t["x"], t["y"], t["z"]) == (x, 100, 8)]
        check(len(queue) == 1 and row == dict(x=str(x), count="1", stamp=str(stamp), delay=str(queue[0]["t"]),
                                            deadline=str(tray["deadline"])), "Different offloaded chunk or schedule")


def observe(lines, trays, a, b, late):
    check([r["age"] for r in a[:4]] == list("0101") and [r["age"] for r in b[:2]] == list("01")
          and all(r["hot"] == "true" for r in [*a, *b]), "Wrong initial crops")
    for seed in (a[1], a[3], b[1]):
        check(899 <= int(seed["due"]) - int(seed["tick"]) <= 900, "Wrong new seed interval")
    old, fresh, roof = (int(r["due"]) for r in (a[1], a[3], b[1]))
    leave, back = records(lines, "TRAY_TRAVEL")
    gone, loaded = records(lines, "TRAY_CHUNK")
    check((leave["event"], back["event"], leave["x"], back["x"]) == ("leave", "return", "648", "648")
          and [r["event"] for r in (gone, loaded)] == ["unload", "load"]
          and all(r["a"] == r["b"] == "1" and r["covered"] == "true" for r in (gone, loaded)),
          "No actual server unload and reload of two seeds")
    start, end, count = (int(back[k]) for k in ("first", "last", "samples"))
    off, on = int(gone["tick"]), int(loaded["tick"])
    check(int(a[1]["tick"]) < int(a[2]["tick"]) < int(a[3]["tick"]) < int(leave["tick"]) <= off
          <= start < old < roof < fresh < old + 900 < fresh + 900 < end <= int(back["tick"]) <= on
          and count == end - start + 1 and int(back["tick"]) - end <= 1, "Interrupted or incomplete absence")
    check(records(lines, "TRAY_ABSENT") == [dict(tick=str(t), loaded="false", ticking="false")
          for t in (old, roof, fresh, fresh + 900)], "A crop was active at its deadline")
    check(records(lines, "TRAY_DISK") == [
        dict(x="7", stamp=str(off), count="1", deadline=str(fresh), delay=str(old-off)),
        dict(x="9", stamp=str(off), count="1", deadline=str(roof), delay=str(roof-off))
    ], "Did not freeze the old queue with the replacement deadline")
    check(records(lines, "TRAY_RETURN") == [dict(tray="1", shard="1", flower="0", crystal="0")],
          "Wrong returns during early removal")
    for after, pattern in ((a[4:], "230"), (b[2:], "12")):
        if after and after[0]["due"] == "-1":
            check(after[0]["age"] == "1" and int(after[0]["tick"]) >= on, "Invalid expired timer")
            after = after[1:]
        check([r["age"] for r in after] == list(pattern), "Missed restart or multiple offline advances")
    bud, retry = int(a[-3]["tick"]), int(b[-2]["tick"])
    mature, restored = bud + 900, retry + 900
    check(mature == int(a[-3]["due"]) == int(a[-2]["tick"]) == trays["7"]["deadline"] < int(a[-1]["tick"])
          and restored == int(b[-2]["due"]) == int(b[-1]["tick"])
          and restored + 900 == int(b[-1]["due"]) == trays["9"]["deadline"], "Invalid post-return interval")
    agenda = records(lines, "TRAY_PLAN")
    check([(r["point"], r["x"], int(r["due"]), int(r["deadline"]), r["covered"]) for r in agenda] == [
        ("initial", "7", old, old, "false"), ("cover", "9", roof, roof, "true"),
        ("replaced", "7", old, fresh, "false"), ("returned", "7", mature, mature, "false"),
        ("covered", "9", restored, restored, "true"), ("open", "9", restored, restored, "false"),
        ("restored", "9", restored + 900, restored + 900, "false")
    ], "Incorrect plan before or after the trip")
    plan_ticks = [int(r["tick"]) for r in agenda]
    check(plan_ticks == sorted(plan_ticks) and plan_ticks[2] < off < on <= bud <= retry <= plan_ticks[3]
          <= plan_ticks[4] < plan_ticks[5] < mature <= restored <= plan_ticks[6], "Changed cover at the wrong time")
    rejoin = records(lines, "TRAY_REJOIN")
    active = [r for r in rejoin if r["ticking"] == "true"]
    check(active and int(active[-1]["tick"]) == retry, "Missing first tick or completed retry")
    first = int(active[0]["tick"])
    if late:
        # Only an identified, archived RC5 failure may retain the original relative delays.
        check(bud == first - 1 + old - off and retry == first - 1 + roof - off and bud > first + 1,
              "Wrong vanilla unpack times for the archived late schedules")
    else:
        check(first <= bud == retry <= first + 1, "Overdue crop still waiting after one active tick")
    for row in rejoin:
        tick = int(row["tick"])
        check(on <= tick and row["b"] == "1" and row["a"] == ("1" if tick < bud else "2")
              and (row["ticking"] == "true") == (tick >= first),
              "Unexpected chunk state after loading")
        if tick >= first:
            check(int(row["planA"]) == (bud if tick < bud else mature)
                  and int(row["planB"]) == (retry if tick < retry else restored), "Wrong schedule on active tick")
