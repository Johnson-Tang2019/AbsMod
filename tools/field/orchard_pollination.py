"""Use a clean survival test world or a read-only copy of a closed orchard session."""
import argparse
import json
from pathlib import Path
import re
import shutil
import time

from ore_mining import java_tools
import reopen
import run
from verify import check, read_table

BASE = Path(__file__).resolve().parents[2] / "build/season48/pollination"
MODES = ("legacy", "upgrade", "reopen", "fresh", "controls")
PREVIOUS = {"upgrade": "legacy", "reopen": "upgrade"}


def folder(stamp):
    check(re.fullmatch("[0-9]{13}", stamp), "Expected a numeric field session")
    base = BASE / stamp
    check(base.resolve() == base, "Linked session")
    return base


def save(path, body):
    run.write(path, json.dumps(body, ensure_ascii=False, indent=2, sort_keys=True) + "\n")


def snapshot(world):
    check(world.is_dir() and world.resolve() == world and (world / "level.dat").is_file()
          and not any(p.is_symlink() or p.is_junction() for p in world.rglob("*")), "Unexpected source world")
    return reopen.snapshot(world)


def source(prior, mode):
    base = folder(prior)
    manifest = read_table(base / "pollination.json")
    log = run.read(base / "qa.log")
    check(manifest["mode"] == PREVIOUS[mode] and (base / "observations.json").is_file()
          and "POLLEN_PASS " in log and "All dimensions are saved" in log, "Unverified or open source")
    world = base / "saves" / manifest["world"]
    check(world.parent == base / "saves" and re.fullmatch("absmod-pollination-[0-9]{13}", world.name),
          "Only closed orchard test worlds can be copied")
    return world


def launch(args):
    base = folder(str(time.time_ns() // 1_000_000))
    java_tools()
    previous = run.TESTS
    run.TESTS = BASE
    try:
        client = run.prepare("pollination", base, args.jar, private_window=True, quests_from=args.quests)
    finally:
        run.TESTS = previous
    if args.compile_only:
        return
    old = source(args.prior, args.mode) if args.prior else None
    world = old.name if old else "absmod-pollination-" + base.name
    if old:
        before = snapshot(old)
        save(base / "source.json", before)
        copy = base / "saves" / world
        shutil.copytree(old, copy, ignore=shutil.ignore_patterns("session.lock"))
        check(snapshot(copy) == before == snapshot(old), "Source or copy changed during preparation")
    save(base / "pollination.json", dict(mode=args.mode, world=world, origin=args.prior, both_faces=True,
                                       file=args.jar.name, sha256=run.digest(args.jar)))
    run.write(base / "options.txt", run.read(base / "options.txt") + "guiScale:2\nchatHeightUnfocused:0.10\n")
    props = ["-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8", "-Dabsmod.pollenWorld=" + world,
             "-Dabsmod.pollenMode=" + args.mode, "-Dabsmod.pollenSession=" + base.name]
    try:
        code, log = run.launch_client(base, *client, props, 360)
    finally:
        if old:
            check(snapshot(old) == before, "Source world changed during the run")
    for line in log.splitlines():
        if line.startswith(("POLLEN_INIT ", "POLLEN_RESULT ", "POLLEN_FAIL ", "POLLEN_PASS ")):
            print(line)
    check(code == 0 and "POLLEN_PASS " in log and "POLLEN_FAIL " not in log, f"Failed {base}, exit {code}")
    from orchard_pollination_check import verify
    verify(base)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("mode", nargs="?", choices=MODES)
    parser.add_argument("--jar", type=Path)
    parser.add_argument("--prior", help="Verified source ID for upgrade or reopen")
    parser.add_argument("--quests", type=Path)
    parser.add_argument("--compile-only", action="store_true")
    parser.add_argument("--verify", nargs="+")
    args = parser.parse_args()
    if args.verify:
        if args.mode or args.jar or args.prior or args.compile_only or args.quests:
            parser.error("Use --verify with test IDs only")
        from orchard_pollination_check import verify
        for stamp in args.verify:
            verify(folder(stamp))
    else:
        if not args.mode or not args.jar or bool(args.prior) != (args.mode in PREVIOUS):
            parser.error("Choose a mode and JAR. Supply --prior only for upgrade and reopen.")
        launch(args)
