"""Read 1.21.1 workshop materials in a private test client. Run once per language."""

import argparse
import gzip
from itertools import permutations
import json
from pathlib import Path
import re
import time

from ore_mining import java_tools
from planner import correct_size
import run as field


CASES = (
    "01-temper", "02-tint", "03-alloy", "04-route-tooltip", "05-route-source", "06-solos",
    "07-plan-tooltip", "08-other", "09-last-gap", "10-six-sites", "11-prize", "12-restock",
    "13-previous", "14-cross-page", "15-return", "16-handbook", "17-seed", "18-stale",
)


def saved(base):
    """Check the ordinary bow I to dark VIII goal after shutdown in both copies of the player data."""
    folder = base / "saves" / ("absmod-planner-" + base.name)
    sheet, = (folder / "advancements").glob("*.json")
    milestones = json.loads(field.read(sheet))
    for entry, expected in (("tempering/plan", True), ("tempering/rank_3", False), ("nether_echoes/exchange", False)):
        if milestones.get("absmod:progression/" + entry, {}).get("done", False) != expected:
            raise ValueError("Unexpected advancement state for " + entry)
    # As in supply_plan.py, accept any ordering of the five NBT fields and no extra values.
    header = b"\x0a\x00\x12absmod:supply_plan"
    fields = (b"\x08\x00\x04role\x00\x03bow", b"\x08\x00\x05route\x00\x06normal", b"\x01\x00\x07convert\x01",
              b"\x03\x00\x05stage\x00\x00\x00\x01", b"\x03\x00\x06target\x00\x00\x00\x08")
    plans = {header + b"".join(order) + b"\x00" for order in permutations(fields)}
    size = len(next(iter(plans)))
    for path in (folder / "level.dat", folder / "playerdata" / (sheet.stem + ".dat")):
        data = gzip.decompress(path.read_bytes())
        pos = data.find(header)
        if (b"PlayerPersisted" not in data or data.count(header) != 1 or data[pos:pos + size] not in plans
                or data.count(b"\x03\x00\x07XpLevel\x00\x00\x00\x0c") != 1):
            raise ValueError(f"Unexpected saved XP or supply goal in {path.name}")


def verify(base, jar, language, compact):
    package, = (base / "mods").glob("absmod-neoforge-*.jar")
    profile = json.loads(field.read(base / "profile.json"))
    if (profile != {p.name: field.digest(p) for p in (base / "mods").glob("*.jar")}
            or jar and field.digest(jar) != field.digest(package)):
        raise ValueError("Unexpected candidate")
    log = field.read(base / "qa.log")
    widths = [320, 440] if compact else [440, 320]
    expected = [f"{width}-{case}" for width in widths for case in CASES]
    actual = re.findall(r"(?m)^FIELD_RESULT (?:material|echo_hint)=(\S+)", log)
    screenshots = sorted((base / "screenshots").glob("*.png"))
    if ("FIELD_FAIL" in log or "FIELD_PASS materials viewports=2 frames=36 menus=6 paid=0 saved=1" not in log
            or expected != actual or [shot.stem for shot in screenshots] != sorted(expected)
            or not all(correct_size(shot) and shot.stat().st_size > 5000 for shot in screenshots)
            or re.findall(r"(?m)^FIELD_RESULT echo_hint=\S+ lang=(\w+)", log) != [language] * 6):
        raise ValueError(f"Invalid materials evidence under {base}")
    saved(base)
    print("MATERIAL_CLIENT_PASS", base.name, language, len(screenshots), field.digest(package), flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path)
    parser.add_argument("--lang", choices=["zh_cn", "en_us"],
                        help="Expected language (default: zh_cn for a new run, recorded language for --verify)")
    parser.add_argument("--compact", action="store_true", help="Test the compact viewport first.")
    parser.add_argument("--timeout", type=int, default=360)
    action = parser.add_mutually_exclusive_group()
    action.add_argument("--compile-only", action="store_true")
    action.add_argument("--verify", metavar="SESSION")
    options = parser.parse_args()
    stamp = options.verify or str(time.time_ns() // 1_000_000)
    if not re.fullmatch(r"\d{13}", stamp):
        parser.error("Expected a numeric session ID")
    field.TESTS = field.ROOT / "build/season50"
    base = field.TESTS / "materials" / stamp
    if options.verify:
        archived = field.TESTS / "guide-dev/build/season50/materials" / stamp
        sessions = [p for p in (base, archived) if (p / "qa.log").is_file()]
        if len(sessions) != 1 or sessions[0].resolve() != sessions[0]:
            parser.error("Expected one unlinked material session")
        base = sessions[0]
        launch = field.read(base / "launch.args")
        locale, = re.findall(r"(?m)^-Dabsmod.testLocale=(zh_cn|en_us)$", launch)
        compact, = re.findall(r"(?m)^-Dabsfield.compact=(true|false)$", launch)
        if options.lang and options.lang != locale:
            parser.error(f"Expected language {options.lang}, found {locale}")
        if options.compact and compact != "true":
            parser.error("Expected the compact viewport first")
        options.lang = locale
        options.compact = compact == "true"
    else:
        options.lang = options.lang or "zh_cn"
        java_tools()
        lib, classes, cfg = field.prepare("planner", base, options.jar, private_window=True)
        if options.compile_only:
            return
        settings = field.read(base / "options.txt").replace("lang:zh_cn", "lang:" + options.lang)
        field.write(base / "options.txt", settings + "guiScale:3\n")
        props = [f"-Dabsmod.plannerField=absmod-planner-{stamp}", f"-Dabsmod.testLocale={options.lang}",
                 "-Dabsfield.materialGuide=true", f"-Dabsfield.compact={str(options.compact).lower()}",
                 "-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8"]
        code, log = field.launch_client(base, lib, classes, cfg, props, options.timeout)
        for line in log.splitlines():
            if line.startswith(("FIELD_PASS", "FIELD_FAIL", "FIELD_RESULT")):
                print(line, flush=True)
        if code:
            raise SystemExit(f"Material client failed. Inspect {base / 'qa.log'}")
    verify(base, options.jar, options.lang, options.compact)


if __name__ == "__main__":
    main()
