"""Sample naturally generated ore blocks on an empty loopback server, then reload the same world."""

import argparse
from collections import Counter, defaultdict
import csv
from dataclasses import dataclass
import hashlib
import json
from pathlib import Path
import re
import shutil
import socket
import subprocess
import time
from zipfile import ZipFile


ROOT = Path(__file__).resolve().parents[2]
BASE = ROOT / "build/season20/ores"
FILES = Path("1.21.1NeoForge/src/main/resources/data/absmod")
RICH = ["minecraft:cherry_grove", "minecraft:meadow", "minecraft:lush_caves"]
ISLANDS = ["minecraft:end_highlands", "minecraft:end_midlands"]
WORLD = "#minecraft:is_overworld"
NETHER = "#minecraft:is_nether"


@dataclass(frozen=True)
class Rule:
    dimension: str
    biomes: str | list[str]
    count: int
    low: int
    high: int
    size: int
    air: float
    distribution: str = "uniform"
    rock: str = ""


RULES = {
    "cherry_ore": Rule("overworld", "minecraft:cherry_grove", 9, 16, 128, 6, 0),
    "rose_gold_ore": Rule("overworld", WORLD, 4, -48, 16, 4, 0),
    "dawn_opal_ore": Rule("overworld", WORLD, 5, -48, 64, 5, .25, "trapezoid"),
    "dawn_opal_rich": Rule("overworld", RICH, 4, -48, 64, 5, .25, "trapezoid"),
    "ember_silver_ore": Rule("the_nether", NETHER, 4, 12, 84, 5, .35, "trapezoid", "netherrack"),
    "star_tide_ore": Rule("the_end", ISLANDS, 3, 28, 70, 4, .20, "uniform", "end_stone"),
}
BLOCKS = set(RULES).difference({"dawn_opal_rich"}) | {"deepslate_dawn_opal_ore"}


def check(condition, message):
    if not condition:
        raise RuntimeError(message)


def read(path):
    return Path(path).read_text(encoding="utf-8-sig", errors="replace")


def digest(path):
    with path.open("rb") as stream:
        return hashlib.file_digest(stream, "sha256").hexdigest()


def resources(load):
    for feature, rule in RULES.items():
        kind = "dawn_opal_ore" if feature == "dawn_opal_rich" else feature
        modifier = load(f"neoforge/biome_modifier/{feature}.json")
        check(modifier == dict(type="neoforge:add_features", biomes=rule.biomes, features="absmod:" + feature,
                              step="underground_ores"), f"{feature} biome modifier")
        placed = load(f"worldgen/placed_feature/{feature}.json")
        height = {"type": "minecraft:" + rule.distribution, "min_inclusive": {"absolute": rule.low},
                  "max_inclusive": {"absolute": rule.high}}
        check(placed == {"feature": "absmod:" + kind, "placement": [
            {"type": "minecraft:count", "count": rule.count}, {"type": "minecraft:in_square"},
            {"type": "minecraft:height_range", "height": height}, {"type": "minecraft:biome"}
        ]}, f"{feature} position rules")
        configured = load(f"worldgen/configured_feature/{kind}.json")
        if rule.rock:
            targets = [{"target": {"predicate_type": "minecraft:block_match", "block": "minecraft:" + rule.rock},
                        "state": {"Name": "absmod:" + kind}}]
        else:
            targets = [{"target": {"predicate_type": "minecraft:tag_match", "tag": f"minecraft:{rock}_ore_replaceables"},
                        "state": {"Name": "absmod:" + ("deepslate_" if rock == "deepslate" and kind == "dawn_opal_ore" else "") + kind}}
                       for rock in ("stone", "deepslate")]
        if kind not in ("cherry_ore", "rose_gold_ore"):
            for target in targets:
                target["state"]["Properties"] = {"natural": "true"}
        check(configured == {"type": "minecraft:ore", "config": {
            "targets": targets, "size": rule.size, "discard_chance_on_air_exposure": rule.air}}, f"{kind} target rules")


def inspect_jar(path):
    with ZipFile(path) as archive:
        resources(lambda key: json.loads(archive.read("data/absmod/" + key)))
        check(not any("test/local/absfield/" in name or "oresurvey.mixins" in name for name in archive.namelist()),
              "Field fixture found in the release JAR")


def rows(path):
    with path.open("r", encoding="utf-8-sig", newline="") as handle:
        return list(csv.DictReader(handle, delimiter="\t"))


def point(dim, row):
    return dim, int(row["x"]), int(row["y"]), int(row["z"])


def chunk(pos):
    return pos[0], pos[1] >> 4, pos[3] >> 4


def correct_biome(row, rule):
    if rule.biomes == WORLD:
        return row["overworld"] == "true"
    if rule.biomes == NETHER:
        return row["nether"] == "true"
    return row["biome"] == rule.biomes if isinstance(rule.biomes, str) else row["biome"] in rule.biomes


def records(server):
    plan = rows(server / "ore-plan.tsv")
    cohort = {(r["dimension"], int(r["chunk_x"]), int(r["chunk_z"])): r["cohort"] for r in plan}
    check(len(cohort) == len(plan) and len(set(cohort.values())) == 9, "Incomplete or duplicate sample plan")
    blocks = {}
    for r in rows(server / "generate-blocks.tsv"):
        pos = point(r["dimension"], r)
        check(chunk(pos) in cohort and pos not in blocks and r["block"] in BLOCKS, f"Unexpected ore at {pos}")
        expected = "-" if r["block"] in ("cherry_ore", "rose_gold_ore") else "true"
        check(r["natural"] == expected, f"Unexpected natural flag at {pos}")
        blocks[pos] = r["block"], r["biome"]
    check(set(block for block, _ in blocks.values()) == BLOCKS, "Missing natural control or ore variant")
    check((server / "generate-blocks.tsv").read_bytes() == (server / "reload-blocks.tsv").read_bytes(),
          "Changed ore positions, IDs or biomes after a full stop and restart")
    check(not rows(server / "reload-anchors.tsv") and not rows(server / "reload-targets.tsv"),
          "Ore placement ran again in or into a saved sample chunk")
    shots = {}
    attempts = Counter()
    details = defaultdict(Counter)
    accepted = defaultdict(Counter)
    heights = defaultdict(Counter)
    for sample in rows(server / "generate-anchors.tsv"):
        index, feature = sample["index"], sample["feature"]
        rule = RULES[feature]
        origin = point(sample["dimension"], sample)
        passed = sample["accepted"] == "true"
        check(index not in shots and origin[0] == rule.dimension, f"Unexpected dimension or index {sample}")
        check(rule.low <= origin[2] <= rule.high, f"Placement origin outside Y band {sample}")
        check(passed == correct_biome(sample, rule), f"Incorrect biome acceptance {sample}")
        shots[index] = (feature, origin, sample["biome"], passed)
        if chunk(origin) in cohort:
            attempts[chunk(origin), feature] += 1
            details[feature]["attempts"] += 1
            details[feature]["accepted"] += int(passed)
            heights[feature][origin[2]] += 1
            if passed:
                accepted[feature][sample["biome"]] += 1
    for (key, feature), actual in attempts.items():
        check(actual == RULES[feature].count, f"{key} sampled {feature} {actual} times")
    for key in cohort:
        for feature in ("rose_gold_ore", "dawn_opal_ore") if key[0] == "overworld" else (
                ("ember_silver_ore",) if key[0] == "the_nether" else ()):
            check((key, feature) in attempts, f"No probes for {feature} in {key}")
    for feature, rule in RULES.items():
        check(details[feature]["accepted"] > 0, f"No accepted origin for {feature}")
        if isinstance(rule.biomes, list):
            check(set(accepted[feature]) == set(rule.biomes), f"Missing biome coverage for {feature}")
    targets = {}
    for row in rows(server / "generate-targets.tsv"):
        feature, origin, biome, passed = shots[row["index"]]
        pos = point(origin[0], row)
        rule = RULES[feature]
        check(passed, f"Rejected sample generated an ore {row}")
        # Vanilla ore ellipsoids interpolate between origin.y-2 and origin.y, with radius <= 0.5 + size/16.
        radius = .5 + rule.size / 16
        check(-2 - radius <= pos[2] + .5 - origin[2] <= radius
              and max(abs(pos[n] + .5 - origin[n]) for n in (1, 3)) <= rule.size / 8 + radius,
              f"Target beyond the ore ellipsoids at {origin} -> {pos}")
        kind = "dawn_opal_ore" if feature == "dawn_opal_rich" else feature
        if rule.rock:
            check(row["before"] == "minecraft:" + rule.rock, f"Unexpected host block {row}")
        else:
            check(row["stone"] == "true" or row["deep"] == "true", f"Outside ore-replaceable tags {row}")
            if kind == "dawn_opal_ore" and row["stone"] != "true":
                kind = "deepslate_dawn_opal_ore"
        check(row["after"] == "absmod:" + kind, f"Unexpected ore variant {row}")
        if chunk(origin) in cohort:
            details[feature]["matched_targets"] += 1
            details[feature]["matched_outside_sample"] += int(chunk(pos) not in cohort)
        if chunk(pos) in cohort:
            check(pos not in targets, f"Duplicate replacement candidate {pos}")
            targets[pos] = feature, origin, biome, kind
    edge_examples = []
    counts = defaultdict(Counter)
    final_heights = defaultdict(Counter)
    for pos, (kind, biome) in blocks.items():
        check(pos in targets and targets[pos][3] == kind, f"Untraced block at {pos}")
        feature, origin, sampled_biome, _ = targets[pos]
        rule = RULES[feature]
        name = cohort[chunk(pos)]
        counts[name][kind] += 1
        final_heights[kind][pos[2]] += 1
        details[feature]["survived_in_sample"] += 1
        check(kind != "star_tide_ore" or name != "the_end", "Outer island ore in the center control")
        flags = {
            "incoming": chunk(origin) not in cohort,
            "cross_chunk": chunk(origin) != chunk(pos),
            "cross_biome": sampled_biome != biome,
            "outside_named_biomes": (rule.biomes not in (WORLD, NETHER) and biome not in (
                rule.biomes if isinstance(rule.biomes, list) else [rule.biomes])),
            "outside_origin_y": not rule.low <= pos[2] <= rule.high,
        }
        for label, value in flags.items():
            details[feature][label] += int(value)
        if (flags["outside_named_biomes"] or flags["outside_origin_y"]) and len(edge_examples) < 30:
            edge_examples.append(dict(feature=feature, origin=origin, biome=sampled_biome, final=pos,
                                      block=kind, final_biome=biome))
    for pos, (feature, *_) in targets.items():
        if pos not in blocks:
            details[feature]["not_in_final_terrain"] += 1
    for feature in RULES:
        check(details[feature]["survived_in_sample"] > 0, f"No surviving blocks from {feature}")
    return dict(chunks=len(plan), cohorts=Counter(cohort.values()), details=details, origin_biomes=accepted,
                origin_heights=heights, final_heights=final_heights, counts=counts, blocks=len(blocks),
                edge_examples=edge_examples, digest=digest(server / "generate-blocks.tsv"))


def verify(base, jar):
    profile = json.loads(read(base / "profile.json"))
    server = base / "server"
    mods = sorted((server / "mods").glob("*.jar"))
    check(profile == {f.name: digest(f) for f in mods}, "Changed survey JARs")
    packaged, = [f for f in mods if f.name.startswith("absmod-neoforge-")]
    inspect_jar(packaged)
    check(not jar or digest(jar) == digest(packaged), "Unexpected candidate")
    seed, radius = json.loads(read(base / "conditions.json"))
    for phase in ("generate", "reload"):
        log = read(server / (phase + ".log"))
        check(f"ORE_SURVEY phase={phase} " in log and "ORE_FAIL" not in log and "All dimensions are saved" in log
              and f"ORE_SCAN phase={phase} seed={seed}" in log, f"Incomplete server run: {phase}")
    result = records(server)
    result.update(seed=seed, radius=radius, jar=digest(packaged), session=base.name)
    (base / "survey.json").write_text(json.dumps(result, indent=2, sort_keys=True) + "\n", encoding="utf-8")
    print("ORE_CONFIRMED", base.name, result["chunks"], "chunks", result["blocks"], "natural blocks", result["digest"])


def setup(base, args):
    import run

    _, classes, cfg = run.prepare("ore", base, args.jar)
    inspect_jar(next((base / "mods").glob("absmod-neoforge-*.jar")))
    descriptor = cfg / "META-INF/neoforge.mods.toml"
    run.write(descriptor, run.read(descriptor) + '\n[[mixins]]\nconfig="oresurvey.mixins.json"\n')
    run.write(cfg / "oresurvey.mixins.json", json.dumps(dict(
        required=True, minVersion="0.8", package="test.local.absfield.mixins", compatibilityLevel="JAVA_21",
        mixins=["PlacementObserver", "OreObserver"], injectors={"defaultRequire": 1}
    )) + "\n")
    if args.compile_only:
        return
    accepted = run.MOD / "build/standalone-test/eula.txt"
    check("eula=true" in run.read(accepted).splitlines(), "No existing isolated server acceptance")
    server = base / "server"
    server.mkdir()
    for name in ("config", "mods"):
        shutil.copytree(base / name, server / name)
    shutil.copy2(accepted, server / "eula.txt")
    run.write(base / "conditions.json", json.dumps([args.seed, args.radius]) + "\n")
    world = server / ("absmod-ores-" + base.name)
    check(not world.exists(), "Expected an empty game directory")
    launch(base, args, classes, cfg, "generate")
    check((world / "level.dat").is_file() and (server / "ore-plan.tsv").is_file(), "Missing initial save")
    launch(base, args, classes, cfg, "reload")
    verify(base, args.jar)


def launch(base, args, classes, cfg, phase):
    import party
    import run

    server = base / "server"
    with socket.socket() as probe:
        probe.bind(("127.0.0.1", 0))
        port = probe.getsockname()[1]
    # The scripting profile is a test-only mod. No clients, console commands or generated structures are injected.
    args.profile, args.matrix, args.separate, args.unbound_sync = "ores", phase, False, "off"
    party.game_args(server, "server", 4096, port, classes, cfg, args)
    vm = server / "launch.args"
    run.write(vm, f"-Dabsfield.radius={args.radius}\n-Dabsfield.seed={args.seed}\n" + run.read(vm))
    if phase == "generate":
        run.write(server / "server.properties",
                  f"server-ip=127.0.0.1\nserver-port={port}\nmax-players=1\nenable-query=false\nenable-rcon=false\n"
                  "online-mode=false\nenforce-secure-profile=false\nspawn-protection=0\nview-distance=3\n"
                  "simulation-distance=3\ndifficulty=peaceful\npvp=false\nlevel-type=minecraft:normal\n"
                  f"level-seed={args.seed}\ngenerate-structures=true\nmax-tick-time=180000\n"
                  f"level-name=absmod-ores-{base.name}\n")
    else:
        properties = server / "server.properties"
        value, count = re.subn(r"(?m)^server-port=\d+$", f"server-port={port}", run.read(properties))
        check(count == 1, "Cannot identify the previous local server port")
        run.write(properties, value)
    log = server / (phase + ".log")
    print("ORE_START", base.name, phase, port, flush=True)
    with log.open("w", encoding="utf-8") as output:
        result = subprocess.run([str(run.JAVA), "@launch.args"], cwd=server, stdout=output,
                                stderr=subprocess.STDOUT, stdin=subprocess.DEVNULL, timeout=args.timeout,
                                creationflags=subprocess.CREATE_NO_WINDOW if run.WINDOWS else 0)
    check(result.returncode == 0 and "ORE_FAIL" not in read(log) and "ORE_SURVEY" in read(log), f"See {log}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path)
    parser.add_argument("--seed", type=int, default=18744)
    parser.add_argument("--radius", type=int, choices=range(1, 6), default=2)
    parser.add_argument("--timeout", type=int, default=600, help="Seconds per server process")
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--check-data", action="store_true", help="Inspect the source resources only")
    mode.add_argument("--compile-only", action="store_true", help="Build the test fixture without launching the game")
    mode.add_argument("--verify", metavar="SESSION", help="Re-read a completed generate/reload trial")
    args = parser.parse_args()
    if args.check_data:
        resources(lambda name: json.loads(read(ROOT / FILES / name)))
        print("ORE_DATA six placements, six block variants")
        return
    if args.verify:
        check(re.fullmatch(r"\d{13}", args.verify), "Use a local numeric survey ID")
        verify(BASE / args.verify, args.jar)
        return
    check(-(1 << 63) <= args.seed < (1 << 63), "Seed is outside the signed long range")
    import run
    run.TESTS = BASE
    setup(BASE / str(time.time_ns() // 1_000_000), args)


if __name__ == "__main__":
    main()
