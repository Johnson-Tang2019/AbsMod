"""Capture four in-game guardian portraits without completing any fight or touching the user's worlds."""
import argparse
import json
import os
from pathlib import Path
import re
import shutil
import time
from uuid import UUID

from PIL import Image

import run
from ore_mining import java_tools
from verify import check, read_table


BASE = run.ROOT / "build/season45/ranged"
GUARDIANS = {"bell_hare": 96, "dew_crane": 156, "spring_fox": 228, "moonveil_hart": 320}


def prepare(base, jar):
    """Use a private copy of the flat-world client driver, isolated from the combat suites."""
    original, tests = run.MOD, run.TESTS
    overlay = base / "qa"
    folder = Path("test/local/absfield")
    source = original / "src/picnicfield/java" / folder / "PicnicField.java"
    target = overlay / "src/portraitfield/java" / folder
    target.mkdir(parents=True)
    text = run.read(source)
    edits = (
        ("if (homecoming) new HomecomingRoute(this).schedule(reopen);\n        else new PicnicRoute(this).schedule(reopen);",
         'check(!homecoming && !reopen, "Unexpected portrait profile");\n        new GuardianPortrait(this).schedule();'),
        ("season33/picnic", "season45/ranged"),
        ("setWindowed(960, 720)", "setWindowed(1280, 960)"),
    )
    for before, after in edits:
        check(text.count(before) == 1, "Unexpected flat-world driver")
        text = text.replace(before, after)
    run.write(target / source.name, text)
    for src in (original / "src/homecomingrangedfield/portraits" / folder).glob("*.java"):
        shutil.copy2(src, target / src.name)
    shutil.copy2(original / "runtime-mods.json", overlay)
    run.TESTS, run.MOD = BASE, overlay
    try:
        mods = Path(os.getenv("FIELD_MODS", original / "build/trail-chosen/mods"))
        return run.prepare("portrait", base, jar, mods_from=mods)
    finally:
        run.MOD, run.TESTS = original, tests


def verify(base, jar, prior):
    check(base.resolve() == base and re.fullmatch(r"[0-9]{13}", base.name), "Invalid session")
    profile = read_table(base / "profile.json")
    check(profile.get(jar.name) == run.digest(jar) and profile == {
        p.name: run.digest(p) for p in (base / "mods").glob("*.jar")}, "Candidate or dependencies changed")
    log = run.read(base / "qa.log")
    check(log.count("PICNIC_PASS reopen=false") == 1 and "PICNIC_FAIL" not in log, "Incomplete portrait world")
    casts = [line.split() for line in log.splitlines() if line.startswith("PORTRAIT_CAST ")]
    check([row[1] for row in casts] == list(GUARDIANS), "Unconfirmed or repeated ritual")
    actors = set()
    proof = [base / "profile.json", base / "qa.log", *sorted((base / "qa/src").rglob("*.java"))]
    for _, kind, *tokens in casts:
        fields = dict(token.split("=", 1) for token in tokens)
        actors.add(UUID(fields["id"]))
        frame = "guardian-" + kind.replace("_", "-")
        check(float(fields["hp"]) == GUARDIANS[kind] and int(fields["time"]) == (
            13400 if kind == "moonveil_hart" else 5700), "Unexpected subject " + kind)
        check(log.count("PICNIC_FRAME " + frame) == 1, "Missing frame " + frame)
        file = base / "screenshots" / (frame + ".png")
        with Image.open(file) as shot:
            check(shot.size == (1280, 960) and shot.format == "PNG", "Unexpected dimensions " + frame)
            shot.verify()
        proof.append(file)
    check(len(actors) == 4, "Repeated actor")
    result = {p.relative_to(base).as_posix(): run.digest(p) for p in proof}
    report = base / "portrait-result.json"
    if prior:
        check(read_table(report) == result, "Changed portrait evidence")
    else:
        run.write(report, json.dumps(result, indent=2) + "\n")
    print("PORTRAITS_PASS", base.name, profile[jar.name], "4 casts 4 unedited 1280x960 frames")


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--jar", required=True, type=Path)
    cli.add_argument("--timeout", type=int, default=300)
    mode = cli.add_mutually_exclusive_group()
    mode.add_argument("--compile-only", action="store_true")
    mode.add_argument("--verify", help="Check existing portraits without starting the game")
    args = cli.parse_args()
    if args.verify:
        check(re.fullmatch(r"[0-9]{13}", args.verify), "Expected a numeric session")
        base = BASE / args.verify
    else:
        java_tools()
        base = BASE / str(time.time_ns() // 1_000_000)
        check(base.resolve() == base and not base.exists(), "Expected a new session")
        lib, classes, cfg = prepare(base, args.jar)
        if args.compile_only:
            return
        props = ["-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8", "-Dabsmod.picnicLanguage=zh_cn",
                 "-Dabsmod.picnicField=absmod-picnic-" + base.name]
        code, log = run.launch_client(base, lib, classes, cfg, props, args.timeout)
        for line in log.splitlines():
            if line.startswith(("PORTRAIT_", "PICNIC_FRAME ", "PICNIC_FAIL ")):
                print(line, flush=True)
        check(code == 0 and "PICNIC_FAIL" not in log, f"See {base / 'qa.log'}")
    verify(base, args.jar, bool(args.verify))


if __name__ == "__main__":
    main()
