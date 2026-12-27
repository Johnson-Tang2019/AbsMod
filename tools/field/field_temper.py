"""Exercise server ore harvesting, real four-role kills and crouch confirmation on disposable sky pads."""
import argparse
import json
from pathlib import Path
import re
import time

from PIL import Image
import run
from ore_mining import java_tools
from verify import check, read_table


BASE = run.ROOT / "build/season30/field-temper"
ROLES = ["BLADE", "BOW", "STAFF", "GUN"]
STAMPS = ("sample", "defeat", "complete", "overworld", "nether", "end")
STATES = [
    ("before", "null", 0), ("hold", "SEARCH", 0), ("cancel", "null", 0),
    ("leaving", "SEARCH", 0), ("abroad", "null", 0), ("placed", "SEARCH", 0),
    ("foreign", "SEARCH", 0), ("sample", "DEFEAT", 1), ("outsideTarget", "DEFEAT", 1),
    ("outsideOwner", "DEFEAT", 1), ("kill", "RETURN", 3), ("far", "RETURN", 3),
    ("spare", "RETURN", 3), ("noLens", "RETURN", 3), ("reset", "RETURN", 3), ("blade", "null", 15),
]
FRAMES = [
    "01-active", "02-cancel", "03-sampled", "04-return", "05-spare", "06-partial", "07-clear", "08-all",
]
for role, before, after in zip(ROLES[1:], (15, 31, 63), (31, 63, 63)):
    STATES.extend([("open" + role, "SEARCH", before), ("ore" + role, "DEFEAT", before),
                   ("credit" + role, "RETURN", before), ("end" + role, "null", after)])
    FRAMES.extend(["open-" + role, "hit-" + role])


# Pixel spans are in the unscaled 960 x 720 PNG. GUI scale 3 turns a 19- or 8-unit
# accent into 57 or 24 rows. This checks what was drawn, without private HUD access.
HUD_FRAMES = {
    "hud-01-folded": (False, False, 24),
    "hud-02-debug": (True, False, 0),
    "hud-03-after-debug": (False, False, 24),
    "hud-04-hidden": (False, True, 0),
    "hud-05-after-hide": (False, False, 24),
    "hud-06-expanded": (False, False, 57),
}
HUD_KEYS = [("fold", 313), ("debug-on", 292), ("debug-fold", 313), ("debug-off", 292),
            ("hide-on", 290), ("hidden-fold", 313), ("hide-off", 290), ("expand", 313)]


def check_hud_log(log):
    check(log.count("CAL_HUD_BIND F24 320x240") == log.count("CAL_HUD_RESTORED unbound") == 1,
          "Missing field key registration or restoration")
    keys = re.findall(r"(?m)^CAL_HUD_KEY ([\w-]+) key=(\d+)", log)
    check([(label, int(key)) for label, key in keys] == HUD_KEYS, "Wrong field input sequence")
    states = re.findall(r"(?m)^CAL_HUD_STATE (hud-[\w-]+) debug=(true|false) hidden=(true|false)"
                        r" tick=(\d+) remaining=(\d+)", log)
    check([state[0] for state in states] == list(HUD_FRAMES), "Missing or reordered HUD states")
    frames = re.findall(r"(?m)^PATROL_FRAME (hud-[\w-]+)", log)
    check(frames == list(HUD_FRAMES), "Missing or reordered HUD screenshots")
    deadline, previous = None, 6001
    for name, debug, hidden, tick, left in states:
        check((debug == "true", hidden == "true") == HUD_FRAMES[name][:2], "Bad F3/F1 flags " + name)
        left = int(left)
        limit = int(tick) + left
        check(0 < left < previous and (deadline is None or limit == deadline), "Trial clock changed " + name)
        deadline, previous = limit, left


def check_hud_frame(name, pixels):
    expected = 57 if name == "01-active" else HUD_FRAMES[name][2]
    rows = [y for y in range(15, 90)
            if all(pixels.getpixel((x, y)) == (174, 105, 151) for x in range(21, 27))]
    check(rows == list(range(24, 24 + expected)),
          f"{name}: expected {expected} rose accent rows from y=24, found {len(rows)}")


def inspect(folder, jar, prior, hud_check=False, guard_check=False, arrow_check=False, clock_check=False, realtime=False,
            edge_check=None):
    log = run.read(folder / "qa.log")
    for dep in (folder / "mods").glob("*.jar"):
        if dep.name.startswith("absmod-neoforge-"):
            check(run.digest(dep) == run.digest(jar), "Mismatched artifact")
    check(len(list((folder / "mods").glob("absmod-neoforge-*.jar"))) == 1, "Expected one release")
    rows = re.findall(r"(?m)^CAL_STATE (\w+) phase=(\w+) personal=(\d+) ftb=(\d+)", log)
    if edge_check:
        import verify_trial_edge as edge
        edge.inspect_edge(folder, log, rows, STAMPS, edge_check)
        inspect_frames(folder, prior, edge.FRAMES, {"edge-04-closed", "edge-05-quiet"}, False)
        print("FIELD_EDGE_PASS", folder.name, edge_check, "press=5980 result=complete" if edge_check == "early"
              else "press=5981 result=expired", "ticks=23 kills=1 points=1 frames=5")
        return
    check("PATROL_FAIL" not in log and "CALIBRATION_PASS hits=6" in log and "CAL_GEAR arrows=9 mastery=1,3,1,1" in log,
          f"Incomplete trial {folder.name}")
    if realtime:
        elapsed = re.findall(r"(?m)^CAL_REALTIME ticks=6000 elapsedMs=(\d+)$", log)
        check(len(elapsed) == 1 and int(elapsed[0]) >= 299000, "Missing normal-speed trial evidence")
        print("FIELD_REALTIME", folder.name, "ticks=6000", "elapsedMs=" + elapsed[0])
    states = list(STATES)
    if clock_check:
        states.insert(3, ("timedOut", "null", 0))
        clock = re.findall(r"(?m)^CAL_CLOCK (.*)$", log)
        check(len(clock) == 5 and re.fullmatch(r"input=\d+", clock[0])
              and clock[1] in ("first=0 remaining=6000", "first=1 remaining=5999")
              and clock[2:] == ["age=5999 remaining=1", "age=6000 remaining=none", "age=6001 remaining=none"],
              "Unexpected timer or expiry")
    check(rows == [(name, phase, str(bits), str(bits)) for name, phase, bits in states], "Unexpected quest or phase")
    hits = re.findall(r"(?m)^PATROL_HIT (\w+) role=(\w+) .*? deaths=1 damage=[0-9.]+ parts=\d+ shots=(\d+)", log)
    if guard_check:
        check(log.count("CAL_GUARD wrongPick broken=true phase=SEARCH") == 1
              and log.count("CAL_GUARD duplicate held=30 settle=0 restored=true") == 1, "Missing guard controls")
    if arrow_check:
        paused = re.findall(r"(?m)^CAL_GUARD resumed phase=DEFEAT paused=(\d+)", log)
        check(len(paused) == 1 and int(paused[0]) > 10 and hits[:1] == [("guardEarly", "BOW", "1")], "No delayed shot")
        ordered = ["CAL_GUARD launched phase=SEARCH delayed=true", "CAL_STATE sample phase=DEFEAT", "CAL_GUARD resumed phase=DEFEAT", "PATROL_HIT guardEarly role=BOW", "CAL_GUARD early phase=DEFEAT mastery=1 arrows=12", "PATROL_HIT outsideTarget"]
        check(all(log.count(s) == 1 for s in ordered) and [log.index(s) for s in ordered] == sorted(log.index(s) for s in ordered), "Wrong delayed shot sequence")
        hits = hits[1:]
    check(hits == [("outsideTarget", "BOW", "1"), ("outsideOwner", "BOW", "1")] + [
        ("valid" + name, name, "1" if name in ("BOW", "GUN") else "0") for name in ROLES], "Unexpected hits")
    mines = re.findall(r"(?m)^CAL_MINE (\w+) natural=(\w+) ticks=\d+", log)
    check(mines == [("dawn_opal_ore", "false"), ("ember_silver_ore", "true"), ("deepslate_dawn_opal_ore", "true"),
                    ("ember_silver_ore", "true"), ("star_tide_ore", "true"), ("dawn_opal_ore", "true")], "Mining controls")
    holds = re.findall(r"(?m)^CAL_HOLD partial ticks=(\d+)", log)
    check(len(holds) == 1 and 0 < int(holds[0]) < 20, "No partial hold")
    saved = folder / "saves" / ("absmod-patrol-" + folder.name)
    data, = (saved / "advancements").glob("*.json")
    personal = read_table(data)
    for stamp in STAMPS:
        check(personal.get("absmod:progression/field_temper/" + stamp, {}).get("done") is True, "Missing " + stamp)
    if hud_check:
        check_hud_log(log)
    frames = FRAMES + (list(HUD_FRAMES) if hud_check else [])
    inspect_frames(folder, prior, frames, {"02-cancel", "07-clear", "08-all"}, hud_check)
    print("FIELD_TEMPER_PASS", folder.name, f"states={len(states)} ores=6 kills=6 classes=4 realms=3 quests=6 frames={len(frames)}")
    if guard_check:
        print("FIELD_GUARDS_PASS", folder.name, "wrongPick duplicate" + (" delayedArrow" if arrow_check else ""))
    if hud_check:
        print("FIELD_HUD_PASS", folder.name, "gui=320x240 key=F24 input=8 states=6 stripe=57,24,0,24,0,24,57")


def inspect_frames(folder, prior, frames, hidden, hud_check):
    hashes = {}
    check(set(frames) == {f.stem for f in (folder / "screenshots").glob("*.png")}, "Unexpected frames")
    for name in frames:
        source = folder / "screenshots" / (name + ".png")
        with Image.open(source) as shot:
            check(shot.size == (960, 720), "Wrong frame size")
            # The two-pixel rose bar starts one GUI pixel inside the panel. No image is modified.
            pixels = shot.convert("RGB")
            active = name not in hidden
            if hud_check and (name in HUD_FRAMES or name == "01-active"):
                check_hud_frame(name, pixels)
                active = name not in ("hud-02-debug", "hud-04-hidden")
            found = any(pixels.getpixel((x, y)) == (174, 105, 151)
                        for x in range(21, 27) for y in range(24, 81))
            check(found == active, "Card mismatch " + name)
        hashes[name] = run.digest(source)
    record = folder / "frames.json"
    if prior:
        check(hashes == read_table(record), "Altered screenshot collection")
    else:
        run.write(record, json.dumps(hashes, indent=2) + "\n")


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--jar", required=True, type=Path)
    parser.add_argument("--lang", choices=("zh_cn", "en_us"), default="zh_cn")
    parser.add_argument("--timeout", type=int, default=600)
    clock = parser.add_mutually_exclusive_group()
    clock.add_argument("--clock-check", action="store_true", help="Sprint the server through a 6000-tick timeout")
    clock.add_argument("--real-time", action="store_true", help="Wait through the same timeout at normal server speed")
    clock.add_argument("--edge-check", choices=("early", "late"),
                       help="One controlled return at tick 5980 (success) or 5981 (expiry) in a fresh world")
    parser.add_argument("--hud-check", action="store_true",
                        help="Also test the temporary F24 fold binding and hidden F3/F1 input at 320 x 240")
    parser.add_argument("--guard-check", action="store_true", help="Break natural opal with stone and reject a second copy of the returning weapon")
    parser.add_argument("--arrow-check", action="store_true", help="Include guard checks and delay one real arrow across the first harvest by pausing only its server ticks")
    action = parser.add_mutually_exclusive_group()
    action.add_argument("--compile-only", action="store_true")
    action.add_argument("--verify")
    args = parser.parse_args()
    if args.edge_check and (args.hud_check or args.guard_check or args.arrow_check):
        parser.error("--edge-check runs a separate single-blade trial without HUD/guard/arrow checks")
    args.clock_check |= args.real_time
    if args.verify:
        check(re.fullmatch(r"\d{13}", args.verify), "Expected a session id")
        inspect(BASE / args.verify, args.jar, True, args.hud_check, args.guard_check or args.arrow_check, args.arrow_check,
                args.clock_check, args.real_time, args.edge_check)
        return
    java_tools()
    run.TESTS = BASE
    base = BASE / str(time.time_ns() // 1_000_000)
    check(base.resolve() == base, "Linked test directory")
    libs, classes, cfg = run.prepare("patrol", base, args.jar)
    if args.compile_only:
        return
    options = run.read(base / "options.txt").replace("lang:zh_cn", "lang:" + args.lang)
    run.write(base / "options.txt", options + "guiScale:3\n")
    props = ["-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8", f"-Dabsmod.patrolField=absmod-patrol-{base.name}",
             f"-Dabsmod.patrolLanguage={args.lang}", "-Dabsmod.patrolReopen=false", "-Dabsmod.fieldTemperTest=true",
             "-Dabsmod.patrolGun=true", "-Dabsmod.patrolJournal=true"]
    if args.edge_check:
        props.append("-Dabsmod.fieldTemperEdge=" + args.edge_check)
    if args.real_time:
        props.append("-Dabsmod.fieldTemperRealtime=true")
    if args.clock_check:
        props.append("-Dabsmod.fieldTemperClockTest=true")
    if args.hud_check:
        props.append("-Dabsmod.fieldTemperHudTest=true")
    if args.guard_check or args.arrow_check:
        props.append("-Dabsmod.fieldTemperGuardTest=true")
    if args.arrow_check:
        props.append("-Dabsmod.fieldTemperArrowTest=true")
    code, _ = run.launch_client(base, libs, classes, cfg, props, args.timeout)
    for line in run.read(base / "qa.log").splitlines():
        if line.startswith(("CAL_", "PATROL_FAIL", "PATROL_HIT", "CALIBRATION_")):
            print(line, flush=True)
    check(code == 0, f"See {base / 'qa.log'}")
    inspect(base, args.jar, False, args.hud_check, args.guard_check or args.arrow_check, args.arrow_check,
            args.clock_check, args.real_time, args.edge_check)


if __name__ == "__main__":
    main()
