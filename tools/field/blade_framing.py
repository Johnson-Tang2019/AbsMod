"""Inspect the live first-person framing dialog and reopen its saved configuration in a clean game process."""
import argparse
import json
from pathlib import Path
import re
import shutil
import time
from uuid import UUID

from PIL import Image, ImageChops

import run
from ore_mining import java_tools
from verify import check, read_table


BASE = run.ROOT / "build/forge18/blade-framing"
PREFS = {"version": 1, "outward": -8, "lift": 9, "tilt": 16, "crop": 11, "showIdle": True}
FRAMES = ("01-vanilla", "02-default", "03-panel", "04-adjusted", "05-compare", "06-hidden", "07-saved",
          "08-left", "09-dark", "10-shield", "11-restored", "12-reopened", "13-action-only", "14-final")


def compare(base, first, second, region):
    def section(name):
        with Image.open(base / "screenshots" / (name + ".png")) as frame:
            return frame.convert("RGB").crop(region)

    difference = ImageChops.difference(section(first), section(second)).convert("L")
    changed = sum(difference.histogram()[28:])
    check(changed >= 200, f"Expected visible change in {first} and {second}: {changed}")
    print("FRAMING_DIFFERENCE", first, second, changed, flush=True)


def verify_log(base, jar, reopened, prior, initial):
    profile = read_table(base / "profile.json")
    check(profile == {p.name: run.digest(p) for p in (base / "mods").glob("*.jar")}
          and profile.get(jar.name) == run.digest(jar), "Different JAR or test dependencies")
    config = base / "config/absmod-blade-view.json"
    check(read_table(config) == PREFS, "Saved blade framing changed")
    log = run.read(base / ("qa.log" if reopened else "first.log"))
    frames = FRAMES[10:] if reopened else FRAMES[:10]

    def events(label):
        prefix = "FRAMING_" + label + " "
        return [line[len(prefix):] for line in log.splitlines() if line.startswith(prefix)]

    owner, = events("OWNER")
    check(not reopened or UUID(owner) == initial, "Wrong player after reopen")
    check("FRAMING_FAIL" not in log and "FRAMING_CLOSED" in log
          and events("PASS") == ["reopen=" + str(reopened).lower() + " frames=" + str(len(frames))],
          "Incomplete framing test")
    check(events("FRAME") == list(frames), "Unexpected screenshots")
    hashes = {}
    for frame in frames:
        path = base / "screenshots" / (frame + ".png")
        with Image.open(path) as image:
            check(image.size == (960, 720), "Expected compact screenshots")
        hashes[frame] = run.digest(path)
    if reopened:
        compare(base, "13-action-only", "14-final", (520, 130, 960, 615))
    else:
        compare(base, "03-panel", "04-adjusted", (520, 130, 960, 615))
        compare(base, "04-adjusted", "05-compare", (520, 130, 960, 615))
        compare(base, "04-adjusted", "06-hidden", (520, 130, 960, 615))
    evidence = base / ("reopen-frames.json" if reopened else "frames.json")
    if prior:
        check(read_table(evidence) == hashes, "Changed screenshots")
    else:
        run.write(evidence, json.dumps(hashes, indent=2) + "\n")
    print("FRAMING_OK", base.name, f"reopen={reopened} frames={len(frames)}")
    return UUID(owner)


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
        check(re.fullmatch(r"\d{13}", args.verify), "Bad framing run ID")
        base = BASE / args.verify
        check(base.resolve() == base and read_table(base / "framing-test.json") == {"lang": args.lang}, "Different test options")
    else:
        java_tools()
        run.TESTS = BASE
        base = BASE / str(time.time_ns() // 1_000_000)
        check(base.resolve() == base, "Linked test profile")
        libs, classes, cfg = run.prepare("bladeframing", base, args.jar)
        if args.compile_only:
            return
        run.write(base / "options.txt", run.read(base / "options.txt").replace("lang:zh_cn", "lang:" + args.lang) + "guiScale:3\nbobView:false\n")
        run.write(base / "framing-test.json", json.dumps({"lang": args.lang}, indent=2) + "\n")
    initial = None
    for reopened in (False, True):
        if not args.verify:
            name = "absmod-blade-framing-" + base.name
            props = ["-Dabsfield.compact=true", "-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8", "-Dabsmod.bladeFramingField=" + name,
                     "-Dabsmod.bladeFramingLanguage=" + args.lang, "-Dabsmod.bladeFramingReopen=" + str(reopened).lower()]
            code, log = run.launch_client(base, libs, classes, cfg, props, args.timeout)
            for line in log.splitlines():
                if line.startswith("FRAMING_"):
                    print(line, flush=True)
            check(code == 0 and "FRAMING_FAIL" not in log and "FRAMING_PASS" in log, f"See {base / 'qa.log'}")
            if not reopened:
                shutil.copy2(base / "qa.log", base / "first.log")
        initial = verify_log(base, args.jar, reopened, bool(args.verify), initial)


if __name__ == "__main__":
    main()
