"""Replay the no-gift survival campaign in private, hidden 1.21.1 clients."""

import argparse
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import time

import hunt
from ore_mining import java_tools
from reopen import snapshot
import run
import supply
from verify import check, read_table

# Retain the older SupplyField backup confirmation guard's required final folder names.
BASE = run.ROOT / "build/season46/first-camp/forge18"


def session_folder(phase, stamp):
    check(re.fullmatch(r"[0-9]{13}", stamp) and phase in ("supply", "hunt", "forage"), "Unknown field run")
    folder = BASE / phase / stamp
    check(folder.resolve() == folder, "Refusing linked field folder")
    return folder


def prepare(base, jar, phase="supply"):
    """Only the sibling field mod receives the hidden window and local cursor mixins."""
    group = "firstcamp" if phase == "forage" else "supply"
    libs, classes, resources = run.prepare(group, base, jar, private_window=True)
    check(run.digest(base / "mods" / jar.name) == run.digest(jar), "Release changed during setup")
    if phase == "supply":
        # Select another legal floor tile if an animal blocks placement. Never edit the original supply runner.
        source = run.MOD / "src/firstcampfield/supply/test/local/absfield/mixin/ClearWorkbenchMixin.java"
        cp = os.pathsep.join([*libs, str(classes)])
        run.write(base / "station.args", "\n".join(["-proc:none", "-encoding UTF-8", "--release 21",
                  "-classpath", run.quote(cp), "-d", run.quote(classes), run.quote(source)]) + "\n")
        subprocess.run([str(run.JAVAC), "@station.args"], check=True, cwd=base)
    if phase in ("supply", "forage"):
        config = resources / "absfield.window.json"
        window = read_table(config)
        window["client"].append("ClearWorkbenchMixin" if phase == "supply" else "CrystalSightMixin")
        run.write(config, json.dumps(window, indent=2) + "\n")
    run.write(base / "options.txt", run.read(base / "options.txt") + "guiScale:3\n")
    return libs, classes, resources


def game_jar(args):
    """Pin continuations to their closed checkpoint. Require a recorded build or an explicit candidate for new games."""
    if args.jar:
        return args.jar.resolve(strict=True)
    parent = args.verify
    if args.hunt:
        parent = ("supply", args.hunt)
    elif args.forage:
        parent = ("hunt", args.forage)
    if parent:
        base = session_folder(*parent)
        jar, = (base / "mods").glob("absmod-neoforge-*.jar")
        check(jar.resolve() == jar and read_table(base / "profile.json")[jar.name] == run.digest(jar),
              "Changed checkpoint release")
        return jar
    release = read_table(run.ROOT / "docs/RELEASE_1211.json")
    jar = run.MOD / "build/libs" / release["file"]
    check(run.digest(jar) == release["sha256"], "Pass --jar to launch a development candidate")
    return jar


def proof(base, world):
    """Fingerprint the closed play evidence without writing into any checkpoint or loading its world."""
    files = [base / "qa.log", base / "profile.json", base / "launch.args", world / "level.dat",
             base / "config/ftbquests/quests/chapters/absmod_progression.snbt"]
    if (base / "origin.json").exists():
        files.append(base / "origin.json")
    for folder in (base / "screenshots", world / "playerdata", world / "stats", world / "advancements",
                   world / "ftbquests"):
        files.extend(p for p in folder.iterdir() if p.is_file())
    check(all(file.resolve() == file for file in files), "Linked play evidence")
    hashes = {file.relative_to(base).as_posix(): run.digest(file) for file in files}
    return hashlib.sha256(json.dumps(hashes, sort_keys=True).encode("utf-8")).hexdigest()


def verify(base, jar):
    from first_camp_check import check_starters
    phase = base.parent.name
    if phase == "supply":
        supply.verify(base.name, jar)
    elif phase == "hunt":
        origin = read_table(base / "origin.json")
        verify(session_folder("supply", origin["source"]), jar)
        hunt.verify(base.name, jar)
    elif phase == "forage":
        from first_camp_check import check_forage
        origin = read_table(base / "origin.json")
        previous = session_folder("hunt", origin["hunt"])
        verify(previous, jar)
        check_forage(previous, base, jar)
    else:
        raise ValueError("Unexpected camp phase")
    world, = (base / "saves").glob("absmod-supply-*")
    check_starters(base, world)
    check({p.name: run.digest(p) for p in (base / "mods").glob("*.jar")} == read_table(base / "profile.json"),
          "A loaded mod changed since setup")
    log = run.read(base / "qa.log")
    check("Stopping server" in log and "All dimensions are saved" in log, "Incomplete shutdown")
    print("CAMP_PROOF", phase, base.name, proof(base, world))
    print("FIRST_CAMP_VERIFIED", phase, base.name, run.digest(jar), flush=True)


def campaign(args, phase, base, jar):
    settings = ["-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8"]
    source = None
    if phase == "hunt":
        upstream = session_folder("supply", args.hunt)
        verify(upstream, jar)
        source = hunt.source(args.hunt)
        original = snapshot(source)
    elif phase == "forage":
        upstream = session_folder("hunt", args.forage)
        verify(upstream, jar)
        previous = read_table(upstream / "origin.json")
        source = upstream / "saves" / hunt.source(previous["source"]).name
        check(source.resolve() == source, "Refusing linked hunt world")
        original = snapshot(source)
    libs, classes, cfg = prepare(base, jar, phase)
    if source:
        check(read_table(base / "profile.json") == read_table(upstream / "profile.json"), "Different dependencies")
        copy = base / "saves" / source.name
        shutil.copytree(source, copy, ignore=shutil.ignore_patterns("session.lock"))
        check(snapshot(copy) == original, "Inexact survival checkpoint")
        params = run.read(upstream / "launch.args").splitlines()
        seed, = [int(a.split("=", 1)[1]) for a in params if a.startswith("-Dabsmod.supplySeed=")]
        if phase == "hunt":
            origin = {"source": args.hunt, "art": args.art, "seed": seed, "files": original}
            settings += [f"-Dabsmod.huntArt={hunt.ARTS.index(args.art) + 1}"]
        else:
            personal, = (source / "playerdata").glob("*.dat")
            log = run.read(session_folder("supply", previous["source"]) / "qa.log")
            location = r"(-?\d+), (-?\d+), (-?\d+)"
            home, = re.findall("(?m)^SUPPLY_CAMP home=" + location, log)
            table, = re.findall("(?m)^SUPPLY_PLACED item=minecraft:crafting_table pos=" + location, log)
            origin = {"hunt": args.forage, "files": original, "seed": seed, "camp": home, "bench": table}
            values = {"player": personal.stem, "seed": seed, "world": source.name,
                      **dict(zip(("x", "y", "z", "tx", "ty", "tz"), home + table))}
            settings += [f"-Dabsmod.firstCamp.{key}={value}" for key, value in values.items()]
        run.write(base / "origin.json", json.dumps(origin, indent=2) + "\n")
        world = source.name
    else:
        seed = args.seed
        world = "absmod-supply-" + base.name
    if phase != "forage":
        settings += ["-Dabsmod.supplyField=" + world, f"-Dabsmod.supplySeed={seed}"]
    code, log = run.launch_client(base, libs, classes, cfg, settings, args.timeout)
    if source:
        check(snapshot(source) == original, "The sealed material run changed")
    for line in log.splitlines():
        if line.startswith(("FIELD_", "SUPPLY_", "HUNT_", "CAMP_")):
            print(line[:280])
    check(code == 0 and "FIELD_PASS " + phase in log and "FIELD_FAIL " not in log, f"See {base / 'qa.log'}")
    verify(base, jar)


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--jar", type=Path, help="Candidate for a new world, or required matching build for a checkpoint")
    cli.add_argument("--timeout", type=int, default=1200)
    cli.add_argument("--seed", type=int, default=18744)
    cli.add_argument("--art", choices=hunt.ARTS, default="petal_ward")
    mode = cli.add_mutually_exclusive_group()
    mode.add_argument("--hunt", metavar="SUPPLY_ID", help="Open a verified, closed material run in a new folder")
    mode.add_argument("--forage", metavar="HUNT_ID", help="Sample a natural opal, collect fish and make a blade")
    mode.add_argument("--verify", nargs=2, metavar=("PHASE", "ID"))
    mode.add_argument("--compile-only", action="store_true")
    args = cli.parse_args()
    java_tools()
    run.TESTS = BASE
    supply.BASE = BASE / "supply"
    hunt.BASE = BASE / "hunt"
    jar = game_jar(args)
    if args.verify:
        verify(session_folder(*args.verify), jar)
        return
    if args.compile_only:
        for stage in ("supply", "forage"):
            prepare(session_folder(stage, str(time.time_ns() // 1_000_000)), jar, stage)
        return
    phase = "forage" if args.forage else "hunt" if args.hunt else "supply"
    session = str(time.time_ns() // 1_000_000)
    campaign(args, phase, session_folder(phase, session), jar)


if __name__ == "__main__":
    main()
