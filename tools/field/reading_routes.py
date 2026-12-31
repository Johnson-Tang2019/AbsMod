"""Check all 48 handbook steps and the field trial shortcut in a fresh Minecraft client."""

import argparse
import json
from pathlib import Path
import re
import time

import run
from journey_layout import LAST_PAGE, TAB_COUNT, guardian_argument, guardian_pages, layout, viewport
from ore_mining import java_tools
from verify import check, read_table


THEMES = {
    "start": [1, 2, 77, 113, 117, 159],
    "blade": [2, 141, 10, 3, 60, 160],
    "arsenal": [63, 64, 65, 66, 89, 92],
    "trials": [107, 108, 110, 161, 166, 147],
    "survey": [129, 130, 131, 132, 135, 153],
    "cats": [13, 15, 25, 28, 27, 123],
    "home": [70, 71, 72, 55, 56, 73],
    "expedition": [101, 102, 119, 104, 105, 106],
}


def check_routes(base, log, save, owner):
    expected = [f"READ_LINK {key} slot={slot} page={page}" for key, pages in THEMES.items()
                for slot, page in enumerate(pages, 1)]
    check(re.findall(r"(?m)^READ_LINK .*$", log) == expected, "Wrong route order, missing or extra links")
    package, = (base / "mods").glob("absmod-neoforge-*.jar")
    check(re.findall(r"(?m)^READ_OTHER .*$", log) ==
          [f"READ_OTHER {key} pages={pages} routes=false" for key, pages in
           (("landmarks", 15), ("guardians", guardian_pages(package)), ("expeditions", 22), ("techniques", 8))],
          "Alternate journal navigation changed")
    check(re.findall(r"(?m)^READ_KEYS .*$", log) == ["READ_KEYS arrows wheel enter backspace escape number keypad"]
          and re.findall(r"(?m)^READ_NOTES .*$", log) == ["READ_NOTES prior=117 saved=117 queryReset=true untouched=true"],
          "Missing keyboard or session checks")
    check(read_table(base / "config/absmod-guide.json") == {"last": 117, "stars": [117]}, "Changed notes")
    shots = ["01-guide", "02-grid", "topic-start", "03-marked", "05-here", "topic-blade", "topic-arsenal",
             "topic-trials", "04-trials", "topic-survey", "topic-cats", "topic-home", "topic-expedition",
             "06-index", "07-reopened", "08-side"]
    earlier = package.name.startswith(("absmod-neoforge-0.28.", "absmod-neoforge-0.29."))
    trial = [] if earlier else ["READ_TRIAL click=167 key=167 ordinary=130 recipes=3"]
    check(re.findall(r"(?m)^READ_TRIAL .*$", log) == trial, "Missing or unexpected survey trial check")
    if not earlier:
        shots[-3:-3] = ["09-trial", "10-trial-guide"]
    _, tabs = layout(package, archived=True)
    if tabs >= 13:
        shots[1:1] = ["11-notes", "12-guard"]
        check(re.findall(r"(?m)^READ_JOURNAL .*$", log) == [
            f"READ_JOURNAL chapters={tabs} keys=184,183 mouse=179 prior=1 return=true"
        ], "Missing journal navigation")
    return "topics=8 steps=48 unique=47 side=4", shots


def check_profile(base, jar, *, archived=False):
    manifest = read_table(base / "profile.json")
    packaged, = (base / "mods").glob("absmod-neoforge-*.jar")
    check({p.name: run.digest(p) for p in (base / "mods").glob("*.jar")} == manifest, "Profile changed")
    check(not jar or manifest.get(jar.name) == run.digest(jar), "Wrong candidate")
    earlier = archived and packaged.name.startswith(("absmod-neoforge-0.28.", "absmod-neoforge-0.29."))
    previous = archived and packaged.name.startswith("absmod-neoforge-0.30.")
    steps = archived and packaged.name.startswith("absmod-neoforge-0.31.")
    expected = (166, 10) if earlier else (172, 11) if previous else (178, 12) if steps else (LAST_PAGE, TAB_COUNT)
    if archived and any(packaged.name.startswith(f"absmod-neoforge-0.{minor}.") for minor in range(45, 50)):
        expected = (232, 21)
    if archived and packaged.name.startswith(("absmod-neoforge-0.42.", "absmod-neoforge-0.43.", "absmod-neoforge-0.44.")):
        expected = (226, 20)
    if archived and packaged.name.startswith(("absmod-neoforge-0.40.", "absmod-neoforge-0.41.")):
        expected = (220, 19)
    if archived and packaged.name.startswith(("absmod-neoforge-0.38.", "absmod-neoforge-0.39.")):
        expected = (214, 18)
    if archived and packaged.name.startswith("absmod-neoforge-0.37."):
        expected = (208, 17)
    if archived and packaged.name.startswith("absmod-neoforge-0.36."):
        expected = (202, 16)
    if archived and packaged.name.startswith("absmod-neoforge-0.35."):
        expected = (196, 15)
    if archived and packaged.name.startswith(("absmod-neoforge-0.33.", "absmod-neoforge-0.34.")):
        expected = (190, 14)
    if archived and packaged.name.startswith("absmod-neoforge-0.32."):
        expected = (184, 13)
    check(layout(packaged, archived=archived) == expected, "Wrong handbook for this route session")


def frames(base, names):
    photos = {}
    check({p.stem for p in (base / "screenshots").glob("*.png")} == set(names), "Different screenshot set")
    for name in names:
        path = base / "screenshots" / f"{name}.png"
        with path.open("rb") as stream:
            header = stream.read(24)
        check(header.startswith(b"\x89PNG\r\n\x1a\n") and path.stat().st_size > 5000
              and int.from_bytes(header[16:20], "big") >= 960 and int.from_bytes(header[20:24], "big") >= 720,
              f"Truncated frame {name}")
        photos[name] = run.digest(path)
    return photos


def verify(base, args, group, audit):
    check_profile(base, args.jar, archived=bool(args.verify))
    log = run.read(base / "qa.log")
    locale = viewport(log, locale=args.lang, compact=args.compact)
    passed = re.findall(rf"(?m)^READ_PASS {group} (.+) shots=(\d+) owner=([0-9a-f-]{{36}})$", log)
    check(len(passed) == 1 and "READ_FAIL" not in log, "Incomplete field run")
    result, count, owner = passed[0]
    save = base / "saves" / f"absmod-{group}-{base.name}"
    check(save.resolve() == save and (save / "level.dat").is_file()
          and (save / f"playerdata/{owner}.dat").is_file(), "Missing isolated save")
    summary, names = audit(base, log, save, owner)
    check(result == summary and int(count) == len(names)
          and re.findall(r"(?m)^READ_FRAME (\S+)$", log) == names, "Incomplete frame sequence")
    hashes = frames(base, names)
    if args.verify:
        check(hashes == read_table(base / "frames.json"), "Modified original frame")
    else:
        with (base / "frames.json").open("x", encoding="utf-8") as f:
            json.dump(hashes, f, indent=2)
            f.write("\n")
    print("READ_CHECKED", group, base.name, locale, result, f"frames={count}", flush=True)


def execute(group, source, audit, description):
    parser = argparse.ArgumentParser(description=description)
    parser.add_argument("--jar", type=Path)
    parser.add_argument("--lang", choices=["zh_cn", "en_us"], default="zh_cn")
    parser.add_argument("--compact", action="store_true", help="Run at 960 by 720 with 3x menus")
    parser.add_argument("--timeout", type=int, default=420)
    action = parser.add_mutually_exclusive_group()
    action.add_argument("--compile-only", action="store_true")
    action.add_argument("--verify", metavar="SESSION")
    args = parser.parse_args()
    run.TESTS = run.ROOT / "build/forge18" / group
    stamp = args.verify if args.verify is not None else str(time.time_ns() // 1_000_000)
    check(re.fullmatch(r"[0-9]{13}", stamp), "Expected a numeric test ID")
    base = run.TESTS / stamp
    if args.verify and group == "companion" and not base.exists():
        archived = run.ROOT / "build/season50/guide-dev/build/forge18/companion" / stamp
        if archived.is_dir():
            base = archived
    check(base.resolve() == base, "Linked test directory")
    if args.verify:
        verify(base, args, group, audit)
        return
    java_tools()
    libs, classes, cfg = run.prepare(source, base, args.jar, private_window=True)
    if args.compile_only:
        return
    check_profile(base, args.jar)
    config = run.read(base / "options.txt").replace("lang:zh_cn", f"lang:{args.lang}")
    run.write(base / "options.txt", config + "guiScale:3\n")
    props = ["-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8", f"-Dabsmod.testLocale={args.lang}",
             f"-Dabsmod.readingField=absmod-{group}-{base.name}", f"-Dabsfield.compact={str(args.compact).lower()}"]
    if source == "readingroutes":
        props.append(guardian_argument(base))
    code, log = run.launch_client(base, libs, classes, cfg, props, args.timeout)
    for line in log.splitlines():
        if line.startswith(("FIELD_LAYOUT ", "READ_")):
            print(line, flush=True)
    check(code == 0 and "READ_FAIL" not in log, f"See {base / 'qa.log'}")
    verify(base, args, group, audit)


if __name__ == "__main__":
    execute("reading-routes", "readingroutes", check_routes, __doc__)
