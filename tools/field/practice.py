"""Run the actual practice controls across two launches of an isolated 1.21.1 single-player world."""

import argparse
import json
from pathlib import Path
import re
import shutil
import time

import run
from shader_profile import PROFILES, configure, shaders_enabled, verify as verify_shader
from verify import check, read_table


PHASES = {
    "initial": {"start": 0, "blocked": 0, "draw": 1, "diamond": 1, "returned": 1, "disconnect": 1},
    "reopen": {"reopen": 1, "chain": 3, "left": 3, "complete": 7, "exit": 7},
}
ACTIONS = {"initial": ["draw", "swap", "disconnect"], "reopen": ["chain"] * 5 + ["left", "right"]}
TRACKS = {"initial": ("draw",), "reopen": ("chain", "left", "right")}
MILESTONES = ("draw", "chain", "step")


def advancement_file(base):
    file, = (base / "saves" / ("absmod-practice-" + base.name) / "advancements").glob("*.json")
    return file


def learned(file):
    data = read_table(file)
    return [name for name in MILESTONES if data.get("absmod:progression/practice/" + name, {}).get("done")]


def validate_shots(log, phase, continuous):
    records = re.findall(r"(?m)^PRACTICE_FRAME ([a-z]+)-(\d+) tick=(\d+) millis=(\d+) cuts=(\d+) "
                         r"active=(\w+) first=(\w+) hidden=(\w+) turn=(\S+)$", log)
    shots = {}
    for name, n, tick, ms, cuts, active, first, hidden, turn in records:
        check((first == "true") == (name in ("draw", "right")), "Camera mode " + name)
        check((hidden == "true") == (name in ("draw", "left")), "Effect mode " + name)
        check((first == "true") == (turn == "none"), "Player pose source " + name)
        group = shots.setdefault(name, [])
        check(int(n) == len(group), f"Duplicate or missing frame {name}-{n}")
        group.append(dict(file=f"{name}-{n}.png", tick=int(tick), ms=int(ms), cuts=int(cuts),
                          active=active == "true", first=first == "true", hidden=hidden == "true",
                          turn=None if turn == "none" else float(turn)))
    check(tuple(shots) == TRACKS[phase], "Wrong takes " + phase)
    for name, group in shots.items():
        cuts = 5 if name == "chain" else 1
        gap = max(b["tick"] - a["tick"] for a, b in zip(group, group[1:]))
        check(all(a["tick"] < b["tick"] and a["ms"] < b["ms"] for a, b in zip(group, group[1:])), "Clock order")
        check(not continuous or gap == 1, f"{name} has a {gap}-tick gap")
        check(group[0]["cuts"] == 0 and not group[0]["active"] and group[-1]["cuts"] == cuts, "Lead or tail")
        for number in range(1, cuts+1):
            active = [f for f in group if f["cuts"] == number and f["active"]]
            check(len(active) >= 4, f"Missing movement {name} #{number}")
            if not active[0]["first"]:
                turns = [f["turn"] for f in active]
                check(max(turns) - min(turns) > .09, f"No shoulder turn {name} #{number}")
        print("PRACTICE_SHOT", name, len(group), "frames", "max_tick_step", gap, "wall_ms",
              group[-1]["ms"] - group[0]["ms"], flush=True)
    return shots


def verify(base, jar, continuous, require_held=False):
    from PIL import Image

    manifest = read_table(base / "profile.json")
    mode = run.read(base / "renderer.txt").strip()
    if jar:
        check(manifest.get(jar.name) == run.digest(jar), "Different candidate")
    identities, attacks, sessions = set(), set(), set()
    takes = {}
    held = "-Dabsmod.practiceHeldExit=true" in run.read(base / "reopen.args")
    check(not require_held or held, "This run did not exercise held exits")
    for phase, progress in PHASES.items():
        log = (base / (phase + ".log")).read_text(encoding="utf-8-sig", errors="replace")
        verify_shader(base, mode, manifest, log)
        check("PRACTICE_RENDER shader=" + str(shaders_enabled(mode)).lower() in log, "Different shader path")
        check("FIELD_FAIL" not in log, "Failed " + phase)
        modes = re.findall(r"(?m)^PRACTICE_MODE ([\w-]+) open=(\w+)$", log)
        expected_modes = ["true", "false", "true"] if phase == "initial" else ["true", "false"] * (4 if held else 2)
        check([m for _, m in modes] == expected_modes, "Practice mode transitions " + str(modes))
        if held and phase == "reopen":
            progress = {**progress, "held": 7}
            stops = re.findall(r"(?m)^PRACTICE_PROTECTED (\w+) canceled=(\d+) escaped=(\d+)$", log)
            check([name for name, *_ in stops] == ["right", "offhand"]
                  and all(int(count) >= 8 and escaped == "0" for _, count, escaped in stops), "Target was not protected")
            check(re.search(r"(?m)^PRACTICE_UNBLOCKED adjacent=[1-9]\d* fresh=[1-9]\d*$", log),
                  "Neighbouring block or fresh target press was blocked")
        for index, (token, opened) in enumerate(modes):
            if opened == "true":
                check(token not in sessions, "Repeated practice session")
                sessions.add(token)
            else:
                check(modes[index-1][0] == token, "Late acknowledgement closed a different drill")
        entries = re.findall(r"(?m)^PRACTICE_ENTER (\w+) retry=(\w+)$", log)
        check(entries == ([("draw", "false"), ("chain", "true")] if phase == "initial" else [("chain", "false")]),
              f"Wrong resume {entries}")
        checks = re.findall(r"(?m)^PRACTICE_CHECK (\w+) personal=(\d+) quests=(\d+) soul=([\w-]+) weapon=([\w-]+) "
                            r"affection=17 hits=0 points=0 damage=0 wear=3/7$", log)
        check([(name, int(mask)) for name, mask, *_ in checks] == list(progress.items()), "Unexpected state " + phase)
        for name, mask, quests, soul, weapon in checks:
            identities.add((soul, weapon))
            check(not int(quests) & ~int(mask), "Premature quest " + name)
            if name in ("complete", "held"):
                check(int(quests) == 7, "FTB practice path did not complete")
        earns = re.findall(r"(?m)^PRACTICE_EARN (\w+)$", log)
        check(earns == (["draw"] if phase == "initial" else ["chain", "step"]), "Awards " + phase)
        notices = re.findall(r"(?m)^PRACTICE_NOTICE (\w+) player=([\w-]+) dimension=(\S+) tick=(\d+)$", log)
        check([notice[0] for notice in notices] == earns
              and all(owner == advancement_file(base).stem and dimension == "minecraft:overworld" and int(tick) > 0
                      for _, owner, dimension, tick in notices), "Wrong journey notifications " + phase)
        acks = re.findall(r"(?m)^PRACTICE_ACK (\w+) id=([\w-]+) seq=(\d+) at=(\d+) slot=0 hidden=(\w+)$", log)
        check([a[0] for a in acks] == ACTIONS[phase], "Unauthorized or missing cut " + phase)
        check(all(int(a[2]) < int(b[2]) and int(a[3]) < int(b[3]) for a, b in zip(acks, acks[1:])), "Order")
        for name, attack, _, _, hidden in acks:
            check(attack not in attacks and (hidden == "true") == (name in ("draw", "left")), "Repeated attack or FX")
            attacks.add(attack)
        recovery = re.findall(r"(?m)^PRACTICE_RECOVERY (\w+) sampled=(\d+)$", log)
        check(tuple(n for n, _ in recovery) == TRACKS[phase] and all(int(t) >= 20 for _, t in recovery),
              "Missing settled poses")
        if phase == "initial":
            check("PRACTICE_SAFE entity=husk damage=0" in log, "No obstruction control")
        else:
            sides = re.findall(r"(?m)^PRACTICE_STEP (\w+) lateral=(-?[\d.]+)$", log)
            check([n for n, _ in sides] == ["left", "right"] and -.75 >= float(sides[0][1]) >= -1.60
                  and .75 <= float(sides[1][1]) <= 1.60, "Incorrect footwork")
        shots = validate_shots(log, phase, continuous)
        frames = sum(map(len, shots.values()))
        check(f"FIELD_PASS practice={phase} acks={len(acks)} frames={frames}" in log, "Incomplete run")
        takes.update(shots)
    check(len(identities) == 1 and len(attacks) == 10, "Restart changed identity or replayed a cut")
    check(learned(base / "initial-advancements.json") == ["draw"]
          and learned(advancement_file(base)) == list(MILESTONES), "Progress was not saved")
    expected = {frame["file"] for group in takes.values() for frame in group} | {"obstruction.png", "diamond.png"}
    if held:
        expected.update(("protected-right.png", "protected-offhand.png", "mine-neighbour.png", "mine-fresh.png"))
    images = {p.name: p for p in (base / "screenshots").glob("*.png")}
    check(set(images) == expected, "Missing or extra screenshots")
    for path in images.values():
        with Image.open(path) as image:
            check(image.width >= 900 and image.height >= 600, "Bad resolution")
            image.verify()
    report = {"renderer": mode, "takes": takes, "sha256": {name: run.digest(path) for name, path in images.items()}}
    index = base / "practice.json"
    if index.exists():
        check(read_table(index) == report, "Changed screenshot, recording order or renderer")
    else:
        run.write(index, json.dumps(report, indent=2, sort_keys=True) + "\n")
    print(f"PRACTICE_SAVED {base.name} renderer={mode} images={len(images)} cuts=10 lessons=3 ftb=3 "
          f"restart=1 damage=0 gains=0 held_exits={2 if held else 0}", flush=True)


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("profile", choices=PROFILES, default="plain", nargs="?")
    cli.add_argument("--jar", type=Path)
    cli.add_argument("--timeout", type=int, default=480)
    cli.add_argument("--continuous", action="store_true", help="Require every game tick of each recorded drill")
    cli.add_argument("--held-exit", action="store_true",
                     help="Require mouse capture and verify held exits, adjacent mining and a fresh target press")
    action = cli.add_mutually_exclusive_group()
    action.add_argument("--compile-only", action="store_true")
    action.add_argument("--verify", help="Check an existing pair of closed sessions without launching a client")
    args = cli.parse_args()
    run.TESTS = run.ROOT / "build/forge18"
    root = run.TESTS / "practice"
    if args.verify:
        check(re.fullmatch(r"[0-9]{13}", args.verify), "Expected a numeric session")
        verify(root / args.verify, args.jar, args.continuous, args.held_exit)
        return
    stamp = str(time.time_ns() // 1_000_000)
    base = root / stamp
    libs, classes, resources = run.prepare("practice", base, args.jar)
    if args.compile_only:
        return
    configure(base, args.profile)
    run.write(base / "renderer.txt", args.profile + "\n")
    run.write(base / "options.txt", run.read(base / "options.txt") + "guiScale:2\n")
    for phase in PHASES:
        props = ["-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8",
                 f"-Dabsmod.practiceField=absmod-practice-{stamp}",
                 "-Dabsmod.practiceHeldExit=" + str(args.held_exit and phase == "reopen").lower(),
                 "-Dabsmod.practiceShader=" + str(shaders_enabled(args.profile)).lower(), "-Dabsmod.practiceReopen=" +
                 str(phase == "reopen").lower()]
        code, log = run.launch_client(base, libs, classes, resources, props, args.timeout)
        (base / "qa.log").rename(base / (phase + ".log"))
        (base / "launch.args").rename(base / (phase + ".args"))
        for line in log.splitlines():
            if re.match(r"FIELD_(PASS|FAIL)|PRACTICE_(CHECK|EARN|RECOVERY|STEP|SAFE|ENTER|ACK)", line):
                print(line, flush=True)
        if code or "FIELD_FAIL" in log or f"FIELD_PASS practice={phase}" not in log:
            raise SystemExit(f"Failed {phase} run. See {base / (phase + '.log')}")
        if phase == "initial":
            shutil.copy2(advancement_file(base), base / "initial-advancements.json")
    verify(base, args.jar, args.continuous, args.held_exit)


if __name__ == "__main__":
    main()
