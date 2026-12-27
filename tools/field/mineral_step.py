"""Verify a disposable 1.21.1 survival run, all three personal styles and four real weapon follow-ups."""
import argparse
import gzip
import json
from pathlib import Path
import re
import shutil
import time
from uuid import UUID

from PIL import Image

import run
from ore_mining import java_tools
from verify import check, read_table


BASE = run.ROOT / "build/season31/mineral-step"
TRIAL = ("sample", "defeat", "complete", "overworld", "nether", "end")
STEPS = ("first", "dawn", "ember", "tide", "complete", "follow_up")
MENU = [
    ("01-locked", 0, 0), ("rejected", 0, 0), ("02-overworld", 0, 1), ("03-nether", 0, 3), ("04-end", 0, 7),
    ("05-dawn", 1, 7), ("07-switch", 1, 7), ("08-ember", 2, 7), ("10-after-bow", 2, 7),
    ("11-tide", 3, 7), ("13-disable", 3, 7), ("14-off", 0, 7), ("15-backstep", 2, 7),
    ("17-change", 2, 7), ("18-blade", 1, 7),
]
MOVES = [("06-forward", 1, 1), ("09-left", 2, 2), ("12-leap", 3, 3),
         ("16-gun", 4, 2), ("19-blade", 1, 1), ("20-save", 1, 1)]
FRAMES = sorted([n for n, _, _ in MENU if n != "rejected"] + [n for n, _, _ in MOVES])
COLORS = {1: (237, 141, 171), 2: (237, 151, 125), 3: (182, 154, 225)}
STATES = [("fresh", 0, 0), ("trial0", 15, 0), ("trial1", 31, 0), ("trial2", 63, 0),
          ("invalid", 63, 0), ("otherBlade", 63, 3), ("bow", 63, 39), ("staff", 63, 63),
          ("gun", 63, 63), ("blade", 63, 63)]


def verify_combat(events):
    mines = events("MINE")
    ores = ("dawn_opal_ore", "ember_silver_ore", "star_tide_ore")
    check(len(mines) == 3 and all(re.fullmatch(ore + r" natural=true ticks=[1-9]\d*", line)
                                for ore, line in zip(ores, mines)), "Three different ore breaks required")
    check(events("TRIAL") == [f"{ore} {step}" for ore in ("OPAL", "SILVER", "TIDE")
                              for step in ("SEARCH", "DEFEAT", "RETURN")], "Missing field stages")
    expected = [("trial0", 1, 0), ("trial1", 1, 1), ("trial2", 1, 2), ("otherBlade", 0, 0),
                ("bow", 2, 0), ("staff", 3, 0), ("gun", 4, 0), ("originalBlade", 1, 3)]
    hits = events("HIT")
    check(len(hits) == len(expected), "Expected eight credited opponents")
    for line, (name, slot, before) in zip(hits, expected):
        match = re.fullmatch(fr"{name} slot={slot} deaths=1 parts=[1-9]\d* damage=([0-9.]+) "
                             fr"points={before}->{before+1} before=(\d+) after=(\d+)", line)
        check(match and float(match[1]) > 0, f"Wrong mastery or death count {line}")
        pending, final = int(match[2]), int(match[3])
        if name.startswith("trial"):
            check(pending == final == 0, "Unexpected pursuit during calibration")
        else:
            check(0 < pending <= 60 and (0 < final < pending if slot == 0 else final == 0), "Pursuit " + name)
    expected = [f"field_temper/{name}" for name in TRIAL]
    expected.extend(f"mineral_step/{name}" for name in ("first", "dawn", "ember", "follow_up", "tide", "complete"))
    check(events("GRANT") == expected, "Unexpected or duplicate personal credit")


def verify_motion(events):
    impulses = events("IMPULSE")
    check(len(impulses) == 3, "Missing initial server impulse")
    for mode, (vx, vz) in enumerate([(0, .78), (.68, 0), (-.30, 0)], 1):
        row = re.fullmatch(fr"mode={mode} slot={mode} vx=(-?[\d.]+) vy=(-?[\d.]+) vz=(-?[\d.]+) "
                           fr"fire={40 if mode == 2 else 0} fall={40 if mode == 3 else 0} cd=120 follow=60",
                           impulses[mode - 1])
        check(row and float(row[1]) == vx and float(row[3]) == vz and (mode != 3 or float(row[2]) == .53),
              "Wrong speed, direction, cooldown or potion " + impulses[mode - 1])
    moves = events("MOVED")
    check(len(moves) == len(MOVES), "Missing actual movement")
    ends = []
    for line, (name, slot, mode) in zip(moves, MOVES):
        row = re.fullmatch(fr"{name} slot={slot} mode={mode} dx=(-?[\d.]+) dy=(-?[\d.]+) dz=(-?[\d.]+) "
                           r"cd=(\d+) follow=(\d+) ready=(\d+)", line)
        check(row and 90 < int(row[4]) <= 120 and int(row[5]) == int(row[4]) - 60, "No real 60-tick window " + name)
        x, y, z = map(float, row.groups()[:3])
        if mode == 1:
            check(z > .6 and abs(x) < .05, "Forward dash drift")
        elif mode == 2:
            check(x > .55 if slot == 2 else z < -.55, "Wrong side or backward dodge")
        else:
            check(y > .4 and x < -.2, "Missing lift or rightward travel")
        ends.append(int(row[6]))
    check(all(b - a >= 120 for a, b in zip(ends, ends[1:])), "Shortened recovery")
    negatives = events("REJECT")
    check(negatives[:5] == [f"{name} cd=0 ready=0" for name in ("off", "untempered", "duplicate", "blocked", "airborne")]
          and len(negatives) == 7, "Missing eligibility controls")
    for line, name in zip(negatives[5:], ("switched", "changedStyle")):
        check(re.fullmatch(fr"{name} cd=[1-9]\d* ready={ends[0]}", line), "Cooldown changed " + name)
    return ends[-1]


def verify_frames(base, reopen, wide, prior):
    names = ["21-reopen", "22-retained"] if reopen else FRAMES
    mode = {name: (slot, style) for name, slot, style in MOVES}
    mode["21-reopen"] = (1, 1)
    w, h = (440, 272) if wide else (320, 240)
    hashes = {}
    for name in names:
        path = base / "screenshots" / (name + ".png")
        with Image.open(path) as image:
            check(image.size == (w * 3, h * 3), "Unexpected display size")
            pixels = image.convert("RGB")
            if name in mode:
                slot, style = mode[name]
                width = min(94, w // 2 - 125)
                x = w // 2 - 121 - width if slot == 4 else w // 2 + 121
                for y in (h - 29, h - 4):
                    count = sum(pixels.getpixel((n * 3 + 1, y * 3 + 1)) == COLORS[style]
                                for n in range(x + 1, x + width - 1))
                    check(count >= width - 5, f"Missing or obscured HUD edge {name} row {y}: {count}")
            else:
                x, y = (w - 306) // 2, (h - 226) // 2
                for i, color in COLORS.items():
                    check(pixels.getpixel(((x+10)*3+1, (y+30+i*38)*3+1)) == color, f"Missing palette row {i} in {name}")
        hashes[name] = run.digest(path)
    record = base / ("reopen-frames.json" if reopen else "frames.json")
    if prior:
        check(read_table(record) == hashes, "Screenshot collection changed")
    else:
        run.write(record, json.dumps(hashes, indent=2) + "\n")


def verify_save(folder, owner, team, deadline):
    p = read_table(folder / "advancements" / (owner + ".json"))
    f = read_table(folder / "ftbquests" / (team + ".snbt"))
    check(UUID(f["uuid"]) == UUID(team), "Different saved quest team")
    for route, names, start in (("field_temper", TRIAL, 0x8D), ("mineral_step", STEPS, 0x93)):
        for suffix, name in enumerate(names, start):
            row = p.get("absmod:progression/" + route + "/" + name, {})
            check(row.get("done") is True and "complete" in row.get("criteria", {}), "Missing mark " + name)
            task, quest = f"56D0715C220000{suffix:02X}", f"56D0715C110000{suffix:02X}"
            check(f["task_progress"].get(task) == 1 and all(f["completed"].get(k, 0) > 0 for k in (task, quest)),
                  "Wrong FTB completion " + name)
    data = gzip.decompress((folder / "playerdata" / (owner + ".dat")).read_bytes())
    check(b"absmod:mineral_step\x00\x04dawn" in data
          and b"absmod:mineral_step_ready" + deadline.to_bytes(8, "big") in data, "Missing preference or recovery deadline")


def verify(base, jar, reopen, wide, prior, initial=None):
    manifest = read_table(base / "profile.json")
    check(manifest == {p.name: run.digest(p) for p in (base / "mods").glob("*.jar")}
          and manifest.get(jar.name) == run.digest(jar), "Different jar or dependencies")
    log = run.read(base / ("qa.log" if reopen else "first.log"))
    lines = log.splitlines()

    def events(name):
        key = "STEP_" + name + " "
        return [line[len(key):] for line in lines if line.startswith(key)]

    check("STEP_FAIL" not in log and events("PASS") == [f"reopen={str(reopen).lower()}"], "Incomplete step test")
    identity, = events("OWNER")
    owner, team = identity.split(" team=")
    check(events("FRAME") == (["21-reopen", "22-retained"] if reopen else FRAMES), "Wrong captures")
    menus = [("22-retained", 1, 7)] if reopen else MENU
    check(events("MENU") == [f"{n} selected={s} mask={m}" for n, s, m in menus], "Unexpected picker state")
    states = [("reopen", 63, 63)] if reopen else STATES
    check(events("STATE") == [f"{n} field={f} personal={m} ftb={m}" for n, f, m in states], "Wrong marks")
    final, = events("FINAL")
    result = re.fullmatch(r"mode=1 cd=(\d+) follow=(\d+) ready=(\d+) grants=(\d+) arrows=11", final)
    check(result and int(result[4]) == (0 if reopen else 12), "Missing final evidence")
    deadline = int(result[3])
    gear = events("GEAR")
    check(len(gear) == 5, "Missing gear check")
    ids = set()
    for slot, count in enumerate((1, 4, 1, 1, 1)):
        entry = re.fullmatch(fr"slot={slot} id=([0-9a-f-]{{36}}) kills={count} points={count}", gear[slot])
        check(entry, "Extra mastery " + gear[slot])
        ids.add(UUID(entry[1]))
    check(len(ids) == 5, "Repeated identity")
    if reopen:
        login, = events("LOGIN")
        start = re.fullmatch(r"time=(\d+) ready=(\d+) cd=(\d+) follow=0 mode=1", login)
        check(start and 0 < int(start[3]) <= 120 and int(start[1]) + int(start[3]) == deadline == int(start[2]),
              "Recovery deadline lost at the actual server login")
        restored, = events("REOPEN")
        row = re.fullmatch(r"time=(\d+) ready=(\d+) cd=(\d+) follow=0", restored)
        check(row and int(row[1]) >= int(start[1]) and int(row[3]) == max(0, deadline - int(row[1]))
              and deadline == int(row[2]) and int(result[1]) == int(result[2]) == 0
              and not events("GRANT") and not events("HIT")
              and (identity, gear, deadline) == initial, "Session overlap or recovery reset")
        client, = events("CLIENT")
        shown = re.fullmatch(r"time=(\d+) cd=(\d+) hud=(\d+)", client)
        check(shown and int(shown[1]) >= int(row[1]) and int(shown[2]) == max(0, deadline - int(shown[1]))
              and int(shown[3]) <= int(start[3]), "Invalid client recovery at load")
        # A paused client used to display time long after server expiry on rejoin.
        # Allow one network round trip, but never hide a stale timer in a ready-state screenshot.
        if int(shown[1]) >= deadline + 4:
            check(int(shown[3]) == 0, "Client still shows cooldown after confirmed server expiry")
    else:
        verify_combat(events)
        check(verify_motion(events) == deadline and 0 < int(result[2]) == int(result[1]) - 60, "No active window on save")
    path = base / "saves" / ("absmod-steps-" + base.name) if reopen else base / "initial"
    verify_save(path, owner, team, deadline)
    verify_frames(base, reopen, wide, prior)
    print("MINERAL_STEP_PASS", base.name, "reopen=" + str(reopen), "frames=" + str(len(events("FRAME"))),
          "goals=12", "ready=" + str(deadline))
    return identity, gear, deadline


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", required=True, type=Path)
    parser.add_argument("--lang", choices=("zh_cn", "en_us"), default="zh_cn")
    parser.add_argument("--wide", action="store_true", help="Use 440 x 272 instead of 320 x 240 GUI units")
    parser.add_argument("--reopen", action="store_true", help="Launch the same isolated world again during recovery")
    parser.add_argument("--timeout", type=int, default=450)
    actions = parser.add_mutually_exclusive_group()
    actions.add_argument("--compile-only", action="store_true")
    actions.add_argument("--verify")
    args = parser.parse_args()
    settings = {"lang": args.lang, "wide": args.wide, "reopen": args.reopen}
    if args.verify:
        check(re.fullmatch(r"\d{13}", args.verify), "Expected a local mineral step session")
        base = BASE / args.verify
        check(base.resolve() == base and read_table(base / "step-test.json") == settings, "Different test options")
    else:
        java_tools()
        run.TESTS = BASE
        base = BASE / str(time.time_ns() // 1_000_000)
        check(base.resolve() == base, "Linked test profile")
        libs, classes, cfg = run.prepare("mineralstep", base, args.jar)
        if args.compile_only:
            return
        options = run.read(base / "options.txt").replace("lang:zh_cn", "lang:" + args.lang)
        run.write(base / "options.txt", options + "guiScale:3\n")
        run.write(base / "step-test.json", json.dumps(settings, indent=2) + "\n")
    initial = None
    for reopen in ([False, True] if args.reopen else [False]):
        if not args.verify:
            name = "absmod-steps-" + base.name
            props = ["-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8", f"-Dabsmod.mineralStepField={name}",
                     f"-Dabsmod.stepLanguage={args.lang}", "-Dabsmod.stepWide=" + str(args.wide).lower(),
                     "-Dabsmod.stepReopen=" + str(reopen).lower()]
            code, log = run.launch_client(base, libs, classes, cfg, props, args.timeout)
            for line in log.splitlines():
                if line.startswith("STEP_"):
                    print(line, flush=True)
            check(code == 0 and "STEP_FAIL" not in log and "STEP_PASS" in log, f"See {base / 'qa.log'}")
            if not reopen:
                shutil.copy2(base / "qa.log", base / "first.log")
                for folder in ("playerdata", "advancements", "ftbquests"):
                    shutil.copytree(base / "saves" / name / folder, base / "initial" / folder)
        initial = verify(base, args.jar, reopen, args.wide, bool(args.verify), initial)


if __name__ == "__main__":
    main()
