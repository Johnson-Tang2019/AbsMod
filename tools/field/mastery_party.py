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
import shader_profile


MATRIX = "beta_assists_alpha,beta,alpha,alpha_assists_beta"


def review_feedback(base, manifest, profiles):
    from PIL import Image
    from verify import check
    check(set(profiles) == set(party.PLAYERS), "Missing rendering profile")
    for name, mode in profiles.items():
        folder = base / name
        log = party.session_log(folder)
        shader_profile.verify(folder, mode, manifest, log)
        records = re.findall(r"(?m)^FEEDBACK_READY local=2 remote=2 defeats=2 updates=(\d+) tick=(\d+)", log)
        check(len(records) == 1 and int(records[0][0]) >= 8 and "PARTY_FAIL" not in log,
              f"Private packet isolation or timer failed for {name}: {records}")
        expected = ["first", "cooling", "bow", "hidden", "empty", "ready", "expired"]
        if name == party.PLAYERS[1]:
            expected.insert(0, "observer")
        frames = re.findall(r"(?m)^FEEDBACK_FRAME name=(\w+) pack=(\S+) art=\d+ tick=(\d+) ready=(\d+)", log)
        check([f[0] for f in frames] == expected, f"Missing feedback frames {name}: {frames}")
        for label, pack, now, deadline in frames:
            check(pack == shader_profile.active_pack(mode), "Shader mismatch")
            if label != "observer":
                check(deadline == records[0][1], "Deadline changed when switching weapons")
            with Image.open(folder / "screenshots" / (label + ".png")) as image:
                # Scan the left margin for the opaque cooldown bar, never infer HUD visibility from log text.
                strip = image.crop((10, 0, 240, image.height // 2)).convert("RGB")
                colors = {rgb: count for count, rgb in strip.getcolors(strip.width * strip.height)}
                # The lower-ranked staff shows only a short 1-point fill on the first kill.
                defeat = colors.get((255, 192, 220), 0) >= 16
                cooling = colors.get((211, 169, 245), 0) >= 36
                restored = colors.get((134, 229, 212), 0) >= 36
                check(defeat == (label == "first") and cooling == (label in {"cooling", "bow"})
                      and restored == (label == "ready"),
                      f"Wrong visible feedback {name} {label} {defeat=} {cooling=} {restored=}")
        party.report(base.name, f"FEEDBACK_PASS {name} {mode} events=2+2 private=2 frames={len(frames)}")


def verify(base, jar):
    """Read server saves and packets after shutdown, independent of the in-memory test assertions."""
    from verify import check, profile, read_table

    build = profile(base, None)
    manifest = read_table(base / "profile.json")
    if jar:
        check(manifest.get(jar.name) == run.digest(jar), "Different weapon mastery build")
    extra = base / "feedback.json"
    if extra.is_file():
        review_feedback(base, manifest, read_table(extra))
    for participant in (("server",) if extra.is_file() else ("server", *party.PLAYERS)):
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
    parser.add_argument("--feedback", choices=shader_profile.PROFILES, help="Test private cues, HUD and hand changes")
    parser.add_argument("--viewer", choices=shader_profile.PROFILES, default="plain")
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
    if args.feedback:
        profiles = dict(zip(party.PLAYERS, (args.feedback, args.viewer)))
        run.write(base / "feedback.json", json.dumps(profiles, indent=2) + "\n")
        for name in ("server", *party.PLAYERS):
            folder = base / name
            launch = folder / "launch.args"
            flags = "-Dabsfield.feedback=true\n"
            if name != "server":
                mode = profiles[name]
                shader_profile.configure(folder, mode)
                flags += f"-Dabsfield.pack={shader_profile.active_pack(mode)}\n"
            run.write(launch, flags + run.read(launch))
    party.monitor(base, args)
    verify(base, args.jar)
    party.report(base.name, "MASTERY_PARTY_PASS server=1 clients=2 sync=0,1,2")


if __name__ == "__main__":
    main()
