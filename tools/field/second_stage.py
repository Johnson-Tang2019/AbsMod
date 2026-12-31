"""Continue an archived two-tray survival through play. Never launch the source save."""
import argparse
import json
from pathlib import Path
import re
import shutil
import time

import run
from ore_mining import java_tools
from reopen import snapshot
from verify import check, read_table

BASE = run.ROOT / "build/season50/spring-tray"
PHASES = ("shore", "follow", "spar", "upgrade", "recheck", "replace", "clear", "empty")
SHA = "4075c381d203355182406098d2b3e1e7d7fa5bde8df5119a7e32fa09ed966b2e"


def check_root(src):
    check(src.is_dir() and src.resolve() == src and src.is_relative_to(run.ROOT / "build")
          and re.fullmatch(r"\d{13}", src.name), "Expected closed local evidence under build")
    for name in ("saves", "mods", "quest-input"):
        path = src / name
        check(path.is_dir() and path.resolve() == path, "Missing or linked " + name)
        check(not any(p.is_symlink() or p.resolve() != p for p in path.rglob("*")), "Linked entry in " + name)
    world = src / "saves" / ("absmod-spring-tray-" + src.name)
    check((world / "level.dat").is_file(), "Missing world")
    return world


def chain(src):
    """Check all previous saves before ever allocating a new client."""
    from heart_check import verify as heart
    from stage_check import verify
    completed, soul, trail = 0, "-", []
    while True:
        check_root(src)
        if (src / "heart-result.json").is_file():
            heart(src, SHA, False)
            break
        check(len(trail) < len(PHASES) and src not in trail, "Invalid ancestry")
        trail.append(src)
        src = run.ROOT / read_table(src / "source.json")["location"]
    for parent in reversed(trail):
        row = verify(parent, False)
        check(row["chapter"] == PHASES[completed], "Missing chapter")
        completed += 1
        soul = row["soul"]
    return completed, soul


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    mode = cli.add_mutually_exclusive_group(required=True)
    mode.add_argument("--source", type=Path, help="Closed heart or growth checkpoint. Launch only the next chapter.")
    mode.add_argument("--verify", type=Path, help="Offline check of this and all earlier sealed checkpoints.")
    cli.add_argument("--review-jar", type=Path,
                     help="Test Resume on a copy of the paid 0.50 recheck with the supplied 0.51 release.")
    cli.add_argument("--compile-only", action="store_true")
    args = cli.parse_args()
    review = args.review_jar.resolve(strict=True) if args.review_jar else None
    if review:
        check(re.fullmatch(r"absmod-neoforge-0\.51\.\d+\+1\.21\.1\.jar", review.name), "Expected a 0.51 release")
    if args.verify:
        check(not args.compile_only, "Use --compile-only with --source")
        base = args.verify.resolve()
        if review:
            from stage_check import verify
            check_root(base)
            src = run.ROOT / read_table(base / "source.json")["location"]
            check(chain(src)[0] == PHASES.index("replace"), "Expected a paid 0.50 recheck")
            verify(base, False, review_jar=review)
        else:
            chain(base)
        return
    src = args.source.resolve()
    world = check_root(src)
    index, expected = chain(src)
    check(index < len(PHASES), "Tier II checklist confirmed and removed")
    chapter = PHASES[index]
    if review:
        check(chapter == "replace", "Resume requires the paid 0.50 recheck")
    previous = src / ("heart-result.json" if index == 0 else "stage-result.json")
    first = snapshot(world)
    stamp = str(time.time_ns() // 1_000_000)
    parent = run.ROOT / "build/season51/review-transfer" if review else BASE
    base = parent / stamp
    check(base.resolve() == base and not base.exists(), "Fresh folder required")
    key = "absmod-spring-tray-" + stamp
    jar, = (src / "mods").glob("absmod-neoforge-*.jar")
    check(run.digest(jar) == SHA, "Different release")
    java_tools()
    before = run.TESTS
    try:
        run.TESTS = parent
        client = run.prepare("springtray", base, review or jar, mods_from=src / "mods",
                             quests_from=None if review else src / "quest-input", private_window=True)
    finally:
        run.TESTS = before
    if args.compile_only:
        return
    shutil.copytree(base / "config/ftbquests/quests", base / "quest-input")
    target = base / "saves" / key
    shutil.copytree(world, target, ignore=shutil.ignore_patterns("session.lock"))
    check(snapshot(target) == first == snapshot(world), "World copy mismatch")
    info = dict(session=src.name, files=first, chapter=chapter, expected=expected,
                previous = run.digest(previous), location=src.relative_to(run.ROOT).as_posix())
    run.write(base / "source.json", json.dumps(info, indent=2) + "\n")
    run.write(base / "options.txt", run.read(base / "options.txt") + "guiScale:2\nchatHeightUnfocused:0.10\n")
    run.write(base / "config/fml.toml", "earlyWindowControl = false\nversionCheck = false\n")
    run.write(base / "offline.hosts", "127.0.0.1 localhost\n::1 localhost\n")
    props = ["-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8", "-Dabsmod.springTray=" + key,
             "-Dabsmod.trayMode=resume", "-Dabsmod.testLocale=zh_cn",
             "-Dabsmod.continuation=" + chapter, "-Dabsmod.expectedSoul=" + expected,
             "-Djdk.net.hosts.file=offline.hosts", "-Djava.net.useSystemProxies=false",
             "-Dhttp.proxyHost=127.0.0.1", "-Dhttp.proxyPort=9", "-Dhttps.proxyHost=127.0.0.1", "-Dhttps.proxyPort=9",
             "-DsocksProxyHost=127.0.0.1", "-DsocksProxyPort=9", "-Dhttp.nonProxyHosts=localhost|127.*|[::1]"]
    if review:
        props.append("-Dabsfield.resumeBill=true")
    run.write(base / "fixture.json", json.dumps({p.name: run.digest(p) for p in sorted(
        (run.MOD / "src/springtrayfield").rglob("*.java"))}, indent=2) + "\n")
    print("STAGE_COPY", chapter, key, "files", len(first), flush=True)
    code, log = run.launch_client(base, *client, props, 1120 if chapter == "follow" else 380)
    check(first == snapshot(world), "Changed original world")
    for line in log.splitlines():
        if line.startswith(("STAGE_", "TRAY_PASS ", "TRAY_FAIL ")):
            print(line)
    check(code == 0 and "TRAY_PASS " in log and "TRAY_FAIL " not in log, f"Exit {code} in {base}")
    from stage_check import verify
    verify(base, True, review_jar=review)


if __name__ == "__main__":
    main()
