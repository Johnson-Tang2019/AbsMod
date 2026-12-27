"""Isolated three-dimensional survey treks on controlled samples, with a complete client restart."""

import argparse
import json
from pathlib import Path
import re
import shutil
import time

import run

BASE = run.ROOT / "build/season21/trek"
GOALS = ("opal", "silver", "tide")
CASES = {
    "first": ("ORDINARY NO_SCAN SIGNAL_23 SIGNAL_97 MINE_23 OFFSET_6 OTHER PLACED MOVED MINE_97 MISSING".split()),
    "reopen": "OUTSIDE OPAL REOPEN_MISSING SILVER TIDE REPEAT".split(),
}
HINTS = {
    "first": set("depart seek filter near far heard dig unheard gathered missing abandoned".split()),
    "reopen": set("dig gathered missing heard completed repeat".split()),
}
VIEWS = {"first": ["survey", "missing"], "reopen": ["opal", "silver", "tide", "repeat"]}
# These are squared 3D distances from the camp to the target and to the lens user respectively.
DAWN, DEEP, SILVER, TIDE = "dawn_opal_ore", "deepslate_dawn_opal_ore", "ember_silver_ore", "star_tide_ore"
SIGNALS = {
    "first": [(DAWN, 576, 484), (DAWN, 529, 625), (DAWN, 9409, 9025), (DAWN, 576, 484),
              ("cherry_ore", 545, 516), (DAWN, 576, 516), (SILVER, 9216, 9604)],
    "reopen": [(TIDE, 9216, 9476), (TIDE, 576, 484)],
}
MINES = {
    "first": [(DAWN, 576)] * 3 + [(DAWN, 9216), (DAWN, 529), (DAWN, 900), ("cherry_ore", 625),
                                (DAWN, 625), (DAWN, 625), (SILVER, 9409), (SILVER, 9216)],
    "reopen": [(DEEP, 825), (TIDE, 9216), (TIDE, 576)],
}


def check(ok, cause):
    if not ok:
        raise AssertionError(cause)


def observations(path):
    """Read only test records. Windows can mix UTF-8 game logs with legacy console output."""
    lines = []
    for raw in path.read_bytes().splitlines():
        if not raw.startswith(b"TREK_"):
            continue
        try:
            lines.append(raw.decode("utf-8"))
        except UnicodeDecodeError:
            check(raw.startswith(b"TREK_HINT "), "Invalid trek record")
            lines.append(raw.decode("gb18030"))
    return "\n".join(lines)


def audit_log(phase, log):
    first = phase == "first"
    lines = log.splitlines()

    def records(kind):
        return [line for line in lines if line.startswith(f"TREK_{kind} ")]

    passed = "reopen=false personal=0 ftb=0" if first else "reopen=true personal=7 ftb=3"
    check("TREK_FAIL" not in log and lines[-1:] == ["TREK_CLOSED"]
          and records("PASS") == [f"TREK_PASS {passed}"], f"Incomplete {phase} run")
    owners = re.findall(r"^TREK_OWNER ([0-9a-f-]{36})$", log, re.M)
    check(len(owners) == 1, "Expected one player")
    check(records("GRANT") == ([] if first else [
        f"TREK_GRANT absmod:progression/trek/{name} for={owners[0]}" for name in GOALS
    ]), "Missing, repeated or misdirected award")
    check(records("SNAPSHOT") == ["TREK_SNAPSHOT opal=2 silver=3 tide=1"], "Wrong saved survey stages")
    stock = "deposit=true saved=2 offhand=0" if first else "deposit=false saved=0 offhand=2"
    check(records("LOCKER") == [f"TREK_LOCKER {stock}"], "Wrong silver in the locker")
    check(records("SCAN") == [f"TREK_SCAN {ore} distance2={distance} player2={user}"
                               for ore, distance, user in SIGNALS[phase]], "Wrong signal geometry")
    mines = []
    for i, (ore, distance) in enumerate(MINES[phase]):
        placed, silk = first and i == 7, not first and i == 1
        product = ore if silk else {DAWN: "dawn_opal", DEEP: "dawn_opal", "cherry_ore": "cherry_crystal",
                                    SILVER: "raw_ember_silver", TIDE: "star_tide_crystal"}[ore]
        mines.append(f"TREK_MINED {ore} placed={str(placed).lower()} silk={str(silk).lower()} "
                     f"distance2={distance} drop=absmod:{product}")
    check(records("MINED") == mines, "Wrong mineral, distance, placement or tool")
    reports = []
    previous = 0
    for case in CASES[phase]:
        after = {"OPAL": 1, "SILVER": 3, "TIDE": 7}.get(case, previous)
        x = {"MOVED": 1008, "OUTSIDE": 1004, "OPAL": 1003}.get(case, 1000)
        reports.append(f"TREK_REPORT {case} before={previous} after={after} unchanged=true at={x}, 174, 1000")
        previous = after
    check(records("REPORT") == reports, f"Unexpected hand-ins during {phase}")
    hints = re.findall(r"^TREK_HINT trek\.absmod\.([a-z_]+) (.*)$", log, re.M)
    keys = [key for key, _ in hints]
    missing = HINTS[phase] - set(keys)
    check(not missing and "unavailable" not in keys and all(text and ".absmod." not in text
          and "\ufffd" not in text and "%s" not in text and "$s" not in text
          and re.search(r"[\u4e00-\u9fff]", text) for _, text in hints), f"Missing or untranslated prompts {missing}")
    check(keys.count("completed") == (0 if first else 3) and keys.count("repeat") == (0 if first else 1),
          "Unexpected success messages")
    check(re.findall(r"^TREK_VIEW (\w+)$", log, re.M) == VIEWS[phase], "Missing views")
    return owners[0]


def verify(session, jar):
    check(re.fullmatch(r"\d{13}", session), "Use the numeric trek session ID")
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
    save = folder / "saves" / f"absmod-trek-{session}"
    owner, = (save / "advancements").glob("*.json")
    check(owners == {owner.stem}, "Player changed at restart")
    earned = json.loads(run.read(owner))
    for name in GOALS:
        goal = earned[f"absmod:progression/trek/{name}"]
        check(goal["done"] and "complete" in goal["criteria"], f"Missing personal goal {name}")
    print("TREK_CHECKED", session, "one player, restart, 17 hand-ins, 9 lens uses, 14 harvests, 6 views, 3 personal and FTB goals")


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
    libs, classes, cfg = run.prepare("trek", folder, args.jar)
    if args.compile_only:
        return
    config = run.read(folder / "options.txt")
    run.write(folder / "options.txt", config + "guiScale:3\n")
    for phase in CASES:
        props = ["-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8",
                 f"-Dabsmod.trekField=absmod-trek-{folder.name}",
                 f"-Dabsmod.trekReopen={str(phase == 'reopen').lower()}"]
        code, _ = run.launch_client(folder, libs, classes, cfg, props, args.timeout)
        path = folder / f"{phase}.log"
        shutil.copy2(folder / "qa.log", path)
        log = observations(path)
        for line in log.splitlines():
            if line.startswith("TREK_"):
                print(line, flush=True)
        check(code == 0, f"See {path}")
        audit_log(phase, log)
    verify(folder.name, args.jar)


if __name__ == "__main__":
    main()
