"""Play the six Geode Sounding entries at a known natural cave and inspect the resulting closed save."""

import argparse
import json
from pathlib import Path
import shutil
import time

import run
import shader_profile
from ore_mining import java_tools
from tray_session import CHAPTER, LANGUAGES, QUESTS, quest_files
from verify import check, home_pack, read_table


ROOT = run.ROOT / "build/season51/sounding"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path)
    parser.add_argument("--quests", type=Path)
    parser.add_argument("--lang", choices=("zh_cn", "en_us"), default="zh_cn")
    parser.add_argument("--fps", type=int, choices=(10, 20, 30, 60), default=60)
    parser.add_argument("--profile", choices=shader_profile.PROFILES, default="plain")
    mode = parser.add_mutually_exclusive_group(required=True)
    mode.add_argument("--run", action="store_true")
    mode.add_argument("--compile-only", action="store_true")
    mode.add_argument("--verify", type=int)
    args = parser.parse_args()
    if args.verify:
        from sounding_check import verify
        verify(ROOT / str(args.verify), args.jar)
        return
    check(args.jar and home_pack(args.jar) == (353, 807), "Use a 0.51 release JAR")
    source = args.quests or run.ROOT / "quest-packs/ftb-1.21.1" / QUESTS
    check(len(read_table(source / CHAPTER)["quests"]) == 353
          and all(len(read_table(source / path)) == 807 for path in LANGUAGES), "Unexpected FTB version")
    root = ROOT / str(time.time_ns() // 1_000_000)
    run.TESTS = ROOT
    java_tools()
    client = run.prepare("traywild", root, args.jar, quests_from=source, private_window=True)
    if args.compile_only:
        return
    shader_profile.configure(root, args.profile)
    world = "absmod-wild-" + root.name
    options = run.read(root / "options.txt").replace("lang:zh_cn", "lang:" + args.lang)
    run.write(root / "options.txt", options.replace("maxFps:60", f"maxFps:{args.fps}") + "guiScale:2\n")
    shutil.copytree(root / QUESTS, root / "quest-input")
    cfg = dict(world=world, locale=args.lang, fps=args.fps, renderer=args.profile, sha256=run.digest(args.jar), quests=quest_files(source))
    run.write(root / "input.json", json.dumps(cfg, indent=2) + "\n")
    props = ["-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8", "-Dabsfield.sounding=true",
             "-Dabsfield.pack=" + shader_profile.active_pack(args.profile),
             f"-Dabsmod.wildWorld={world}", f"-Dabsmod.testLocale={args.lang}"]
    code, log = run.launch_client(root, *client, props, 510)
    for line in log.splitlines():
        if line.startswith(("WILD_", "SOUND_")):
            print(line)
    check(code == 0 and "WILD_PASS " in log and "WILD_FAIL " not in log, "Unexpected exit in " + str(root))
    from sounding_check import verify
    verify(root, args.jar, archive=True)


if __name__ == "__main__":
    main()
