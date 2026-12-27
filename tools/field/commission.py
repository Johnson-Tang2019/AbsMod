"""Exercise all three commission routes and six FTB goals in an isolated packaged client."""

import argparse
import json
from pathlib import Path
import re
import time

import run as field
from verify import check, read_table


def verify(base: Path, jar: Path | None):
    manifest = read_table(base / "profile.json")
    if jar:
        check(manifest.get(jar.name) == field.digest(jar), "Different packaged mod")
    check({f.name: field.digest(f) for f in (base / "mods").glob("*.jar")} == manifest,
          "Changed test profile")
    log = field.read(base / "qa.log")
    check("FIELD_PASS commission first=3 simulated=15 payments=18 ftb=6" in log
          and not re.search(r"(?m)^FIELD_FAIL\b", log), "Incomplete session")
    screens = sorted((base / "screenshots").glob("*.png"))
    check(len(screens) == 20 and all(p.stat().st_size > 5000 for p in screens), "Missing board photographs")
    world = base / "saves" / ("absmod-commission-" + base.name)
    sheet, = (world / "advancements").glob("*.json")
    scores, = (world / "ftbquests").glob("*.snbt")
    flags, team = json.loads(field.read(sheet)), read_table(scores)
    for suffix, name in enumerate(("open", "kitchen", "workshop", "hunt", "round", "veteran"), 0x58):
        check(flags.get("absmod:progression/commissions/" + name, {}).get("done"), "Missing " + name)
        task = f"56D0715C220000{suffix:02X}"
        quest = f"56D0715C110000{suffix:02X}"
        check(team["task_progress"].get(task) == 1, name)
        for key in (task, quest):
            check(0 < team["started"].get(key, 0) <= team["completed"].get(key, 0), key)
    print("BOARD_SAVED", base.name, "orders=18 ftb=6 stamps=6/36 views=20")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path)
    parser.add_argument("--lang", choices=["zh_cn", "en_us"], default="zh_cn")
    parser.add_argument("--compact", action="store_true", help="Use a 320 by 240 viewport at GUI scale 3")
    parser.add_argument("--compile-only", action="store_true")
    parser.add_argument("--verify", help="Read a closed field session")
    parser.add_argument("--timeout", type=int, default=420)
    options = parser.parse_args()
    stamp = str(time.time_ns() // 1_000_000)
    field.TESTS = field.ROOT / "build/season19"
    if options.verify:
        if not re.fullmatch("[0-9]{13}", options.verify):
            parser.error("Expected a local numeric session")
        verify(field.TESTS / "commission" / options.verify, options.jar)
        return
    base = field.TESTS / "commission" / stamp
    libs, classes, resources = field.prepare("commission", base, options.jar)
    if options.compile_only:
        return
    settings = field.read(base / "options.txt").replace("lang:zh_cn", "lang:" + options.lang)
    field.write(base / "options.txt", settings + "guiScale:3\n")
    props = [f"-Dabsmod.commissionField=absmod-commission-{stamp}", f"-Dabsmod.testLocale={options.lang}"]
    if options.compact:
        props.append("-Dabsfield.compact=true")
    code, log = field.launch_client(base, libs, classes, resources, props, options.timeout)
    for line in log.splitlines():
        if re.match(r"FIELD_(PASS|FAIL|RESULT)\b", line):
            print(line, flush=True)
    if code:
        raise SystemExit(f"Commission checks failed. Inspect {base / 'qa.log'}")
    verify(base, options.jar)


if __name__ == "__main__":
    main()
