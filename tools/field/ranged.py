"""Two-boot single-player proof of bow ranges and staff sidesteps using one stationary, AI-enabled enemy."""
import argparse
import json
import math
from pathlib import Path
import re
import shutil
import time
from uuid import UUID

from PIL import Image

import run
from ore_mining import java_tools
from verify import check, read_table


BASE = run.ROOT / "build/season36/ranged"
KEYS = ("middle", "close_in", "all_ranges", "left", "right", "reverse")
FRAMES = ("01-partial", "02-pierce", "03-chest", "04-transit", "05-middle", "06-far", "07-poem",
          "08-anchor", "09-left", "10-same", "11-reverse", "12-pending", "13-restored")
SHOTS = {"partial": 12, "pierce": 8, "teleport": 27, "middle": 12, "repeat": 12, "far": 24, "near": 8, "pending": 12}
CASTS = ("wall", "splash", "preChest", "broken", "first", "left", "again", "same", "reverseStart", "right")
ORDER = list(SHOTS)[:-1] + list(CASTS) + ["pending"]
# Checkpoints give the attack count so the ammunition and durability audit includes hits between screenshots.
STATES = [("fresh", 0, 0), ("partial", 0, 1), ("pierce", 0, 2), ("chest", 0, 2), ("teleport", 0, 3),
          ("middle", 1, 4), ("stowed", 1, 4), ("repeat", 1, 5), ("far", 1, 6), ("near", 7, 7),
          ("wall", 7, 8), ("splash", 7, 9), ("broken", 7, 11), ("first", 7, 12), ("left", 15, 13),
          ("again", 15, 14), ("same", 15, 15), ("reverseStart", 15, 16), ("right", 63, 17),
          ("pending", 63, 18), ("cold", 63, 18)]
ZERO = (0, 0, 0, 0, 0)
# Only this pre-release lacked the explicit reversed bit and still put the panel behind vanilla chat.
EARLY = "2c5da19df98ace49472c5296ccf7d65350e6b91f393632028bf1baac5a3f2bfb"


def verify_persisted(world, player, team):
    marks = read_table(world / "advancements" / f"{player}.json")
    data = read_table(world / "ftbquests" / f"{team}.snbt")
    check(UUID(data["uuid"]) == team, "Different FTB team")
    for suffix, name in enumerate(KEYS, 0xAB):
        mark = marks.get("absmod:progression/ranged/" + name, {})
        task, quest = f"56D0715C220000{suffix:02X}", f"56D0715C110000{suffix:02X}"
        check(mark.get("done") and "complete" in mark["criteria"] and data["task_progress"].get(task) == 1
              and all(data["completed"].get(key, 0) > 0 for key in (task, quest)), "Missing ranged achievement " + name)
    for key in ("bow", "staff"):
        check(marks["absmod:progression/technique/" + key]["done"], "Missing original trial " + key)
    check(not marks.get("absmod:progression/technique/complete", {}).get("done"), "Granted a third role")


def verify_shots(events):
    arrows = set()
    check(len(events("SHOT")) == len(SHOTS), "Missing bow shots")
    for (name, distance), row in zip(SHOTS.items(), events("SHOT")):
        m = re.fullmatch(fr"{name} uuid=(\S+) full={str(name != 'partial').lower()} pierce={int(name == 'pierce')}", row)
        check(m and UUID(m[1]) not in arrows, "Incorrect arrow " + row)
        arrows.add(UUID(m[1]))
    check(events("ACTION") == [f"{name} range={SHOTS.get(name, 0)} contacts={int(name != 'wall')} "
                               f"secondary={int(name in ('pierce', 'splash'))}" for name in ORDER],
          "Changed attack order or contact count")
    transit, = events("TRANSIT")
    check(transit.startswith("z=") and 8 <= float(transit[2:]) < 23, "Player did not teleport in flight")
    check(events("CONTAINER") == ["chest reset=true", "staff reset=true"], "Missing chest interruptions")
    # The dark staff strikes an excluded no-AI dummy first, then splashes the valid husk.
    contacts = [(name, main) for name in ORDER if name != "wall" for main in (
        (True, False) if name == "pierce" else (False, True) if name == "splash" else (True,))]
    check(len(events("DAMAGE")) == len(contacts), "Missing or repeated real damage")
    ticks = {}
    total = 0.
    for (name, main), row in zip(contacts, events("DAMAGE")):
        m = re.fullmatch(fr"{name} main={str(main).lower()} arrow={str(name in SHOTS).lower()} "
                         r"origin=([\d.]+) actual=([\d.]+) damage=([\d.]+) tick=(\d+)", row)
        check(m and float(m[3]) > 0 and int(m[4]) >= max(ticks.values(), default=0), "Wrong damage source " + row)
        origin = SHOTS.get(name, 0) if main else 14 if name == "pierce" else 0
        check(float(m[1]) == origin, "Wrong horizontal launch distance " + row)
        if name in SHOTS:
            check(float(m[2]) == (21 if name == "teleport" else origin), "Impact range " + row)
        if main:
            ticks[name] = int(m[4])
            total += float(m[3])
    check(ticks["near"] - ticks["middle"] <= 600 and ticks["near"] - ticks["far"] <= 240, "Late bow hits")
    walks = events("WALK")
    check(len(walks) == 5, "Wrong movement count")
    for (first, second, side), row in zip([("preChest", "broken", "left"), ("first", "left", "left"),
                                           ("left", "again", "right"), ("again", "same", "left"),
                                           ("reverseStart", "right", "right")], walks):
        m = re.fullmatch(fr"side={side} dx=(-?[\d.]+) tick=(\d+)", row)
        check(m and 3.4 <= float(m[1]) * (1 if side == "left" else -1) < 5.5
              and ticks[first] < int(m[2]) < ticks[second] <= ticks[first] + 80, "Invalid sidestep " + row)
    check(ticks["right"] - ticks["same"] <= 200, "Late reverse pair")
    return ticks, total


def verify_states(events, reopened, ticks, early):
    expected = STATES[-1:] if reopened else STATES[:-1]
    check(len(events("STATE")) == len(events("LEGACY")) == len(expected), "Incomplete checkpoints")
    latest = None
    for (name, bits, attacks), state, old in zip(expected, events("STATE"), events("LEGACY")):
        actions = ORDER[:attacks]
        bows = sum(n in SHOTS for n in actions)
        dark_bow, dark_staff = int("pierce" in actions), int("splash" in actions)
        wear = f"{bows-dark_bow},{attacks-bows-dark_staff},{dark_bow},{dark_staff}"
        m = re.fullmatch(fr"{name} personal={bits} ftb={bits} arrows={16-bows} wear={wear} mastery=0 "
                         r"bow=([,\d]+) staff=([-\,\d]+) now=(\d+)", state)
        check(m, "Incorrect resources or rewards " + state)
        bow, staff = (tuple(map(int, s.split(","))) for s in (m[1], m[2]))
        now = int(m[3])
        if name in ("pierce", "middle", "stowed", "repeat", "far", "near", "pending"):
            first = "middle" if name in ("middle", "stowed", "repeat", "far", "near") else name
            hit = "middle" if name == "stowed" else name
            mask = {"pierce": 1, "far": 6, "near": 7}.get(name, 2)
            active = 0 if name == "near" else ticks[first] + 600 - now
            extra = ticks[hit] + 240 - now if name == "far" else 0
            check(bow == (1, SHOTS[hit], active, mask, extra), "Unexpected bow clock " + state)
        elif name not in ("wall", "splash"):
            check(bow == ZERO, "Stale bow " + state)
        elif bow != ZERO:
            check(bow == (1, 8, 0, 7, 0) and 0 <= now - ticks["near"] <= 40, "Lingering result " + state)
        if name in ("first", "again", "reverseStart"):
            previous = {"again": "left", "reverseStart": "same"}.get(name)
            check(staff == (2, 0, ticks[name]+80-now, int(previous is not None),
                  ticks[previous]+200-now if previous else 0), "Incorrect anchor or reused cast " + state)
        elif name in ("left", "same", "right"):
            mask = (6 if early else 14) if name == "right" else 5
            check(staff[0] == 2 and staff[2:] == (0, mask, ticks[name]+200-now)
                  and 30 <= staff[1] * (1 if name == "right" else -1) < 55, "Incorrect staff fold " + state)
        else:
            check(staff == ZERO, "Unexpected staff state " + state)
        # The historical four trials use the launch position even across a same-world teleport.
        archery = "2,24,27" if "far" in actions else "1,27,27" if "teleport" in actions else "0,-1,-1"
        wand = sum(n in actions for n in ("broken", "left", "same", "right"))
        match = re.fullmatch(fr"{name} bow={archery} staff={wand},(-?\d+),(-?\d+)", old)
        check(match and (3 <= int(match[1]) <= int(match[2]) <= 5 if wand else match[1] == match[2] == "-1"),
              "Unexpected historical score " + old)
        latest = old.partition(" ")[2]
    return latest


def verify_hud(image, frame):
    """Check the actual closed-chat small-window paint, including the two lit sides of a reversal."""
    pink, aqua, muted = (250, 210, 231), (159, 243, 228), (134, 94, 124)
    expected = {"02-pierce": "100", "05-middle": "010", "06-far": "011", "07-poem": "111",
                "08-anchor": "00", "09-left": "10", "10-same": "10", "11-reverse": "11", "12-pending": "010"}
    done = frame in ("07-poem", "09-left", "10-same", "11-reverse")
    pixel = lambda x, y: image.getpixel((3*x+1, 3*y+1))[:3]
    # Search vertically at the expected x. Reject a stale card even after a container or a dimension reload.
    candidates = [(y, pixel(265, y)) for y in range(32, 178)
                  if pixel(265, y) in (pink, aqua)
                  and all(pixel(x, y+d) == pixel(265, y) for d in (0, 30) for x in (260, 265, 286, 310))]
    if frame not in expected:
        check(not candidates, "Unexpected ranged panel " + frame)
        return
    check(len(candidates) == 1, f"Missing or duplicate ranged HUD in {frame} {candidates}")
    y, edge = candidates[0]
    check(y < 165 and edge == (aqua if done else pink), f"Unexpected chat clearance or panel state {frame} {y}")
    bars = expected[frame]
    for x, flag in zip((265, 286, 305) if len(bars) == 3 else (265, 305), bars, strict=True):
        check(all(pixel(x, y+d) == (aqua if flag == "1" else muted) for d in (14, 15, 16)),
              f"Missing, obscured or wrong bar in {frame} at {x},{y}")
    print("RANGED_HUD", frame, "top=" + str(y), "bars=" + bars)


def verify_log(base, jar, reopened, prior, initial):
    profile = read_table(base / "profile.json")
    check(profile == {p.name: run.digest(p) for p in (base / "mods").glob("*.jar")}
          and profile.get(jar.name) == run.digest(jar), "Different JAR or test dependencies")
    log = run.read(base / ("qa.log" if reopened else "first.log"))
    lines = log.splitlines()

    def events(label):
        key = "RANGED_" + label + " "
        return [line[len(key):] for line in lines if line.startswith(key)]

    check("RANGED_FAIL" not in log and events("PASS") == ["reopen=" + str(reopened).lower()], "Incomplete ranged run")
    identity, = events("OWNER")
    player, team = map(UUID, identity.split(" team="))
    target, = events("TARGET")
    mob, health = target.split(" health=")
    check(events("GRANT") == ([] if reopened else list(KEYS)), "Missing or repeated personal grants")
    if reopened:
        check(not any(events(k) for k in ("SHOT", "ACTION", "DAMAGE", "CONTAINER", "TRANSIT", "WALK")),
              "Unexpected activity on cold boot")
        ticks, total = {}, initial[2]
    else:
        check(float(health) == 600., "Fresh husk did not start at full health")
        ticks, total = verify_shots(events)
    early = profile[jar.name].lower() == EARLY
    record = verify_states(events, reopened, ticks, early)
    if reopened:
        check(initial == (identity, UUID(mob), total, record) and math.isclose(float(health), 600.-total, abs_tol=.01),
              "Different owner, team, target, damage or historical scores after restart")
    folder = (base / "saves" / ("absmod-ranged-" + base.name)) if reopened else (base / "initial")
    verify_persisted(folder, player, team)
    frames = FRAMES[-1:] if reopened else FRAMES[:-1]
    check(events("FRAME") == list(frames), "Missing game screenshots")
    hashes = {}
    for frame in frames:
        path = base / "screenshots" / (frame + ".png")
        with Image.open(path) as image:
            check(image.size == (960, 720), "Unexpected image size")
            image.verify()
        if not early:
            with Image.open(path) as image:
                verify_hud(image, frame)
        hashes[frame] = run.digest(path)
    evidence = base / ("reopen-frames.json" if reopened else "frames.json")
    if prior:
        check(read_table(evidence) == hashes, "Changed screenshots")
    else:
        run.write(evidence, json.dumps(hashes, indent=2) + "\n")
    print("RANGED_PASS", base.name, f"reopen={reopened} goals=6 damage={total:.3f} {record} frames={len(frames)}")
    return identity, UUID(mob), total, record


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path, required=True)
    parser.add_argument("--lang", choices=("zh_cn", "en_us"), default="zh_cn")
    parser.add_argument("--timeout", type=int, default=360)
    actions = parser.add_mutually_exclusive_group()
    actions.add_argument("--compile-only", action="store_true")
    actions.add_argument("--verify")
    args = parser.parse_args()
    if args.verify:
        check(re.fullmatch(r"\d{13}", args.verify), "Bad ranged run ID")
        base = BASE / args.verify
        check(base.resolve() == base and read_table(base / "ranged-test.json") == {"lang": args.lang}, "Different test options")
    else:
        java_tools()
        run.TESTS = BASE
        base = BASE / str(time.time_ns() // 1_000_000)
        check(base.resolve() == base, "Linked test profile")
        libs, classes, cfg = run.prepare("ranged", base, args.jar)
        if args.compile_only:
            return
        run.write(base / "options.txt", run.read(base / "options.txt").replace("lang:zh_cn", "lang:" + args.lang) + "guiScale:3\n")
        run.write(base / "ranged-test.json", json.dumps({"lang": args.lang}, indent=2) + "\n")
    initial = None
    for reopened in (False, True):
        if not args.verify:
            name = "absmod-ranged-" + base.name
            props = ["-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8", "-Dabsmod.rangedField=" + name,
                     "-Dabsmod.rangedLanguage=" + args.lang, "-Dabsmod.rangedReopen=" + str(reopened).lower()]
            code, log = run.launch_client(base, libs, classes, cfg, props, args.timeout)
            for line in log.splitlines():
                if line.startswith("RANGED_"):
                    print(line, flush=True)
            check(code == 0 and "RANGED_FAIL" not in log and "RANGED_PASS" in log, f"See {base / 'qa.log'}")
            if not reopened:
                shutil.copy2(base / "qa.log", base / "first.log")
                for folder in ("playerdata", "advancements", "ftbquests"):
                    shutil.copytree(base / "saves" / name / folder, base / "initial" / folder)
        initial = verify_log(base, args.jar, reopened, bool(args.verify), initial)


if __name__ == "__main__":
    main()
