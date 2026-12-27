"""Single-player third-person blade orbit, separate from the loopback blade regression suite."""

import argparse
import json
import math
import os
from pathlib import Path
import re
import subprocess
import tempfile
import time

import run
from shader_profile import PROFILES, configure, shaders_enabled, verify as verify_shader


def check(condition, detail):
    if not condition:
        raise ValueError(detail)


def geometry(jar, camera_check=False):
    if not jar:
        release = json.loads(run.read(run.ROOT / "docs/RELEASE_1211.json"))
        jar = run.MOD / "build/libs" / release["file"]
        check(run.digest(jar) == release["sha256"], "Unrecorded artifact, pass --jar")
    checks = run.MOD / "src/bladefield/checks"
    sources = [checks / "BladeStanceCheck.java"]
    if camera_check:
        sources.append(checks / "BladeCameraCheck.java")
    libs = run.read(run.MD / "clientLegacyClasspath.txt").splitlines()
    check(not any("classes/java/main" in s.replace("\\", "/") for s in libs), "Unexpected dev output")
    libs += [str(run.MD / "artifacts/neoforge-21.1.265.jar"), str(jar.resolve(strict=True))]
    run.TESTS.mkdir(parents=True, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="stance-check-", dir=run.TESTS) as path:
        scratch = Path(path)
        run.write(scratch / "check.args", "\n".join(["-proc:none", "-encoding UTF-8", "--release 21",
                  "-classpath", run.quote(os.pathsep.join(libs)), "-d", run.quote(scratch), *map(run.quote, sources)]) + "\n")
        subprocess.run([str(run.JAVAC), "@check.args"], cwd=scratch, check=True, timeout=60)
        for source in sources:
            run.write(scratch / "sample.args", "\n".join(["-Xmx384m", "-XX:ActiveProcessorCount=2",
                      "-classpath", run.quote(os.pathsep.join([str(scratch), *libs])),
                      "com.abyssredemption.absmod.client.animation." + source.stem]) + "\n")
            subprocess.run([str(run.JAVA), "@sample.args"], cwd=scratch, check=True, timeout=60)


def verify(base, jar, continuous=False, edge_view=False):
    from PIL import Image

    mode = run.read(base / "renderer.txt").strip()
    manifest = json.loads(run.read(base / "profile.json"))
    log = (base / "qa.log").read_text(encoding="utf-8-sig", errors="replace")
    verify_shader(base, mode, manifest, log)
    if jar:
        check(manifest.get(jar.name) == run.digest(jar), "Different release")
    check(f"STANCE_PIPELINE shaders={str(shaders_enabled(mode)).lower()}" in log, "Pipeline differs")
    recorded = "STANCE_TAKE from=92 through=184" in log
    check(not continuous or recorded, "No continuous capture in this session")
    recorded_edge = "STANCE_EDGE angle=69 phase=196" in log
    check(not edge_view or recorded_edge, "No edge-view capture in this session")
    check("FIELD_FAIL" not in log, "Client failed")
    strikes = re.findall(r"(?m)^STANCE_ACK number=(\d+) id=([\w-]+) sequence=(\d+) hand=(\w+) hidden=(\w+)", log)
    check([int(s[0]) for s in strikes] == list(range(1, 11)), "Missing or extra confirmed attacks")
    check(len({s[1] for s in strikes}) == 10 and len({s[2] for s in strikes}) == 10, "Repeated confirmation")
    check([s[3:] for s in strikes] == [("RIGHT", "true")] * 5 + [("LEFT", "false")] * 5, "Hand or FX state")
    hits = re.findall(r"(?m)^STANCE_HIT number=(\d+) tick=(\d+) damage=([\d.]+)", log)
    check([int(h[0]) for h in hits] == list(range(1, 11)) and all(float(h[2]) > 0 for h in hits), "Real hits")
    entries = re.findall(r"(?m)^STANCE_FRAME (\S+) (.+)$", log)
    frames = {name: dict(pair.split("=", 1) for pair in data.split()) for name, data in entries}
    images = {p.stem: p for p in (base / "screenshots").glob("*.png")}
    check(len(entries) == len(frames) and set(images) == set(frames)
          and f"FIELD_PASS stance cuts=10 files={len(frames)}" in log, "Incomplete or duplicated captures")
    checksums = {}
    for name, path in images.items():
        with Image.open(path) as image:
            check(image.width >= 900 and image.height >= 600, "Unexpected viewport")
            image.verify()
        checksums[name] = run.digest(path)
    check(frames["vanilla"]["anchor"] == frames["vanilla"]["active"] == "false", "Sword inherited blade pose")
    for hand, sign in (("right", -1), ("left", 1)):
        own = {n.removeprefix(hand + "-"): f for n, f in frames.items() if n.startswith(hand + "-")}
        check(all(f["arm"] == hand.upper() and f["anchor"] == "true" for f in own.values()),
              f"Wrong hand or unanchored {hand}")
        for name, angle in (("side", 90), ("rear", 45), ("walk", 45), ("crouch", 45),
                            ("guard", 135), ("settled", 135)):
            f = own[name]
            check(math.isclose(float(f["orbit"]), sign * angle, abs_tol=.1) and f["active"] == "false"
                  and f["crouch"] == str(name == "crouch").lower(), f"Wrong still {hand} {name}: {f}")
        check(float(own["walk"]["z"]) - float(own["rear"]["z"]) > .5, "No forward movement")
        if recorded_edge:
            edge = own["edge"]
            check(math.isclose(float(edge["orbit"]), sign * 69, abs_tol=.1) and edge["phase"] == "196"
                  and edge["take"] == edge["active"] == edge["crouch"] == "false", f"Wrong edge view {hand}")
            print("STANCE_EDGE_OK", hand, edge["orbit"], images[hand + "-edge"], flush=True)
        for cut in range(1, 6):
            captured = {int(n[-2:]): f for n, f in own.items() if n.startswith(f"cut{cut}-")}
            active = sorted(tick for tick, f in captured.items() if f["active"] == "true")
            check(len(active) >= 5 and min(active) <= 1 and max(active) >= 5, f"{hand} cut {cut}: {active}")
            angles = [float(captured[tick]["turn"]) for tick in active]
            check(max(angles) - min(angles) > .09, f"Missing torso movement in {hand} cut {cut}")
            if cut == 5:
                check(max(captured) >= 14, f"No return-to-hip frames {hand}")
        if recorded:
            take = [f for f in own.values() if f.get("take") == "true"]
            phases = [int(f["phase"]) for f in take]
            missing = sorted(set(range(92, 185)) - set(phases))
            check(phases == list(range(92, 185)), f"Interrupted {hand} recording, missing {missing}")
            start = 280 if hand == "right" else 505
            check(all(int(f["tick"]) == start + int(f["phase"]) and
                      math.isclose(float(f["orbit"]), sign * 135, abs_tol=.1) for f in take), "Camera or tick drift")
            times = [int(f["millis"]) for f in take]
            gaps = [b - a for a, b in zip(times, times[1:])]
            check(min(gaps) > 0, f"Non-increasing frame time {hand}")
            print("STANCE_TAKE_OK", hand, "ticks", len(take), "ms", times[-1] - times[0],
                  "longest_gap_ms", max(gaps), flush=True)
        print("STANCE_CAMERA", hand, "frames", len(own), "idle/walk/crouch, five cuts and recovery", flush=True)
    record = base / "screenshots.json"
    if record.exists():
        check(json.loads(run.read(record)) == checksums, "Screenshots changed")
    else:
        run.write(record, json.dumps(checksums, indent=2, sort_keys=True) + "\n")
    print("STANCE_SAVED", base.name, mode, f"images={len(images)} hits={len(hits)}", flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("profile", choices=PROFILES, default="plain", nargs="?")
    parser.add_argument("--jar", type=Path)
    parser.add_argument("--camera-check", action="store_true",
                        help="Also check first-person projection and transitions. Combine with --math-only for no game.")
    parser.add_argument("--continuous", action="store_true",
                        help="Record a real screenshot on every game tick of both five-cut sequences")
    parser.add_argument("--edge-view", action="store_true",
                        help="Also inspect the resting blade from both 69-degree side angles")
    group = parser.add_mutually_exclusive_group()
    group.add_argument("--math-only", action="store_true", help="Evaluate the real player model and packaged clips only")
    group.add_argument("--compile-only", action="store_true")
    group.add_argument("--verify", help="Recheck an existing single-player session without launching the game")
    parser.add_argument("--timeout", type=int, default=480)
    args = parser.parse_args()
    run.TESTS = run.ROOT / "build/forge18"
    root = run.TESTS / "stance"
    if args.verify:
        check(re.fullmatch(r"[0-9]{13}", args.verify), "Expected numeric session ID")
        base = root / args.verify
        verify(base, args.jar, args.continuous, args.edge_view)
        if args.camera_check:
            candidate, = (base / "mods").glob("absmod-neoforge-*.jar")
            geometry(candidate, True)
        return
    geometry(args.jar, args.camera_check)
    if args.math_only:
        return
    stamp = str(time.time_ns() // 1_000_000)
    base = root / stamp
    libs, classes, resources = run.prepare("stance", base, args.jar)
    if args.compile_only:
        return
    configure(base, args.profile)
    run.write(base / "renderer.txt", args.profile + "\n")
    code, log = run.launch_client(base, libs, classes, resources,
                                  [f"-Dabsmod.stanceField=absmod-stance-{stamp}",
                                   f"-Dabsmod.stanceContinuous={str(args.continuous).lower()}",
                                   f"-Dabsmod.stanceEdgeView={str(args.edge_view).lower()}",
                                   f"-Dabsmod.stanceShaders={str(shaders_enabled(args.profile)).lower()}"],
                                  args.timeout)
    for line in log.splitlines():
        if re.match(r"FIELD_(PASS|FAIL)|STANCE_(ACK|HIT|PIPELINE)", line):
            print(line, flush=True)
    if code or "FIELD_FAIL" in log:
        raise SystemExit(f"Test failed, inspect {base / 'qa.log'}")
    verify(base, args.jar, args.continuous, args.edge_view)


if __name__ == "__main__":
    main()
