"""Interrupt held practice controls in a fresh integrated 1.21.1 survival world."""

import argparse
from pathlib import Path
import re
import time

import run
from verify import check, read_table


INTERRUPTS = ["HURT", "MENU", "RELOAD", "REMOVED", "TRAVEL"]
SHOTS = {name.lower() + ".png" for name in INTERRUPTS + ["FAST", "NETHER", "MINING"]}


def verify(base, jar=None):
    profile = read_table(base / "profile.json")
    package, = (base / "mods").glob("absmod-neoforge-*.jar")
    check({p.name: run.digest(p) for p in (base / "mods").glob("*.jar")} == profile, "Different profile")
    if jar:
        check(profile[package.name] == run.digest(jar), "Candidate mismatch")
    log = run.read(base / "qa.log")
    check("FIELD_FAIL" not in log and re.search(
        r"(?m)^FIELD_PASS drillreset opens=6 closes=6 attacks=1 breaks=1 hurt=1 presses=14 releases=14 "
        r"reasserted=\d+ overlay=[1-9]\d*$", log), "Missing interruption or positive control")
    check(re.search(r"(?m)^DRILL_DARK attempts=[1-9]\d* opened=0$", log), "Missing dark blade control")
    guards = re.findall(r"(?m)^DRILL_SAFE (\w+) ticks=(\d+) cuts=(\d+) damage=0 hp=80$", log)
    check([(case, n) for case, _, n in guards] == [(name, "1") for name in INTERRUPTS] + [("FAST", "5")]
          and all(int(ticks) >= 22 for _, ticks, _ in guards), f"Held checks {guards}")
    seen = re.findall(r"(?m)^DRILL_ACK (\w+) (\w+) id=([\w-]+) interval=([.\d]+) at=(\d+)$", log)
    expected = [(case, cut) for case in INTERRUPTS for cut in ("DRAW", "FRESH")]
    expected.extend(("FAST", cut) for cut in ["DRAW"] + ["FIVE"] * 5 + ["HIT"])
    check([(case, cut) for case, cut, *_ in seen] == expected, f"Missing or extra attack {seen}")
    check(len({entry[2] for entry in seen}) == len(expected)
          and all(0 < float(entry[3]) <= 4.01 for entry in seen), "Attack identity or speed")
    chain = [int(row[-1]) for row in seen if row[1] == "FIVE"]
    check(all(a < b for a, b in zip(chain, chain[1:])), "Chain order")
    world = base / "saves" / ("absmod-drillreset-" + base.name)
    file, = (world / "advancements").glob("*.json")
    goals = {k.rsplit("/", 1)[1] for k, v in read_table(file).items()
             if k.startswith("absmod:progression/practice/") and v.get("done")}
    check(goals == {"draw", "chain"}, f"Wrong saved lessons {goals}")
    pictures = list((base / "screenshots").glob("*.png"))
    check({p.name for p in pictures} == SHOTS and all(p.stat().st_size > 5000 for p in pictures),
          "Missing control pictures")
    print("DRILL_RESET_PASS", base.name, profile[package.name][:12],
          "interrupts=5 stage=9 acks=17 heldDamage=0 freshHits=1 dirt=1 photos=8", flush=True)


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--jar", type=Path)
    cli.add_argument("--timeout", type=int, default=480)
    mode = cli.add_mutually_exclusive_group()
    mode.add_argument("--compile-only", action="store_true")
    mode.add_argument("--verify", help="Closed session ID")
    args = cli.parse_args()
    run.TESTS = run.ROOT / "build/forge18"
    root = run.TESTS / "drillreset"
    if args.verify:
        check(re.fullmatch("[0-9]{13}", args.verify), "Expected numeric session ID")
        verify(root / args.verify, args.jar)
        return
    base = root / str(time.time_ns() // 1_000_000)
    libs, classes, cfg = run.prepare("drillreset", base, args.jar)
    if args.compile_only:
        return
    run.write(base / "options.txt", run.read(base / "options.txt") + "guiScale:2\n")
    props = [f"-Dabsmod.drillReset=absmod-drillreset-{base.name}"]
    code, log = run.launch_client(base, libs, classes, cfg, props, args.timeout)
    for line in log.splitlines():
        if line.startswith(("FIELD_", "DRILL_")):
            print(line, flush=True)
    if code or "FIELD_FAIL" in log:
        raise SystemExit(f"Inspect {base / 'qa.log'}")
    verify(base, args.jar)


if __name__ == "__main__":
    main()
