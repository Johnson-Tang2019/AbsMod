"""Shared launcher and evidence checks for the 0.50 batch and natural tray sessions."""

import argparse
import json
from pathlib import Path
import shutil
import time
from uuid import UUID

from PIL import Image

from echo_journal_save import folder
from field_nbt import read_player
from ore_mining import java_tools
import run
from spring_tray_check import GOALS, normalized_chapter
from verify import check, home_pack, profile, read_table


FILENAME = "absmod-neoforge-0.50.0+1.21.1.jar"
DIGEST = "4075c381d203355182406098d2b3e1e7d7fa5bde8df5119a7e32fa09ed966b2e"
BASE = run.ROOT / "build/season50/tray-qa"
QUESTS = Path("config/ftbquests/quests")
CHAPTER = "chapters/absmod_progression.snbt"
LANGUAGES = ("lang/zh_cn.snbt", "lang/en_us.snbt")


def quest_files(pack):
    return {p.relative_to(pack).as_posix(): run.digest(p) for p in pack.rglob("*.snbt")}


def field_main(description, mode, records, launch, verify):
    parser = argparse.ArgumentParser(description=description)
    parser.add_argument("--jar", type=Path, help="Packaged 0.50 RC6 JAR")
    parser.add_argument("--quests", type=Path, help="Final 0.50 FTB export directory")
    group = parser.add_mutually_exclusive_group(required=True)
    group.add_argument("--run", action="store_true")
    group.add_argument("--compile-only", action="store_true")
    group.add_argument("--verify", nargs="+", metavar="SESSION")
    args = parser.parse_args()
    if args.verify:
        if args.jar or args.quests:
            parser.error("Use --verify with recorded session IDs only")
        for stamp in args.verify:
            verify(folder(records, stamp))
        return

    jar = args.jar or run.ROOT / "build/season50/rc6" / FILENAME
    source = args.quests or run.ROOT / "build/season50/prepared-profile-rc6" / QUESTS
    check(jar.name == FILENAME and run.digest(jar) == DIGEST, "Expected the packaged 0.50 RC6 release")
    count, keys = home_pack(jar)
    check(len(read_table(source / CHAPTER)["quests"]) == count
          and all(len(read_table(source / path)) == keys for path in LANGUAGES), "Wrong FTB export")
    java_tools()
    home = folder(records, str(time.time_ns() // 1_000_000))
    previous = run.TESTS
    run.TESTS = records
    try:
        client = run.prepare("tray" + mode, home, jar, quests_from=source, private_window=True)
    finally:
        run.TESTS = previous
    if args.compile_only:
        return

    world = f"absmod-{mode}-{home.name}"
    pack = home / QUESTS
    shutil.copytree(pack, home / "quest-input")
    inputs = quest_files(pack)
    check(inputs == quest_files(source), "Quest input changed")
    run.write(home / "options.txt", run.read(home / "options.txt") + "guiScale:2\n")
    info = dict(world=world, sha256=DIGEST, quests=inputs)
    run.write(home / "input.json", json.dumps(info, indent=2) + "\n")
    props = ["-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8", f"-Dabsmod.{mode}World={world}"]
    code, log = launch(home, world, client, props)
    prefix = mode.upper() + "_"
    for line in log.splitlines():
        if line.startswith(prefix):
            print(line)
    check(code == 0 and prefix + "PASS " in log and prefix + "FAIL " not in log, "Unexpected exit in " + str(home))
    verify(home, archive=True)


def read_session(home, mode, *, candidate=None):
    profile(home, None)
    cfg = read_table(home / "input.json")
    check(cfg["world"] == f"absmod-{mode}-{home.name}", "Unexpected tray world")
    world = home / "saves" / cfg["world"]
    check(home.resolve() == home and world.resolve() == world, "Unexpected linked field world")
    package = home / "mods" / (FILENAME if candidate is None else candidate.name)
    expected = DIGEST if candidate is None else run.digest(candidate)
    check(run.digest(package) == cfg["sha256"] == expected, "Incorrect game binary")
    log = run.read(home / "qa.log")
    check("All dimensions are saved" in log and mode.upper() + "_FAIL" not in log, "Incomplete session")
    # The installed export also includes other chapters. Preserve the complete frozen manifest.
    stored, current = home / "quest-input", home / QUESTS
    check(quest_files(stored) == cfg["quests"], "Changed source quest pack")
    check(normalized_chapter(stored / CHAPTER) == normalized_chapter(current / CHAPTER), "Changed main chapter")
    for path, digest in cfg["quests"].items():
        if path.startswith("lang/"):
            check(run.digest(current / path) == digest, "Changed language " + path)
    return cfg, world, log.splitlines()


def check_player(data, primary, ftb, progress, owner, completed):
    uid = UUID(owner)
    player = read_player(primary)
    for copy in (player, data["Player"]):
        check(copy["UUID"] == uid.bytes and copy["playerGameType"] == 0
              and copy["Inventory"] == player["Inventory"], "Wrong owner or backpack")
    team, goals = read_table(ftb), read_table(progress)
    check(UUID(team["uuid"]) == uid, "Incorrect team")
    for i, key in enumerate(GOALS):
        task, quest = (f"56D0715C{part}0000{0xDF+i:02X}" for part in ("22", "11"))
        done = key in completed
        check(goals.get("absmod:progression/spring_tray/" + key, {}).get("done", False) == done
              and team["task_progress"].get(task, 0) == int(done)
              and all((team["completed"].get(k, 0) > 0) == done for k in (task, quest)), "Wrong progress " + key)
    return uid, player["Inventory"]


def screenshots(home, names):
    images = sorted((home / "screenshots").glob("*.png"))
    check([p.stem for p in images] == names, "Unexpected screenshot sequence")
    for path in images:
        with Image.open(path) as image:
            check(image.size == (960, 720), "Wrong screenshot size")
            image.verify()
    return images


def seal(home, name, report, files, archive):
    files.extend((home / "classes").rglob("*.class"))
    report["files"] = {p.relative_to(home).as_posix(): run.digest(p) for p in files}
    target = home / name
    if archive and not target.exists():
        run.write(target, json.dumps(report, indent=2) + "\n")
    else:
        check(read_table(target) == report, "Changed evidence " + name)
