"""Run one closed spring supper chapter or verify an existing record without launching Minecraft."""

import argparse
import json
from pathlib import Path
import shutil
import time

from echo_journal_save import folder
from ore_mining import java_tools
from reopen import snapshot
import run
from verify import check, home_pack, read_table

BASE = run.ROOT / "build/season53/supper"
QUESTS = Path("config/ftbquests/quests")
STEPS = {"first": None, "finish": "first", "recheck": "finish"}


def write(path, value):
    run.write(path, json.dumps(value, sort_keys=True, indent=2) + "\n")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("part", nargs="?", choices=STEPS)
    parser.add_argument("--lang", choices=("zh_cn", "en_us"), default="zh_cn")
    parser.add_argument("--jar", type=Path)
    parser.add_argument("--quests", type=Path)
    parser.add_argument("--from-id")
    parser.add_argument("--compact", action="store_true")
    parser.add_argument("--compile-only", action="store_true")
    parser.add_argument("--verify", nargs="+")
    args = parser.parse_args()
    if args.verify:
        from supper_check import verify
        for target in args.verify:
            verify(folder(BASE, target))
        return
    check(args.jar and home_pack(args.jar) == (365, 831), "Use the 0.53 jar")
    if not args.compile_only and (not args.part or bool(args.from_id) != bool(STEPS[args.part])):
        parser.error("Select first, or supply the previous session ID for finish or recheck")
    java_tools()
    source = folder(BASE, args.from_id) if args.from_id else None
    if source:
        from supper_check import verify
        prior = verify(source)
        check(prior["config"]["part"] == STEPS[args.part] and prior["config"]["locale"] == args.lang,
              "Wrong source step or language")
        check(prior["config"]["sha256"] == run.digest(args.jar), "Use the exact same build")
    base = folder(BASE, str(time.time_ns() // 1_000_000))
    test_root = run.TESTS
    try:
        run.TESTS = BASE
        client = run.prepare("supper", base, args.jar, private_window=True, quests_from=args.quests)
    finally:
        run.TESTS = test_root
    if args.compile_only:
        print("SUPPER_COMPILED", base.name)
        return
    world = prior["config"]["world"] if source else "absmod-spring-tray-" + base.name
    if source:
        before = snapshot(source / "saves" / world)
        check(before == prior["world_files"] and read_table(base / "profile.json") == read_table(source / "profile.json"),
              "Previous world or dependency changed")
        copy = base / "saves" / world
        shutil.copytree(source / "saves" / world, copy, ignore=shutil.ignore_patterns("session.lock"))
        check(snapshot(copy) == before, "Inexact copy")
        write(base / "source.json", {"session": source.name, "files": before})
    shutil.copytree(base / QUESTS, base / "quest-input")
    write(base / "supper.json", dict(part=args.part, locale=args.lang, world=world, file=args.jar.name,
                                      sha256=run.digest(args.jar), source=args.from_id, compact=args.compact))
    options = run.read(base / "options.txt").replace("lang:zh_cn", "lang:" + args.lang)
    scale = 3 if args.compact else 2
    run.write(base / "options.txt", options.replace("maxFps:60", "maxFps:35") + f"guiScale:{scale}\nchatHeightUnfocused:0.10\n")
    run.write(base / "config/fml.toml", "earlyWindowControl = false\nversionCheck = false\n")
    run.write(base / "offline.hosts", "127.0.0.1 localhost\n::1 localhost\n")
    props = ["-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8", "-Dabsmod.springTray=" + world,
             "-Dabsfield.session=" + base.name, "-Dabsmod.continuation=" + args.part,
             "-Dabsmod.trayMode=supper", "-Dabsmod.testLocale=" + args.lang, "-Djdk.net.hosts.file=offline.hosts",
             "-Djava.net.useSystemProxies=false", "-Dhttp.proxyHost=127.0.0.1", "-Dhttp.proxyPort=9",
             "-Dhttps.proxyHost=127.0.0.1", "-Dhttps.proxyPort=9", "-DsocksProxyHost=127.0.0.1",
             "-DsocksProxyPort=9", "-Dhttp.nonProxyHosts=localhost|127.*|[::1]"]
    code, log = run.launch_client(base, *client, props, 1800)
    for line in log.splitlines():
        if line.startswith(("TRAY_PASS ", "TRAY_FAIL ", "SUPPER_STATE ", "SUPPER_PASS ")):
            print(line)
    if source:
        check(snapshot(source / "saves" / world) == before, "Changed the original world")
    check(code == 0 and "TRAY_PASS " in log and "TRAY_FAIL " not in log and "SUPPER_PASS " in log
          and "All dimensions are saved" in log, f"Exit {code} in {base}")
    from supper_check import verify
    verify(base, archive=True)


if __name__ == "__main__":
    main()
