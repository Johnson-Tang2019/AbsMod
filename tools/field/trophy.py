"""Check full-inventory trophies across death and two restarts in a new isolated solo world."""

import argparse
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import tempfile
import time

import run
from verify import check, read_table


BASE = run.ROOT / "build/season31/trophy"
MODES = ("fresh", "drain", "proof")
PICTURES = ("win-1", "win-2", "respawn", "full", "claim-1", "claim-2", "reopen")
CHECK = run.MOD / "src/trophyfield/checks/TrophySaveCheck.java"


def launch(jar, timeout, conflict):
    run.TESTS = BASE
    base = BASE / str(time.time_ns() // 1_000_000)
    lib, classes, cfg = run.prepare("trophy", base, jar)
    run.write(base / "options.txt", run.read(base / "options.txt") + "guiScale:3\n")
    name = "absmod-trophy-" + base.name
    for phase in MODES:
        flags = ["-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8", "-Dabsmod.trophyField=" + name,
                 "-Dabsmod.trophyMode=" + phase, "-Dabsmod.trophyConflict=" + str(conflict).lower()]
        code, log = run.launch_client(base, lib, classes, cfg, flags, timeout)
        for source, ext in (("qa.log", ".log"), ("launch.args", ".args")):
            (base / source).rename(base / (phase + ext))
        for line in log.splitlines():
            if line.startswith(("TROPHY_STATE", "TROPHY_PASS", "TROPHY_RETRY", "TROPHY_FAIL", "TROPHY_REOPEN")):
                print(line, flush=True)
        check(code == 0 and "TROPHY_FAIL" not in log and "TROPHY_PASS mode=" + phase in log, "See " + str(base))
        world = base / "saves" / name
        check(world.resolve() == world and world.is_dir(), "Expected the generated trophy world")
        snapshot = base / ("snapshot-" + phase)
        for pattern in ("level.dat", "playerdata/*.dat", "ftbquests/*.snbt", "stats/*.json", "advancements/*.json"):
            source, = world.glob(pattern)
            dest = snapshot / source.relative_to(world)
            dest.parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(source, dest)
            check(run.digest(source) == run.digest(dest), "Incomplete snapshot")
    return base


def record(log, phase):
    check("TROPHY_FAIL" not in log and log.count("TROPHY_PASS mode=") == 1, "Missing clean exit " + phase)
    check(f"TROPHY_PASS mode={phase} rounds=" + ("2" if phase == "fresh" else "0") in log, "Wrong round count")
    rows = re.findall(r"(?m)^TROPHY_STATE label=(\w+) wins=(\d+) pending=(\d+) held=(\d+) "
                      r"blocked=(\d+) delivered=(\d+) malformed=(\d+)$", log)
    states = {key: tuple(map(int, counters)) for key, *counters in rows}
    check(len(states) == len(rows) and "closed" in states, "Duplicate or missing audit")
    expected = {
        "fresh": {"open": (0, 0, 0), "win1": (1, 1, 0), "win2": (2, 2, 0), "before_death": (2, 2, 0),
                  "after_death": (2, 2, 0), "closed": (2, 2, 0)},
        "drain": {"open": (2, 2, 0), "still_full": (2, 2, 0), "claim1": (2, 1, 1), "claim2": (2, 0, 2),
                  "drained": (2, 0, 2), "text_retained": (2, 0, 2), "list_retained": (2, 0, 2), "closed": (2, 0, 2)},
        "proof": {"open": (2, 0, 2), "list_reopened": (2, 0, 2), "closed": (2, 0, 2)}
    }[phase]
    check(list(states) == list(expected) and all(states[k][:3] == v for k, v in expected.items()),
          "Wrong order, win count or trophy ownership")
    payments = re.findall(r"(?m)^TROPHY_RETRY tick=(\d+) before=(\d+) after=(\d+) slot=(\d+) held=(\d+)$", log)
    check(log.count("TROPHY_RETRY ") == len(payments) and len(payments) == (2 if phase == "drain" else 0),
          "Unexpected delivery")
    if phase == "fresh":
        check(states["before_death"][3] >= 2 and states["after_death"][3] > states["before_death"][3],
              "No blocked retry across death")
        check(len(set(re.findall(r"(?m)^TROPHY_SPAWN round=\d+ id=([0-9a-f-]+)$", log))) == 2,
              "Expected two distinct guardians")
    elif phase == "drain":
        first, second = (tuple(map(int, p)) for p in payments)
        check(first[1:] == (2, 1, 7, 1) and second[1:] == (1, 0, 8, 2)
              and first[0] < second[0] and first[0] % 20 == second[0] % 20 == 0, "Unexpected payment schedule")
        check(states["still_full"][3] and states["closed"][4] == 2 and states["text_retained"][5] >= 2
              and states["list_retained"][5] >= 2, "Missing retry checks")
    else:
        check(re.search(r"(?m)^TROPHY_REOPEN type=(9|11) values=431,432$", log)
              and states["list_reopened"][5] >= 2, "Missing repeated checks after reopening")
    owner, = re.findall(rf"(?m)^TROPHY_PROFILE mode={phase} player=([0-9a-f-]{{36}})$", log)
    return owner


def check_progress(folder, player, phase):
    team = read_table(folder / "ftbquests" / (player + ".snbt"))
    adv = read_table(folder / "advancements" / (player + ".json"))
    stats = read_table(folder / "stats" / (player + ".json"))["stats"]
    check(stats["minecraft:killed"]["absmod:bell_hare"] == 2 and stats["minecraft:custom"]["minecraft:deaths"] == 1
          and stats["minecraft:custom"]["minecraft:damage_dealt"] == 1920, "Wrong combat or death statistics")
    check(stats.get("minecraft:dropped", {}).get("minecraft:wooden_shovel", 0) == (0 if phase == "fresh" else 2),
          "Expected the two manual slot releases")
    timestamps = []
    for suffix, name in (("7B", "clear"), ("7C", "again")):
        quest = "56D0715C110000" + suffix
        task = "56D0715C220000" + suffix
        check(adv["absmod:progression/review/" + name]["done"] and team["task_progress"][task] == 1,
              "Missing solo progress " + name)
        timestamps.extend(team["completed"][key] for key in (quest, task))
    check(min(timestamps) > 0, "Missing completion timestamp")
    return timestamps


def verify(base, jar, conflict):
    check(base.resolve() == base and base.parent == BASE and re.fullmatch(r"\d{13}", base.name), "Unexpected profile")
    mods = {p.name: run.digest(p) for p in (base / "mods").glob("*.jar")}
    check(mods == read_table(base / "profile.json") and mods.get(jar.name) == run.digest(jar), "Wrong release")
    photos = {p.stem for p in (base / "screenshots").glob("*.png")}
    check(photos == set(PICTURES), "Missing or unexpected captures")
    traces = {mode: run.read(base / (mode + ".log")) for mode in MODES}
    check(("TROPHY_CONFLICT values=431,432" in traces["fresh"]) == conflict, "Wrong conflict fixture")
    players = {record(log, mode) for mode, log in traces.items()}
    check(len(players) == 1, "Player changed across restart")
    player, = players
    names = re.findall(r"(?m)^TROPHY_FRAME ([\w-]+)$", "\n".join(traces.values()))
    check(names == list(PICTURES), "Screenshots were captured out of order")
    files = [base / "profile.json", *(base / (mode + ".log") for mode in MODES)]
    for name in PICTURES:
        frame = base / "screenshots" / (name + ".png")
        image = frame.read_bytes()
        check(image.startswith(b"\x89PNG\r\n\x1a\n") and image[16:24] == bytes.fromhex("000003c0000002d0")
              and image[-8:-4] == b"IEND", "Invalid capture " + name)
        files.append(frame)
    libs = run.read(run.MD / "clientLegacyClasspath.txt").splitlines() + [str(run.MD / "artifacts/neoforge-21.1.265.jar")]
    progress = []
    with tempfile.TemporaryDirectory(dir=BASE) as temp:
        work = Path(temp)
        run.write(work / "check.args", "-proc:none --release 21 -encoding UTF-8 -cp " + run.quote(os.pathsep.join(libs))
                  + " -d " + run.quote(work) + " " + run.quote(CHECK))
        subprocess.run([run.JAVAC, "@check.args"], cwd=work, check=True, timeout=90)
        for mode in MODES:
            snapshot = base / ("snapshot-" + mode)
            progress.append(check_progress(snapshot, player, mode))
            files.extend([snapshot / "level.dat", snapshot / "playerdata" / (player + ".dat"),
                          snapshot / "ftbquests" / (player + ".snbt"), snapshot / "stats" / (player + ".json"),
                          snapshot / "advancements" / (player + ".json")])
            run.write(work / "verify.args", "-cp " + run.quote(os.pathsep.join([str(work), *libs]))
                      + " TrophySaveCheck " + run.quote(snapshot) + " " + mode + " " + player + " " + str(conflict).lower())
            subprocess.run([run.JAVA, "@verify.args"], cwd=work, check=True, timeout=90)
    check(progress[0] == progress[1] == progress[2], "Progress paid again")
    check(all(p.resolve() == p and p.is_file() for p in files), "Unexpected evidence path")
    proof = dict(release=mods[jar.name], sha256={p.relative_to(base).as_posix(): run.digest(p) for p in files})
    report = base / "trophy-proof.json"
    if report.exists():
        check(proof == read_table(report), "Evidence has changed")
    else:
        with report.open("x", encoding="utf-8", newline="\n") as stream:
            json.dump(proof, stream, indent=2)
            stream.write("\n")
    print("TROPHY_VERIFIED", base.name, "conflict=" + str(conflict), "starts=3 copies=6 kills=2 deaths=1 pending=2 claims=2 extra=0")


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--jar", type=Path, required=True)
    cli.add_argument("--verify", help="Recheck a closed trophy fixture and its evidence")
    cli.add_argument("--timeout", type=int, default=320)
    cli.add_argument("--conflict", action="store_true", help="Start with an incompatible queue in a fresh test world")
    args = cli.parse_args()
    check(not args.verify or re.fullmatch(r"\d{13}", args.verify), "Invalid session")
    verify(BASE / args.verify if args.verify else launch(args.jar, args.timeout, args.conflict), args.jar, args.conflict)


if __name__ == "__main__":
    main()
