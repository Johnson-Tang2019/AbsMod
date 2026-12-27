"""Reopen a failed commission timing sample in a new copy and verify automatic quest recovery."""
import argparse
import json
from pathlib import Path
import re
import shutil
import time

import run
from verify import check, read_table


PROBE = run.ROOT / "build/season36/commissionresume"
SESSIONS = run.ROOT / "build/season19/commission"


def fingerprint(folder):
    check(folder.is_dir() and folder.resolve() == folder, "Use an isolated field session")
    result = {}
    for entry in folder.rglob("*"):
        check(not entry.is_symlink() and entry.resolve() == entry, "Linked files are not test data")
        if entry.is_file():
            result[entry.relative_to(folder).as_posix()] = run.digest(entry)
    return result


def marks(save, count):
    personal, = (save / "advancements").glob("*.json")
    team, = (save / "ftbquests").glob("*.snbt")
    raw, ftb = read_table(personal), read_table(team)
    for i, kind in enumerate(("open", "kitchen", "workshop", "hunt", "round", "veteran")):
        key = f"absmod:progression/commissions/{kind}"
        check(raw.get(key, {}).get("done", False) == (i < 5), kind)
        task = f"56D0715C220000{0x58 + i:02X}"
        quest = f"56D0715C110000{0x58 + i:02X}"
        check(ftb["task_progress"].get(task, 0) == int(i < count)
              and all(bool(ftb["completed"].get(k)) == (i < count) for k in (task, quest)), kind)
    return {k: v for k, v in raw.items() if "/commissions/" in k}


def verify(base, source, name):
    original = source / "saves" / name
    state = read_table(base / "source.json")
    check(fingerprint(original) == state["hashes"] and state["world"] == name, "Source changed")
    manifest = read_table(source / "profile.json")
    check(manifest == read_table(base / "profile.json") == fingerprint(base / "mods"), "Different packaged mods")
    check(marks(original, 4) == marks(base / "saves" / name, 5), "Personal progress changed")
    log = run.read(base / "qa.log")
    rows = re.findall(r"(?m)^BOARD_RECOVERY tick=(\d+) ftb=(\d+)$", log)
    check([int(r[1]) for r in rows] in ([15, 31], [31]) and int(rows[-1][0]) <= 65, "Unexpected recovery order")
    check("BOARD_RECOVERED ftb=31 orders=3 crystals=1" in log and "BOARD_RECOVERY_FAIL" not in log,
          "Missing recovery evidence")
    print("COMMISSION_RESUME_PASS", base.name, "events", rows, "round persisted, original untouched")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--source", required=True)
    parser.add_argument("--verify")
    args = parser.parse_args()
    for stamp in filter(None, (args.source, args.verify)):
        check(re.fullmatch(r"[0-9]{13}", stamp), "Only local numeric samples")
    source = SESSIONS / args.source
    name = "absmod-commission-" + source.name
    original = source / "saves" / name
    base = PROBE / (args.verify or str(time.time_ns() // 1_000_000))
    if not args.verify:
        before = fingerprint(original)
        check("FIELD_RESULT vanilla=31 ftb=15 expected=31" in run.read(source / "qa.log"), "Not the failed state")
        marks(original, 4)
        jar, = (source / "mods").glob("absmod-neoforge-*.jar")
        check(fingerprint(source / "mods") == read_table(source / "profile.json"), "Changed test inputs")
        run.TESTS = PROBE
        tools = run.prepare("commissionresume", base, jar, mods_from=source / "mods",
                            quests_from=source / "config/ftbquests/quests")
        run.write(base / "source.json", json.dumps(dict(world=name, hashes=before)) + "\n")
        shutil.copytree(original, base / "saves" / name, ignore=shutil.ignore_patterns("session.lock"))
        shutil.copyfile(source / "options.txt", base / "options.txt")
        code, _ = run.launch_client(base, *tools, ["-Dabsmod.resumeBoard=" + name], 420)
        check(code == 0, "Inspect " + str(base / "qa.log"))
    verify(base, source, name)


if __name__ == "__main__":
    main()
