"""Play the orchard season tasting route in a hidden survival client."""
import argparse
from pathlib import Path
import re
import time

from ore_mining import java_tools
import run
from verify import check

BASE = Path(__file__).resolve().parents[2] / "build/season48/tasting-test"

CASES = ("control", "tart", "cordial", "stepped_out", "interrupted", "longer", "replay")


def verify(base, jar):
    from collections import Counter
    from uuid import UUID
    from PIL import Image
    from field_nbt import read_player
    from verify import profile, read_table, records

    profile(base, None)
    digest = run.digest(jar)
    check(read_table(base / "profile.json").get(jar.name) == digest
          and run.digest(base / "mods" / jar.name) == digest, "Different release")
    log = run.read(base / "qa.log")
    check(log.count("TASTE_PASS rounds=7 uses=8") == 1 and "TASTE_FAIL" not in log
          and "All dimensions are saved" in log, "Incomplete run or save")
    for locale in ("zh_cn", "en_us"):
        path = base / "config/ftbquests/quests/lang" / (locale + ".snbt")
        check(f"received translation table {locale} (with {len(read_table(path))} entries)" in log, "FTB translation")
    lines = log.splitlines()
    for kind in ("TASTE_BEGIN", "TASTE_RESULT"):
        names = [line.split()[1] for line in lines if line.startswith(kind + " ")]
        check(tuple(names) == CASES, "Missing or duplicate " + kind)
    for index, (name, entry, result) in enumerate(zip(CASES, records(lines, "TASTE_BEGIN"),
                                                      records(lines, "TASTE_RESULT"), strict=True)):
        check(int(entry["bottles"]) == (0 if not index else max(1, index - 1))
              and int(entry["brush"]) == max(0, index - 1), f"Before {name}")
        check(int(result["bottles"]) == max(index, 1) and int(result["brush"]) == min(index, 5)
              and int(result["left"]) == 0, f"Cost or timer {name}")
        speed, haste, amp, night = (int(result[x]) for x in ("speed", "haste", "amp", "night"))
        expected = {
            "tart": 1690 < speed <= 1800 and (haste, amp, night) == (0, -1, 0),
            "cordial": 1690 < haste <= 1800 and (speed, amp, night) == (0, 0, 0),
            "stepped_out": 1690 < haste <= 1800 and (speed, amp, night) == (0, 0, 0),
            "interrupted": speed == amp == 0 and 1690 < haste == night <= 1800,
            "longer": speed == 0 and amp == 1 and 0 < haste < 900 and 3300 < night < 3600,
        }
        check(expected.get(name, speed == haste == night == 0 and amp == -1), f"Wrong effects {name}")
    photos = [name + "-" + action for name in CASES for action in ("using", "result")]
    if "TASTE_PHOTO third-cherry" in lines:
        photos.insert(CASES.index("interrupted") * 2, "third-cherry")
    check([line.split()[1] for line in lines if line.startswith("TASTE_PHOTO ")] == photos, "Photo order")
    images = sorted((base / "screenshots").glob("*.png"))
    check(sorted(photos) == [p.stem for p in images] and len(set(map(run.digest, images))) == len(photos),
          "Unexpected or repeated screenshots")
    for frame in images:
        with Image.open(frame) as png:
            check(png.size == (960, 720), "Frame size")
            png.verify()
    world = base / "saves" / ("absmod-tasting-" + base.name)
    path, = (world / "playerdata").glob("*.dat")
    owner = path.stem
    personal = read_table(world / "advancements" / (owner + ".json"))
    team = read_table(world / "ftbquests" / (owner + ".snbt"))
    check(UUID(team["uuid"]) == UUID(owner), "Wrong quest owner")
    for index, name in enumerate(("gather", "pair", "pick", "cordial", "tart", "spring"), 0xD3):
        progress = personal["absmod:progression/orchard/" + name]
        quest, task = (f"56D0715C{part}0000{index:02X}" for part in ("11", "22"))
        check(progress["done"] and "complete" in progress["criteria"]
              and all(team["completed"][key] > 0 for key in (quest, task))
              and team["task_progress"][task] == 1, f"Personal or team save {name}")
    for player in (read_player(path), read_player(world / "level.dat", 64 << 20)["Data"]["Player"]):
        check(player["UUID"] == UUID(owner).bytes and player["playerGameType"] == 0, "Unexpected player")
        counts = Counter()
        for item in player["Inventory"]:
            counts[item["id"]] += item["count"]
            if item["id"] == "minecraft:brush":
                check(item["components"]["minecraft:damage"] == 5, "Brush damage")
        check(counts["minecraft:brush"] == 1 and counts["minecraft:glass_bottle"] == 6
              and counts["absmod:dew_cherry_cordial"] == counts["absmod:cherry_tart"] == 0
              and counts["absmod:dew_cherries"] <= 20, "Unexpected leftovers")
    print(f"TASTE_VERIFIED session={base.name} build={digest[:12]} uses=8 photos={len(photos)} personal=6 ftb=6 nbt=2")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path, required=True)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--compile-only", action="store_true")
    mode.add_argument("--verify", metavar="SESSION")
    args = parser.parse_args()
    key = args.verify or str(time.time_ns() // 1_000_000)
    check(re.fullmatch(r"[0-9]{13}", key), "Expected a field session")
    base = BASE / key
    check(base.resolve() == base, "No linked sessions")
    if not args.verify:
        java_tools()
        previous = run.TESTS
        run.TESTS = BASE
        try:
            client = run.prepare("tasting", base, args.jar, private_window=True)
        finally:
            run.TESTS = previous
        if args.compile_only:
            return
        run.write(base / "options.txt", run.read(base / "options.txt") + "guiScale:2\nchatHeightUnfocused:0.10\n")
        props = ["-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8", "-Dabsmod.orchardTaste=absmod-tasting-" + key]
        code, log = run.launch_client(base, *client, props, 310)
        for line in log.splitlines():
            if line.startswith("TASTE_"):
                print(line)
        check(code == 0, f"Exit {code} in {base}")
    verify(base, args.jar)


if __name__ == "__main__":
    main()
