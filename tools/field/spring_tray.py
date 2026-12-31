"""Test twin Spring Crystal Trays in a hidden Chinese or English 1.21.1 NeoForge client."""
import argparse
import json
from pathlib import Path
import shutil
import time
from zipfile import ZipFile

from echo_journal_save import folder
from ore_mining import java_tools
from reopen import snapshot
import run
from verify import check, home_pack, read_table


BASE = Path(__file__).resolve().parents[2] / "build/season50/spring-tray"
STAGED = run.ROOT / "build/season50/tray-qa/build/season50/spring-tray"
UPGRADE = ("4161627b0ca06b7d7345dd575044903590add7a6919eb8a910a9f5cffab5ef9f",
           "0e3dcddfb361e3b41efc545dfcdd137b64c97b2614e96e1ac1b62f3a37bc2f49")


def full_hint(jar):
    with ZipFile(jar) as archive:
        values = [json.loads(archive.read("assets/absmod/lang/" + key + ".json")) for key in ("zh_cn", "en_us")]
    labels = [v.get("message.absmod.spring_tray.tint_full") for v in values]
    check(all(labels) or not any(labels), "Missing complete-three translation")
    return all(labels)


def existing(session):
    candidates = [p for p in {folder(root, session) for root in (BASE, STAGED)} if (p / "tray.json").is_file()]
    check(len(candidates) == 1, "Need exactly one QA session")
    return candidates[0]


def check_text_update(previous, current):
    chapter = "chapters/absmod_progression.snbt"
    check(run.digest(previous / chapter) == run.digest(current / chapter), "Chapter changed during clock test")
    allowed = "quest.0D575533E7E4BE32.quest_desc"
    for language in ("zh_cn", "en_us"):
        path = "lang/" + language + ".snbt"
        old, new = read_table(previous / path), read_table(current / path)
        check(old.keys() == new.keys() and {key for key in old if old[key] != new[key]} == {allowed}
              and new[allowed], "Expected only the Paw Crystal quest description update")


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--jar", type=Path)
    cli.add_argument("--lang", choices=("zh_cn", "en_us"), help="New client language (default: zh_cn)")
    cli.add_argument("--quests", type=Path)
    action = cli.add_mutually_exclusive_group(required=True)
    action.add_argument("--grow", action="store_true", help="Fresh world with two normally timed crops")
    action.add_argument("--resume", metavar="SESSION", help="Cold copy of a verified growth session")
    action.add_argument("--upgrade", metavar="SESSION", help="Upgrade an RC2 copy to RC3, tint both crops")
    action.add_argument("--clock-check", metavar="SESSION", help="Resume the late RC3 crop on the corrected build")
    action.add_argument("--edges", action="store_true", help="Short fixture-based harvest and removal controls")
    action.add_argument("--replant", action="store_true", help="Replace one live seed and obstruct the other tray")
    action.add_argument("--unload", action="store_true", help="Unload replanted crops across two normal growth periods")
    action.add_argument("--verify", nargs="+", metavar="SESSION",
                        help="Recheck sealed sessions using their recorded JAR, quest pack and language")
    action.add_argument("--compile-only", action="store_true")
    args = cli.parse_args()
    if args.verify:
        if args.jar or args.quests or args.lang:
            cli.error("Use --verify with session IDs only. The archive supplies the JAR, quest pack and language.")
        from spring_tray_check import verify
        for session in args.verify:
            report = verify(existing(session))
            print("TRAY_ARCHIVE", session, report["locale"], report["sha256"])
        return
    args.lang = args.lang or "zh_cn"
    check(args.jar and home_pack(args.jar) == (347, 795), "Expected the spring tray quest baseline")
    args.resume = args.upgrade or args.clock_check or args.resume
    mode = "resume" if args.resume else "edges" if args.edges else "replant" if args.replant else "grow"
    if args.unload:
        mode = "unload"
    stamp = str(time.time_ns() // 1_000_000)
    base = folder(BASE, stamp)
    world = "absmod-spring-tray-" + stamp
    if args.resume:
        from spring_tray_check import clock_source, launch_pack, parent
        original, source = parent(args.resume)
        if args.upgrade:
            check((source["sha256"], run.digest(args.jar)) == UPGRADE, "Expected the tested RC2 to RC3 pair")
        elif args.clock_check:
            clock_source(original, read_table(existing(args.resume) / "tray-result.json"), run.digest(args.jar))
        else:
            check(source["sha256"] == run.digest(args.jar), "Use the same release as the initial run")
        if not args.quests and not args.clock_check:
            parent_base = existing(args.resume)
            args.quests = launch_pack(parent_base, read_table(parent_base / "tray.json"))
    java_tools()
    prior = run.TESTS
    run.TESTS = BASE
    try:
        client = run.prepare("springtray", base, args.jar, private_window=True, quests_from=args.quests)
    finally:
        run.TESTS = prior
    if args.compile_only:
        return
    pack = base / "config/ftbquests/quests"
    shutil.copytree(pack, base / "quest-input")
    check(len(read_table(pack / "chapters/absmod_progression.snbt")["quests"]) == 347
          and all(len(read_table(pack / "lang" / (key+".snbt"))) == 795 for key in ("zh_cn", "en_us")),
          "Wrong quest pack")
    if args.resume:
        parent_base = existing(args.resume)
        previous = read_table(parent_base / "tray.json")
        if args.clock_check:
            check_text_update(launch_pack(parent_base, previous), pack)
        else:
            check(all(run.digest(pack / k) == v for k,v in previous["quests"].items()), "Changed quest pack")
        target = base / "saves" / world
        shutil.copytree(original, target, ignore=shutil.ignore_patterns("session.lock"))
        check(snapshot(target) == source["files"] == snapshot(original), "Changed source or copy")
        run.write(base / "source.json", json.dumps(source, indent=2) + "\n")
    filenames = ("chapters/absmod_progression.snbt", "lang/zh_cn.snbt", "lang/en_us.snbt")
    quests = {name: run.digest(pack / name) for name in filenames}
    run.write(base / "tray.json", json.dumps(dict(mode=mode, world=world, locale=args.lang, file=args.jar.name,
                                                 sha256=run.digest(args.jar), quests=quests,
                                                 source=args.resume, upgrade=bool(args.upgrade),
                                                 clock_check=bool(args.clock_check)), indent=2) + "\n")
    options = run.read(base / "options.txt").replace("lang:zh_cn", "lang:" + args.lang)
    run.write(base / "options.txt", options + "guiScale:2\nchatHeightUnfocused:0.10\n")
    props = ["-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8", "-Dabsmod.springTray=" + world,
             "-Dabsmod.trayUpgrade=" + str(bool(args.upgrade)).lower(),
             "-Dabsmod.trayFullHint=" + str(full_hint(args.jar)).lower(),
             "-Dabsmod.trayMode=" + mode, "-Dabsmod.testLocale=" + args.lang]
    if args.unload:
        from spring_tray_unload import launch
        code, log = launch(base, world, client, props)
    else:
        code, log = run.launch_client(base, *client, props, 440)
    for line in log.splitlines():
        if line.startswith(("TRAY_PASS ", "TRAY_FAIL ", "TRAY_CLOCK ", "TRAY_RETURN ")):
            print(line)
    if args.resume:
        check(snapshot(original) == source["files"], "Original world changed")
    check(code == 0 and "TRAY_PASS " in log and "TRAY_FAIL " not in log, f"Exit {code} in {base}")
    from spring_tray_check import verify
    verify(base, archive=True)


if __name__ == "__main__":
    main()
