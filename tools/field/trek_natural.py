"""Walk a solo overworld trek in a throwaway copy of a verified, closed ore survey."""

import argparse
import json
from pathlib import Path
import re
import shutil
import time

import ore_mining
import run
from ores import check, digest, read, rows


BASE = run.ROOT / "build/season21/trek-natural"
SIDES = {"north": (0, 0, -1), "south": (0, 0, 1), "west": (-1, 0, 0), "east": (1, 0, 0)}
OPAL = {"dawn_opal_ore", "deepslate_dawn_opal_ore"}
POINT = r"(-?\d+, -?\d+, -?\d+)"
VIEWS = ["01-camp", "02-signal", "03-natural", "04-collected", "05-return", "06-complete"]
COPIES = {"samples.tsv": "generate-blocks.tsv", "ore-plan.tsv": "ore-plan.tsv"}


def fingerprint(world):
    files = ore_mining.snapshot(world)
    if (world / "session.lock").exists():
        files["session.lock"] = digest(world / "session.lock")
    return files


def distance2(a, b):
    return sum((v - w) ** 2 for v, w in zip(a, b, strict=True))


def point(value):
    return tuple(map(int, value.split(", ")))


def records(path):
    result = []
    for raw in path.read_bytes().splitlines():
        if not raw.startswith(b"TREK_NATURAL_"):
            continue
        try:
            line = raw.decode("utf-8")
        except UnicodeDecodeError:
            check(raw.startswith(b"TREK_NATURAL_HINT "), "Invalid test record")
            line = raw.decode("gb18030")
        result.append(line.removeprefix("TREK_NATURAL_"))
    return result


def actions(lines, trial=False):
    def only(pattern):
        found = [match.groups() for line in lines if (match := re.fullmatch(pattern, line))]
        check(len(found) == 1, f"Expected one record for {pattern}, got {found}")
        return found[0]

    phases = ("SITE OWNER USE MARK SLOT SWAP VIEW WALK USE SIGNAL VIEW SLOT WALK VIEW BREAK WALK HARVEST "
              "VIEW SLOT VIEW WALK ARRIVED USE GRANT VIEW USE PASS CLOSED").split()
    slots = ["2", "1", "0"]
    uses = ["mark shift=true", "signal shift=false", "report shift=false", "again shift=false"]
    views = list(VIEWS)
    if trial:
        phases[4:4] = ["SLOT", "USE"]
        # Insert the fight only after the fourth original view, before turning back.
        start = phases.index("HARVEST") + 2
        phases[start:start] = "SLOT SLOT VIEW VIEW VIEW SLOT".split()
        views[4:4] = ["07-trial-sample", "08-trial-return", "09-trial-done"]
        slots = ["3", "2", "1", "2", "4", "2", "0"]
        uses.insert(1, "trial shift=false")
    check([s.partition(" ")[0] for s in lines if not s.startswith("HINT ")] == phases, "Incomplete action sequence")
    check([s[5:] for s in lines if s.startswith("VIEW ")] == views, "Incomplete views")
    check([s[5:] for s in lines if s.startswith("SLOT ")] == slots, "Wrong hotbar sequence")
    check([s[4:] for s in lines if s.startswith("USE ")] == uses, "Unexpected uses")
    check([s.split()[1] for s in lines if s.startswith("WALK ")] ==
          ["outbound", "approach", "pickup", "back"], "Unexpected walk sequence")
    hints = [s.split(" ", 2)[1:] for s in lines if s.startswith("HINT trek.absmod.")]
    check([key for key, _ in hints] == ["trek.absmod." + key for key in ("depart", "heard", "gathered", "completed")]
          and all(re.search(r"[\u4e00-\u9fff]", text) and not re.search(r"absmod\.|\ufffd|%(\d+\$)?s", text)
                  for _, text in hints), f"Missing or untranslated prompts {hints}")
    only("MARK needle=main lens=off")
    only("SWAP lantern=off lens=main")
    only(r"HINT waypoint\.absmod\.marked .*[\u4e00-\u9fff].*")
    only(r"HINT survey\.absmod\.lens\.signal .*晨辉欧泊矿石.*")
    block, loc, side, cleared, total = only(r"SITE (\w+) at=" + POINT + r" outward=(\w+) length=32 cleared=(\d+) tracked=(\d+)")
    check(block in OPAL and side in SIDES and int(cleared) <= 64, "Unexpected site")
    owner, camp = only(r"OWNER ([a-f0-9-]{36}) home=" + POINT)
    target, home, direction = point(loc), point(camp), SIDES[side]
    check(tuple(t + 32 * d for t, d in zip(target, direction)) == home, "Wrong camp distance")
    heard, ore, gap = only("SIGNAL at=" + POINT + " ore=" + POINT + r" distance2=(\d+)")
    check(point(ore) == target and distance2(point(heard), target) == int(gap) in (36, 49, 64), "Wrong opal signal")
    only(r"BREAK " + loc + r" tool=minecraft:iron_pickaxe state=Block\{absmod:" + block + r"\}\[natural=true\]")
    only("HARVEST mined=1 pickup=1 wear=1")
    at, gap = only("ARRIVED " + POINT + r" distance2=(\d+) ftb=false personal=false")
    check(distance2(home, point(at)) == int(gap) <= 9, "Wrong return point")
    only("GRANT absmod:progression/trek/opal owner=" + owner)
    cm, count = only(r"PASS walkedCm=(\d+) ftb=56D0715C11000078 task=56D0715C22000078 personal=1 opal=1 paid=0 protected=(\d+)")
    check(int(cm) >= 5500 and int(count) == int(total) - 1 >= 1, "Missing walk or nearby samples")
    return owner, target, home, direction, block, int(cm), int(total)


def retention(samples, retained, target, home, block, total):
    def pos(row):
        return tuple(int(row[axis]) for axis in "xyz")

    def nearby(p):
        return all(min(a, b) - 16 <= v <= max(a, b) + 16 for a, b, v in zip(target, home, p))

    expected = {pos(r): (r["block"], r["natural"], "mined" if pos(r) == target else "intact")
                for r in samples if r["dimension"] == "overworld" and nearby(pos(r))}
    found = {pos(r): (r["block"], r["natural"], r["after"]) for r in retained}
    check(len(retained) == len(expected) == total and found == expected
          and found.get(target) == (block, "true", "mined"), "Unexpected change to surveyed ore")
    check(any(0 < distance2(target, p) <= 25 and state[0] in OPAL for p, state in expected.items()),
          "Expected an intact neighboring opal")


def movement(walk, target, direction, cm, trial=False):
    dx, _, dz = direction
    spots, tools = [], []
    for r in walk:
        x, y, z = (float(r[axis]) - t for axis, t in zip("xyz", target))
        check(abs(y) < .001 and abs((x - .5) * dz - (z - .5) * dx) < .04, "Off the level path")
        spots.append((x - .5) * dx + (z - .5) * dz)
        hands = r["main"], r["off"]
        if not tools or tools[-1] != hands:
            tools.append(hands)
    needle, lens, lamp = "absmod:rose_wayfinder", "absmod:vein_lens", "absmod:cherry_blossom_lantern"
    expected = [(needle, lens), (lamp, lens), (lens, lamp), ("minecraft:iron_pickaxe", lamp), (needle, lamp)]
    if trial:
        expected.insert(1, ("absmod:field_guide", lens))
        expected[-1:-1] = [(lens, lamp), (lamp, lens), ("absmod:meow_blade", lens), (lamp, lens), (lens, lamp)]
    check(tools == expected, f"Unexpected held items {tools}")
    elapsed = [int(r["tick"]) for r in walk]
    check(len(walk) > 260 and elapsed == list(range(elapsed[0], elapsed[0] + len(walk))), "Missing movement ticks")
    turn = spots.index(min(spots))
    check(abs(spots[0] - 32) < .01 and .1 < min(spots) <= 1.1 and abs(spots[-1] - 32) <= 3
          and all(-.02 <= (b - a) * (-1 if i < turn else 1) < 1.1
                  for i, (a, b) in enumerate(zip(spots, spots[1:]))), "Discontinuous round trip")
    loot = [int(r["opal"]) for r in walk]
    steps = [int(r["walk_cm"]) for r in walk]
    check(loot == sorted(loot) and loot[0] == 0 and loot[-1] == 1 and spots[loot.index(1)] <= 3
          and steps == sorted(steps) and steps[0] == 0 and steps[-1] == cm, "Wrong pickup or walk total")


def verify(session, jar, trial=False, night=False):
    check(re.fullmatch(r"\d{13}", session), "Expected a local trek session")
    base = BASE / session
    check(base.resolve() == base, "Linked test folder")
    origin = json.loads(read(base / "origin.json"))
    world = ore_mining.source(origin["survey"])
    check(fingerprint(world) == origin["files"], "Original survey changed")
    profile = json.loads(read(world.parents[1] / "profile.json"))
    check(profile == json.loads(read(base / "profile.json")) == {f.name: digest(f) for f in (base / "mods").glob("*.jar")}
          and (not jar or profile.get(jar.name) == digest(jar)), "Unexpected build or dependency")
    for copy, name in COPIES.items():
        check(digest(base / copy) == digest(world.parent / name), f"Changed {copy}")
    owner, target, home, direction, block, cm, total = actions(records(base / "qa.log"), trial)
    retention(rows(base / "samples.tsv"), rows(base / "ore-retention.tsv"), target, home, block, total)
    movement(rows(base / "walk.tsv"), target, direction, cm, trial)
    if trial:
        import verify_natural_trial
        verify_natural_trial.verify(base, target, owner)
        if night:
            log = read(base / "qa.log")
            check(log.count("NATURAL_TRIAL_LIGHT night_vision=true") == 1
                  and log.count("NATURAL_TRIAL_STRIKE visible=true") == 1
                  and (base / "screenshots/10-trial-strike.png").stat().st_size > 5000,
                  "Missing night vision combat evidence")
    saved, = (base / "saves" / world.name / "advancements").glob("*.json")
    check(saved.stem == owner, "Unexpected player")
    goals = json.loads(read(saved))
    for key in ("survey/mark", "survey/signal", "survey/opal", "trek/opal", "trek/silver", "trek/tide"):
        entry = goals.get("absmod:progression/" + key, {})
        check((entry.get("done", False) and "complete" in entry.get("criteria", {})) ==
              (key not in {"trek/silver", "trek/tide"}), f"Wrong credit for {key}")
    for view in VIEWS:
        image = base / "screenshots" / f"{view}.png"
        check(image.stat().st_size > 5000, f"Missing {view}")
    print("TREK_NATURAL_CHECKED", session, f"survey={origin['survey']} sourceFiles={len(origin['files'])}",
          f"{block} {home} -> {target} -> camp, walk={cm}cm retained={total - 1}, owner + FTB 78, {10 if night else 9 if trial else 6} views")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path)
    parser.add_argument("--calibrate", action="store_true", help="Use the same ore to complete a solo field trial")
    parser.add_argument("--timeout", type=int, default=540)
    parser.add_argument("--night-vision", action="store_true", help="Use vanilla night vision and capture a mid-attack frame")
    task = parser.add_mutually_exclusive_group(required=True)
    task.add_argument("--survey", metavar="SESSION")
    task.add_argument("--verify", metavar="SESSION")
    task.add_argument("--compile-only", action="store_true")
    args = parser.parse_args()
    if args.night_vision and not args.calibrate:
        parser.error("--night-vision requires --calibrate")
    if args.verify:
        verify(args.verify, args.jar, args.calibrate, args.night_vision)
        return
    ore_mining.java_tools()
    run.TESTS = BASE
    base = BASE / str(time.time_ns() // 1_000_000)
    check(base.resolve() == base, "Linked test folder")
    libs, classes, cfg = run.prepare("treknatural", base, args.jar)
    if args.compile_only:
        return
    world = ore_mining.source(args.survey)
    check(read(base / "profile.json") == read(world.parents[1] / "profile.json"), "Use the original survey build")
    before = fingerprint(world)
    copy = base / "saves" / world.name
    shutil.copytree(world, copy, ignore=shutil.ignore_patterns("session.lock"))
    check(ore_mining.snapshot(copy) == ore_mining.snapshot(world), "Incomplete world copy")
    for name, original in COPIES.items():
        shutil.copy2(world.parent / original, base / name)
    run.write(base / "origin.json", json.dumps(dict(survey=args.survey, files=before), indent=2) + "\n")
    run.write(base / "options.txt", read(base / "options.txt") + "guiScale:3\ngamma:1.0\nautoJump:false\n")
    props = [f"-Dabsmod.naturalTrek={world.name}", "-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8"]
    if args.calibrate:
        props.append("-Dabsmod.naturalTrial=true")
        if args.night_vision:
            props.append("-Dabsmod.naturalNightVision=true")
    try:
        code, log = run.launch_client(base, libs, classes, cfg, props, args.timeout)
    finally:
        check(fingerprint(world) == before, "Original survey changed")
    for line in log.splitlines():
        if line.startswith(("TREK_NATURAL_", "NATURAL_TRIAL_")):
            print(line)
    check(code == 0, f"See {base / 'qa.log'}")
    verify(base.name, args.jar, args.calibrate, args.night_vision)


if __name__ == "__main__":
    main()
