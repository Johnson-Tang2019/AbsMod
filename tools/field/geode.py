"""Test the Aurora Geode in a new integrated world, restart it and check saved personal progress."""

import argparse
import json
from pathlib import Path
import re
import shutil
import time

import run
from verify import check, read_table


EXPECTED = {
    "initial": {
        "empty": "status", "empty-hand": "fuel", "creative": "mode", "block": "air",
        "stronger": "active", "denied-first": "cancelled", "denied-second": "cancelled",
        "swap": "cancelled", "dawn": "success", "cooldown": "wait", "waiting": "status",
    },
    "reopen": {
        "reloaded": "status", "duplicate": "active", "arena": "arena", "ember": "success",
        "star": "success", "all": "status", "repeat": "success",
    },
}
MASKS = {
    "initial": {"initial": 0, "offhand": 0, "empty": 0, "creative": 0, "block": 0, "stronger": 0,
                "DENY_FIRST": 0, "DENY_SECOND": 0, "SWAP": 0, "dawn": 1, "cooldown": 1},
    "reopen": {"reload": 1, "duplicate": 1, "arena": 1, "ember": 3, "star": 15, "repeat": 15},
}
MILESTONES = ("dawn", "ember", "star", "aurora")


def world(base):
    return base / "saves" / ("absmod-geode-" + base.name)


def advancement_file(base):
    record, = (world(base) / "advancements").glob("*.json")
    return record


def personal(path):
    data = read_table(path)
    return sum(1 << index for index, key in enumerate(MILESTONES)
               if data.get("absmod:progression/survey/" + key, {}).get("done", False))


def verify(base, jar):
    from PIL import Image

    actual = {file.name: run.digest(file) for file in (base / "mods").glob("*.jar")}
    check(actual == read_table(base / "profile.json"), "Changed test package or dependencies")
    if jar:
        check(actual.get(jar.name) == run.digest(jar), "Wrong candidate")
    deadline = int(run.read(base / "geode-ready.txt"))
    open_quests = completed = 0
    for phase, messages in EXPECTED.items():
        log = (base / (phase + ".log")).read_text("utf-8-sig", errors="replace")
        check("FIELD_FAIL" not in log and f"FIELD_PASS geode={phase} original={deadline}" in log,
              f"Incomplete {phase} pass")
        records = re.findall(r"(?m)^GEODE_MESSAGE ([\w-]+) key=(\w+) text=(.+)$", log)
        check([(name, key) for name, key, _ in records] == list(messages.items()), f"{phase} responses")
        check(all(".absmod." not in text for _, _, text in records), "Untranslated feedback")
        awards = re.findall(r"(?m)^GEODE_EARN (\w+)$", log)
        check(awards == (["dawn"] if phase == "initial" else ["ember", "star", "aurora"]), "Duplicate award")
        probes = re.findall(r"(?m)^GEODE_PROBE (\w+)$", log)
        expected_probes = ["DENY_FIRST", "DENY_SECOND", "SWAP", "REENTER"] if phase == "initial" else []
        check(probes == expected_probes, "Incomplete failure injection")
        checks = re.findall(r"(?m)^GEODE_CHECK (\w+) personal=(\d+) quests=(\d+) open=(\d+) "
                            r"uses=(\d+) stock=(\d+) deadline=(\d+)$", log)
        check([(name, int(mask)) for name, mask, *_ in checks] == list(MASKS[phase].items()), "Personal checks")
        for name, mask, quests, available, count, stock, end in checks:
            uses = 4 if name == "repeat" else {0: 0, 1: 1, 3: 2, 15: 3}[int(mask)]
            check(int(count) == uses and stock == ("333", "233", "223", "222", "122")[uses], name + " stock")
            check(not (int(quests) & ~int(mask)), "FTB completed before personal attunement")
            if uses <= 1:
                check(int(end) == (deadline if uses else 0), name + " timer")
            open_quests, completed = int(available), int(quests)
        elapsed = re.findall(r"(?m)^GEODE_EFFECT seconds=180 remaining=(\d+) deadline=(\d+)$", log)
        check(len(elapsed) == (1 if phase == "initial" else 3)
              and all(3500 < int(ticks) <= 3600 for ticks, _ in elapsed), "Effect durations")
    check(personal(base / "initial-advancements.json") == 1 and personal(advancement_file(base)) == 15,
          "Personal progress on disk")
    images = {file.stem.removeprefix("geode-"): file for file in (base / "screenshots").glob("geode-*.png")}
    check(set(images) == set(EXPECTED["initial"]) | set(EXPECTED["reopen"]), "Missing screenshots")
    for path in images.values():
        with Image.open(path) as image:
            image.verify()
    checksums = {name: run.digest(path) for name, path in images.items()}
    report = base / "screenshots.json"
    if report.exists():
        check(read_table(report) == checksums, "Altered screenshots")
    else:
        run.write(report, json.dumps(checksums, sort_keys=True, indent=2) + "\n")
    print(f"GEODE_SAVED {base.name} screens={len(images)} restart=1 personal=15 uses=4 "
          f"stock=122 ftb_bound=4 ftb_open_mask={open_quests} ftb_done_mask={completed}", flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path)
    parser.add_argument("--lang", choices=("zh_cn", "en_us"), default="zh_cn")
    parser.add_argument("--timeout", type=int, default=480)
    parser.add_argument("--compile-only", action="store_true")
    parser.add_argument("--verify", help="Recheck a closed test without launching Minecraft")
    args = parser.parse_args()
    run.TESTS = run.ROOT / "build/season20"
    root = run.TESTS / "geode"
    if args.verify:
        check(bool(re.fullmatch(r"[0-9]{13}", args.verify)), "Expected a numeric session")
        verify(root / args.verify, args.jar)
        return
    stamp = str(time.time_ns() // 1_000_000)
    base = root / stamp
    libs, classes, resources = run.prepare("geode", base, args.jar)
    if args.compile_only:
        return
    settings = run.read(base / "options.txt").replace("lang:zh_cn", "lang:" + args.lang)
    run.write(base / "options.txt", settings + "guiScale:2\n")
    for phase in EXPECTED:
        props = [f"-Dabsmod.geodeField=absmod-geode-{stamp}", f"-Dabsmod.testLocale={args.lang}",
                 "-Dabsmod.geodeReopen=" + str(phase == "reopen").lower()]
        code, log = run.launch_client(base, libs, classes, resources, props, args.timeout)
        (base / "qa.log").rename(base / (phase + ".log"))
        (base / "launch.args").rename(base / (phase + ".args"))
        for line in log.splitlines():
            if re.match(r"FIELD_(PASS|FAIL)|GEODE_(CHECK|EARN|PROBE|EFFECT)", line):
                print(line, flush=True)
        if code or "FIELD_FAIL" in log or f"FIELD_PASS geode={phase}" not in log:
            raise SystemExit(f"Failed {phase} run. See {base / (phase + '.log')}")
        if phase == "initial":
            shutil.copy2(advancement_file(base), base / "initial-advancements.json")
    verify(base, args.jar)


if __name__ == "__main__":
    main()
