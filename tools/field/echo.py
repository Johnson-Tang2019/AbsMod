"""Check six landmark echoes with two real clients on a copy of the landmark survey world."""

import argparse
import json
from pathlib import Path
import re
import shutil
import subprocess
import time
from uuid import UUID

import party
import run


SURVEY = run.MOD / "build/landmark-server"
SITES = ("bloom_tea_house", "brook_wheel", "dew_observatory", "snow_bell_lodge", "sun_dial_ruins", "tide_arch")
PLAYERS = party.PLAYERS


def check(ok, message):
    if not ok:
        raise RuntimeError(message)


def configure(base, classes, resources, args, *, profile="echo"):
    args.profile = "chest" if args.shared_chest else profile
    args.separate = False
    args.unbound_sync = "off"
    args.matrix = "marks" if args.without_quests else "quests"
    party.setup(base, classes, resources, args)
    root = base / "server"
    if args.shared_chest:
        # Observe the vanilla container-generation criterion on the server. No loot modifier or reward.
        run.write(resources / "data/absfield/advancement/open_mill.json", json.dumps({
            "criteria": {"opened": {"trigger": "minecraft:player_generates_container_loot",
                                     "conditions": {"loot_table": "absmod:chests/landmarks/brook_wheel"}}}
        }) + "\n")
    else:
        source = SURVEY / "landfall"
        rows = run.read(SURVEY / "landmarks.tsv").splitlines()
        check(tuple(row.split("\t")[0] for row in rows) == SITES and (source / "level.dat").is_file()
              and not any((source / "playerdata").glob("*.dat")), "Expected the six-site empty survey world")
        world = root / ("absmod-party-" + base.name)
        shutil.copytree(source, world, ignore=shutil.ignore_patterns("session.lock"))
        shutil.copyfile(SURVEY / "landmarks.tsv", root / "landmarks.tsv")
    props = root / "server.properties"
    run.write(props, run.read(props).replace("minecraft:flat", "minecraft:normal")
              .replace("generate-structures=false", "generate-structures=true")
              .replace("difficulty=easy", "difficulty=peaceful"))
    options = base / PLAYERS[1] / "options.txt"
    run.write(options, run.read(options).replace("lang:zh_cn", "lang:en_us"))


def play(base, timeout, *, prefix="ECHO"):
    started = time.monotonic()
    jobs, handles = {}, []
    try:
        jobs["server"] = party.launch(base, "server", handles)
        seen = set()
        while True:
            check(time.monotonic() - started < timeout, f"{prefix} trial timeout in {base}")
            for name, process in list(jobs.items()):
                log = party.session_log(base / name)
                for line in re.findall(rf"(?m)^{prefix}_.*", log):
                    if (name, line) not in seen:
                        party.report(name, line)
                        seen.add((name, line))
                    check(prefix + "_FAIL" not in line, f"See {base / name / 'session.log'}")
                if name == "server" and "Done (" in log and PLAYERS[0] not in jobs:
                    for player in PLAYERS:
                        jobs[player] = party.launch(base, player, handles)
                if process.poll() is not None:
                    end = prefix + ("_PASS" if name == "server" else "_CLOSED")
                    check(not process.returncode and end in log, f"Unexpected exit. See {base / name / 'session.log'}")
            if len(jobs) == 3 and all(proc.returncode is not None for proc in jobs.values()):
                break
            time.sleep(.6)
    finally:
        server = jobs.get("server")
        if server and server.poll() is None:
            try:
                server.stdin.write(b"stop\n")
                server.stdin.flush()
            except OSError:
                pass
        for proc in jobs.values():
            try:
                proc.wait(timeout=25)
            except subprocess.TimeoutExpired:
                proc.terminate()
                proc.wait(timeout=20)
        for handle in handles:
            handle.close()


def verify(base, jar):
    manifest = json.loads(run.read(base / "profile.json"))
    if jar:
        check(manifest.get(jar.name) == run.digest(jar), "Unexpected candidate JAR")
    for participant in ("server", *PLAYERS):
        actual = {p.name: run.digest(p) for p in (base / participant / "mods").glob("*.jar")}
        check(actual == manifest, "Mismatched game profiles")
    server = base / "server"
    log = party.session_log(server)
    quests = json.loads(run.read(base / "plan.json"))["matrix"] == "quests"
    check("ECHO_PASS quests=" + str(quests).lower() in log and "ECHO_FAIL" not in log, "No successful server exit")
    world = server / ("absmod-party-" + base.name)
    ids = {row["name"]: str(UUID(row["uuid"])) for row in json.loads(run.read(server / "usercache.json"))}
    if json.loads(run.read(base / "plan.json"))["profile"] == "chest":
        verify_chest(base, world, ids)
        return
    for index, name in enumerate(PLAYERS):
        data = json.loads(run.read(world / "advancements" / (ids[name] + ".json")))
        marks = {key.removeprefix("absmod:progression/echoes/") for key, entry in data.items()
                 if key.startswith("absmod:progression/echoes/") and entry.get("done")}
        # The second player's final criterion was intentionally revoked to exercise the duplicate guard.
        check(marks == set(SITES) | ({"complete"} if index == 0 else set()), f"Unexpected saved marks {name}: {marks}")
        client = party.session_log(base / name)
        check("ECHO_REJOIN" in client and "ECHO_CLOSED" in client and "ECHO_FAIL" not in client, "Client ended early")
        for page in ("before", "full", "after"):
            for view in ("index", "site"):
                path = base / name / "screenshots" / f"echo-{page}-{view}.png"
                check(path.is_file() and path.stat().st_size > 5000, f"Missing view {path}")
    party.report(base.name, f"ECHO_SAVED clients=2 shared=true quests={quests} marks=6+6 views=12")


def verify_chest(base, world, ids):
    row = json.loads(run.read(base / "server/chest.json"))
    gains = {}
    for index, name in enumerate(PLAYERS):
        earned = json.loads(run.read(world / "advancements" / (ids[name] + ".json")))
        for key in ("harmony/chest_chime", "progression/follow_the_compass", "progression/echoes/brook_wheel"):
            check(earned["absmod:" + key]["done"], f"Missing {key} for {name}")
        for key in ("absfield:open_mill", "absmod:progression/at_the_threshold"):
            check(bool(earned.get(key, {}).get("done")) == (index == 0), f"Unexpected {key} for {name}")
        for item, count in row[name].items():
            gains[item] = gains.get(item, 0) + count
        client = party.session_log(base / name)
        check("ECHO_CLOSED" in client and "ECHO_FAIL" not in client and "ECHO_RACE" in client
              and "ECHO_PROBE echo" in client and "ECHO_PROBE quiet" in client, f"Client evidence {name}")
        for key in ("probe", "inventory"):
            check((base / name / "screenshots" / f"chest-{key}.png").stat().st_size > 5000, f"Missing {name} {key}")
    check(gains == row["rolled"] and gains.get("absmod:cherry_crystal") == 1, "Unaccounted chest items")
    party.report(base.name, f"CHEST_SAVED clients=2 single_roll=1 items={sum(gains.values())} views=4")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path)
    parser.add_argument("--compile-only", action="store_true")
    parser.add_argument("--without-quests", action="store_true", help="Skip FTB objectives during development")
    parser.add_argument("--shared-chest", action="store_true", help="Two players race for a freshly generated mill chest")
    parser.add_argument("--verify", metavar="SESSION", help="Read back files from a closed run")
    parser.add_argument("--timeout", type=int, default=480)
    args = parser.parse_args()
    run.TESTS = run.ROOT / "build/season19"
    group = "chest" if args.shared_chest else "echo"
    root = run.TESTS / group
    if args.verify:
        if not re.fullmatch(r"[0-9]{13}", args.verify):
            parser.error("Expected a local numeric session")
        verify(root / args.verify, args.jar)
        return
    base = root / str(time.time_ns() // 1_000_000)
    _, classes, resources = run.prepare(group, base, args.jar)
    if args.compile_only:
        return
    configure(base, classes, resources, args)
    play(base, args.timeout)
    verify(base, args.jar)


if __name__ == "__main__":
    main()
