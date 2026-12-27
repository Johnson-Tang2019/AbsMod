"""Collect native opal drops with both ore charms in a new copy of the closed 0.30 survey world."""
import argparse
import json
from pathlib import Path
import re
import shutil
import time
from uuid import UUID

from PIL import Image

import ore_mining
import run
import trek_natural
from geology import BLADE, NAME, ORIGIN, PLAYER, legacy, notebook
from ores import rows
from verify import check, read_table

BASE = run.ROOT / "build/season42/orecharms"
KEYS = ("bind", "trace", "gather", "silk", "duet", "bloom")
BOOKS = ("vein_echo", "glimmer_gathering")
TRIALS = {
    # Source, known neighbor, hint in blocks, moved, award bitmask.
    "WRONG": ("136,20,118", "137,20,119", 0, False, 1),
    "CANCEL": ("98,23,153", "98,23,152", 0, False, 1),
    "CUSTOM": ("97,31,155", "97,31,156", 0, False, 1),
    "CLAIM": ("105,21,174", "105,21,175", 0, False, 1),
    "STACK": ("97,39,163", "98,39,163", 0, False, 1),
    "MOVED": ("112,15,147", "113,15,147", 0, False, 1),
    "SEALED": ("127,8,162", "128,8,161", 0, True, 5),
    "DISTANT": ("113,42,144", "112,42,144", 1, False, 7),
    "CARPET": ("153,25,172", "153,25,173", 1, False, 7),
    "DUET": ("119,10,154", "119,10,155", 1, True, 23),
    "ROSE": ("107,-7,162", "112,-7,164", 6, True, 63),
    "PLACED": ("107,-7,162", "112,-7,164", 0, False, 63),
    "LAST": ("151,28,152", "151,28,151", 0, True, 63),
}


def persisted(world, previous):
    entries = {"version": 1, "stone": {"count": 10, "highest": 42, "lowest": 8, "last": 28,
               "biome": "minecraft:cherry_grove", "plain": 1, "silk": 0, "fortune": 9, "echoes": 0},
               "deep": {"count": 1, "highest": -7, "lowest": -7, "last": -7,
               "biome": "minecraft:cherry_grove", "plain": 0, "silk": 1, "fortune": 0, "echoes": 0}}
    check(notebook(world / "playerdata" / (PLAYER + ".dat")) == entries, "Unexpected geology samples")
    ftb = read_table(world / "ftbquests" / (PLAYER + ".snbt"))
    old = read_table(previous / "ftbquests" / (PLAYER + ".snbt"))
    check(UUID(ftb["uuid"]) == UUID(old["uuid"]) == UUID(PLAYER), "Owner or FTB team changed")
    for label in ("task_progress", "completed"):
        check(all(ftb[label].get(key) == value for key, value in old[label].items()), "Previous FTB data changed " + label)
    personal = read_table(world / "advancements" / (PLAYER + ".json"))
    before = read_table(previous / "advancements" / (PLAYER + ".json"))
    for key, value in before.items():
        if key.startswith("absmod:progression/") and value.get("done"):
            check(personal.get(key) == value, "Lost or reissued personal credit " + key)
    for suffix, goal in enumerate(KEYS, 0xC3):
        key = "absmod:progression/ore_charms/" + goal
        task, quest = f"56D0715C220000{suffix:02X}", f"56D0715C110000{suffix:02X}"
        check(personal[key]["done"] and "complete" in personal[key]["criteria"]
              and ftb["task_progress"].get(task) == 1 and all(ftb["completed"].get(k, 0) > 0 for k in (task, quest)),
              "Incomplete charm mark " + goal)
    check(personal["absmod:ore_charms/unlock_books"]["done"], "Missing personal recipe unlock")


def check_midpoints(events, reopened):
    check(events("GRANT") == ([] if reopened else ["bind", "gather", "trace", "duet", "silk", "bloom"]),
          "Missing, reordered or repeated charm achievement")
    check(events("NOTE") == ["blocks=11 fortune=9 silk=1 plain=1 span=49"], "Prior notebook no longer consistent")
    checkpoints = {"cold": 63} if reopened else {"old": 0, "preview": 0,
                   **{"book" + str(slot): 1 for slot in range(9, 14)},
                   **{name: row[4] for name, row in TRIALS.items()}, "saved": 63}
    now = -1
    for (key, mask), line in zip(checkpoints.items(), events("STATE"), strict=True):
        match = re.fullmatch(fr"{key} personal={mask} ftb={mask} now=(\d+)", line)
        check(match and int(match[1]) >= now, "Bad checkpoint " + line)
        now = int(match[1])
    if reopened:
        check(not any(events(k) for k in ("TOOLTIP", "FORGE", "LANE", "RESULT", "RELEASE", "MESSAGE", "ENTITY", "GUARD")),
              "Unexpected activity while reopening")
        return
    remaining = 31
    for slot, line, tooltip in zip(range(9, 14), events("FORGE"), events("TOOLTIP"), strict=True):
        effective = 2 if slot in (11, 12) else 1
        check(tooltip.startswith(f"slot={slot} effective={effective} text=") and ".absmod." not in tooltip,
              "Wrong anvil tooltip " + tooltip)
        name = BOOKS[(slot - 9) % 2]
        match = re.fullmatch(fr"slot={slot} name=absmod:{name} stored=1 cost=(\d+) left=(\d+)", line)
        check(match and int(match[1]) > 0 and remaining - int(match[1]) == int(match[2]), "Bad anvil cost " + line)
        remaining = int(match[2])
    check(events("RELEASE") == ["full=true freed=1 ore=1"], "Missing full inventory control")
    check(events("GUARD") == ["STACK original=false equal=true", "MOVED sameCell=true offset=0.03125",
                              "CARPET supported=true air=false"], "Missing replacement, movement or footing control")
    for hint, line in zip((1, 1, 1, 6), events("MESSAGE"), strict=True):
        check(line.startswith(f"distance={hint} text=") and ".absmod." not in line, "Missing trace text " + line)
    samples = {",".join(row[c] for c in ("x", "y", "z")): row["block"] for row in rows(ORIGIN / "samples.tsv")
               if row["natural"] == "true" and row["dimension"] == "overworld"}
    entities = []
    ids = set()
    for (name, (start, target, hint, moved, _)), line, result in zip(
            TRIALS.items(), events("LANE"), events("RESULT"), strict=True):
        deep = name in ("ROSE", "PLACED")
        ore = ("deepslate_" if deep else "") + "dawn_opal_ore"
        check(samples.get(start) == samples.get(target) == ore, "Position outside the original survey " + name)
        level = "2/2" if deep else "0/1" if name == "LAST" else "1/1"
        distant = deep or name == "DISTANT"
        match = re.fullmatch(fr"{name} from={start} to={target} eye=([\d.]+) tier={level} at=(\d+)", line)
        check(match and ((4 < float(match[1]) < 4.5) if distant else (2 < float(match[1]) < 3)), "Wrong eye " + line)
        if name == "CARPET":
            check(2.31 < float(match[1]) < 2.34, "Carpet did not raise eye level")
        event = int(name != "WRONG")
        spawned = int(name not in ("WRONG", "CANCEL"))
        match = re.fullmatch(fr"{name} events={event} spawned={spawned} hint={hint} amount=(\d+) received=(\d+) elapsed=(\d+)",
                             result)
        check(match and int(match[3]) > 10, "Missing native harvest " + result)
        count, received = map(int, match.groups()[:2])
        check((1 <= count <= (1 if deep or name == "LAST" else 4) if event else count == 0)
              and 0 <= received <= count, "Wrong native count " + result)
        if moved or not spawned or name == "CLAIM":
            check(received == (count if moved and name != "ROSE" else 0), "Wrong collection " + name)
        if spawned:
            entities.append((name, count, moved))
    for (name, count, moved), line in zip(entities, events("ENTITY"), strict=True):
        match = re.fullmatch(fr"{name} id=([0-9a-f-]+) amount={count} moved={str(moved).lower()} "
                             r"delay=true age=0 motion=([\d.Ee+-]+) impulse=(true|false)", line)
        check(match and UUID(match[1]) not in ids and (float(match[2]) == 0) == moved, "Bad drop identity " + line)
        if moved:
            check(match[3] == "true", "Missing initial impulse " + line)
        ids.add(UUID(match[1]))


def check_frames(base, events, reopened, prior):
    stages = ["book-9", "anvil-9", "book-10", "anvil-10", "anvil-11", "anvil-12"]
    all_frames = ["cold"] if reopened else stages + ["mine-" + name.lower() for name in TRIALS]
    check(events("FRAME") == all_frames, "Changed screen order")
    hashes = {}
    for frame in all_frames:
        path = base / "screenshots" / (frame + ".png")
        with Image.open(path) as image:
            check(image.size == (960, 720), "Wrong small-window size")
            image.verify()
        hashes[frame] = run.digest(path)
    check(len(hashes) == len(set(hashes.values())), "Repeated chamber snapshot")
    evidence = base / ("reopen-frames.json" if reopened else "frames.json")
    if prior:
        check(read_table(evidence) == hashes, "Changed ore charm screenshots")
    else:
        run.write(evidence, json.dumps(hashes, indent=2) + "\n")
    return len(hashes)


def verify_log(base, jar, source, reopened, prior):
    profile = read_table(base / "profile.json")
    check(profile == {p.name: run.digest(p) for p in (base / "mods").glob("*.jar")}
          and profile.get(jar.name) == run.digest(jar), "Different frozen build or dependencies")
    log = run.read(base / ("qa.log" if reopened else "first.log"))

    def events(label):
        key = "ORE_CHARMS_" + label + " "
        return [line[len(key):] for line in log.splitlines() if line.startswith(key)]

    check("ORE_CHARMS_FAIL" not in log and events("PASS") == ["reopen=" + str(reopened).lower()], "Incomplete ore charm test")
    check(events("OWNER") == [f"{PLAYER} blade={BLADE} team={PLAYER}"], "Old player, team or blade changed")
    check_midpoints(events, reopened)
    initial = base / "initial"
    world = (base / "saves" / NAME) if reopened else initial
    persisted(world, initial if reopened else source)
    frames = check_frames(base, events, reopened, prior)
    print("ORE_CHARMS_PASS", base.name, f"reopen={reopened} stamps=6 natural=11 recipes=2 anvil=5 frames={frames}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path, required=True)
    parser.add_argument("--lang", choices=("zh_cn", "en_us"), default="zh_cn")
    parser.add_argument("--timeout", type=int, default=420)
    actions = parser.add_mutually_exclusive_group()
    actions.add_argument("--compile-only", action="store_true")
    actions.add_argument("--verify")
    args = parser.parse_args()
    if args.verify:
        check(re.fullmatch(r"\d{13}", args.verify), "Bad orecharms run ID")
        base = BASE / args.verify
        check(base.resolve() == base and read_table(base / "orecharms-test.json") == {"lang": args.lang},
              "Different orecharms test options")
    else:
        ore_mining.java_tools()
        run.TESTS = BASE
        base = BASE / str(time.time_ns() // 1_000_000)
        check(base.resolve() == base, "Linked test profile")
        libs, classes, cfg = run.prepare("orecharms", base, args.jar)
        if args.compile_only:
            return
    source, original = legacy()
    world = base / "saves" / NAME
    if args.verify:
        check(read_table(base / "origin.json") == original and world.resolve() == world, "Different previous world")
    else:
        check(world.resolve() == world and not world.exists(), "Unexpected destination")
        shutil.copytree(source, world, ignore=shutil.ignore_patterns("session.lock"))
        check(ore_mining.snapshot(world) == ore_mining.snapshot(source), "Incomplete old world copy")
        run.write(base / "origin.json", json.dumps(original, indent=2) + "\n")
        run.write(base / "options.txt", run.read(base / "options.txt").replace("lang:zh_cn", "lang:" + args.lang)
                  + "guiScale:3\ngamma:1.0\nautoJump:false\n")
        run.write(base / "orecharms-test.json", json.dumps({"lang": args.lang}, indent=2) + "\n")
    for reopened in (False, True):
        if not args.verify:
            props = ["-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8", "-Dabsmod.orecharmsField=" + NAME,
                     "-Dabsmod.orecharmsSession=" + base.name, "-Dabsmod.orecharmsLanguage=" + args.lang,
                     "-Dabsmod.orecharmsReopen=" + str(reopened).lower()]
            try:
                code, log = run.launch_client(base, libs, classes, cfg, props, args.timeout)
            finally:
                check(trek_natural.fingerprint(source) == original["files"], "Original old save changed")
            for line in log.splitlines():
                if line.startswith("ORE_CHARMS_"):
                    print(line, flush=True)
            check(code == 0 and "ORE_CHARMS_FAIL" not in log and "ORE_CHARMS_PASS" in log, f"See {base / 'qa.log'}")
            if not reopened:
                shutil.copy2(base / "qa.log", base / "first.log")
                for folder in ("playerdata", "advancements", "ftbquests"):
                    shutil.copytree(world / folder, base / "initial" / folder)
        verify_log(base, args.jar, source, reopened, bool(args.verify))


if __name__ == "__main__":
    main()
