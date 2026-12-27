"""Single-player blade interruption tests. Press Minecraft bindings, not operating-system input devices."""

import argparse
import json
from pathlib import Path
import re
import time

import run
from shader_profile import PROFILES, configure, shaders_enabled, verify as verify_shader
from verify import check, read_table


PHASES = "START RELOAD HELD RELEASE RECOVER PLACE MINE THROUGH TURN MIRROR PASS OFFHAND RESTORE REST LEFT SETTLE"
SWINGS = ["START", "RELEASE", "TURN", "PASS", "LEFT"]


def verify(base, jar, require_heavy=False):
    from PIL import Image

    mode = run.read(base / "renderer.txt").strip()
    manifest = read_table(base / "profile.json")
    log = (base / "qa.log").read_text(encoding="utf-8-sig", errors="replace")
    if jar:
        check(manifest.get(jar.name) == run.digest(jar), "Different candidate")
    verify_shader(base, mode, manifest, log)
    heavy = "-Dabsmod.breakHeavyReload=true" in run.read(base / "launch.args")
    check(not require_heavy or heavy, "This session did not include heavy interruption")
    passes = re.findall(r"(?m)^FIELD_PASS bladeBreak acks=5 frames=(\d+) reasserted=(\d+) offhandModels=(\d+)$", log)
    check("FIELD_FAIL" not in log and len(passes) == 1, "Unfinished test")
    size, reasserted, models = map(int, passes[0])
    check(models > 0, "No offhand player models")
    phases = re.findall(r"(?m)^BREAK_PHASE (\w+) tick=(\d+)$", log)
    check([key for key, _ in phases] == PHASES.split() + (["DARK"] if heavy else []), "Missing scenario")
    marks = {key: int(tick) for key, tick in phases}
    check(all(int(a[1]) < int(b[1]) for a, b in zip(phases, phases[1:])), "Wrong order")
    swings = re.findall(r"(?m)^BREAK_ACK (\w+) id=([\w-]+) seq=(\d+) tick=(\d+) held=(\w+) arm=(\w+)$", log)
    check([name for name, *_ in swings] == SWINGS and len({s[1] for s in swings}) == 5, "Swing count or identity")
    check(all(int(a[2]) + 1 == int(b[2]) for a, b in zip(swings, swings[1:])), "Missed authorizations")
    for name, uid, seq, tick, held, arm in swings:
        check(arm == ("LEFT" if name in ("PASS", "LEFT") else "RIGHT"), "Hand " + name)
        check((held == "true") == (name in ("START", "PASS")), "Wrong release " + name)
        check(marks[name] <= int(tick) < marks[PHASES.split()[PHASES.split().index(name) + 1]], "Late " + name)
    reloads = re.findall(r"(?m)^BREAK_RELOAD old=(\d+) new=(\d+) overlayTicks=(\d+) shader=(\w+)$", log)
    check(len(reloads) == 1, "Missing resource reload")
    before, after, overlay, shader = reloads[0]
    check(int(before) < int(after) and int(overlay) > 0
          and (shader == "true") == shaders_enabled(mode), "Reload generation or pipeline")
    mining = re.findall(r"(?m)^BREAK_DIRT mining=(\d+) breaks=1 wear=2$", log)
    check(len(mining) == 1 and int(mining[0]) > 0, "Native dirt break")
    trace = re.findall(r"(?m)^BREAK_FRAME ([a-z]+)-(\d+) ms=(\d+) acks=(\d+) arm=(\w+) main=(\w+) "
                       r"active=(\w+) anchor=(\w+) down=(\w+) mining=(\w+)$", log)
    images = {p.stem: p for p in (base / "screenshots").glob("*.png")}
    check(len(trace) == len(images) == size and {f"{n}-{t}" for n, t, *_ in trace} == set(images), "Frame count")
    check(all(int(a[1]) < int(b[1]) and int(a[2]) < int(b[2]) for a, b in zip(trace, trace[1:])), "Timeline")
    for name, tick, ms, count, arm, main, active, anchor, down, destroying in trace:
        if name in ("held", "mine", "through", "restore", "rest"):
            check(active == "false", f"Unexpected motion at {name} {tick}")
        if main == "false":
            check(active == anchor == "false", f"Residual blade pose at {tick}")
        if name == "mirror" and arm == "LEFT":
            check(active == "false", "Wrong-handed swing")
        if destroying == "true":
            check(name == "mine" and active == "false", f"Custom motion while digging {tick}")

    def shots(name, **properties):
        keys = ["scene", "tick", "ms", "count", "arm", "main", "active", "anchor", "down", "mining"]
        matches = [row for row in trace if row[0] == name
                   and all(row[keys.index(k)] == v for k, v in properties.items())]
        check(matches, f"No screenshot of {name} {properties}")
        return matches

    shots("start", active="true", down="true")
    if heavy:
        opened = re.findall(r"(?m)^BREAK_HEAVY_OPEN generation=(\d+) remaining=(\d+) samples=(\d+)$", log)
        notices = re.findall(r"(?m)^BREAK_HEAVY_NOTICE key=(\S+) windup=(\d+) cooldown=(\d+)$", log)
        closed = re.findall(r"(?m)^BREAK_HEAVY_STOP generation=(\d+) overlays=(\d+) silent=(\d+) shader=(\w+)$", log)
        check(len(opened) == len(notices) == len(closed) == 1, "Missing or repeated heavy cancellation")
        old, remaining, samples = map(int, opened[0])
        key, pending, delay = notices[0]
        generation, overlays, silent, pipeline = closed[0]
        check(old == int(after) and 3 <= remaining <= 7 and samples >= 3, "Interrupted outside windup")
        check(key == "combat.absmod.heavy_cancelled.interrupted" and pending == "0" and 1 <= int(delay) <= 8,
              "Wrong heavy result or cooldown")
        check(int(generation) > old and int(overlays) > 0 and int(silent) >= 18 and pipeline == shader,
              "Missing second reload or early stop")
        check(log.count("BREAK_CURIO normal=open dark=charge") == 1, "Shared G binding not scoped to a dark blade")
        windup = shots("dark", active="true", count="5", down="false", arm="LEFT", main="true")
        quiet = shots("dark", active="false", count="5", down="false", arm="LEFT", main="true")
        check(len(windup) >= 2 and int(quiet[-1][1]) - int(windup[-1][1]) >= 12, "Missing heavy before or after frames")
    shots("held", active="false", down="true", count="1")
    shots("mine", mining="true", down="true", count="2")
    shots("through", down="true", count="2")
    shots("turn", arm="RIGHT", anchor="true", active="true")
    shots("mirror", arm="LEFT", anchor="true", active="false")
    shots("pass", arm="LEFT", anchor="true", active="true")
    shots("offhand", arm="LEFT", main="false", anchor="false", down="true")
    shots("rest", main="true", active="false", anchor="true", down="true")
    for name, count in (("recover", "2"), ("settle", "5")):
        action = shots(name, active="true", down="false", count=count)
        rest = shots(name, active="false", down="false", count=count)
        check(len(action) > 3 and int(action[-1][1]) < int(rest[0][1]), "Incomplete recovery " + name)
    for p in images.values():
        with Image.open(p) as image:
            check(image.width >= 900 and image.height >= 600, "Small viewport")
            image.verify()
    record = {"frames": [list(f) for f in trace], "sha256": {name: run.digest(p) for name, p in images.items()}}
    index = base / "blade-breaks.json"
    if index.exists():
        check(read_table(index) == record, "Screenshot or frame log changed")
    else:
        run.write(index, json.dumps(record, sort_keys=True, indent=2) + "\n")
    print(f"BREAK_SAVED {base.name} {mode} frames={size} reload={before}->{after} held_resets={reasserted} "
          f"digging_ticks={mining[0]} offhand_models={models} acks=5 heavy_canceled={int(heavy)}", flush=True)


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("profile", choices=PROFILES, default="plain", nargs="?")
    cli.add_argument("--jar", type=Path)
    cli.add_argument("--timeout", type=int, default=480)
    cli.add_argument("--heavy-reload", action="store_true", help="Also reload during a live dark blade windup")
    group = cli.add_mutually_exclusive_group()
    group.add_argument("--compile-only", action="store_true")
    group.add_argument("--verify", help="Check the closed session without launching the game")
    args = cli.parse_args()
    run.TESTS = run.ROOT / "build/forge18"
    root = run.TESTS / "bladebreak"
    if args.verify:
        check(re.fullmatch(r"[0-9]{13}", args.verify), "Expected a numeric session")
        verify(root / args.verify, args.jar, args.heavy_reload)
        return
    stamp = str(time.time_ns() // 1_000_000)
    base = root / stamp
    libs, classes, resources = run.prepare("bladebreak", base, args.jar)
    if args.compile_only:
        return
    configure(base, args.profile)
    run.write(base / "renderer.txt", args.profile + "\n")
    run.write(base / "options.txt", run.read(base / "options.txt") + "guiScale:2\n")
    props = [f"-Dabsmod.bladeBreakField=absmod-blade-break-{stamp}",
             "-Dabsmod.breakHeavyReload=" + str(args.heavy_reload).lower(),
             "-Dabsmod.breakShaders=" + str(shaders_enabled(args.profile)).lower()]
    code, log = run.launch_client(base, libs, classes, resources, props, args.timeout)
    for line in log.splitlines():
        if re.match(r"FIELD_(PASS|FAIL)|BREAK_(PHASE|ACK|RELOAD|DIRT|HEAVY)", line):
            print(line, flush=True)
    if code or "FIELD_FAIL" in log:
        raise SystemExit(f"Failed. See {base / 'qa.log'}")
    verify(base, args.jar, args.heavy_reload)


if __name__ == "__main__":
    main()
