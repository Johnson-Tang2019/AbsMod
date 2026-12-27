"""Check live role handoffs, real client inputs, visible timers, personal criteria, and the FTB quest."""

import argparse
import json
from pathlib import Path
import re
import time

import run
import shader_profile


def verify(base, jar):
    from PIL import Image
    from verify import read_table

    def check(valid, detail):
        if not valid:
            raise ValueError(detail)

    manifest = json.loads(run.read(base / "profile.json"))
    if jar:
        check(manifest.get(jar.name) == run.digest(jar), "Not the requested packaged build")
    profile = run.read(base / "renderer.txt").strip()
    log = (base / "qa.log").read_text(encoding="utf-8-sig", errors="replace")
    shader_profile.verify(base, profile, manifest, log)
    check("FIELD_PASS feedback relays=5 criteria=3 bullets=1" in log and "FIELD_FAIL " not in log,
          "Incomplete game run")
    rows = re.findall(r"(?m)^FIELD_RELAY role=(\w+) recovery=(true|false) tick=(\d+) target=([\w-]+)", log)
    check(len(rows) == 10 and len({row[-1] for row in rows}) == 1, f"Wrong target or duplicate hit {rows}")
    for i, role in enumerate(["BLADE", "BOW", "BLADE", "STAFF", "GUN"]):
        first, last = rows[2*i:2*i+2]
        check(first[:2] == ("BOW" if role == "STAFF" else "STAFF", "false")
              and last[:2] == (role, "true") and 0 < int(last[2]) - int(first[2]) <= 80, "Invalid relay")
        if i:
            check(int(first[2]) - int(rows[2*i-1][2]) >= 100, "Early renewal")
    frames = re.findall(r"(?m)^FIELD_FRAME photo=([\w-]+) soft=(\w+)", log)
    expected = {f"{n}-{state}" for n in range(5) for state in ("open", "away", "switch", "cooling", "late", "expired")}
    extended = "FIELD_PLAN feedback=2" in log
    if extended:
        expected |= {"0-notices", *(f"{n}-early" for n in range(5))}
        frame_ticks = dict(re.findall(r"(?m)^FIELD_FRAME photo=([\w-]+) soft=\w+ tick=(\d+)", log))
        for n in range(5):
            trigger = int(rows[2*n+1][2])
            elapsed = [int(frame_ticks[f"{n}-{state}"]) - trigger for state in ("early", "cooling", "late", "expired")]
            check(0 <= elapsed[0] < 20 <= elapsed[1] < elapsed[2] < 100 <= elapsed[3],
                  f"Incorrect five-second recovery in round {n}: {elapsed}")
    check(len(frames) == len(expected) and {name for name, _ in frames} == expected, f"Missing frames {frames}")
    accents = {"open": (255, 190, 209), "switch": (143, 232, 220), "cooling": (214, 182, 250)}
    for name, soft in frames:
        check(soft == str(shader_profile.shaders_enabled(profile)).lower(), "Unexpected shader mode")
        with Image.open(base / "screenshots" / (name + ".png")) as image:
            x, y = image.width // 2, image.height // 2
            area = image.crop((x - 240, y + 48, x + 240, y + 105)).convert("RGB")
            colors = {rgb: count for count, rgb in area.getcolors(area.width * area.height)}
            bars = {key for key, rgb in accents.items() if colors.get(rgb, 0) > 25}
            state = name.split("-")[1]
            want = set() if state in ("away", "expired", "notices") else {"cooling" if state in ("early", "late") else state}
            check(bars == want, f"Incorrect HUD in {name}: {bars}, expected {want}")
    world = base / "saves" / ("absmod-feedback-" + base.name)
    player, = (world / "advancements").glob("*.json")
    progress = json.loads(run.read(player))["absmod:progression/feedback/relay"]
    check(progress["done"] and set(progress["criteria"]) == {"bow", "blade", "staff"}, "Incomplete saved roles")
    teams = [read_table(file) for file in (world / "ftbquests").glob("*.snbt")]
    check(sum(t.get("completed", {}).get("56D0715C1100004D", 0) > 0 and
              t.get("completed", {}).get("56D0715C2200004D", 0) > 0 and
              t.get("task_progress", {}).get("56D0715C2200004D") == 1 for t in teams) == 1, "Incomplete FTB data")
    print("FEEDBACK_SAVED", base.name, f"frames={len(frames)} roles=3 FTB=1", profile, flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path)
    parser.add_argument("--profile", choices=shader_profile.PROFILES, default="plain")
    parser.add_argument("--compile-only", action="store_true")
    parser.add_argument("--verify")
    parser.add_argument("--timeout", type=int, default=420)
    opts = parser.parse_args()
    run.TESTS = run.ROOT / "build/forge18"
    parent = run.TESTS / "feedback"
    if opts.verify:
        if not re.fullmatch(r"[0-9]{13}", opts.verify):
            parser.error("Expected a numeric field session")
        verify(parent / opts.verify, opts.jar)
        return
    stamp = str(time.time_ns() // 1_000_000)
    base = parent / stamp
    libs, classes, resources = run.prepare("feedback", base, opts.jar)
    if opts.compile_only:
        return
    shader_profile.configure(base, opts.profile)
    run.write(base / "renderer.txt", opts.profile + "\n")
    run.write(base / "options.txt", run.read(base / "options.txt") + "guiScale:3\n")
    code, log = run.launch_client(base, libs, classes, resources, [f"-Dabsmod.feedbackField=absmod-feedback-{stamp}"],
                                  opts.timeout)
    for line in log.splitlines():
        if re.match(r"FIELD_(PASS|FAIL|RESULT|RELAY|SHOT)\b", line):
            print(line, flush=True)
    if code:
        raise SystemExit(f"Game failed, inspect {base / 'qa.log'}")
    verify(base, opts.jar)


if __name__ == "__main__":
    main()
