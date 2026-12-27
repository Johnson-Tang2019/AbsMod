"""Singleplayer return checks using one new flat save and a complete client restart."""

import argparse
import json
from pathlib import Path
import re
import shutil
import time

import run

BASE = run.ROOT / "build/season20/waypoint"
CASES = {
    "mark": "NO_MARK CREATIVE BURNING FIRST REPLACE NO_CROSSING TWO_MARKS TOO_FAR".split(),
    "return": ("UNLOADED GUIDE NAMED HOT HEAD BORDER RELEASE MOVE COST HURT COMBAT "
               "VETO REDIRECT RECHECK SUCCESS SAVED_LOCK").split(),
}
HINTS = {
    "mark": set("mode stand missing marked replaced far".split()),
    "return": set("unloaded guide pearl unsafe border interrupted combat denied hold success cooldown".split()),
}
VIEWS = {"mark": ["marked"], "return": ["guide", "veto", "holding", "returned"]}


def check(ok, cause):
    if not ok:
        raise AssertionError(cause)


def observations(path):
    """Read only test records. Windows can mix UTF-8 game logs with legacy console output."""
    lines = []
    for raw in path.read_bytes().splitlines():
        if not raw.startswith(b"WAYPOINT_"):
            continue
        try:
            lines.append(raw.decode("utf-8"))
        except UnicodeDecodeError:
            check(raw.startswith(b"WAYPOINT_HINT "), "Invalid waypoint record")
            lines.append(raw.decode("gb18030"))
    return "\n".join(lines)


def audit_log(phase, log):
    check("WAYPOINT_FAIL" not in log and "WAYPOINT_CLOSED" in log
          and f"WAYPOINT_PASS {phase}" in log, f"Incomplete {phase} run")
    cases = []
    for key in CASES[phase]:
        cost = 0 if key in {"NAMED", "COST"} else 2 if key in {"SUCCESS", "SAVED_LOCK"} else 3
        event = int(key in {"VETO", "REDIRECT", "RECHECK", "SUCCESS"})
        success = str(key in {"SUCCESS", "SAVED_LOCK"}).lower()
        cases.append(f"WAYPOINT_CASE {key} pearls={cost} event={event} returned={success}")
    check([line for line in log.splitlines() if line.startswith("WAYPOINT_CASE ")] == cases,
          f"Unexpected return checks during {phase}")
    hints = re.findall(r"^WAYPOINT_HINT waypoint\.absmod\.([a-z_]+) (.*)$", log, re.M)
    missing = HINTS[phase] - {key for key, _ in hints}
    check(not missing and all("waypoint.absmod." not in text for _, text in hints),
          f"Missing or untranslated prompts {missing}")
    if phase == "return":
        held = re.findall(r"^WAYPOINT_HELD ticks=(\d+) requests=1 other=true$", log, re.M)
        blocked = re.findall(r"^WAYPOINT_INPUT blocked=(\d+) swings=0$", log, re.M)
        check(len(held) == len(blocked) == 1 and int(held[0]) >= 104 and int(blocked[0]) > 0,
              "Unexpected shuttle retry, blocked switch or extra hand animation")
        check(any(key == "guide" and "西" in text and "80" in text and "同高" in text
                  for key, text in hints), "Wrong bearing, distance or elevation")
    check(re.findall(r"^WAYPOINT_VIEW (\w+)$", log, re.M) == VIEWS[phase], "Missing views")
    owners = re.findall(r"^WAYPOINT_OWNER ([0-9a-f-]{36})$", log, re.M)
    check(len(owners) == 1, "Expected one player")
    return owners[0]


def verify(session, jar):
    check(re.fullmatch(r"\d{13}", session), "Use the numeric waypoint session ID")
    folder = BASE / session
    profile = json.loads(run.read(folder / "profile.json"))
    check(profile == {file.name: run.digest(file) for file in (folder / "mods").glob("*.jar")},
          "Changed game profile")
    check(not jar or profile.get(jar.name) == run.digest(jar), "Different game build")
    owners = set()
    for phase in CASES:
        owners.add(audit_log(phase, observations(folder / f"{phase}.log")))
        for view in VIEWS[phase]:
            check((folder / "screenshots" / f"{view}.png").stat().st_size > 5000, f"Missing image {view}")
    save = folder / "saves" / f"absmod-waypoint-{session}"
    owner, = (save / "advancements").glob("*.json")
    check(owners == {owner.stem}, "Player changed at restart")
    earned = json.loads(run.read(owner))
    for name in ("mark", "return"):
        goal = earned[f"absmod:progression/survey/{name}"]
        check(goal["done"] and "complete" in goal["criteria"], f"Missing personal goal {name}")
    print("WAYPOINT_CHECKED", session, "one player, restart, 24 checks, 5 views, two personal goals")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path)
    parser.add_argument("--timeout", type=int, default=600, help="Seconds allowed per client process")
    action = parser.add_mutually_exclusive_group()
    action.add_argument("--verify", metavar="SESSION")
    action.add_argument("--compile-only", action="store_true")
    args = parser.parse_args()
    if args.verify:
        verify(args.verify, args.jar)
        return
    run.TESTS = BASE
    folder = BASE / str(time.time_ns() // 1_000_000)
    libs, classes, cfg = run.prepare("waypoint", folder, args.jar)
    if args.compile_only:
        return
    config = run.read(folder / "options.txt").replace("renderDistance:6", "renderDistance:2")
    config = config.replace("simulationDistance:6", "simulationDistance:5")
    run.write(folder / "options.txt", config + "guiScale:3\n")
    for phase in CASES:
        props = ["-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8",
                 f"-Dabsmod.waypointField=absmod-waypoint-{folder.name}",
                 f"-Dabsmod.waypointReturn={str(phase == 'return').lower()}"]
        code, _ = run.launch_client(folder, libs, classes, cfg, props, args.timeout)
        path = folder / f"{phase}.log"
        shutil.copy2(folder / "qa.log", path)
        log = observations(path)
        for line in log.splitlines():
            if line.startswith("WAYPOINT_"):
                print(line, flush=True)
        check(code == 0, f"See {path}")
        audit_log(phase, log)
    verify(folder.name, args.jar)


if __name__ == "__main__":
    main()
