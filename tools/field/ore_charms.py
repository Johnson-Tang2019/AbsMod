"""Collect native minerals with both ore charms in a new copy of the closed 0.30 survey world."""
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
REALM_BASE = run.ROOT / "build/season43/orecharms"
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
REALMS = {
    "SILVER_WEAK": ("226,55,-178", "226,55,-177", 0, False, 1),
    "SILVER_RAW": ("227,40,-244", "228,40,-244", 1, True, 23),
    "SILVER_SILK": ("242,22,-193", "243,22,-193", 1, True, 31),
    "TIDE_WEAK": ("2259,28,109", "2259,28,110", 0, False, 31),
    "TIDE_CRYSTAL": ("2287,32,90", "2288,32,90", 1, True, 31),
    "TIDE_SILK": ("2273,44,96", "2274,44,96", 1, True, 63),
}


def persisted(world, previous, realms):
    entries = {"version": 1, "stone": {"count": 10, "highest": 42, "lowest": 8, "last": 28,
               "biome": "minecraft:cherry_grove", "plain": 1, "silk": 0, "fortune": 9, "echoes": 0},
               "deep": {"count": 1, "highest": -7, "lowest": -7, "last": -7,
               "biome": "minecraft:cherry_grove", "plain": 0, "silk": 1, "fortune": 0, "echoes": 0}}
    if realms:
        entries = {"version": 1, "silver": {"count": 2, "highest": 40, "lowest": 22, "last": 22,
                   "biome": "minecraft:crimson_forest", "plain": 0, "silk": 1, "fortune": 1, "echoes": 0},
                   "tide": {"count": 2, "highest": 44, "lowest": 32, "last": 44,
                   "biome": "minecraft:end_midlands", "plain": 1, "silk": 1, "fortune": 0, "echoes": 0}}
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


def realm_sites():
    samples = {(r["dimension"], ",".join(r[c] for c in ("x", "y", "z"))): r
               for r in rows(ORIGIN / "samples.tsv") if r["natural"] == "true"}
    expected, targets = [], []
    for name, (start, target, hint, _, _) in REALMS.items():
        silver = name.startswith("SILVER")
        world = "the_nether" if silver else "the_end"
        ore = "ember_silver_ore" if silver else "star_tide_ore"
        mine, next_ore = samples[world, start], samples[world, target]
        check(mine["block"] == next_ore["block"] == ore, "Non-surveyed sample " + name)
        crossed = int(start.split(",")[0]) // 16 != int(target.split(",")[0]) // 16
        check(crossed == (name == "TIDE_CRYSTAL"), "Bad boundary pair " + name)
        silk = int(name.endswith("SILK"))
        fortune = 3 if name in ("SILVER_RAW", "TIDE_WEAK") else 0
        gear = "stone" if name == "SILVER_WEAK" else "iron" if fortune else "diamond"
        drop = ore if silk else "raw_ember_silver" if silver else "star_tide_crystal"
        expected.append(f"{name} world=minecraft:{world} biome={mine['biome']} tool=minecraft:{gear}_pickaxe "
                        f"silk={silk} fortune={fortune} cross={str(crossed).lower()} drops=absmod:{drop}")
        if hint:
            targets.append("block.absmod." + ore)
    return expected, targets


def check_midpoints(events, reopened, realms):
    lanes = REALMS if realms else TRIALS
    slots = [9, 10, 11, 12, 13, 21] if realms else list(range(9, 14))
    grants = ["bind", "trace", "gather", "duet", "silk", "bloom"] if realms else [
        "bind", "gather", "trace", "duet", "silk", "bloom"]
    note = "blocks=4 fortune=1 silk=2 plain=1 span=0" if realms else "blocks=11 fortune=9 silk=1 plain=1 span=49"
    check(events("GRANT") == ([] if reopened else grants),
          "Missing, reordered or repeated charm achievement")
    check(events("NOTE") == [note], "Prior notebook no longer consistent")
    checkpoints = {"cold": 63} if reopened else {"old": 0, "preview": 0,
                   **{"book" + str(slot): 1 for slot in slots},
                   **{name: row[4] for name, row in lanes.items()}, "saved": 63}
    now = -1
    for (key, mask), line in zip(checkpoints.items(), events("STATE"), strict=True):
        match = re.fullmatch(fr"{key} personal={mask} ftb={mask} now=(\d+)", line)
        check(match and int(match[1]) >= now, "Bad checkpoint " + line)
        now = int(match[1])
    if reopened:
        check(not any(events(k) for k in ("TOOLTIP", "FORGE", "LANE", "RESULT", "RELEASE", "MESSAGE", "ENTITY",
                                         "GUARD", "REALM", "TARGET")),
              "Unexpected activity while reopening")
        return
    remaining = 31
    for slot, line, tooltip in zip(slots, events("FORGE"), events("TOOLTIP"), strict=True):
        effective = 2 if slot == 12 or slot == 11 and not realms else 1
        check(tooltip.startswith(f"slot={slot} effective={effective} text=") and ".absmod." not in tooltip,
              "Wrong anvil tooltip " + tooltip)
        name = BOOKS[(slot - 9) % 2]
        match = re.fullmatch(fr"slot={slot} name=absmod:{name} stored=1 cost=(\d+) left=(\d+)", line)
        check(match and int(match[1]) > 0 and remaining - int(match[1]) == int(match[2]), "Bad anvil cost " + line)
        remaining = int(match[2])
    if realms:
        expected, targets = realm_sites()
        check(events("REALM") == expected and events("TARGET") == targets, "Wrong realm, gear, biome or target")
        check(not events("RELEASE") and not events("GUARD"), "Unexpected overworld control")
    else:
        check(events("RELEASE") == ["full=true freed=1 ore=1"], "Missing full inventory control")
        check(events("GUARD") == ["STACK original=false equal=true", "MOVED sameCell=true offset=0.03125",
                                  "CARPET supported=true air=false"], "Missing replacement, movement or footing control")
    for hint, line in zip((1, 1, 1, 1) if realms else (1, 1, 1, 6), events("MESSAGE"), strict=True):
        check(line.startswith(f"distance={hint} text=") and ".absmod." not in line, "Missing trace text " + line)
    samples = {",".join(row[c] for c in ("x", "y", "z")): row["block"] for row in rows(ORIGIN / "samples.tsv")
               if row["natural"] == "true" and row["dimension"] == "overworld"}
    entities = []
    ids = set()
    for (name, (start, target, hint, moved, _)), line, result in zip(
            lanes.items(), events("LANE"), events("RESULT"), strict=True):
        deep = name in ("ROSE", "PLACED")
        ore = ("deepslate_" if deep else "") + "dawn_opal_ore"
        if not realms:
            check(samples.get(start) == samples.get(target) == ore, "Position outside the original survey " + name)
        level = "2/2" if deep else "0/1" if name == "LAST" else "1/2" if name == "TIDE_SILK" else "1/1"
        distant = deep or name in ("DISTANT", "TIDE_SILK")
        match = re.fullmatch(fr"{name} from={start} to={target} eye=([\d.]+) tier={level} at=(\d+)", line)
        check(match and ((4 < float(match[1]) < 4.5) if distant else (2 < float(match[1]) < 3)), "Wrong eye " + line)
        if name == "CARPET":
            check(2.31 < float(match[1]) < 2.34, "Carpet did not raise eye level")
        event = int(name != "WRONG" and not name.endswith("WEAK"))
        spawned = int(event and name != "CANCEL")
        match = re.fullmatch(fr"{name} events={event} spawned={spawned} hint={hint} amount=(\d+) received=(\d+) elapsed=(\d+)",
                             result)
        check(match and int(match[3]) > 10, "Missing native harvest " + result)
        count, received = map(int, match.groups()[:2])
        limit = 1 if deep or name == "LAST" or realms and name != "SILVER_RAW" else 4
        check((1 <= count <= limit if event else count == 0)
              and 0 <= received <= count, "Wrong native count " + result)
        if moved or not spawned or name == "CLAIM":
            check(received == (count if moved and name != "ROSE" else 0), "Wrong collection " + name)
        if spawned:
            entities.append((name, count, moved))
    if realms:
        check(events("KEPT") == [f"{name} count={count}" for name, count, _ in entities],
              "Different specimen after native pickup")
    for (name, count, moved), line in zip(entities, events("ENTITY"), strict=True):
        match = re.fullmatch(fr"{name} id=([0-9a-f-]+) amount={count} moved={str(moved).lower()} "
                             r"delay=true age=0 motion=([\d.Ee+-]+) impulse=(true|false)", line)
        check(match and UUID(match[1]) not in ids and (float(match[2]) == 0) == moved, "Bad drop identity " + line)
        if moved:
            check(match[3] == "true", "Missing initial impulse " + line)
        ids.add(UUID(match[1]))


def check_frames(base, events, reopened, prior, realms):
    stages = ["book-9", "anvil-9", "book-10", "anvil-10", "anvil-11", "anvil-12"]
    if realms:
        stages.append("anvil-21")
        stages.extend(prefix + name.lower() for name in REALMS for prefix in ("ore-", "mine-"))
    else:
        stages.extend("mine-" + name.lower() for name in TRIALS)
    all_frames = ["cold"] if reopened else stages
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


def verify_log(base, jar, source, reopened, prior, realms):
    profile = read_table(base / "profile.json")
    check(profile == {p.name: run.digest(p) for p in (base / "mods").glob("*.jar")}
          and profile.get(jar.name) == run.digest(jar), "Different frozen build or dependencies")
    log = run.read(base / ("qa.log" if reopened else "first.log"))

    def events(label):
        key = "ORE_CHARMS_" + label + " "
        return [line[len(key):] for line in log.splitlines() if line.startswith(key)]

    check("ORE_CHARMS_FAIL" not in log and events("PASS") == ["reopen=" + str(reopened).lower()], "Incomplete ore charm test")
    check(events("OWNER") == [f"{PLAYER} blade={BLADE} team={PLAYER}"], "Old player, team or blade changed")
    check_midpoints(events, reopened, realms)
    if realms and reopened:
        kept = [line.removeprefix("ORE_CHARMS_KEPT ") for line in run.read(base / "first.log").splitlines()
                if line.startswith("ORE_CHARMS_KEPT ")]
        check(len(kept) == 4 and events("KEPT") == kept, "Samples changed when reopening")
    initial = base / "initial"
    world = (base / "saves" / NAME) if reopened else initial
    persisted(world, initial if reopened else source, realms)
    frames = check_frames(base, events, reopened, prior, realms)
    stats = "natural=4 recipes=2 anvil=6 realms=2" if realms else "natural=11 recipes=2 anvil=5"
    print("ORE_CHARMS_PASS", base.name, f"reopen={reopened} stamps=6 {stats} frames={frames}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path, required=True)
    parser.add_argument("--lang", choices=("zh_cn", "en_us"), default="zh_cn")
    parser.add_argument("--timeout", type=int, default=420)
    parser.add_argument("--realms", action="store_true", help="Test only natural Nether silver and End tide pairs")
    actions = parser.add_mutually_exclusive_group()
    actions.add_argument("--compile-only", action="store_true")
    actions.add_argument("--verify")
    args = parser.parse_args()
    home = REALM_BASE if args.realms else BASE
    options = {"lang": args.lang}
    if args.realms:
        options["realms"] = True
    if args.verify:
        check(re.fullmatch(r"\d{13}", args.verify), "Bad orecharms run ID")
        base = home / args.verify
        check(base.resolve() == base and read_table(base / "orecharms-test.json") == options,
              "Different orecharms test options")
    else:
        ore_mining.java_tools()
        run.TESTS = home
        base = home / str(time.time_ns() // 1_000_000)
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
        run.write(base / "orecharms-test.json", json.dumps(options, indent=2) + "\n")
    for reopened in (False, True):
        if not args.verify:
            props = ["-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8", "-Dabsmod.orecharmsField=" + NAME,
                     "-Dabsmod.orecharmsSession=" + base.name, "-Dabsmod.orecharmsLanguage=" + args.lang,
                     "-Dabsmod.orecharmsRealms=" + str(args.realms).lower(),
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
        verify_log(base, args.jar, source, reopened, bool(args.verify), args.realms)


if __name__ == "__main__":
    main()
