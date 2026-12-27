"""Mine pre-existing veins in a disposable copy of a verified 0.30 save. Never load the source itself."""
import argparse
import gzip
import io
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
from ores import rows
from verify import check, read_table

BASE = run.ROOT / "build/season38/geology"
OLD = "1798358474185"
SEED = "1798356492826"
NAME = "absmod-ores-" + SEED
PLAYER = "380df991-f603-344c-a090-369bad2a924a"
BLADE = "caf811e2-a19e-4144-beb2-26a589dd18bd"
KEYS = ("first", "echo", "layers", "span", "methods", "worlds")
LANES = ("104,19,124", "106,-36,109", "136,20,118", "111,9,122", "108,10,126", "108,9,126",
         "111,9,122", "96,-13,142", "116,-14,96", "124,-13,173", "235,28,-241", "2259,28,109", "2259,28,110")
TOOLS = {"cherry": ("IRON", "cherry_crystal"), "rose": ("IRON", "raw_rose_gold"),
         "weak": ("WRONG", "dawn_opal"), "outside": ("SILK", "dawn_opal_ore"),
         "placed": ("FORTUNE", "dawn_opal"), "edge": ("IRON", "dawn_opal"), "spent": ("IRON", "dawn_opal"),
         "layer": ("IRON", "dawn_opal"), "height": ("FORTUNE", "dawn_opal"),
         "silver": ("FINAL", "raw_ember_silver"), "tide": ("DIAMOND", "star_tide_crystal")}
STATES = {"old": 0, "readOnly": 0, "cherry": 0, "rose": 0, "weak": 0, "opal": 0, "outside": 1,
          "putBack": 1, "placed": 1, "edge": 2, "spent": 3, "layer": 4, "height": 5, "transfer": 5,
          "crossed": 5, "silver": 6, "tide": 7, "restart": 7, "saved": 7}
ACTIVE = {"opal": "opal", "outside": "opal", "putBack": "opal", "placed": "opal",
          "transfer": "transfer", "restart": "restart", "saved": "restart"}
SPECIAL = ["echo-opal", "ore-outside", "ore-placed", "ore-edge", "ore-height",
           "echo-transfer", "ore-silver", "ore-tide", "echo-restart"]
ORIGIN = trek_natural.BASE / OLD


def legacy():
    trek_natural.verify(OLD, None, True, True)
    source = ORIGIN / "saves" / NAME
    check(source.resolve() == source and source.is_dir(), "Source must be the original closed QA world")
    old = read_table(ORIGIN / "profile.json")
    check(old.get("absmod-neoforge-0.30.0+1.21.1.jar", "").lower() ==
          "e27b18045adf042d4046174c8acfd2ada4589c44f2e96e681d98f419ee8f3c64", "Incorrect old release")
    cards = sorted(source.glob("playerdata/*.dat"))
    check(len(cards) == 1 and cards[0].stem == PLAYER and b"absmod:geology" not in gzip.decompress(cards[0].read_bytes()),
          "Expected a single existing character without geology data")
    return source, {"source": OLD, "survey": SEED, "files": trek_natural.fingerprint(source),
                    "samples": run.digest(ORIGIN / "samples.tsv")}


def notebook(path):
    """Decode exactly the bounded compound under the player's new ledger, rejecting hidden extra data."""
    data = gzip.decompress(path.read_bytes())
    key = b"\x0a\x00\x0eabsmod:geology"
    check(data.count(key) == 1, "Missing or duplicate geology ledger")
    src = io.BytesIO(data.partition(key)[2])

    def read(length):
        chunk = src.read(length)
        check(len(chunk) == length, "Short geology field")
        return chunk

    def number():
        return int.from_bytes(read(4), "big", signed=True)

    def string():
        return read(int.from_bytes(read(2), "big")).decode("utf-8")

    def compound(depth):
        result = {}
        while kind := read(1)[0]:
            name = string()
            check(name not in result and kind in ((3, 10) if depth == 0 else (3, 8)), "Unexpected NBT field " + name)
            result[name] = number() if kind == 3 else string() if kind == 8 else compound(depth + 1)
        return result

    return compound(0)


def persisted(world, previous):
    def values(count, low, high, last, biome, plain, silk=0, fortune=0, echoes=0):
        return dict(count=count, lowest=low, highest=high, last=last, biome="minecraft:" + biome, plain=plain,
                    silk=silk, fortune=fortune, echoes=echoes)

    expected = {"version": 1, "stone": values(3, 9, 10, 9, "cherry_grove", 2, silk=1, echoes=1),
                "deep": values(2, -14, -13, -14, "sunflower_plains", 1, fortune=1),
                "silver": values(1, 28, 28, 28, "crimson_forest", 1), "tide": values(1, 28, 28, 28, "end_midlands", 1)}
    check(notebook(world / "playerdata" / (PLAYER + ".dat")) == expected, "Unexpected geology data")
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
    for suffix, goal in enumerate(KEYS, 0xB7):
        key = "absmod:progression/geology/" + goal
        task, quest = f"56D0715C220000{suffix:02X}", f"56D0715C110000{suffix:02X}"
        check(personal[key]["done"] and "complete" in personal[key]["criteria"]
              and ftb["task_progress"].get(task) == 1 and all(ftb["completed"].get(k, 0) > 0 for k in (task, quest)),
              "Incomplete geology mark " + goal)


def break_proof(events):
    samples = {(r["dimension"], ",".join(r[k] for k in ("x", "y", "z")), r["block"], r["biome"], r["natural"])
               for r in rows(ORIGIN / "samples.tsv")}
    for expected, line in zip(LANES, events("LANE"), strict=True):
        m = re.fullmatch(r"block=(\w+) dim=(\w+) pos=([-\d,]+) biome=(\S+) side=(west|south|east|north)", line)
        check(m and m[3] == expected, "Changed surveyed position " + line)
        flag = "-" if m[1] in ("cherry_ore", "rose_gold_ore") else "true"
        check((m[2], expected, m[1], m[4], flag) in samples, "No original sample for " + line)
    for (label, (method, drop)), tool, result in zip(TOOLS.items(), events("PICK"), events("BREAK"), strict=True):
        pick = {"WRONG": "stone", "DIAMOND": "diamond"}.get(method, "iron")
        natural = "-" if label in ("cherry", "rose") else "false" if label == "placed" else "true"
        check(tool == f"{label} tool=minecraft:{pick}_pickaxe method={method} natural={natural}", "Unexpected pick " + tool)
        m = re.fullmatch(fr"{label} gained=(\d+) item={drop} elapsed=(\d+) broken={str(method == 'FINAL').lower()}", result)
        check(m and int(m[2]) > 10 and (1 <= int(m[1]) <= 4 if method == "FORTUNE" else
              int(m[1]) == (0 if method == "WRONG" else 1)), "Unexpected drop " + result)


def check_state(events, reopened):
    marks = (0, 1, 3, 3, 7, 31, 31, 63)
    expected = {"cold": 7, "noReplay": 7} if reopened else STATES
    clocks = {}
    for label, line in zip(() if reopened else ("opal", "transfer", "restart"), events("SIGNAL"), strict=True):
        m = re.fullmatch(fr"{label} left=(\d+) now=(\d+)", line)
        check(m and 1150 < int(m[1]) <= 1200, "Bad lens clock " + line)
        clocks[label] = int(m[1]) + int(m[2])
    last = -1
    for (label, blocks), line in zip(expected.items(), events("STATE"), strict=True):
        span = 24 if blocks >= 5 else 23 if blocks == 4 else 1 if blocks >= 2 else 0
        bits = marks[blocks]
        m = re.fullmatch(fr"{label} personal={bits} ftb={bits} blocks={blocks} span={span} echo=(\d+) now=(\d+)", line)
        check(m and int(m[2]) >= last, "Bad checkpoint " + line)
        last = int(m[2])
        if label in ACTIVE:
            check(0 < int(m[1]) <= 1200 and int(m[1]) + last == clocks[ACTIVE[label]], "Echo reset " + line)
        else:
            check(int(m[1]) == 0, "Stale echo " + line)
        if label in ("edge", "crossed"):
            key = "opal" if label == "edge" else "transfer"
            check(last < clocks[key], "Echo merely expired " + line)
    return last


def check_frames(base, events, reopened, prior):
    def pages(prefix):
        return [prefix+"-"+label for label in ("home", "stone", "deep", "silver", "tide", "previous", "route")]

    full = pages("restore" if reopened else "full")
    empty = [] if reopened else ["empty-home", "empty-stone", "empty-route"]
    for name, line in zip(empty + full, events("PAGE"), strict=True):
        suffix = name.split("-")[-1]
        status = {"home": "index", "route": "route"}.get(suffix, "empty" if name in empty else "ore")
        check(line.startswith(name + " status=summary." + status + " label=") and ".absmod." not in line, "Page " + line)
    all_frames = empty + ([] if reopened else SPECIAL) + full
    check(events("FRAME") == all_frames, "Changed screen order")
    hashes = {}
    for frame in all_frames:
        path = base / "screenshots" / (frame + ".png")
        with Image.open(path) as image:
            check(image.size == (960, 720), "Wrong small-window size")
            image.verify()
        hashes[frame] = run.digest(path)
    check(hashes[full[2]] != hashes[full[3]] != hashes[full[4]], "Repeated ore screen")
    evidence = base / ("reopen-frames.json" if reopened else "frames.json")
    if prior:
        check(read_table(evidence) == hashes, "Changed geology screenshots")
    else:
        run.write(evidence, json.dumps(hashes, indent=2) + "\n")
    return len(hashes)


def verify_log(base, jar, source, reopened, prior, exit_tick):
    profile = read_table(base / "profile.json")
    check(profile == {p.name: run.digest(p) for p in (base / "mods").glob("*.jar")}
          and profile.get(jar.name) == run.digest(jar), "Different frozen build or dependencies")
    log = run.read(base / ("qa.log" if reopened else "first.log"))

    def events(label):
        key = "GEOLOGY_" + label + " "
        return [line[len(key):] for line in log.splitlines() if line.startswith(key)]

    check("GEOLOGY_FAIL" not in log and events("PASS") == ["reopen=" + str(reopened).lower()], "Incomplete geology")
    check(events("OWNER") == [f"{PLAYER} blade={BLADE} team={PLAYER}"], "Old player, team or blade changed")
    check(events("GRANT") == ([] if reopened else list(KEYS)), "Reissued or missing geology stamp")
    if reopened:
        check(not any(events(k) for k in ("LANE", "PICK", "BREAK")), "Unexpected extra samples on cold start")
    else:
        break_proof(events)
    end = check_state(events, reopened)
    if reopened:
        first = int(events("STATE")[0].split("now=")[1])
        check(exit_tick <= first < exit_tick + 800, "A forgotten echo may have expired during startup")
    initial = base / "initial"
    world = (base / "saves" / NAME) if reopened else initial
    persisted(world, initial if reopened else source)
    frames = check_frames(base, events, reopened, prior)
    print("GEOLOGY_PASS", base.name, f"reopen={reopened} stamps=6 samples=7 span=24 echo=1 frames={frames}")
    return end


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
        check(re.fullmatch(r"\d{13}", args.verify), "Bad geology run ID")
        base = BASE / args.verify
        check(base.resolve() == base and read_table(base / "geology-test.json") == {"lang": args.lang},
              "Different geology test options")
    else:
        ore_mining.java_tools()
        run.TESTS = BASE
        base = BASE / str(time.time_ns() // 1_000_000)
        check(base.resolve() == base, "Linked test profile")
        libs, classes, cfg = run.prepare("geology", base, args.jar)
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
        run.write(base / "geology-test.json", json.dumps({"lang": args.lang}, indent=2) + "\n")
    exit_tick = None
    for reopened in (False, True):
        if not args.verify:
            props = ["-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8", "-Dabsmod.geologyField=" + NAME,
                     "-Dabsmod.geologySession=" + base.name, "-Dabsmod.geologyLanguage=" + args.lang,
                     "-Dabsmod.geologyReopen=" + str(reopened).lower()]
            try:
                code, log = run.launch_client(base, libs, classes, cfg, props, args.timeout)
            finally:
                check(trek_natural.fingerprint(source) == original["files"], "Original old save changed")
            for line in log.splitlines():
                if line.startswith("GEOLOGY_"):
                    print(line, flush=True)
            check(code == 0 and "GEOLOGY_FAIL" not in log and "GEOLOGY_PASS" in log, f"See {base / 'qa.log'}")
            if not reopened:
                shutil.copy2(base / "qa.log", base / "first.log")
                for folder in ("playerdata", "advancements", "ftbquests"):
                    shutil.copytree(world / folder, base / "initial" / folder)
        exit_tick = verify_log(base, args.jar, source, reopened, bool(args.verify), exit_tick)


if __name__ == "__main__":
    main()
