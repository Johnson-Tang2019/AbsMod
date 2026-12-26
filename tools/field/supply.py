"""Run a no-gift material check in a new 1.21.1 survival world, with assisted navigation."""

import argparse
from collections import Counter
import os
from pathlib import Path
import re
import subprocess
import tempfile
import time

import run
from verify import check, profile, read_table, records


BASE = run.ROOT / "build/forge18/supply"


def verify(session, jar):
    check(re.fullmatch(r"[0-9]{13}", session), "Invalid field session")
    base = BASE / session
    name = f"absmod-supply-{session}"
    world = base / "saves" / name
    build = profile(base, None)
    release, = (base / "mods").glob("absmod-neoforge-*.jar")
    if jar:
        check(run.digest(jar) == run.digest(release), "Unexpected game JAR")
    args = run.read(base / "launch.args").splitlines()
    log = (base / "qa.log").read_text("utf8", errors="replace")
    check(f"-Dabsmod.supplyField={name}" in args and "FIELD_FAIL" not in log, "Wrong session")
    survey = "-Dabsmod.surveyOnly=true" in args
    check("SUPPLY_EMPTY survival=true" in log and "FIELD_PASS " + ("survey" if survey else "supply") in log,
          "Material check failed")
    check((world / "level.dat").is_file() and len(list((world / "playerdata").glob("*.dat"))) == 1,
          "Missing closed world")
    vault, = records(log.splitlines(), "SUPPLY_VAULT")
    check(int(vault["total"]) > 0 and "SUPPLY_SURVEY grove" in log, "Missing natural locations")
    found = {row["block"]: int(row["total"]) for row in records(log.splitlines(), "SUPPLY_FOUND")}
    for key, minimum in {"absmod:cherry_ore": 6, "absmod:rose_gold_ore": 3, "minecraft:amethyst_cluster": 3,
                         "minecraft:iron_ore": 3, "minecraft:deepslate_gold_ore": 1}.items():
        check(found.get(key, 0) >= minimum, f"Missing natural source for {key}")
    if not survey:
        check("SUPPLY_CAMP" in log, "No crafting camp")
        materials(base, world, args, log)
    print("SUPPLY_VERIFIED", session, build, "survey" if survey else "gathered")


def materials(base, world, args, log):
    """Compare real drops, recipes, crafting stats and both saved player inventories."""
    lines = log.splitlines()
    seed, = [arg.split("=", 1)[1] for arg in args if arg.startswith("-Dabsmod.supplySeed=")]
    saved, = (world / "playerdata").glob("*.dat")
    stats = read_table(world / "stats" / (saved.stem + ".json"))["stats"]
    check(stats["minecraft:custom"].get("minecraft:deaths", 0) == 0, "Player died")
    expected = {"minecraft:cherry_log": 6, "minecraft:pink_petals": 4, "minecraft:cobblestone": 11,
                "minecraft:raw_iron": 3, "minecraft:raw_gold": 1, "minecraft:amethyst_shard": 9,
                "absmod:cherry_crystal": 6, "absmod:raw_rose_gold": 3}
    breaks = records(lines, "SUPPLY_BREAK")
    mined = Counter(row["block"] for row in breaks)
    for item, required in expected.items():
        picked = sum(int(row["gained"]) for row in breaks if row["item"] == item and row["goal"] == row["block"])
        check(picked >= required and stats["minecraft:picked_up"].get(item, 0) >= required,
              f"Insufficient natural drops for {item}")
    check(mined == stats["minecraft:mined"], f"Break stats differ from {mined}")
    seen = set()
    surveys = {}
    for line in lines:
        if not line.startswith("SUPPLY_SURVEY block="):
            continue
        key = line.split()[1].split("=")[1]
        coords = re.findall(r"x=(-?\d+), y=(-?\d+), z=(-?\d+)", line.split(" found=")[1])
        surveys[key] = set(coords)
    for row in breaks:
        pos = tuple(row[k] for k in ("x", "y", "z"))
        check(pos not in seen, f"Repeated block at {pos}")
        seen.add(pos)
        if row["block"] == row["goal"] and row["block"] in surveys:
            check(pos in surveys[row["block"]], f"Unsourced block at {pos}")
        if row["block"] in ("absmod:cherry_ore", "absmod:rose_gold_ore"):
            check(row["tool"] == "minecraft:iron_pickaxe" and int(row["gained"]) == 1, row)
    for key, minimum in {"minecraft:wooden_pickaxe": 1, "minecraft:stone_pickaxe": 1, "minecraft:iron_pickaxe": 1,
                         "minecraft:crafting_table": 1, "minecraft:furnace": 1, "minecraft:pink_dye": 1,
                         "absmod:resonance_heart": 1, "absmod:blossom_staff": 1}.items():
        check(stats["minecraft:crafted"].get(key) == minimum, f"Wrong craft count for {key}")
    fuel, smelted = records(lines, "SUPPLY_FUEL"), records(lines, "SUPPLY_SMELT")
    check(len(smelted) == len(fuel) == 3, "Missing furnace operations")
    for prior, after, item, qty in zip(fuel, smelted, ("minecraft:iron_ingot", "minecraft:gold_ingot",
                                                     "absmod:rose_gold_ingot"), (3, 1, 3)):
        check(stats["minecraft:crafted"].get(item) == qty
              and after["item"] == item and int(prior["count"]) == int(after["count"]) == qty
              and int(after["end"]) - int(prior["start"]) >= 200 * qty, f"Furnace mismatch for {item}")
    vaults = records(lines, "SUPPLY_OPEN")
    echo, = records(lines, "SUPPLY_ECHO")
    check(vaults and all(v["table"] == "minecraft:chests/ancient_city" for v in vaults)
          and int(echo["index"]) == len(vaults) and int(echo["found"]) > 0, "No city chest")
    check(len(records(lines, "SUPPLY_READY")) == 7 and len(records(lines, "SUPPLY_FINISH")) == 1, "Incomplete kit")
    reader = run.MOD / "src/supplyfield/checks/SupplySaveCheck.java"
    cp = run.read(run.MD / "clientLegacyClasspath.txt").splitlines() + [str(run.MD / "artifacts/neoforge-21.1.265.jar")]
    with tempfile.TemporaryDirectory(prefix="read-", dir=base.parent) as scratch:
        subprocess.run([str(run.JAVA), "-Xmx192m", "-XX:ActiveProcessorCount=2", "-cp", os.pathsep.join(cp),
                        str(reader), str(world), saved.stem, seed], cwd=scratch, check=True, timeout=60)
    print("SUPPLY_FROM_WORLD", seed, "blocks", len(breaks), "chests", len(vaults))


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--jar", type=Path)
    cli.add_argument("--timeout", type=int, default=1300)
    cli.add_argument("--seed", type=int, default=18744)
    group = cli.add_mutually_exclusive_group()
    group.add_argument("--survey", action="store_true")
    group.add_argument("--verify", metavar="ID")
    group.add_argument("--compile-only", action="store_true")
    opts = cli.parse_args()
    if opts.verify:
        verify(opts.verify, opts.jar)
        return
    run.TESTS = BASE.parent
    session = str(time.time_ns() // 1_000_000)
    base = BASE / session
    libs, classes, cfg = run.prepare("supply", base, opts.jar)
    if opts.compile_only:
        return
    run.write(base / "options.txt", run.read(base / "options.txt") + "guiScale:3\n")
    settings = [f"-Dabsmod.supplyField=absmod-supply-{session}", f"-Dabsmod.supplySeed={opts.seed}",
                f"-Dabsmod.surveyOnly={str(opts.survey).lower()}"]
    code, log = run.launch_client(base, libs, classes, cfg, settings, opts.timeout)
    for line in log.splitlines():
        if line.startswith(("SUPPLY_", "FIELD_FAIL", "FIELD_PASS")):
            print(line[:300])
    if code or "FIELD_FAIL" in log or "FIELD_PASS " not in log:
        raise SystemExit(f"Failed supply run. See {base / 'qa.log'}")
    verify(session, opts.jar)


if __name__ == "__main__":
    main()
