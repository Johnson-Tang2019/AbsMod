"""Verify explicit list continuation in a new private, packaged 1.21.1 client."""

import argparse
import gzip
from itertools import permutations
import json
from pathlib import Path
import re
import time
from zipfile import ZipFile

from ore_mining import java_tools
from planner import correct_size
import run as field
from supply_plan import GOAL, QUEST, TASK, profile
from supply_review_checks import languages
from verify import check, read_table


CASES = ("hud", "reached", "multiple", "next", "cancel", "before-swap", "stale", "preview",
         "saved", "resume", "other-route", "remaining", "dark")


def saved(base):
    """The only retained list must start at dark bow I and target dark III without conversion."""
    folder = base / "saves" / ("absmod-planner-" + base.name)
    sheet, = (folder / "advancements").glob("*.json")
    scores, = (folder / "ftbquests").glob("*.snbt")
    flags, team = read_table(sheet), read_table(scores)
    check(not flags.get(GOAL, {}).get("done") and not team.get("task_progress", {}).get(TASK)
          and all(not team.get("completed", {}).get(code) for code in (TASK, QUEST)), "Unexpected 4C credit")
    header = b"\x0a\x00\x12absmod:supply_plan"
    fields = (b"\x08\x00\x04role\x00\x03bow", b"\x08\x00\x05route\x00\x04dark", b"\x01\x00\x07convert\x00",
              b"\x03\x00\x05stage\x00\x00\x00\x01", b"\x03\x00\x06target\x00\x00\x00\x03")
    plans = {header + b"".join(order) + b"\x00" for order in permutations(fields)}
    size = len(next(iter(plans)))
    for path in (folder / "level.dat", folder / "playerdata" / (sheet.stem + ".dat")):
        data = gzip.decompress(path.read_bytes())
        pos = data.find(header)
        check(b"PlayerPersisted" in data and data.count(header) == 1 and data[pos:pos + size] in plans
              and data.count(b"\x03\x00\x07XpLevel\x00\x00\x00\x0c") == 1, f"Saved XP or list in {path.name}")


def verify(base, options):
    profile(base, options.jar)
    package, = (base / "mods").glob("absmod-neoforge-*.jar")
    with ZipFile(package) as jar:
        languages(jar)
    launch = field.read(base / "launch.args")
    locale, = re.findall(r"(?m)^-Dabsmod.testLocale=(zh_cn|en_us)$", launch)
    compact, = re.findall(r"(?m)^-Dabsfield.compact=(true|false)$", launch)
    check(f"-Dabsmod.plannerField=absmod-planner-{base.name}" in launch.splitlines()
          and "-Dabsfield.supplyReview=true" in launch.splitlines()
          and (not options.lang or locale == options.lang) and (not options.compact or compact == "true"),
          "Wrong test world, viewport or language")
    log = field.read(base / "qa.log")
    width = 320 if compact == "true" else 440
    expected = [(f"{width}-{i:02}-{name}", locale) for i, name in enumerate(CASES, 1)]
    actual = re.findall(r"(?m)^FIELD_RESULT review=(\S+) lang=(\w+)$", log)
    shots = sorted((base / "screenshots").glob("*.png"))
    check("FIELD_FAIL" not in log and "FIELD_PASS supply_review frames=13 next=1 partial=1 paid=0 quest=0" in log
          and actual == expected and [p.stem for p in shots] == [name for name, _ in expected]
          and all(correct_size(p) and p.stat().st_size > 5000 for p in shots), f"Missing evidence under {base}")
    saved(base)
    hashes = {shot.name: field.digest(shot) for shot in shots}
    if not options.verify:
        field.write(base / "frames.json", json.dumps(hashes, indent=2) + "\n")
    check(hashes == read_table(base / "frames.json"), "Changed screenshots")
    print("SUPPLY_REVIEW_CLIENT_PASS", base.name, locale, width, len(shots), field.digest(package), flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path)
    parser.add_argument("--lang", choices=["zh_cn", "en_us"])
    parser.add_argument("--compact", action="store_true", help="Use a 320x240 GUI instead of 440x272.")
    parser.add_argument("--timeout", type=int, default=360)
    action = parser.add_mutually_exclusive_group()
    action.add_argument("--compile-only", action="store_true")
    action.add_argument("--verify", metavar="SESSION")
    options = parser.parse_args()
    stamp = options.verify or str(time.time_ns() // 1_000_000)
    if not re.fullmatch(r"[0-9]{13}", stamp):
        parser.error("Expected a numeric session ID")
    field.TESTS = field.ROOT / "build/season51/supply-review"
    base = field.TESTS / stamp
    check(base.resolve() == base, "Linked session directory")
    if not options.verify:
        options.lang = options.lang or "zh_cn"
        java_tools()
        lib, classes, cfg = field.prepare("planner", base, options.jar, private_window=True)
        if options.compile_only:
            return
        settings = field.read(base / "options.txt").replace("lang:zh_cn", "lang:" + options.lang)
        field.write(base / "options.txt", settings + "guiScale:3\n")
        props = [f"-Dabsmod.plannerField=absmod-planner-{stamp}", f"-Dabsmod.testLocale={options.lang}",
                 "-Dabsfield.supplyReview=true", f"-Dabsfield.compact={str(options.compact).lower()}",
                 "-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8"]
        code, log = field.launch_client(base, lib, classes, cfg, props, options.timeout)
        for line in log.splitlines():
            if line.startswith(("FIELD_PASS", "FIELD_FAIL", "FIELD_RESULT")):
                print(line, flush=True)
        if code:
            raise SystemExit(f"Review client failed. Inspect {base / 'qa.log'}")
    verify(base, options)


if __name__ == "__main__":
    main()
