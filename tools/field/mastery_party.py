"""Opt-in two-player weapon mastery check using the existing local party runner."""

import argparse
import json
import os
from pathlib import Path
import re
import subprocess
import tempfile
import time
from uuid import UUID

import party
import run


MATRIX = "beta_assists_alpha,beta,alpha,alpha_assists_beta"


def verify(base, jar):
    """Read server saves and packets after shutdown, independent of the in-memory test assertions."""
    from verify import check, profile, read_table

    build = profile(base, None)
    manifest = read_table(base / "profile.json")
    if jar:
        check(manifest.get(jar.name) == run.digest(jar), "Different weapon mastery build")
    for participant in ("server", *party.PLAYERS):
        files = {p.name: run.digest(p) for p in (base / participant / "mods").glob("*.jar")}
        check(files == manifest, f"Changed test mods for {participant}")
    server = base / "server"
    world = server / ("absmod-party-" + base.name)
    plan = read_table(base / "plan.json")
    shared = not plan["separate"]
    log = party.session_log(server)
    teams, = re.findall(r"(?m)^PARTY_TEAM shared=(true|false) ids=([0-9a-f-]{36})/([0-9a-f-]{36})", log)
    check(teams[0] == str(shared).lower() and (teams[1] == teams[2]) == shared, "Unexpected FTB grouping")
    check(plan["profile"] == "mastery" and "PARTY_FAIL" not in log
          and "PARTY_PASS mastery rounds=4 shared=" + teams[0] in log, "Incomplete party run")
    rounds = [json.loads(l[13:]) for l in log.splitlines() if l.startswith("PARTY_RESULT ")]
    check(len(rounds) == 4 and rounds == read_table(base / "rounds.json"), "Server results differ")
    check([r["match"] for r in rounds] == MATRIX.split(","), "Incorrect assists")
    wins = [0, 0]
    for row, winner, damage in zip(rounds, [0, 1, 0, 1], [(4, 8), (0, 1), (1, 0), (8, 4)]):
        wins[winner] += 1
        check(row["killer"] == party.PLAYERS[winner] and row["shared"] == shared
              and len(row["fighters"]) == 2, "Unexpected personal kill")
        for index, fighter in enumerate(row["fighters"]):
            got = wins[index] > 0
            check(fighter["name"] == party.PLAYERS[index] and fighter["damage"] == damage[index]
                  and fighter["kills"] == fighter["points"] == wins[index], "Shared weapon points")
            check(fighter["personal"] == fighter["awakened"] == got and fighter["ftb"] == (got or shared),
                  "Incorrect personal or team progress")
            check(fighter["health"] == (13 - index if got else 10)
                  and (fighter["cooldown"] > 0) == got, "Healing or cooldown mismatch")
    cache = {entry["name"]: str(UUID(entry["uuid"])) for entry in read_table(server / "usercache.json")}
    args = [str(world.resolve())]
    for index, name in enumerate(party.PLAYERS):
        history = re.findall(rf"PARTY_SYNC player={name} kills=(\d+) points=(\d+)", party.session_log(base / name))
        check(history == [("0", "0"), ("1", "1"), ("2", "2")], f"Unexpected client updates for {name}: {history}")
        player = cache[name]
        earned = read_table(world / "advancements" / (player + ".json"))
        for mark in ("first", "awaken"):
            check(earned["absmod:progression/tempering/" + mark]["done"] is True, f"Unrecorded {mark} for {name}")
        args += [player, str(rounds[-1]["fighters"][index]["cooldown"])]
    completed = set()
    for file in (world / "ftbquests").glob("*.snbt"):
        data = read_table(file)
        if "56D0715C11000045" in data["completed"]:
            check(data["task_progress"]["56D0715C22000045"] == 1
                  and data["completed"]["56D0715C22000045"] > 0, "Missing team objective")
            completed.add(file.stem)
    check(completed == set(teams[1:]), "Team credit leaked to another save")
    classpath = run.read(run.MD / "clientLegacyClasspath.txt").splitlines()
    classpath.append(str(run.MD / "artifacts/neoforge-21.1.265.jar"))
    reader = Path(__file__).resolve().with_name("MasterySaveCheck.java")
    # Minecraft logging may rotate logs on startup. Keep a read-only audit out of the recorded run.
    with tempfile.TemporaryDirectory(prefix="read-", dir=base.parent) as scratch:
        subprocess.run([str(run.JAVA), "-Xmx192m", "-XX:ActiveProcessorCount=2", "-cp", os.pathsep.join(classpath),
                        str(reader), *args], cwd=scratch, check=True, timeout=60)
    party.report(base.name, f"MASTERY_PARTY_SAVED {build} players=2 teams={len(completed)} sync=0,1,2")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path)
    parser.add_argument("--separate", action="store_true", help="Use individual FTB teams for the control run")
    parser.add_argument("--compile-only", action="store_true")
    parser.add_argument("--verify", nargs="+", help="Recheck closed mastery party sessions")
    parser.add_argument("--timeout", type=int, default=540)
    args = parser.parse_args()
    args.profile = "mastery"
    args.unbound_sync = "off"
    args.matrix = MATRIX
    run.TESTS = run.ROOT / "build/forge18"
    parent = run.TESTS / "mastery-party"
    if args.verify:
        for stamp in args.verify:
            if not re.fullmatch(r"[0-9]{13}", stamp):
                parser.error("Expected numeric mastery party sessions")
            verify(parent / stamp, args.jar)
        return
    base = parent / str(time.time_ns() // 1_000_000)
    _, classes, resources = run.prepare("masteryparty", base, args.jar)
    if args.compile_only:
        return
    party.setup(base, classes, resources, args)
    party.monitor(base, args)
    verify(base, args.jar)
    party.report(base.name, "MASTERY_PARTY_PASS server=1 clients=2 sync=0,1,2")


if __name__ == "__main__":
    main()
