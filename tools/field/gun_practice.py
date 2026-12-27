"""Verify six optional gun exercises with real TaCZ bullets, a cancelled reload and two separate client launches."""
import argparse
import json
import math
from pathlib import Path
import re
import shutil
import time
from uuid import UUID

from PIL import Image

import run
from ore_mining import java_tools
from verify import check, read_table


BASE = run.ROOT / "build/season37/gunpractice"
KEYS = ("tempo", "switch", "loop", "reload", "follow", "reserve")
FRAMES = ("01-control", "02-interrupted", "03-start", "04-first", "05-tempo", "06-other", "07-loop",
          "08-low", "09-reload", "10-ready", "11-follow", "12-saved", "13-restored")
STATES = [("spare", 0, 4), ("control", 0, 3), ("interrupted", 0, -1), ("cancel", 0, -1), ("start", 0, 8),
          ("open", 0, 7), ("tempo", 1, 6), ("switch", 3, 5), ("loop", 7, 4), ("repeat", 7, 3),
          ("loaded", 47, 24), ("follow", 63, 23), ("saved", 63, 23), ("cold", 63, 23)]
SHOTS = ("control", "open", "tempo", "switch", "loop", "repeat", "follow")
TARGETS = "AAABAAA"


def verify_persisted(world, player, team, enabled):
    marks = read_table(world / "advancements" / f"{player}.json")
    data = read_table(world / "ftbquests" / f"{team}.snbt")
    check(UUID(data["uuid"]) == team, "Different FTB owner")
    for suffix, name in enumerate(KEYS, 0xB1):
        mark = marks.get("absmod:progression/gun_practice/" + name, {})
        task, quest = f"56D0715C220000{suffix:02X}", f"56D0715C110000{suffix:02X}"
        check(mark.get("done", False) == enabled and ("complete" in mark.get("criteria", {})) == enabled
              and data.get("task_progress", {}).get(task, 0) == int(enabled)
              and all((data.get("completed", {}).get(key, 0) > 0) == enabled for key in (task, quest)), "Bad gun goal " + name)
    check(not marks.get("absmod:progression/technique/gun", {}).get("done"), "Split hits were counted as a burst")
    check(marks.get("absmod:progression/petal_reload", {}).get("done", False) == enabled, "Standard reload progress")


def verify_shots(events):
    check(len(events("ROUND")) == len(SHOTS), "Extra or missing rounds")
    ids, fired = {}, {}
    for i, (name, row) in enumerate(zip(SHOTS, events("ROUND")), 1):
        m = re.fullmatch(fr"{i} id=(\S+) slot={int(i == 1)} tick=(\d+)", row)
        check(m and UUID(m[1]) not in ids, "Wrong bullet " + row)
        ids[UUID(m[1])] = name
        fired[name] = int(m[2])
        if 3 <= i <= 6:
            check(8 <= fired[name] - fired[SHOTS[i-2]] <= 24, "Out of tempo " + row)
    timing, parts, damage = {}, {}, {}
    for row in events("HIT"):
        m = re.fullmatch(r"([AB]) id=(\S+) damage=([\d.]+) tick=(\d+)", row)
        check(m and UUID(m[2]) in ids and float(m[3]) > 0, "Unattributed damage " + row)
        name = ids[UUID(m[2])]
        check(m[1] == TARGETS[SHOTS.index(name)] and 0 <= int(m[4]) - fired[name] <= 40, "Wrong victim or time " + row)
        timing.setdefault(name, int(m[4]))
        parts[name] = parts.get(name, 0) + 1
        damage[name] = damage.get(name, 0) + float(m[3])
    check(list(timing) == list(SHOTS) and sum(parts.values()) > len(SHOTS), "Missing real split hit")
    check(0 < timing["switch"] - timing["tempo"] <= 40 and 0 < timing["loop"] - timing["tempo"] <= 80,
          "No timely change of target or return")
    check(events("KEY") == ["reload=82", "reload=82"], "Expected two R key presses")
    starts, finishes = [], []
    for row in events("RELOAD"):
        m = re.fullmatch(r"(start|finish) slot=(\d) ammo=(-?\d+) tick=(\d+)", row)
        check(m, "Unrecognized reload event " + row)
        (starts if m[1] == "start" else finishes).append(tuple(map(int, m.groups()[1:])))
    check([entry[:2] for entry in starts] == [(1, 3), (0, 3)] and finishes and finishes[-1][:2] == (0, 24)
          and all(ammo <= 3 for _, ammo, _ in finishes[:-1]), "No tactical transfer or interrupted gun gained ammo")
    check(len(events("TACTICAL")) == 2, "Unobserved tactical reloads")
    for row, (slot, _, tick), source in zip(events("TACTICAL"), starts, ("control", "repeat")):
        m = re.fullmatch(fr"slot={slot} tick=(\d+)", row)
        check(m and 0 < tick - timing[source] <= 100 and tick <= int(m[1]) < finishes[-1][2], "Bad reload start")
    done = finishes[-1][2]
    check(0 < done - starts[-1][2] <= 200 and done < fired["follow"] <= timing["follow"] <= done + 60,
          "New magazine was not used in time")
    return timing, parts, damage, done


def verify_stock(events, parts, damage, reopened):
    expected = [("cold", 23, 3, 43, 0)] if reopened else [
        ("fresh", 8, 4, 64, 0), ("control", 8, 3, 64, 1), ("interrupted", 8, 3, 64, 1),
        ("open", 7, 3, 64, 2), ("tempo", 6, 3, 64, 3), ("switch", 5, 3, 64, 4),
        ("loop", 4, 3, 64, 5), ("repeat", 3, 3, 64, 6), ("loaded", 24, 3, 43, 6),
        ("follow", 23, 3, 43, 7), ("saved", 23, 3, 43, 7)]
    check(len(expected) == len(events("STOCK")), "Missing ammunition checks")
    for row, (name, main, spare, reserve, count) in zip(events("STOCK"), expected):
        total = sum(parts[key] for key in SHOTS[:count])
        m = re.fullmatch(fr"{name} main={main} spare={spare} reserve={reserve} rounds={count} parts={total} "
                         r"a=([\d.]+) b=([\d.]+)", row)
        check(m, "Unbalanced ammunition " + row)
        for index, victim in enumerate("AB", 1):
            loss = sum(damage[k] for k, target in zip(SHOTS[:len(SHOTS) if reopened else count], TARGETS) if target == victim)
            check(math.isclose(float(m[index]), 100-loss, abs_tol=.002), "Damage mismatch " + row)


def verify_states(events, timing, finished, enabled, reopened):
    expected = (STATES[-1:] if reopened else STATES[:-1]) if enabled else [("absent", 0, -1)]
    check(len(expected) == len(events("STATE")), "Missing checkpoints")
    for row, (name, goals, ammo) in zip(events("STATE"), expected):
        m = re.fullmatch(fr"{name} personal={goals} ftb={goals} available={str(enabled).lower()} ammo={ammo} "
                         r"switch=(\d+) loop=(\d+) start=(\d+) pending=false follow=(\d+) now=(\d+)", row)
        check(m, "Wrong personal or FTB progress " + row)
        switch, loop, start, follow, now = map(int, m.groups())
        if name in SHOTS or name == "saved":
            source = "follow" if name == "saved" else name
            age = now - timing[source]
            previous = {"switch": "tempo", "loop": "switch"}.get(name)
            check(0 <= age < 40 and (switch, start, follow) == (40-age, 100-age, 0)
                  and loop == (80 + timing[previous] - now if previous else 0), "Incorrect hit projection " + row)
        elif name == "loaded":
            check(not (switch or loop or start) and follow == finished + 60 - now > 0, "Incorrect reload projection " + row)
        else:
            check(not (switch or loop or start or follow), "Stale timer " + row)


def verify_log(base, jar, reopened, prior, initial, enabled):
    profile = read_table(base / "profile.json")
    check(profile == {p.name: run.digest(p) for p in (base / "mods").glob("*.jar")}
          and profile.get(jar.name) == run.digest(jar) and any(k.startswith("tacz-") for k in profile) == enabled,
          "Different JAR or test dependencies")
    log = run.read(base / ("qa.log" if reopened else "first.log"))
    lines = log.splitlines()

    def events(label):
        key = "GUN_PRACTICE_" + label + " "
        return [line[len(key):] for line in lines if line.startswith(key)]

    check("GUN_PRACTICE_FAIL" not in log and events("PASS") == ["reopen=" + str(reopened).lower()], "Incomplete gun run")
    identity, = events("OWNER")
    player, team = map(UUID, identity.split(" team="))
    grants = ["tempo", "switch", "loop", "reload", "reserve", "follow"]
    check(events("GRANT") == (grants if enabled and not reopened else []), "Missing or repeated grants")
    check(events("OPTIONAL") == ([] if enabled else ["goals=6 pages=203-208 hint=trial.optional"]),
          "Missing gun dependency not signposted")
    identities = []
    if enabled:
        proof, = events("UUIDS")
        identities = list(map(UUID, proof.split()))
        check(len(set(identities)) == len(identities) == 4, "Reused gun or enemy")
    if reopened or not enabled:
        check(not any(events(k) for k in ("ROUND", "HIT", "RELOAD", "KEY", "TACTICAL")), "Unexpected firing activity")
        timing, parts, damage, finished = {}, {}, {}, 0
        if reopened:
            check((identity, identities) == initial[:2], "Changed player, team, guns or enemies")
            parts, damage = initial[2:]
        else:
            check(not events("UUIDS") and not events("STOCK"), "Unexpected optional equipment")
    else:
        timing, parts, damage, finished = verify_shots(events)
    if enabled:
        verify_stock(events, parts, damage, reopened)
    verify_states(events, timing, finished, enabled, reopened)
    folder = (base / "saves" / ("absmod-gunpractice-" + base.name)) if reopened else (base / "initial")
    verify_persisted(folder, player, team, enabled)
    frames = (FRAMES[-1:] if reopened else FRAMES[:-1]) if enabled else ("00-absent",)
    check(events("FRAME") == list(frames), "Missing game screenshots")
    hashes = {}
    for frame in frames:
        path = base / "screenshots" / (frame + ".png")
        with Image.open(path) as image:
            check(image.size == (960, 720), "Unexpected image size")
            image.verify()
        hashes[frame] = run.digest(path)
    evidence = base / ("reopen-frames.json" if reopened else "frames.json")
    if prior:
        check(read_table(evidence) == hashes, "Changed screenshots")
    else:
        run.write(evidence, json.dumps(hashes, indent=2) + "\n")
    print("GUN_PRACTICE_PASS", base.name, f"reopen={reopened} goals={6 if enabled else 0} "
          f"parts={sum(parts.values())} frames={len(frames)}")
    return identity, identities, parts, damage


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path, required=True)
    parser.add_argument("--lang", choices=("zh_cn", "en_us"), default="zh_cn")
    parser.add_argument("--without-guns", action="store_true", help="Single startup without the isolated TaCZ copy")
    parser.add_argument("--timeout", type=int, default=360)
    actions = parser.add_mutually_exclusive_group()
    actions.add_argument("--compile-only", action="store_true")
    actions.add_argument("--verify")
    args = parser.parse_args()
    options = {"lang": args.lang, "guns": not args.without_guns}
    if args.verify:
        check(re.fullmatch(r"\d{13}", args.verify), "Bad gunpractice run ID")
        base = BASE / args.verify
        check(base.resolve() == base and read_table(base / "gunpractice-test.json") == options, "Different test options")
    else:
        java_tools()
        run.TESTS = BASE
        base = BASE / str(time.time_ns() // 1_000_000)
        check(base.resolve() == base, "Linked test profile")
        libs, classes, cfg = run.prepare("gunpractice", base, args.jar)
        if args.compile_only:
            return
        if args.without_guns:
            # Park only the disposable dependency. No changes to the source profile or any pre-existing mod.
            tacz, = (base / "mods").glob("tacz-*.jar")
            manifest = read_table(base / "profile.json")
            check(tacz.resolve() == tacz and manifest.pop(tacz.name) == run.digest(tacz), "Unexpected TaCZ path")
            tacz.rename(base / (tacz.name + ".disabled"))
            run.write(base / "profile.json", json.dumps(manifest, indent=2) + "\n")
        run.write(base / "options.txt", run.read(base / "options.txt").replace("lang:zh_cn", "lang:" + args.lang) + "guiScale:3\n")
        run.write(base / "gunpractice-test.json", json.dumps(options, indent=2) + "\n")
    initial = None
    for reopened in ((False,) if args.without_guns else (False, True)):
        if not args.verify:
            name = "absmod-gunpractice-" + base.name
            props = ["-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8", "-Dabsmod.gunpracticeField=" + name,
                     "-Dabsmod.gunpracticeEnabled=" + str(options["guns"]).lower(),
                     "-Dabsmod.gunpracticeLanguage=" + args.lang, "-Dabsmod.gunpracticeReopen=" + str(reopened).lower()]
            code, log = run.launch_client(base, libs, classes, cfg, props, args.timeout)
            for line in log.splitlines():
                if line.startswith("GUN_PRACTICE_"):
                    print(line, flush=True)
            check(code == 0 and "GUN_PRACTICE_FAIL" not in log and "GUN_PRACTICE_PASS" in log, f"See {base / 'qa.log'}")
            if not reopened:
                shutil.copy2(base / "qa.log", base / "first.log")
                for folder in ("playerdata", "advancements", "ftbquests"):
                    shutil.copytree(base / "saves" / name / folder, base / "initial" / folder)
        initial = verify_log(base, args.jar, reopened, bool(args.verify), initial, options["guns"])


if __name__ == "__main__":
    main()
