"""Inspect single-use tea-and-picnic invitations, the five-food album, quest progress and a cold reload."""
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


BASE = run.ROOT / "build/season33/picnic"
LEGACY_DIGEST = "163f95dbc0fc60fdf79a8a4ab56f876276ea79a835b6c2d4a7c27a26cbaf5e36"
KEYS = ("share", "wish", "pair", "camp", "moon", "album")
FOODS = ("dew_cherries", "blossom_dumplings", "cherry_tart", "blossom_tea", "dew_cherry_cordial")
FRAMES = ("01-current", "02-rules", "03-recipe", "04-plan", "05-refresh", "06-table",
          "07-complete", "08-latest", "09-next", "10-pending", "11-restored", "12-latest")
STATES = [("empty", 0, 0), ("away", 0, 0), ("first", 1, 1), ("spent", 1, 1),
          ("meal2", 31, 2), ("meal3", 31, 3), ("meal4", 31, 4), ("meal5", 63, 5),
          ("meal6", 63, 6), ("saved", 63, 6), ("reopened", 63, 6), ("noReplay", 63, 6)]


def verify_persisted(path, player, team, soul, final):
    marks = read_table(path / "advancements" / f"{player}.json")
    data = read_table(path / "ftbquests" / f"{team}.snbt")
    check(UUID(data["uuid"]) == team, "Wrong team")
    for suffix, name in enumerate(KEYS, 0x9F):
        mark = marks.get("absmod:progression/picnic/" + name, {})
        task, quest = f"56D0715C220000{suffix:02X}", f"56D0715C110000{suffix:02X}"
        check(mark.get("done") and "complete" in mark["criteria"] and data["task_progress"].get(task) == 1
              and all(data["completed"].get(key, 0) > 0 for key in (task, quest)), "Missing picnic achievement " + name)
    for key in ("keepsakes/four_flavors", "spirit_tea", "survey/mark"):
        check(marks["absmod:progression/" + key]["done"], "Missing activity " + key)
    raw = gzip.decompress((path / "playerdata" / f"{player}.dat").read_bytes())
    start = raw.index(b"absmod:picnics") + len(b"absmod:picnics")
    # The album has only a single soul compound with six integer keys in unspecified order.
    check(raw[start:start+39] == b"\x0a\x00\x24" + str(soul).encode("ascii"), "Different soul in the album")
    offset = start + 39
    acquired = {}
    while raw[offset] == 3:
        size = int.from_bytes(raw[offset+1:offset+3], "big")
        end = offset + 3 + size
        key = raw[offset+3:end].decode("ascii")
        check(key not in acquired, "Duplicated album key")
        acquired[key] = int.from_bytes(raw[end:end+4], "big", signed=True)
        offset = end + 4
    check(raw[offset:offset+2] == b"\x00\x00" and acquired == final, "Unexpected persisted picnic fields " + str(acquired))


def menu_pixels(image, frame, legacy):
    if legacy:
        check(image.getpixel((855, 48)) == (241, 188, 215), "Missing original menu in " + frame)
        return
    check(image.getpixel((855, 48)) == (255, 226, 233), "Missing custom header in " + frame)
    check(image.getpixel((920, 666)) == (255, 250, 247), "Missing cream panel in " + frame)
    memory = frame.startswith(("04-", "08-", "09-", "12-"))
    for i in range(5):
        color = (255, 218, 230) if memory and i == 3 else (255, 239, 243) if i % 2 == 0 else (255, 246, 246)
        check(image.getpixel((41, 3 * (53 + 24 * i))) == color, f"Missing panel stripe {frame} {i}")
    if frame.startswith(("01-", "05-", "07-", "10-", "11-")):
        # Each food was served with one flavor. Check all 20 markers, including the hover palette.
        filled = 0 if frame.startswith(("01-", "05-")) else 1
        for row in range(5):
            for column in range(4):
                x, y = 47 + 22 * column, 68 + 24 * row
                colors = ((151, 55, 85), (255, 231, 166)) if column < filled else ((232, 220, 226), (173, 99, 126))
                check(image.getpixel((3 * x + 1, 3 * y + 1)) in colors,
                      f"Incorrect flavor marker {frame} {row}/{column}")


def verify_log(base, jar, reopened, prior, initial):
    profile = read_table(base / "profile.json")
    check(profile == {p.name: run.digest(p) for p in (base / "mods").glob("*.jar")}
          and profile.get(jar.name) == run.digest(jar), "Different JAR or test dependencies")
    legacy = profile[jar.name] == LEGACY_DIGEST
    with ZipFile(jar) as archive:
        check(("com/abyssredemption/absmod/client/PicnicJournalPanel.class" in archive.namelist()) == (not legacy),
              "Expected packaged picnic panel")
    log = run.read(base / ("qa.log" if reopened else "first.log"))
    lines = log.splitlines()

    def events(label):
        key = "PICNIC_" + label + " "
        return [line[len(key):] for line in lines if line.startswith(key)]

    check("PICNIC_FAIL" not in log and events("PASS") == ["reopen=" + str(reopened).lower()], "Incomplete picnic test")
    identity, = events("OWNER")
    who, team, spirit, treat, drink = [s.split("=")[-1] for s in identity.split()]
    check(treat in FOODS[:3] and drink in FOODS[3:], "Unexpected preference")
    first = FOODS[(FOODS.index(treat) + 1) % 3]
    order = [first, drink] + [f for f in FOODS if f not in (first, drink)] + [first]
    check(sorted(events("GRANT")) == ([] if reopened else sorted(KEYS)), "Missing or repeated achievement")
    cups = events("CUP")
    if reopened:
        check(not cups and events("RECALL") == ["original=true affection=1 copies=1"], "Replayed drink or changed sword")
        recipes = [("afterReload", first, False)]
    else:
        check(len(cups) == 8 and events("STOP") == ["food=retained window=active"], "Wrong serving or stop count")
        for i, row in enumerate(cups):
            kind = ("PLAIN", "PLAIN", "PINK", "GOLD", "CHORUS", "PLAIN", "PLAIN", "PINK")[i]
            flag = str(i >= 2).lower()
            m = re.fullmatch(fr"{i} flavor={kind} buckets={i+1} elapsed=(\d+) remaining=(\d+) "
                             fr"diagonal={flag} camp={flag} moon={flag}", row)
            check(m and int(m[1]) >= 32 and 1140 < int(m[2]) <= 1200, "Wrong serving " + row)
        recipes = [("away", first, False), ("food1", first, True), ("secondBite", first, False)]
        recipes.extend((f"food{i}", food, True) for i, food in enumerate(order[1:], 2))
    meals = events("MEAL")
    check(len(meals) == len(recipes), "Missing real food uses")
    for entry, (name, food, valid) in zip(meals, recipes):
        row = re.fullmatch(fr"{name} id={food} ticks=(\d+) bottle={str(food in FOODS[3:]).lower()} credit={str(valid).lower()}", entry)
        check(row and int(row[1]) >= 31, "Incomplete meal " + entry)
    snapshots = events("STATE")
    expected = STATES[-2:] if reopened else STATES[:-2]
    check(len(snapshots) == len(expected), "Wrong checkpoint count")
    for entry, (name, mask, count) in zip(snapshots, expected):
        combinations = wished = scenery = 0
        latest = -1
        for i, food in enumerate(order[:count]):
            latest = FOODS.index(food) * 4 + (i % 5) % 4
            combinations |= 1 << latest
            if food in (treat, drink):
                wished |= 1 << latest
            if i > 0:
                scenery |= 1 << latest
        check(entry == f"{name} personal={mask} ftb={mask} count={min(count, 5)} combinations={combinations} "
              f"wished={wished} scenery={scenery} latest={latest}", "Changed memory " + entry)
    final = dict(combinations=combinations, wished=wished, paired=scenery, camp=scenery, moon=scenery, latest=latest)
    if reopened:
        check(initial == (identity, final), "Changed owner, spirit, wish or memory")
    folder = (base / "saves" / ("absmod-picnic-" + base.name)) if reopened else (base / "initial")
    verify_persisted(folder, UUID(who), UUID(team), UUID(spirit), final)
    frames = FRAMES[-2:] if reopened else FRAMES[:-2]
    check(events("FRAME") == list(frames), "Missing game screenshots")
    menus = events("MENU")
    check([row.split()[0] for row in menus] == [n for n in frames if n != "06-table"], "Missing observed pages")
    if not reopened:
        check(menus[6].partition(" detail=")[2] != menus[7].partition(" detail=")[2], "Next memory did not advance")
    hashes = {}
    for frame in frames:
        path = base / "screenshots" / (frame + ".png")
        with Image.open(path) as image:
            check(image.size == (960, 720), "Unexpected image size")
            if frame != "06-table":
                menu_pixels(image.convert("RGB"), frame, legacy)
        hashes[frame] = run.digest(path)
    evidence = base / ("reopen-frames.json" if reopened else "frames.json")
    if prior:
        check(read_table(evidence) == hashes, "Changed screenshots")
    else:
        run.write(evidence, json.dumps(hashes, indent=2) + "\n")
    print("PICNIC_PASS", base.name, f"reopen={reopened} goals=6 memories=5 frames={len(frames)}")
    return identity, final


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path, required=True)
    parser.add_argument("--lang", choices=("zh_cn", "en_us"), default="zh_cn")
    parser.add_argument("--timeout", type=int, default=360)
    actions = parser.add_mutually_exclusive_group()
    actions.add_argument("--compile-only", action="store_true")
    actions.add_argument("--verify")
    args = parser.parse_args()
    if args.verify:
        check(re.fullmatch(r"\d{13}", args.verify), "Bad picnic run ID")
        base = BASE / args.verify
        check(base.resolve() == base and read_table(base / "picnic-test.json") == {"lang": args.lang}, "Different test options")
    else:
        java_tools()
        run.TESTS = BASE
        base = BASE / str(time.time_ns() // 1_000_000)
        check(base.resolve() == base, "Linked test profile")
        libs, classes, cfg = run.prepare("picnic", base, args.jar)
        if args.compile_only:
            return
        run.write(base / "options.txt", run.read(base / "options.txt").replace("lang:zh_cn", "lang:" + args.lang) + "guiScale:3\n")
        run.write(base / "picnic-test.json", json.dumps({"lang": args.lang}, indent=2) + "\n")
    initial = None
    for reopened in (False, True):
        if not args.verify:
            name = "absmod-picnic-" + base.name
            props = ["-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8", "-Dabsmod.picnicField=" + name,
                     "-Dabsmod.picnicLanguage=" + args.lang, "-Dabsmod.picnicReopen=" + str(reopened).lower()]
            code, log = run.launch_client(base, libs, classes, cfg, props, args.timeout)
            for line in log.splitlines():
                if line.startswith("PICNIC_"):
                    print(line, flush=True)
            check(code == 0 and "PICNIC_FAIL" not in log and "PICNIC_PASS" in log, f"See {base / 'qa.log'}")
            if not reopened:
                shutil.copy2(base / "qa.log", base / "first.log")
                for folder in ("playerdata", "advancements", "ftbquests"):
                    shutil.copytree(base / "saves" / name / folder, base / "initial" / folder)
        initial = verify_log(base, args.jar, reopened, bool(args.verify), initial)


if __name__ == "__main__":
    main()
