"""Isolated spring-fishing fixture. The game owns every cast, bite, roll and payment."""
import argparse
import json
import shutil
import time

from pathlib import Path
from echo_journal_save import folder
from ore_mining import java_tools
import run
from verify import check, home_pack

BASE = run.ROOT / "build/season52/angling"


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--lang", choices=("zh_cn", "en_us"), default="zh_cn")
    cli.add_argument("--jar", type=Path)
    cli.add_argument("--quests", type=Path)
    cli.add_argument("--delay", type=int, default=0, choices=range(15), help="Client ticks between nibble and use")
    cli.add_argument("--interruptions", action="store_true", help="Also remove heat and let a simmer time out")
    cli.add_argument("--compile-only", action="store_true")
    cli.add_argument("--verify", metavar="SESSION")
    args = cli.parse_args()
    if args.verify:
        from angling_check import verify
        return verify(folder(BASE, args.verify))
    check(args.jar and home_pack(args.jar) == (359, 819), "Expected the angling search and quest baseline")
    java_tools()
    base = folder(BASE, str(int(time.time() * 1000)))
    base.mkdir(parents=True, exist_ok=False)
    prior = run.TESTS
    run.TESTS = BASE
    try:
        client = run.prepare("springtray", base, args.jar, private_window=True, quests_from=args.quests)
    finally:
        run.TESTS = prior
    if args.compile_only:
        return
    world = "absmod-spring-tray-" + base.name
    pack = base / "config/ftbquests/quests"
    shutil.copytree(pack, base / "quest-input")
    run.write(base / "angling.json", json.dumps(dict(world=world, locale=args.lang, file=args.jar.name,
                                                     sha256=run.digest(args.jar), delay=args.delay,
                                                     interruptions=args.interruptions), indent=2) + "\n")
    options = run.read(base / "options.txt").replace("lang:zh_cn", "lang:" + args.lang)
    run.write(base / "options.txt", options.replace("maxFps:60", "maxFps:35") + "guiScale:2\nchatHeightUnfocused:0.10\n")
    run.write(base / "config/fml.toml", "earlyWindowControl = false\nversionCheck = false\n")
    run.write(base / "offline.hosts", "127.0.0.1 localhost\n::1 localhost\n")
    props = ["-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8", "-Dabsmod.springTray=" + world,
             "-Dabsfield.steamInterruptions=" + str(args.interruptions).lower(),
             f"-Dabsfield.biteDelay={args.delay}", "-Dabsmod.trayMode=angling", "-Dabsmod.testLocale=" + args.lang, "-Djdk.net.hosts.file=offline.hosts",
             "-Djava.net.useSystemProxies=false", "-Dhttp.proxyHost=127.0.0.1", "-Dhttp.proxyPort=9",
             "-Dhttps.proxyHost=127.0.0.1", "-Dhttps.proxyPort=9", "-DsocksProxyHost=127.0.0.1",
             "-DsocksProxyPort=9", "-Dhttp.nonProxyHosts=localhost|127.*|[::1]"]
    code, log = run.launch_client(base, *client, props, 1800)
    for line in log.splitlines():
        if line.startswith(("TRAY_PASS ", "TRAY_FAIL ", "ANGLING_STATE ", "ANGLING_PASS ")):
            print(line)
    check(code == 0 and "TRAY_PASS " in log and "TRAY_FAIL " not in log and "ANGLING_PASS " in log
          and "All dimensions are saved" in log, f"Exit {code} in {base}")
    from angling_check import verify
    verify(base, archive=True)


if __name__ == "__main__":
    main()
