"""Run six native Overworld traces, original altar combat and a cold reload in an isolated 1.21.1 profile."""
import argparse
import gzip
import json
from pathlib import Path
import re
import shutil
import time
from uuid import UUID
from zipfile import ZipFile

from PIL import Image

import run
from ore_mining import java_tools
from verify import check, read_table


ROOT = run.ROOT / "build/season35"
BASE = ROOT / "treasure"
PRIOR = ROOT / "treasure-seed"
GOALS = ("riddle", "trace", "attune", "clear", "volumes", "all")
ORDER = (0, 2, 4, 1, 3, 5)
PREFIX = "com/abyssredemption/absmod/"
# Fixed native structures for -8719, not pre-placed test blocks or preloaded chunks.
SITES = (
    ("brook_wheel", (109, 72, -630), "CLOCKWISE_90", "bell_hare", 96, "cherry_planks", "carrot"),
    ("sun_dial_ruins", (5759, 68, -540), "COUNTERCLOCKWISE_90", "bell_hare", 96, "cherry_planks", "carrot"),
    ("dew_observatory", (-825, 71, -1516), "NONE", "dew_crane", 156, "birch_log", "feather"),
    ("tide_arch", (385, 67, 272), "NONE", "spring_fox", 228, "moss_block", "glow_ink_sac"),
    ("bloom_tea_house", (3069, 102, -1981), "NONE", "moonveil_hart", 320, "cherry_log", "fragrant_cherry_blossom"),
    ("snow_bell_lodge", (631, 89, 1549), "CLOCKWISE_180", "moonveil_hart", 320, "cherry_log", "fragrant_cherry_blossom"),
)
ORE = ("dawn_opal", "ember_silver_ingot", "star_tide_crystal")


def flag(value):
    return str(value).lower()


def events(lines, name):
    prefix = "TREASURE_" + name + " "
    return [line[len(prefix):] for line in lines if line.startswith(prefix)]


def manifest(path, jar):
    contents = {p.name: run.digest(p) for p in (path / "mods").glob("*.jar")}
    check(contents.get(jar.name) == run.digest(jar) and contents == read_table(path / "profile.json"),
          "Changed integration JARs")


def session_log(path, legacy, reopen, imported):
    lines = run.read(path).splitlines()
    check(not events(lines, "FAIL") and events(lines, "PASS") ==
          [f"legacy={flag(legacy)} reopen={flag(reopen)} imported={flag(imported)}"], "Incomplete run " + str(path))
    return lines


def positions(lines, legacy, imported):
    rows = events(lines, "SITE")
    expected = range(6) if legacy else ORDER
    check(len(rows) == 6, "Expected six native structures")
    seeds, biomes = {}, set()
    for i, entry in zip(expected, rows):
        name, origin, facing, *_ = SITES[i]
        state = ("empty", "removed")[i] if i < 2 else "sealed"
        xyz = ",".join(map(str, origin))
        row = re.fullmatch(fr"index={i} id={name} center=(-?\d+,\d+,-?\d+) chest={xyz} facing={facing} "
                           fr"biome=(\S+) state={state} legacy={flag(legacy)} imported={flag(imported)} seed=(-?\d+)", entry)
        check(row, "Inconsistent natural site " + entry)
        biomes.add(row[2])
        seeds[i] = int(row[3])
        check((seeds[i] == 0) == (imported and i < 2), "Wrong loot state")
    check(len(biomes) == 6, "Unexpected biome collisions " + str(biomes))
    if not legacy:
        feet = events(lines, "FEET")
        check(len(feet) == 12, "Missing three-block tests")
        for idx, line in enumerate(feet):
            i = ORDER[idx // 2]
            near = bool(idx % 2)
            row = re.fullmatch(fr"index={i} near={flag(near)} xyz=(-?\d+,\d+,-?\d+) squared=(\d+)", line)
            check(row, "Unknown trace " + line)
            delta = [a - b for a, b in zip(map(int, row[1].split(",")), SITES[i][1])]
            check(sum(d * d for d in delta) == int(row[2]) == (9 if near else 10), "Wrong block coordinates")
            if idx == 0:
                check(delta[1] != 0, "Missing height rejection")
    return seeds


def progression(lines, short, restored):
    expected = []
    selected, riddles, traced, attuned, cleared, rev = -1, 0, 0, 0, 0, 0

    def checkpoint(label):
        volumes = sum(1 for v in range(3) if 3 << (2 * v) & cleared)
        mask = 63 if cleared == 63 else 31 if volumes == 3 else 15 if cleared else 7 if attuned else 3 if traced else int(bool(riddles))
        wins = cleared.bit_count()
        expected.append(f"{label} selected={selected} riddles={riddles} traces={traced} attuned={attuned} "
                        f"cleared={cleared} rev={rev} personal={mask} ftb={mask} kills={wins} points={5 * wins}")

    checkpoint("fresh")
    checkpoint("readOnly")
    for i in ORDER:
        selected = i
        rev += 1
        checkpoint(f"select{i}")
        checkpoint(f"wrongSite{i}")
        riddles |= 1 << i
        rev += 1
        for step in ("riddle", "decoy", "outside"):
            checkpoint(f"{step}{i}")
        traced |= 1 << i
        rev += 1
        for step in ("trace", "wrongOre", "missing"):
            checkpoint(f"{step}{i}")
        attuned |= 1 << i
        rev += 1
        checkpoint(f"attune{i}")
        if not short or i == 0:
            cleared |= 1 << i
            rev += 1
            checkpoint(f"clear{i}")
    if restored:
        expected.clear()
        checkpoint("restore")
        checkpoint("noReplay")
    else:
        checkpoint("saved")
    actual = events(lines, "STATE")
    check(len(actual) == len(expected), "Missing progress checkpoint")
    for seen, wanted in zip(actual, expected):
        check(seen == wanted, "Unexpected task or book state " + seen)
    check(events(lines, "GRANT") == ([] if restored else list(GOALS[:4] if short else GOALS)), "Unexpected grants")
    return dict(version=1, selected=selected, riddles=riddles, traces=traced, attuned=attuned, cleared=cleared, revision=rev)


def persisted(folder, identity, expected, short):
    owner, team, staff = [UUID(x.split("=")[-1]) for x in identity.split()]
    progress = read_table(folder / "advancements" / f"{owner}.json")
    tasks = read_table(folder / "ftbquests" / f"{team}.snbt")
    check(UUID(tasks["uuid"]) == team, "Wrong FTB team")
    for i, goal in enumerate(GOALS):
        mark = progress.get("absmod:progression/treasure/" + goal, {})
        task = f"56D0715C220000{0xA5 + i:02X}"
        quest = f"56D0715C110000{0xA5 + i:02X}"
        wanted = not short or i < 4
        check(mark.get("done", False) == wanted and ("complete" in mark.get("criteria", {})) == wanted
              and tasks["task_progress"].get(task, 0) == int(wanted)
              and all((tasks["completed"].get(k, 0) > 0) == wanted for k in (task, quest)), "Quest " + goal)
    raw = gzip.decompress((folder / "playerdata" / f"{owner}.dat").read_bytes())
    token = b"absmod:treasure_hunt"
    check(raw.count(token) == 1 and staff.bytes in raw, "Missing player journal or staff")
    offset = raw.index(token) + len(token)
    data = {}
    while raw[offset] == 3:
        end = offset + 3 + int.from_bytes(raw[offset+1:offset+3], "big")
        name = raw[offset+3:end].decode("ascii")
        check(name not in data, "Duplicate journal key")
        data[name] = int.from_bytes(raw[end:end+4], "big", signed=True)
        offset = end + 4
    check(raw[offset] == 0 and data == expected, "Unexpected player journal " + str(data))


def combat(lines, prior, short):
    expected = ORDER[:1] if short else ORDER
    kits = events(prior, "KIT") + events(lines, "KIT")
    check(len(kits) == 6, "Expected six separate supplies")
    for i, (_, _, _, _, _, altar, gift) in enumerate(SITES):
        namespace = "absmod" if i >= 4 else "minecraft"
        check(f"index={i} altar=minecraft:{altar} offering={namespace}:{gift}" in kits, "Missing kit " + str(i))
    check(events(lines, "SAMPLE") == [f"index={i} id={ORE[i // 2]} remaining=1" for i in ORDER], "Changed samples")
    starts, wins = events(lines, "DUEL"), events(lines, "WIN")
    check(len(starts) == len(wins) == len(expected), "Missing boss encounter")
    counts, previous = {}, 0
    for n, i in enumerate(expected, 1):
        name, hp = SITES[i][3:5]
        check(starts[n-1] == f"index={i} guardian={name} health={hp}.0", "Unexpected initial boss")
        counts[name] = counts.get(name, 0) + 1
        row = re.fullmatch(fr"index={i} wins={counts[name]} ticks=(\d+) hits=(\d+) losses=(\d+) "
                           fr"kills={n} points={n*5} wear=(\d+)", wins[n-1])
        check(row and int(row[1]) > 35 and int(row[2]) > 1 and int(row[4]) > previous, "Invalid victory")
        previous = int(row[4])


def frames(base, lines, restored, short, prior):
    pages, photos = [], []

    def page(label, status):
        pages.append((label, status))
        photos.append(label)

    if restored:
        page("restore", "current")
        if short:
            page("restore-branch", "stage.hunt")
    else:
        page("start", "current")
        page("rules", "rule.tip")
        for i in ORDER:
            for label, text in (("riddle", "stage.riddle"), ("clue", "wrong_site"), ("directions", "stage.trace"),
                                ("fake", "too_far"), ("far", "too_far"), ("seal", "stage.attune"),
                                ("wrong", "wrong_ore"), ("missing", "missing_ore")):
                page(f"{label}-{i}", text)
            photos.append(f"site-{i}")
            page(f"hunt-{i}", "stage.hunt")
            page(f"notes-{i}", "stage.hunt")
            if i == 0 or not short:
                photos.append(f"guardian-{i}")
                page(f"story-{i}", "title")
    if not short:
        prefix = "restore-" if restored else ""
        page(prefix + "three", "title")
        page(prefix + "six", "title")
    visible = events(lines, "PAGE")
    check(len(visible) == len(pages) and events(lines, "FRAME") == photos, "Unexpected capture sequence")
    for actual, (label, status) in zip(visible, pages):
        check(actual.startswith(f"{label} status={status} label=") and ".absmod." not in actual, "Wrong page " + label)
    hashes = {}
    for label in photos:
        path = base / "screenshots" / (label + ".png")
        with Image.open(path) as image:
            check(image.size == (960, 720), "Window changed")
            image.load()
        hashes[label] = run.digest(path)
    index = base / ("restored-photos.json" if restored else "initial-photos.json")
    if prior:
        check(read_table(index) == hashes, "Changed screenshot")
    else:
        run.write(index, json.dumps(hashes, indent=2) + "\n")
    return len(photos)


def validate_old(seed, jar):
    manifest(seed, jar)
    lines = session_log(seed / "qa.log", True, False, False)
    positions(lines, True, False)
    identity, = events(lines, "SEED_OWNER")
    save = seed / "saves" / ("absmod-treasure-" + seed.name)
    check(save.is_dir() and not save.is_symlink() and save.resolve() == save, "Bad old save")
    raw = gzip.decompress((save / "playerdata" / f"{UUID(identity)}.dat").read_bytes())
    check(b"absmod:treasure_hunt" not in raw and (save / "level.dat").is_file(), "Not an old world")
    check(len(events(lines, "KIT")) == 2 and not events(lines, "GRANT"), "Invalid old kits")
    return save, lines


def old(args):
    with ZipFile(args.jar) as z:
        check(PREFIX + "landmark/LandmarkPiece.class" in z.namelist() and PREFIX + "landmark/TreasureHunt.class"
              not in z.namelist(), "Use a pre-hunt release for the seed profile")
    run.TESTS = PRIOR
    folder = PRIOR / (args.verify or str(time.time_ns() // 1_000_000))
    check(folder.resolve() == folder, "Bad seed path")
    if not args.verify:
        tools = run.prepare("treasureseed", folder, args.jar)
        if args.compile_only:
            return
        props = ["-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8", "-Dabsmod.treasureField=absmod-treasure-" + folder.name]
        code, log = run.launch_client(folder, *tools, props, args.timeout)
        print("\n".join(line for line in log.splitlines() if line.startswith("TREASURE_")), flush=True)
        check(code == 0, "Seed launch failed")
    validate_old(folder, args.jar)
    print("TREASURE_SEED_PASS", folder.name, "native=6 rotations=4 empty=1 removed=1 untouched=4")


def arguments():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", required=True, type=Path)
    parser.add_argument("--prepare", action="store_true", help="Generate the six original sites with an older release")
    parser.add_argument("--seed-profile", help="Import a copy of the previous --prepare profile")
    parser.add_argument("--legacy-jar", type=Path, help="Exact previous JAR for the selected seed")
    parser.add_argument("--short", action="store_true", help="Trace all six sites but fight only the mill boss")
    parser.add_argument("--lang", default="zh_cn", choices=("zh_cn", "en_us"))
    parser.add_argument("--timeout", type=int, default=1200)
    tests = parser.add_mutually_exclusive_group()
    tests.add_argument("--compile-only", action="store_true")
    tests.add_argument("--verify")
    args = parser.parse_args()
    for value in (args.verify, args.seed_profile):
        check(value is None or re.fullmatch(r"\d{13}", value), "Bad test ID")
    check(bool(args.seed_profile) == bool(args.legacy_jar), "Use --seed-profile and --legacy-jar together")
    check(not args.prepare or not (args.short or args.seed_profile), "--prepare takes only the old JAR")
    if not args.verify:
        java_tools()
    return args


def play(args):
    run.TESTS = BASE
    base = BASE / (args.verify or str(time.time_ns() // 1_000_000))
    check(base.resolve() == base, "Linked test folder")
    prior, source = [], None
    imported = bool(args.seed_profile)
    if imported:
        source, prior = validate_old(PRIOR / args.seed_profile, args.legacy_jar)
    name = "absmod-treasure-" + (args.seed_profile or base.name)
    save = base / "saves" / name
    plan = {"lang": args.lang, "short": args.short, "seed": args.seed_profile}
    if not args.verify:
        tools = run.prepare("treasure", base, args.jar)
        if args.compile_only:
            return
        if imported:
            check(not any(p.is_symlink() or p.resolve() != p for p in source.rglob("*")), "Unexpected seed link")
            shutil.copytree(source, save, ignore=shutil.ignore_patterns("session.lock"))
            shutil.copy2(PRIOR / args.seed_profile / "qa.log", base / "legacy.log")
        run.write(base / "options.txt", run.read(base / "options.txt").replace("lang:zh_cn", "lang:" + args.lang) + "guiScale:3\n")
        run.write(base / "plan.json", json.dumps(plan) + "\n")
    check(read_table(base / "plan.json") == plan, "Mismatched treasure options")
    manifest(base, args.jar)
    identity = None
    for reopen in (False, True):
        if not args.verify:
            props = ["-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8", "-Dabsmod.treasureField=" + name,
                     "-Dabsmod.treasureLanguage=" + args.lang, "-Dabsmod.treasureSession=" + base.name,
                     "-Dabsmod.treasureReopen=" + flag(reopen), "-Dabsmod.treasureQuick=" + flag(args.short),
                     "-Dabsmod.treasureImport=" + flag(imported)]
            code, log = run.launch_client(base, *tools, props, args.timeout)
            for row in log.splitlines():
                if row.startswith(("TREASURE_FAIL", "TREASURE_SITE", "TREASURE_DUEL", "TREASURE_WIN", "TREASURE_PASS")):
                    print(row, flush=True)
            check(code == 0 and "TREASURE_FAIL" not in log and "TREASURE_PASS" in log, "Inspect " + str(base / "qa.log"))
            if not reopen:
                shutil.copy2(base / "qa.log", base / "first.log")
                for part in ("advancements", "ftbquests", "playerdata"):
                    shutil.copytree(save / part, base / "initial" / part)
        lines = session_log(base / ("qa.log" if reopen else "first.log"), False, reopen, imported)
        observed, = events(lines, "OWNER")
        if reopen:
            check(identity == observed and not any(events(lines, event)
                  for event in ("SITE", "DUEL", "WIN", "GRANT", "SAMPLE", "KIT")), "Replayed state on reload")
        else:
            identity = observed
            seeds = positions(lines, False, imported)
            if imported:
                old_seeds = positions(prior, True, False)
                check(all(seeds[i] == old_seeds[i] for i in range(2, 6)), "Regenerated loot")
                check(events(prior, "SEED_OWNER") == [identity.split()[0]], "Different imported player")
            combat(lines, prior, args.short)
        expected = progression(lines, args.short, reopen)
        persisted(save if reopen else base / "initial", observed, expected, args.short)
        count = frames(base, lines, reopen, args.short, bool(args.verify))
        print("TREASURE_PASS", base.name, f"reopened={reopen} imported={imported} sites=6",
              f"stamps={4 if args.short else 6} victories={1 if args.short else 6} images={count}", flush=True)


if __name__ == "__main__":
    args = arguments()
    if args.prepare:
        old(args)
    else:
        play(args)
