"""Audit one isolated last-chance blade run without requiring a later successful trial."""

import re
from uuid import UUID
from verify import check, read_table


FRAMES = ["edge-01-open", "edge-02-sampled", "edge-03-ready", "edge-04-closed", "edge-05-quiet"]


def timeline(events, early, press, mask):
    clock = events("CAL_CLOCK")
    last = "none" if early else "1"
    check(len(clock) == 5 and re.fullmatch(r"input=\d+", clock[0])
          and clock[1] in ("first=0 remaining=6000", "first=1 remaining=5999")
          and clock[2:] == [f"age=5999 remaining={last}", "age=6000 remaining=none", "age=6001 remaining=none"],
          "Wrong edge timer observations")
    sprint, = events("CAL_EDGE_SPRINT")
    match = re.fullmatch(r"age=(\d+) ticks=(\d+) kills=1 points=1", sprint)
    check(match and 0 < int(match[1]) < 5979 and int(match[1]) + int(match[2]) == 6001, "Missing sprint or first kill")
    check(events("CAL_EDGE_INPUT") == [f"age={press} action=PRESS_SHIFT_KEY", "age=6001 action=RELEASE_SHIFT_KEY"],
          "Wrong controlled crouch commands")
    expected = []
    for age in range(5979, 6002):
        closed = age >= (5999 if early else 6000)
        held = str(press <= age <= 6000).lower()
        left = "none" if closed else 6000 - age
        settled = "none" if closed else max(0, age - press + 1)
        expected.append(f"age={age} held={held} left={left} settled={settled} grants={mask if closed else 3}")
    check(events("CAL_EDGE_TICK") == expected, "Bad or missing edge tick, stance or personal result")
    return int(match[1])


def saved_trial(folder, owner, team, stamps, mask):
    saved = folder / "saves" / ("absmod-patrol-" + folder.name)
    sheet, = (saved / "advancements").glob("*.json")
    scores, = (saved / "ftbquests").glob("*.snbt")
    flags, data = read_table(sheet), read_table(scores)
    check(sheet.stem == owner and scores.stem == team and UUID(data["uuid"]) == UUID(team), "Wrong saved player or team")
    for i, stamp in enumerate(stamps):
        expected = bool(mask & (1 << i))
        row = flags.get("absmod:progression/field_temper/" + stamp, {})
        check(row.get("done", False) is expected and ("complete" in row.get("criteria", {})) is expected,
              f"Saved personal result for {stamp} should be {expected}")
        task, quest = f"56D0715C220000{0x8D+i:02X}", f"56D0715C110000{0x8D+i:02X}"
        check(data.get("task_progress", {}).get(task, 0) == int(expected), "Wrong saved task count " + task)
        for code in (task, quest):
            check((data.get("completed", {}).get(code, 0) > 0) == expected, "Wrong saved FTB result " + code)


def inspect_edge(folder, log, rows, stamps, mode):
    lines = log.splitlines()

    def events(name):
        return [line[len(name) + 1:] for line in lines if line.startswith(name + " ")]

    early = mode == "early"
    press, mask = (5980, 15) if early else (5981, 3)
    check(mode in ("early", "late") and "PATROL_FAIL" not in log and events("CALIBRATION_PASS") == ["hits=1"],
          "Missing isolated edge run")
    setup, = events("CAL_EDGE_SETUP")
    ids = re.fullmatch(r"owner=([0-9a-f-]{36}) team=([0-9a-f-]{36}) press=(\d+) input=server-command", setup)
    check(ids and int(ids[3]) == press, "Mismatched edge selection")
    states = [("before", "null", 0), ("open", "SEARCH", 0), ("sample", "DEFEAT", 1),
              ("kill", "RETURN", 3), ("ready", "RETURN", 3), ("closed", "null", mask), ("quiet", "null", mask)]
    check(rows == [(name, phase, str(bits), str(bits)) for name, phase, bits in states], "Wrong edge stage or quest")
    ore, = events("CAL_MINE")
    hit, = events("PATROL_HIT")
    check(re.fullmatch(r"deepslate_dawn_opal_ore natural=true ticks=[1-9]\d*", ore)
          and events("PATROL_INPUT") == ["validBLADE source=attack draw=0"], "Missing edge ore or blade attack")
    combat = re.fullmatch(r"validBLADE role=BLADE victim=12,0,0 range2=144 shooter2=148 lamp=unused ai=true"
                          r" deaths=1 damage=([0-9.]+) parts=1 shots=0 mastery=0->1", hit)
    check(combat and float(combat[1]) > 0, "Expected one credited direct kill")
    sprint = timeline(events, early, press, mask)
    seen = {"personal": {}, "task": {}, "quest": {}}
    for grant in events("CAL_EDGE_GRANT"):
        kind, stamp, age = grant.split()
        check(kind in seen and stamp not in seen[kind] and re.fullmatch(r"age=\d+", age), "Unexpected grant " + grant)
        seen[kind][stamp] = int(age[4:])
    for kind, grants in seen.items():
        check(set(grants) == set(stamps[:4 if early else 2]), "Incorrect " + kind + " awards")
        check(0 < grants["sample"] < grants["defeat"] <= sprint, "Credit outside mining and combat")
    if early:
        check(seen["personal"]["complete"] == seen["personal"]["overworld"] == 5999,
              "The blade and overworld marks must both be earned at tick 5999")
    # FTB advancement tasks poll every five player ticks. They cannot precede the personal award.
    for stamp, tick in seen["personal"].items():
        check(tick <= seen["task"][stamp] <= seen["quest"][stamp] <= tick + 5, "Wrong FTB poll " + stamp)
    notices = [entry.partition(" text=") for entry in events("CAL_EDGE_NOTICE")]
    expected = ["start.opal", "sample", "defeat", "complete" if early else "expired"]
    check([name for name, _, _ in notices] == expected and all(
        text and not re.search(r"\.absmod\.|\ufffd|%(\d+\$)?s", text) for _, _, text in notices),
        "Missing, repeated or untranslated edge notice")
    check(events("CAL_EDGE_END") == [
        f"personal={mask} tasks={mask} quests={mask} kills=1 points=1 held=false active=false"
    ], "The trial survived closure or changed mastery")
    check(events("PATROL_FRAME") == FRAMES, "Missing or reordered edge screenshots")
    saved_trial(folder, ids[1], ids[2], stamps, mask)
