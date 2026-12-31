"""Cross-check exact ticks and item deltas, including the session boundary and individual brush taps."""
from verify import check, records


def replaced(lines, trays, a, b):
    check([r["age"] for r in a] == list("0101230") and [r["age"] for r in b] == list("0112")
          and all(r["hot"] == "true" for r in [*a, *b]), "Unexpected replant clock or heat")
    old, later, roof = (int(r["due"]) for r in (a[1], a[3], b[1]))
    for seed in (a[1], a[3], b[1]):
        check(899 <= int(seed["due"]) - int(seed["tick"]) <= 900, "Incorrect initial interval")
    check(int(a[1]["tick"]) < int(a[2]["tick"]) < int(a[3]["tick"]) < old < roof < later < old + 900,
          "Original and replacement seeds did not overlap")
    check(later == int(a[4]["tick"]) and later + 900 == int(a[4]["due"]) == int(a[5]["tick"])
          == trays["7"]["deadline"] < int(a[6]["tick"]), "Early or late replacement maturity")
    check(roof == int(b[2]["tick"]) and roof + 900 == int(b[2]["due"]) == int(b[3]["tick"])
          and roof + 1800 == int(b[3]["due"]) == trays["9"]["deadline"], "Incorrect covered retry")
    plan = records(lines, "TRAY_PLAN")
    observed = [(p["point"], int(p["x"]), int(p["due"]), int(p["deadline"]), p["covered"]) for p in plan]
    check(observed == [
        ("initial", 7, old, old, "false"), ("cover", 9, roof, roof, "true"),
        ("replaced", 7, old, later, "false"), ("old-due", 7, later, later, "false"),
        ("missed", 9, roof+900, roof+900, "true"), ("open", 9, roof+900, roof+900, "false"),
        ("new-bud", 7, later+900, later+900, "false"), ("restored", 9, roof+1800, roof+1800, "false")
    ], "Wrong pending tick, deadline or obstruction")
    clock = [int(p["tick"]) for p in plan]
    check(clock == sorted(clock) and clock[2] < old <= clock[3] < roof <= clock[4] == clock[5] < later,
          "Missing old trigger or wrong obstruction window")
    check(records(lines, "TRAY_RETURN") == [dict(tray="1", shard="1", flower="0", crystal="0")],
          "Unexpected early drops")


def growth(mode, lines, trays, prior, late=False):
    clock = records(lines, "TRAY_CLOCK")
    a, b = [[r for r in clock if r["x"] == x] for x in ("7", "9")]
    if mode == "edges":
        check(not clock and len(records(lines, "TRAY_FIXTURE")) == 4, "Wrong fixture count")
        return
    check(not records(lines, "TRAY_FIXTURE"), "Artificial maturation in a timed run")
    if mode == "unload":
        from spring_tray_unload import observe
        observe(lines, trays, a, b, late)
        return
    if mode == "replant":
        replaced(lines, trays, a, b)
        return
    if mode == "grow":
        check([r["age"] for r in a] == ["0", "1", "2", "3"]
              and [r["age"] for r in b] == ["0", "1", "1", "2"], "Unexpected growth order")
        check([r["hot"] for r in a] == ["true"] * 4
              and [r["hot"] for r in b] == ["true", "true", "false", "true"], "Wrong cold sampling")
        for tray in (a, b):
            seed, stage, final = tray[1:]
            check(899 <= int(seed["due"]) - int(seed["tick"]) <= 900
                  and seed["due"] == stage["tick"] and int(stage["due"]) == int(stage["tick"])+900
                  and stage["due"] == final["tick"], "Wrong 900-tick boundary")
            check(int(seed["at"]) < int(stage["at"]) < int(final["at"]), "Nonmonotonic clock")
        check(int(b[-1]["due"]) == int(b[-1]["tick"]) + 900 == trays["9"]["deadline"],
              "Wrong persisted deadline")
        check(int(a[-1]["tick"]) == trays["7"]["deadline"], "Stale first tray deadline")
    else:
        deadline, scheduled = prior["trays"]["9"]["deadline"], prior["scheduled"]
        tickets = records(lines, "TRAY_TICKET")
        if tickets or prior.get("ticket_required"):
            check(tickets == [dict(x="9", count="1", due=str(scheduled), deadline=str(deadline))],
                  "Wrong restored tick or duplicate tick")
        expected = ["2", "2", "3", "0"] if scheduled > deadline else ["2", "3", "0"]
        check([r["age"] for r in a] == ["3", "0"] and [r["age"] for r in b] == expected,
              "Missing restart or harvest")
        check([r["hot"] for r in a] == ["true", "false"] and all(r["hot"] == "true" for r in b),
              "Wrong water temperature at harvest")
        check(int(b[0]["due"]) == int(b[1]["tick"]) == deadline and b[1]["due"] == "-1"
              and prior["ticks"] < int(b[0]["tick"]) < deadline <= scheduled
              and int(b[-2]["tick"]) == scheduled < int(b[-1]["tick"]), "Unexpected deadline or scheduled maturity")


def gestures(lines):
    facing = {}
    uses = 0
    hits = []
    for line in lines:
        if line.startswith("TRAY_STATE "):
            r, = records([line], "TRAY_STATE")
            facing[r["x"]] = r["facing"]
        if line.startswith("TRAY_FIXTURE "):
            r, = records([line], "TRAY_FIXTURE")
            facing[r["x"]] = r["facing"]
        if line.startswith("TRAY_USE "):
            r, = records([line], "TRAY_USE")
            uses += 1
            x, z = float(r["dx"]), float(r["dz"])
            if r["target"] in ("correct", "wrong"):
                if abs(x) > abs(z):
                    side = "east" if x > 0 else "west"
                else:
                    side = "south" if z > 0 else "north"
                check(.35 < max(abs(x), abs(z)) < .4 and min(abs(x), abs(z)) < .025 and r["edge"] == side
                      and (side == facing[r["x"]]) == (r["target"] == "correct"), "Wrong target or actual hit")
                if r["target"] == "correct":
                    hits.append((r["x"], side))
            elif r["target"] == "center":
                check(max(abs(x), abs(z)) < .025, "Expected a tap in the middle")
    notes = [r for r in records(lines, "TRAY_STATE") if "-note-" in r["name"]]
    check(len(hits) == len(notes) and all(row["x"] == x and row["facing"] != side
          and int(row["notes"]) == int(row["name"][-1]) for row, (x,side) in zip(notes,hits)),
          "Illuminated edge did not move")
    return uses


# Checkpoints: tray x, age, tint, notes, credits, selected slot, brush damage, shards, blooms, crystals.
PATHS = {
    "unload": """
original-a 7 1 0 0 1 2 0 11 8 0
covered-b 9 1 0 0 1 2 0 10 8 0
replace-a 7 0 0 0 1 0 0 10 8 0
new-a 7 1 0 0 1 2 0 9 8 0
returned-a 7 2 0 0 1 2 0 9 8 0
returned-b 9 1 0 0 1 2 0 9 8 0
ripe-a 7 3 0 0 1 0 0 9 8 0
restored-b 9 2 0 0 1 0 0 9 8 0
once-a 7 0 0 0 5 0 0 13 8 0""",
    "replant": """
original-a 7 1 0 0 1 2 0 11 8 0
covered-b 9 1 0 0 1 2 0 10 8 0
replace-a 7 0 0 0 1 0 0 10 8 0
new-a 7 1 0 0 1 2 0 9 8 0
old-due 7 1 0 0 1 2 0 9 8 0
missed-b 9 1 0 0 1 2 0 9 8 0
new-bud 7 2 0 0 1 0 0 9 8 0
restored-b 9 2 0 0 1 0 0 9 8 0
new-ripe 7 3 0 0 1 0 0 9 8 0
new-harvest 7 0 0 0 5 0 0 13 8 0""",
    "grow": """
seed-a 7 1 0 0 1 2 0 11 8 0
seed-b 9 1 0 0 1 2 0 10 8 0
cold-b 9 1 0 0 1 0 0 10 8 0
warm-a 7 1 0 0 1 0 0 10 8 0
bud-a 7 2 0 0 1 0 0 10 8 0
retry-b 9 1 0 0 1 0 0 10 8 0
ripe-a 7 3 0 0 1 0 0 10 8 0
bud-b 9 2 0 0 1 0 0 10 8 0
pink-a 7 3 1 0 9 3 0 10 7 0
wrong-a 7 3 1 0 9 4 0 10 7 0
a-note-1 7 3 1 1 9 4 1 10 7 0
center-a 7 3 1 1 9 4 1 10 7 0
a-note-2 7 3 1 2 9 4 2 10 7 0
save-b 9 2 0 0 9 4 2 10 7 0""",
    "resume": """
loaded-a 7 3 1 2 9 4 2 10 7 0
loaded-b 9 2 0 0 9 4 2 10 7 0
resume-wrong 7 3 1 2 9 4 2 10 7 0
a-note-3 7 3 1 3 11 4 3 10 7 0
full-a 7 3 1 3 11 0 3 10 7 0
harvest-a 7 0 0 0 59 0 3 10 7 2
repeat-a 7 0 0 0 59 0 3 10 7 2
ripe-b 9 3 0 0 59 0 3 10 7 2
b-note-1 9 3 0 1 59 4 4 10 7 2
b-note-2 9 3 0 2 59 4 5 10 7 2
b-note-3 9 3 0 3 59 4 6 10 7 2
hold-b 9 0 0 0 63 0 6 16 7 2""",
    "edges": """
offhand-seed 7 0 0 0 0 7 0 12 8 0
sneak-seed 7 0 0 0 0 2 0 12 8 0
named-seed 7 0 0 0 0 5 0 12 8 0
no-heat 7 0 0 0 0 2 0 12 8 0
blocked 7 0 0 0 0 2 0 12 8 0
creative 7 0 0 0 0 2 0 12 8 0
paid-a 7 1 0 0 1 2 0 11 8 0
second-seed 7 1 0 0 1 2 0 11 8 0
four 7 0 0 0 5 0 0 15 8 0
named-flower 9 3 0 0 5 6 0 14 8 0
second-tint 9 3 1 0 13 3 0 14 7 0
one 9 0 0 0 29 0 0 14 7 1
a-note-1 7 3 0 1 29 4 1 13 7 1
a-note-2 7 3 0 2 29 4 2 13 7 1
a-note-3 7 3 0 3 31 4 3 13 7 1
extra-brush 7 3 0 3 31 4 3 13 7 1
tint-last 7 3 1 3 31 3 3 13 6 1
two 7 0 0 0 63 0 3 13 6 3
b-note-1 9 3 1 1 63 4 4 12 5 3
b-note-2 9 3 1 2 63 4 5 12 5 3
b-note-3 9 3 1 3 63 4 6 12 5 3""",
}
CUES = {
    "unload": "seed seed seed space bud harvest empty",
    "replant": "seed seed seed space bud harvest",
    "grow": "seed seed heat bud tint wrong note wrong note",
    "resume": "wrong chime full harvest empty note note chime harvest",
    "edges": ("plain heat space survival seed bud harvest seed plain tint ready harvest "
              "seed note note chime chime tint harvest seed tint note note chime"),
}


def validate(mode, lines, trays, prior, comparators, *, full_hint=False, upgrade=False, late=False):
    growth(mode, lines, trays, prior, late)
    uses = gestures(lines)
    pins = records(lines, "TRAY_PIN")
    if full_hint and mode == "grow":
        check([(p["x"], p["age"], p["key"]) for p in pins]
              == [("7", "1", "wait"), ("7", "3", "tint"), ("7", "3", "cleared")]
              and all(0 < int(p["width"]) <= 167 for p in pins[:2]), "Wrong tracking hint or auto-clear")
    else:
        check(not pins, "Unexpected tracking")
    actual = records(lines, "TRAY_STATE")
    expected = [line.split() for line in PATHS[mode].strip().splitlines()]
    if upgrade:
        check(mode == "resume" and full_hint, "Unexpected upgrade conditions")
        expected[-1:] = ["tint-last-b 9 3 1 3 59 3 6 10 6 2".split(), "hold-b 9 0 0 0 59 0 6 10 6 4".split()]
    check(len(actual) == len(expected), "Incomplete state sequence")
    if comparators:
        sensors = records(lines, "TRAY_SIGNAL")
        if mode != "resume":
            check([(r["point"], r["x"], r["direct"], r["comparator"]) for r in sensors[:2]] == [
                ("place", "7", "0", "0"), ("place", "9", "0", "0")], "Wrong empty comparator")
            sensors = sensors[2:]
        if mode == "edges":
            last = sensors.pop()
            check((last["point"], last["x"], last["direct"], last["comparator"]) == ("removed", "9", "-1", "0"),
                  "Comparator did not reset after mining")
        if mode in ("replant", "unload"):
            removed = sensors.pop(2)
            check((removed["point"], removed["x"], removed["direct"], removed["comparator"])
                  == ("removed", "7", "-1", "0"), "Original comparator did not clear")
        for row, signal in zip(actual, sensors, strict=True):
            power = int(row["age"]) * 4 + int(row["notes"])
            check(signal["x"] == row["x"] and signal["point"] == row["name"] and signal["tick"] == row["tick"]
                  and signal["direct"] == signal["comparator"] == str(power), "Incorrect reader or output signal")
            check(row["emptyHand"] == str(row["slot"] == "0").lower(), "Wrong active hand")
    previous = 0
    for row, values in zip(actual, expected):
        columns = "x age tint notes credits slot wear gems flowers crystals".split()
        numbers = [int(row[k]) if k != "tint" else int(row[k] == "true") for k in columns]
        check(row["tint"] in ("true", "false") and row["name"] == values[0] and numbers == list(map(int, values[1:])),
              f"Unexpected growth, payment or progress {row}")
        check(previous <= int(row["tick"]) and row["facing"] in ("east", "west", "north", "south"), "State ordering")
        previous = int(row["tick"])
    if mode == "grow":
        check(actual[-2]["facing"] == trays["7"]["facing"], "Lost lit edge on save")
    if mode == "resume":
        check(actual[0]["facing"] == actual[2]["facing"] == prior["trays"]["7"]["facing"], "Lost lit edge")
        full, released = records(lines, "TRAY_CAPACITY")
        check(full == dict(full="true", empty="1", selected="0") and released["full"] == "false"
              and int(released["empty"]) > 1 and released["selected"] == "0", "Wrong capacity test")
        check(int(actual[1]["remaining"]) + int(actual[1]["tick"]) == prior["trays"]["9"]["deadline"],
              "Wrong resumed timer")
        press, = records(lines, "TRAY_PRESS")
        release, = records(lines, "TRAY_RELEASE")
        check(press["x"] == release["x"] == "9" and int(release["tick"]) - int(press["tick"])
              == int(release["elapsed"]) == 19, "Unexpected duration of held use")
    hints = records(lines, "TRAY_NOTICE")
    expected_hints = CUES[mode].split()
    if full_hint and mode == "edges":
        expected_hints[expected_hints.index("tint", expected_hints.index("chime"))] = "tint_full"
    if upgrade:
        expected_hints.insert(-1, "tint_full")
    if mode == "resume":
        repeats = len(hints) - len(expected_hints)
        check(repeats >= 1, "Held input did not check empty tray")
        expected_hints.extend(["empty"] * repeats)
    check(hints == [dict(key=k, overlay="true") for k in expected_hints], f"Unexpected hints {hints}")
    if comparators:
        text = records(lines, "TRAY_TEXT")
        check([r["key"] for r in text] == expected_hints
              and all(r["translated"] == "true" and int(r["available"]) == 480 and 0 < int(r["width"]) <= 460
                      for r in text), "Untranslated or clipped actionbar text")
    crafts = [dict(count="1", copper="2", calcite="1", planks="3"), dict(count="2", copper="0", calcite="0", planks="0")]
    check(records(lines, "TRAY_CRAFT") == ([] if mode == "resume" else crafts), "Wrong workbench payments")
    check(records(lines, "TRAY_PLACE") == ([] if mode == "resume" else [dict(x="7"), dict(x="9")]), "Wrong placement")
    if mode == "edges":
        check(records(lines, "TRAY_RETURN") == [dict(tray="1", shard="1", flower="1", crystal="0")]
              and records(lines, "TRAY_COLLECT") == [dict(tray="1", gems="12", offhand="2", flowers="6", crystals="3")],
              "Unexpected recovered materials")
    check(uses == {"grow": 9, "resume": 8 + int(upgrade), "edges": 26, "replant": 6, "unload": 7}[mode],
          "Unexpected number of single uses")
