"""Open a read-only source survey as an isolated singleplayer copy with assisted survival mining."""

import argparse
from collections import Counter
import json
import os
from pathlib import Path
import re
import shutil
import time

import ores
import run
import shader_profile
from ores import check, digest, read, rows

BASE = ores.BASE.parent / "mining"
RENDER_BASE = run.ROOT / "build/forge18/ore-lantern"
NEW = {
    "dawn_opal_ore": ("dawn_opal", "opal"),
    "deepslate_dawn_opal_ore": ("dawn_opal", "opal"),
    "ember_silver_ore": ("raw_ember_silver", "silver"),
    "star_tide_ore": ("star_tide_crystal", "tide"),
}
OLD = {"cherry_ore": ("cherry_crystal", ""), "rose_gold_ore": ("raw_rose_gold", "")}


def source(session):
    check(re.fullmatch(r"\d{13}", session), "Use a numeric local survey ID")
    folder = ores.BASE / session
    world = folder / "server" / f"absmod-ores-{session}"
    check(world.is_dir() and world.resolve() == world and (world / "level.dat").is_file()
          and not any((world / "playerdata").glob("*.dat")), "Expected an isolated, empty survey")
    report = json.loads(read(folder / "survey.json"))
    check(report["session"] == session and "All dimensions are saved" in read(folder / "server/reload.log")
          and ores.records(folder / "server")["digest"] == report["digest"], "Incomplete or changed survey")
    return world


def snapshot(world):
    result = {}
    for file in world.rglob("*"):
        check(not file.is_symlink() and file.resolve().is_relative_to(world), "Linked path under survey")
        if file.is_file() and file.name != "session.lock":
            result[file.relative_to(world).as_posix()] = digest(file)
    return result


def check_ledger(base):
    samples = {(r["block"], r["dimension"], r["x"], r["y"], r["z"]) for r in rows(base / "samples.tsv")}
    ledger = rows(base / "mining.tsv")
    cases = {}
    expected = {(ore, step) for ore in NEW for step in (
        "WRONG", "PLACED_SILK", "PLACED_PLAIN", "SILK", "PLACED_FORTUNE", "PLAIN", "FORTUNE")}
    expected.update((ore, step) for ore in OLD for step in ("WRONG", "PLAIN"))
    natural, goals, bonus = set(), set(), Counter()
    for r in ledger:
        ore, step = key = r["ore"], r["step"]
        check(key in expected and key not in cases, f"Unexpected mining step {key}")
        cases[key] = r
        address = (ore, r["dimension"], r["x"], r["y"], r["z"])
        check(address in samples and int(r["ticks"]) > 0, f"Not a survey address {r}")
        placed = step.startswith("PLACED_")
        marker = "-" if ore in OLD else "false" if placed else "true"
        check(r["natural"] == marker, f"Wrong marker {r}")
        if not placed:
            check(address not in natural, f"Natural target reused {address}")
            natural.add(address)
        else:
            previous = {"PLACED_SILK": "WRONG", "PLACED_PLAIN": "PLACED_SILK", "PLACED_FORTUNE": "SILK"}[step]
            check(all(cases[ore, previous][k] == r[k] for k in ("dimension", "x", "y", "z")), "Moved test site")
        drop, goal = (NEW | OLD)[ore]
        tier = {"cherry_ore": ("wooden", "stone"), "star_tide_ore": ("iron", "diamond")}.get(ore, ("stone", "iron"))
        check(r["tool"] == "minecraft:" + tier[step != "WRONG"] + "_pickaxe", f"Tier {r}")
        check((r["goal_before"] == "true") == (goal in goals), f"Starting goal {r}")
        if goal and not placed and step != "WRONG":
            goals.add(goal)
        check((r["goal_after"] == "true") == (goal in goals), f"Final goal {r}")
        count = int(r["gained"])
        material = "-" if step == "WRONG" else "absmod:" + (ore if step.endswith("SILK") else drop)
        check(r["item"] == material, f"Unexpected item {r}")
        if step.endswith("FORTUNE"):
            check(1 <= count <= 4, f"Fortune III count {r}")
            bonus[step] += count - 1
        else:
            check(count == int(step != "WRONG"), f"Yield {r}")
    check(set(cases) == expected and goals == {"opal", "silver", "tide"}
          and len({r["player"] for r in ledger}) == 1, "Incomplete singleplayer matrix")
    return bonus


def check_lantern(base, log):
    check("MINING_LANTERN_PASS pairs=8 returns=8 dimensions=2 gamma=1.0" in log, "Missing lantern exit")
    targets = {}
    for case in rows(base / "mining.tsv"):
        if case["step"] in {"SILK", "PLACED_PLAIN"}:
            key = ("natural-" if case["step"] == "SILK" else "placed-") + case["ore"]
            targets[key] = ("minecraft:" + case["dimension"], case["x"], case["y"], case["z"])
    check(len(targets) == 8 and "placed-dawn_opal_ore" in targets, "Incomplete photo sites")
    ledger = rows(base / "lantern.tsv")
    phases = []
    transfers = {"natural-ember_silver_ore", "natural-star_tide_ore"}
    for name in targets:
        phases.extend((name, step) for step in ("BASE", "LIT", "RETREAT", "BACK"))
        if name in transfers:
            phases.extend([(name, "CROSS"), (name, "CLEAR")])
        phases.append((name, "OFF"))
        lit = base / "screenshots" / f"{name}.png"
        unlit = lit.with_name(f"unlit-{name}.png")
        check(unlit.stat().st_size > 5000 and digest(lit) != digest(unlit), f"No image pair at {name}")
    check(len(ledger) == 44 and [(r["key"], r["phase"]) for r in ledger] == phases, "Wrong lantern sequence")
    reference = {}
    for row in ledger:
        key, phase = row["key"], row["phase"]
        crossing = phase in {"CROSS", "CLEAR"}
        target = targets["placed-dawn_opal_ore" if crossing else key]
        check(tuple(row[c] for c in ("dimension", "x", "y", "z")) == target, f"Changed site {row}")
        held = phase in {"LIT", "RETREAT", "BACK", "CROSS"}
        detached = crossing or key in transfers and phase == "OFF"
        check(row["held"] == str(held).lower() and row["old_detached"] == str(detached).lower()
              and row["distance"] == ("4" if phase == "RETREAT" else "2"), f"Wrong lamp pose {row}")
        server, client = (tuple(int(row[f"{side}_{cell}"]) for cell in ("center", "face", "rear"))
                          for side in ("server", "client"))
        check(0 <= min(server) and max(server) <= 8 and reference.setdefault((key, crossing), server) == server,
              f"Server block light changed {row}")
        expected = server if not held else (12, 10, 14) if phase == "RETREAT" else (14, 12, 12)
        check(client == expected, f"Unexpected client light {row}")
    print("MINING_LANTERN_CHECKED", base.name, "44 reads, 8 pairs, 2 round trips, game brightness 100%")


def renderer_checks(base, log, mode):
    pack = shader_profile.active_pack(mode)
    active = str(shader_profile.shaders_enabled(mode)).lower()
    loaded = str(mode != "plain").lower()
    expected = [f'MINING_RENDER {r["key"]} {r["phase"]} pack={pack} active={active} '
                f"fallback=false iris={loaded} sodium={loaded}" for r in rows(base / "lantern.tsv")]
    actual = [line for line in log.splitlines() if line.startswith("MINING_RENDER ")]
    check(len(expected) == 44 and actual == expected, "Wrong live renderer or shader fallback")
    print(f"MINING_RENDER_CHECKED {base.name} pack={pack} active={active} readings={len(actual)}")


def camera_checks(base, log, mode):
    """Each new lamp photo must follow stable rendered frames, not just a tick count."""
    messages = [line for line in log.splitlines() if line.startswith(("MINING_CAMERA ", "MINING_VIEW "))]
    exposures = [(r["key"], r["phase"]) for r in rows(base / "lantern.tsv") if r["phase"] in ("BASE", "LIT")]
    check(len(exposures) == 16 and len(messages) == 2 * len(exposures), "Missing camera checks")
    if json.loads((base / "origin.json").read_text(encoding="utf-8")).get("tunnel_rebuild"):
        events = [line for line in log.splitlines() if line.startswith(("MINING_MESH ", "MINING_CAMERA "))]
        check(len(events) == 2 * len(exposures) and all(events[2*i] == f"MINING_MESH {name} {phase}"
              and events[2*i+1] == messages[2*i] for i, (name, phase) in enumerate(exposures)),
              "Missing or asymmetric tunnel rebuild")
    minimum = 10 if mode == "plain" else 48
    counts = []
    for i, (name, phase) in enumerate(exposures):
        match = re.fullmatch(r"MINING_CAMERA ([\w-]+) (BASE|LIT) stable=(\d+) ticks=(\d+)", messages[2 * i])
        check(match and match.group(1, 2) == (name, phase)
              and int(match[3]) >= 12 and minimum <= int(match[4]) <= 260, f"Unstable {name} {phase}")
        shot = "unlit-" + name if phase == "BASE" else name
        check(messages[2 * i + 1].startswith(f"MINING_VIEW {shot} "), f"Unpaired {shot}")
        counts.append(int(match[3]))
    print(f"MINING_CAMERA_CHECKED {base.name} photos=16 minimum_stable_frames={min(counts)}")


def contrast_checks(base, log):
    """Compare only the registered ore face in the original 1320 x 816 screenshots."""
    names = [r["key"] for r in rows(base / "lantern.tsv") if r["phase"] == "BASE"]
    shots = re.findall(r"^MINING_VIEW ([\w-]+) ", log, re.M)
    check(shots == [s for key in names for s in ("unlit-" + key, key)], "Wrong paired screenshot sequence")
    table = rows(base / "lamp-contrast.tsv")
    check(len(names) == 8 and [r["key"] for r in table] == names, "Missing face measurements")
    review = []
    for row in table:
        key = row["key"]
        check((row["width"], row["height"]) == ("1320", "816"), f"Changed viewport for {key}")
        for prefix, field in (("unlit-", "unlit_sha256"), ("", "lit_sha256")):
            image = base / "screenshots" / f"{prefix}{key}.png"
            check(digest(image) == row[field], f"Changed screenshot {image}")
        before, after, delta = (float(row[field]) for field in ("unlit_median", "lit_median", "delta_median"))
        brighter, pixels = int(row["brighter"]), int(row["pixels"])
        check(0 <= before <= 255 and 0 <= after <= 255 and -255 <= delta <= 255
              and 0 <= brighter <= pixels == 17302, f"Invalid face data {key}")
        # Conservative regression criterion in 8-bit display codes, not a radiometric measurement.
        visible = after > before and delta >= 4 and 4 * brighter >= 3 * pixels
        print(f"MINING_FACE {key} unlit={before} lit={after} median_delta={delta} "
              f"brighter={brighter}/{pixels} {'BRIGHTER' if visible else 'REVIEW'}")
        if not visible:
            review.append(key)
    check(not review, f"Insufficient ore-face contrast in {review}. Inspect the original screenshot pairs.")


def java_tools():
    """Prefer the selected runtime's compiler, with the field runner's overrides and PATH as fallbacks."""
    if "FIELD_JAVA" not in os.environ and not run.JAVA.is_file() and shutil.which("java"):
        run.JAVA = Path(shutil.which("java"))
    if "FIELD_JAVAC" not in os.environ:
        sibling = run.JAVA.with_name("javac.exe" if os.name == "nt" else "javac")
        if sibling.is_file():
            run.JAVAC = sibling
        elif shutil.which("javac"):
            run.JAVAC = Path(shutil.which("javac"))


def verify(session, jar, require_lantern=False, requested=None):
    check(re.fullmatch(r"\d{13}", session), "Use a numeric local mining ID")
    folders = [d / session for d in (BASE, RENDER_BASE) if (d / session / "origin.json").is_file()]
    check(len(folders) == 1 and folders[0].resolve() == folders[0], "Missing, linked or ambiguous mining session")
    base, = folders
    origin = json.loads(read(base / "origin.json"))
    mode = origin.get("renderer", "plain")
    lamp = origin.get("lantern", False)
    check(mode in shader_profile.PROFILES and (not requested or requested == mode), "Unexpected shader profile")
    check(base.parent == (BASE if mode == "plain" else RENDER_BASE) and (lamp or mode == "plain"),
          "Wrong renderer test location")
    world = source(origin["survey"])
    check(snapshot(world) == origin["files"], "Original survey changed")
    check(digest(base / "samples.tsv") == digest(world.parent / "generate-blocks.tsv"), "Changed sample list")
    profile = json.loads(read(world.parents[1] / "profile.json"))
    check(profile == json.loads(read(base / "profile.json")), "Different mining build")
    check(not jar or profile.get(jar.name) == digest(jar), "Unexpected JAR")
    log = (base / "qa.log").read_text(encoding="utf-8-sig", errors="replace")
    shader_profile.verify(base, mode, profile, log)
    check("MINING_FAIL" not in log and "MINING_PASS" in log and "MINING_CLOSED" in log, "Missing mining exit")
    bonus = check_ledger(base)
    copy = base / "saves" / world.name
    player, = (copy / "advancements").glob("*.json")
    earned = json.loads(read(player))
    for name in ("opal", "silver", "tide"):
        check(earned[f"absmod:progression/survey/{name}"]["done"], f"Missing personal goal {name}")
    for ore in NEW:
        for kind in ("natural", "placed"):
            image = base / "screenshots" / (kind + "-" + ore + ".png")
            check(image.stat().st_size > 5000, f"Missing screenshot {image}")
    check(not require_lantern or lamp, "Expected a lantern run")
    if lamp:
        check_lantern(base, log)
        if "renderer" in origin or "MINING_RENDER " in log:
            renderer_checks(base, log, mode)
            if origin.get("camera_frames") or "MINING_CAMERA " in log:
                camera_checks(base, log, mode)
            contrast_checks(base, log)
    else:
        check("MINING_LIGHT " not in log and not (base / "lantern.tsv").exists(), "Unmarked lantern phase")
    print("MINING_CHECKED", session, "32 actions,", 16 if lamp else 8, "views, 3 personal goals, observed extra drops", dict(bonus))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path)
    parser.add_argument("--lantern", action="store_true", help="Check real offhand light at full game brightness")
    parser.add_argument("--profile", choices=shader_profile.PROFILES, help="Isolated renderer profile for --lantern")
    parser.add_argument("--timeout", type=int, default=780)
    task = parser.add_mutually_exclusive_group(required=True)
    task.add_argument("--survey", metavar="SESSION")
    task.add_argument("--verify", metavar="SESSION")
    task.add_argument("--compile-only", action="store_true")
    args = parser.parse_args()
    if args.verify:
        verify(args.verify, args.jar, args.lantern, args.profile)
        return
    mode = args.profile or "plain"
    if mode != "plain" and not args.lantern:
        parser.error("--profile with Iris requires --lantern")
    java_tools()
    run.TESTS = BASE if mode == "plain" else RENDER_BASE
    base = run.TESTS / str(time.time_ns() // 1_000_000)
    libs, classes, cfg = run.prepare("oremining", base, args.jar)
    if args.compile_only:
        return
    world = source(args.survey)
    check(read(base / "profile.json") == read(world.parents[1] / "profile.json"), "Use the original survey build")
    if mode != "plain":
        shader_profile.configure(base, mode)
    before = snapshot(world)
    copy = base / "saves" / world.name
    shutil.copytree(world, copy, ignore=shutil.ignore_patterns("session.lock"))
    check(snapshot(copy) == before, "Incomplete survey copy")
    origin = dict(survey=args.survey, files=before, lantern=args.lantern, renderer=mode, camera_frames=args.lantern,
                  tunnel_rebuild=args.lantern)
    run.write(base / "origin.json", json.dumps(origin, indent=2) + "\n")
    shutil.copy2(world.parent / "generate-blocks.tsv", base / "samples.tsv")
    options = read(base / "options.txt") + "guiScale:3\n"
    props = [f"-Dabsmod.oreMining={world.name}"]
    if args.lantern:
        options += "gamma:1.0\n"
        props.extend(["-Dabsmod.oreLantern=true", f"-Dabsfield.pack={shader_profile.active_pack(mode)}"])
    run.write(base / "options.txt", options)
    code, log = run.launch_client(base, libs, classes, cfg, props, args.timeout)
    check(snapshot(world) == before, "Original survey changed")
    for line in log.splitlines():
        if line.startswith("MINING_"):
            print(line)
    check(code == 0, f"See {base / 'qa.log'}")
    verify(base.name, args.jar, args.lantern, mode)


if __name__ == "__main__":
    main()
