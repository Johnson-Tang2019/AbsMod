"""Compare legacy and current FTB rose-gold behavior in hidden, isolated survival clients."""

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

BASE = run.ROOT / "build/season46/alloy-qa"
OWNER = "380df991-f603-344c-a090-369bad2a924a"
NATURAL = run.ROOT / "build/season46/first-camp/forge18"
STOCK = NATURAL / "supply/1798588996732"
SPENT = NATURAL / "hunt/1798589298182"
COMPLETED = run.ROOT / "build/forge18/reopen/1798545910784"
CASES = {"stock": STOCK, "spent": SPENT, "completed": COMPLETED, "fresh": None, "legacy": STOCK, "reopen": None}
ALLOY, TASK = "79667ABB4706871A", "1240299B47BFBFA8"
PAW, BLADE, ORE = "0D575533E7E4BE32", "10D294E7E7DE7BAA", "71E0E638CC9A9003"
TRIGGER = "absmod:progression/rose_alloy"
OLD = "09e7d0eb"


def folder(stamp):
    check(re.fullmatch("[0-9]{13}", stamp), "Use a numeric field ID")
    path = BASE / stamp
    check(path.resolve() == path, "Unexpected linked session")
    return path


def save(base, name, data):
    run.write(base / name, json.dumps(data, ensure_ascii=False, indent=2, sort_keys=True) + "\n")


def snapshot(world):
    check(world.resolve() == world and all(not p.is_symlink() and not p.is_junction() for p in world.rglob("*")),
          "Refusing linked world")
    return reopen.snapshot(world)


def source(mode, prior):
    base = CASES[mode]
    if mode == "reopen":
        base = folder(prior)
        check(read_table(base / "alloy.json")["case"] in ("stock", "spent", "fresh"), "Unexpected previous run")
        check("FIELD_PASS alloy " in run.read(base / "qa.log"), "Previous run did not finish")
    if base is None:
        return None
    check("All dimensions are saved" in run.read(base / "qa.log"), "Expected a closed field world")
    world, = (base / "saves").glob("absmod-*")
    check(world.resolve() == world and re.fullmatch(r"absmod-(supply|guardians|alloy)-[0-9]{13}", world.name)
          and (world / "playerdata" / f"{OWNER}.dat").is_file(), "Missing original world or player")
    return world


def graph(pack, legacy):
    data = reopen.quest_data(pack)[2]
    q = data[ALLOY]
    check(q.get("dependencies", []) == ([PAW] if legacy else []), "Unexpected rose-gold dependencies")
    check(q["tasks"] == [{"advancement": TRIGGER, "criterion": "", "id": TASK, "type": "advancement"}]
          and not q.get("rewards"), "Wrong condition or rewards")
    check(data[PAW]["dependencies"] == [BLADE], "Changed paw requirement")
    return {key: sorted(q.get("dependencies", [])) for key, q in data.items()}


def launch(args):
    mode = args.case
    base = folder(str(time.time_ns() // 1_000_000))
    base.mkdir(parents=True, exist_ok=False)
    legacy, _ = reopen.reference(base, OLD)
    old, new = graph(legacy, True), graph(reopen.EXPORT, False)
    check({**old, ALLOY: []} == new, "Unexpected dependency or quest changes")
    java_tools()
    run.TESTS = BASE
    pack = legacy if mode == "legacy" else reopen.EXPORT
    lib, classes, cfg = run.prepare("alloyunlock", base, args.jar, quests_from=pack, private_window=True)
    if args.compile_only:
        return
    run.write(base / "options.txt", run.read(base / "options.txt") + "guiScale:3\n")
    src = source(mode, args.prior)
    name, count = "absmod-alloy-" + base.name, 1
    if src:
        from alloy_unlock_check import read_state
        before = snapshot(src)
        name = src.name
        count = read_state(src)["ingots"]
        save(base, "source.json", before)
        dst = base / "saves" / name
        shutil.copytree(src, dst, ignore=shutil.ignore_patterns("session.lock"))
        check(snapshot(dst) == before, "Copied world differs")
    jar, = (base / "mods").glob("absmod-neoforge-*.jar")
    save(base, "alloy.json", {"case": mode, "prior": args.prior, "name": name,
                              "player": OWNER, "file": jar.name, "sha256": run.digest(jar),
                              "source": str(src.relative_to(run.ROOT)) if src else None,
                              "ingots": count, "legacy": OLD, "definitions": reopen.snapshot(pack)})
    props = [f"-Dabsmod.alloyMode={mode}", f"-Dabsmod.alloyWorld={name}", f"-Dabsmod.alloyPlayer={OWNER}",
             f"-Dabsmod.alloyCount={count}"]
    print("ALLOY_RUN", mode, base.name, flush=True)
    try:
        code, log = run.launch_client(base, lib, classes, cfg, props, args.timeout)
    finally:
        if src:
            check(snapshot(src) == before, "Original verification world changed")
    for line in log.splitlines():
        if line.startswith(("ALLOY_", "FIELD_")):
            print(line, flush=True)
    check(code == 0 and "FIELD_FAIL" not in log and "FIELD_PASS alloy" in log, f"Client failed ({code}) at {base}")
    from alloy_unlock_check import verify
    verify(base)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("case", choices=CASES, nargs="?")
    parser.add_argument("--jar", type=Path)
    parser.add_argument("--prior", help="Numeric alloy run to reopen")
    parser.add_argument("--compile-only", action="store_true")
    parser.add_argument("--verify", nargs="+", help="Read completed test IDs without launching a game")
    parser.add_argument("--timeout", type=int, default=360)
    args = parser.parse_args()
    if args.verify:
        if args.case or args.prior or args.compile_only or args.jar:
            parser.error("Use --verify alone")
        from alloy_unlock_check import verify
        runs = {}
        for stamp in args.verify:
            base = folder(stamp)
            verify(base)
            runs[read_table(base / "alloy.json")["case"]] = base
        if "legacy" in runs and "stock" in runs:
            for name in ("profile.json", "source.json"):
                check(read_table(runs["legacy"] / name) == read_table(runs["stock"] / name),
                      f"Different {name} in the two control runs")
            print("ALLOY_PAIR_VERIFIED", runs["legacy"].name, runs["stock"].name)
    else:
        if not args.case or bool(args.prior) != (args.case == "reopen"):
            parser.error("Choose a case and use --prior only for reopen")
        launch(args)


if __name__ == "__main__":
    main()
