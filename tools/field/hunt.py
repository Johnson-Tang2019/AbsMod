"""Play a checked copy of an assisted gathering session through three paid ranks against natural enemies."""

import argparse
from collections import Counter
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import tempfile
import time

import run
import supply
from first_steps import TASKS
from reopen import snapshot
from verify import check, profile, read_table, records


BASE = supply.BASE.parent / "hunt"
ARTS = ("dewfall", "tailwind", "petal_ward")


def source(session):
    check(re.fullmatch(r"[0-9]{13}", session), "Invalid supply ID")
    folder = supply.BASE / session
    path = folder / "saves" / f"absmod-supply-{session}"
    check(path.is_dir() and path.resolve() == path and "FIELD_PASS supply" in run.read(folder / "qa.log"),
          "Expected a closed supply session")
    return path


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--jar", type=Path)
    cli.add_argument("--art", choices=ARTS, default="petal_ward")
    cli.add_argument("--timeout", type=int, default=1150)
    group = cli.add_mutually_exclusive_group(required=True)
    group.add_argument("--source", metavar="ID")
    group.add_argument("--verify", metavar="ID")
    opts = cli.parse_args()
    if opts.verify:
        verify(opts.verify, opts.jar)
        return
    world = source(opts.source)
    supply.verify(opts.source, opts.jar)
    original = snapshot(world)
    run.TESTS = BASE.parent
    session = str(time.time_ns() // 1_000_000)
    base = BASE / session
    libs, classes, cfg = run.prepare("supply", base, opts.jar)
    check(read_table(base / "profile.json") == read_table(world.parents[1] / "profile.json"), "Mismatched releases")
    copy = base / "saves" / world.name
    shutil.copytree(world, copy, ignore=shutil.ignore_patterns("session.lock"))
    check(snapshot(copy) == original, "Inexact test copy")
    args = run.read(world.parents[1] / "launch.args").splitlines()
    seed, = [a.split("=", 1)[1] for a in args if a.startswith("-Dabsmod.supplySeed=")]
    run.write(base / "origin.json", json.dumps({"source": opts.source, "art": opts.art, "seed": int(seed),
                                               "files": original}, indent=2) + "\n")
    run.write(base / "options.txt", run.read(base / "options.txt") + "guiScale:3\n")
    settings = [f"-Dabsmod.supplyField={world.name}", f"-Dabsmod.supplySeed={int(seed)}",
                f"-Dabsmod.huntArt={ARTS.index(opts.art) + 1}"]
    code, log = run.launch_client(base, libs, classes, cfg, settings, opts.timeout)
    check(snapshot(world) == original, "Source world changed")
    for line in log.splitlines():
        if line.startswith(("HUNT_START", "HUNT_KILL", "HUNT_PAY", "HUNT_FINISH", "FIELD_FAIL", "FIELD_PASS")):
            print(line)
    if code or "FIELD_FAIL" in log or "FIELD_PASS hunt" not in log:
        raise SystemExit(f"Failed hunt. See {base / 'qa.log'}")
    verify(session, opts.jar)


def verify_fights(stats, lines, art, end):
    payments, kills = records(lines, "HUNT_PAY"), records(lines, "HUNT_KILL")
    tracks = {r["entity"]: r for r in records(lines, "HUNT_TRACK")}
    casts = records(lines, "HUNT_CAST")
    count = int(end["kills"])
    check(len(casts) == int(end["casts"]) == stats["minecraft:used"]["absmod:blossom_staff"], "Wrong cast count")
    check([int(row["wear"]) for row in casts] == list(range(1, len(casts) + 1)), "Unexpected durability")
    check(all(int(b["tick"]) - int(a["tick"]) >= 20 for a, b in zip(casts, casts[1:])), "Skipped spell cooldown")
    check(len(kills) == len({r["entity"] for r in kills}) == count and
          {r["id"] for r in kills + payments} == {end["id"]}, "Wrong kills or identity")
    actual = Counter(tracks[r["entity"]]["type"] for r in kills)
    check(actual == stats["minecraft:killed"], f"Wrong natural kill stats {actual}")
    check(len(payments) == 3, "Wrong payments")
    for rank, (row, fee) in enumerate(zip(payments, (4, 12, 30)), 1):
        check(int(row["rank"]) == int(row["before"]) - int(row["after"]) == rank
              and int(row["kills"]) == fee and int(row["art"]) == art, row)
    expiry = 0
    effects = Counter()
    for n, row in enumerate(kills, 1):
        victim = tracks[row["entity"]]
        check(victim["reason"] == "NATURAL" and victim["ai"] == "true" and victim["hp"] == victim["max"], victim)
        attacks = [r for r in casts if r["entity"] == row["entity"]]
        check(attacks and float(attacks[-1]["hp"]) == 0 and attacks[-1]["tick"] == row["tick"]
              and all(float(r["distance"]) < 17 for r in attacks), "Unconfirmed final cast")
        rank = sum(n > threshold for threshold in (4, 12, 30))
        tick, observed = int(row["tick"]), int(row["logged"])
        check(int(row["num"]) == n and int(row["rank"]) == rank and 1 <= observed - tick <= 6, row)
        prior = int(row["before"])
        check(prior == max(0, expiry - tick), f"Premature cooldown reset {row}")
        active = row["triggered"] == "true"
        if active:
            check(not prior and rank, row)
            duration = int(row["duration"])
            if art == 1:
                check(float(row["hp"]) > float(row["prior"]), "No healing")
            else:
                value = 20 * (2 * rank + 1 if art == 2 else rank + 1)
                check(value - (observed - tick) <= duration <= value, row)
            effects[rank] += 1
            expiry = int(row["after"]) + observed
            check(tick + 200 <= expiry <= observed + 200, row)
        else:
            check((not rank or prior or art == 1) and int(row["after"]) == max(0, expiry - observed), row)
    check(sum(effects.values()) == int(end["procs"]) and
          all(effects[i] == int(end[k]) for i, k in enumerate(("first", "second", "third"), 1)), end)
    print("HUNT_COUNTS", dict(actual), "effects", dict(effects), "paid", [r["ticks"] for r in payments])


def verify_tasks(world, procs):
    personal, = (world / "advancements").glob("*.json")
    team, = (world / "ftbquests").glob("*.snbt")
    flags, data = read_table(personal), read_table(team)
    for i, name in enumerate(TASKS):
        done = i in (0, 1, 2, 5, 6) or i == 3 and procs > 0
        quest = f"56D0715C110000{0x44 + i:02X}"
        child = f"56D0715C220000{0x44 + i:02X}"
        check(flags.get("absmod:progression/tempering/" + name, {}).get("done", False) == done, name)
        check(data["task_progress"].get(child, 0) == int(done), child)
        for key in (quest, child):
            check(bool(data["completed"].get(key, 0)) == done, key)


def verify(session, jar):
    check(re.fullmatch(r"[0-9]{13}", session), "Invalid hunt ID")
    base = BASE / session
    origin = read_table(base / "origin.json")
    start = source(origin["source"])
    check(snapshot(start) == origin["files"], "Altered supply session")
    world = base / "saves" / start.name
    build = profile(base, None)
    check(read_table(base / "profile.json") == read_table(start.parents[1] / "profile.json"), "Mismatched profile")
    release, = (base / "mods").glob("absmod-neoforge-*.jar")
    if jar:
        check(run.digest(release) == run.digest(jar), "Unexpected release")
    log = (base / "qa.log").read_text("utf8", errors="replace")
    check("FIELD_FAIL" not in log and "FIELD_PASS hunt" in log, "Test did not finish")
    lines = log.splitlines()
    saved, = (world / "playerdata").glob("*.dat")
    stats = read_table(world / "stats" / (saved.stem + ".json"))["stats"]
    check(not stats["minecraft:custom"].get("minecraft:deaths", 0), "Unexpected death")
    begin, = records(lines, "HUNT_START")
    end, = records(lines, "HUNT_FINISH")
    count = int(end["kills"])
    art = ARTS.index(origin["art"]) + 1
    check(int(begin["art"]) == art and begin["natural"] == "true" and begin["player"] == saved.stem
          and int(begin["seed"]) == origin["seed"] and count == 33, "Wrong session")
    verify_fights(stats, lines, art, end)
    verify_tasks(world, int(end["procs"]))
    reader = run.MOD / "src/supplyfield/checks/HuntSaveCheck.java"
    cp = run.read(run.MD / "clientLegacyClasspath.txt").splitlines() + [str(run.MD / "artifacts/neoforge-21.1.265.jar")]
    with tempfile.TemporaryDirectory(prefix="read-", dir=BASE) as scratch:
        command = [str(run.JAVA), "-Xmx192m", "-XX:ActiveProcessorCount=2", "-cp", os.pathsep.join(cp),
                   str(reader), str(start), str(world), saved.stem, str(count), origin["art"]]
        output = subprocess.run(command, cwd=scratch, check=True, timeout=60, stdout=subprocess.PIPE)
    saved_data, = records(output.stdout.decode("utf8", "replace").splitlines(), "HUNT_NBT")
    check(saved_data["id"] == end["id"] and saved_data["wear"] == end["casts"], "Changed recorded staff")
    print("HUNT_NBT", saved_data["id"], "wear", saved_data["wear"])
    print("HUNT_VERIFIED", session, build, origin["art"], end)


if __name__ == "__main__":
    main()
