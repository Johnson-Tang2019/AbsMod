"""Launch one ordinary survival chapter in a fresh isolated client from a verified closed source."""
import argparse
import json
import shutil
import time
from pathlib import Path

from echo_journal_save import folder
from empty_backup import upgrade
from empty_pack_check import ARCHIVE, BASE, NEXT, verify
from ore_mining import java_tools
from reopen import snapshot
import run
from verify import check, read_table

QUESTS = Path("config/ftbquests/quests")


def write(path, obj):
    run.write(path, json.dumps(obj, indent=2, sort_keys=True) + "\n")


def copy_world(base, source, previous, restore_via):
    world = previous["world"]
    original = source / "saves" / world
    before = previous["world_files"]
    check(snapshot(original) == before, "Source changed")
    copy = base / "saves" / world
    origin = dict(files=before, source=source.name)
    if restore_via:
        origin["restored"] = upgrade(folder(BASE, restore_via), source, previous, destination=copy)
    else:
        shutil.copytree(original, copy, ignore=shutil.ignore_patterns("session.lock"))
    check(snapshot(copy) == before == snapshot(original), "Inexact copy")
    write(base / "origin.json", origin)
    return world


def build(base, args):
    java_tools()
    old = run.TESTS
    run.TESTS = BASE
    try:
        return run.prepare("empty", base, args.jar, private_window=True, quests_from=args.quests)
    finally:
        run.TESTS = old


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("part", choices=tuple(NEXT), nargs="?")
    parser.add_argument("--restore-via", help="Restore from the verified ZIP in this upgraded session")
    parser.add_argument("--jar", type=Path)
    parser.add_argument("--quests", type=Path)
    parser.add_argument("--compile-only", action="store_true")
    parser.add_argument("--verify", metavar="SESSION")
    parser.add_argument("--from-id", metavar="SESSION")
    parser.add_argument("--archive51", action="store_true", help="Read the original sealed 0.51 research run")
    args = parser.parse_args()
    check(bool(args.restore_via) == (args.part == "restore"), "Specify restore with --restore-via")
    root = ARCHIVE if args.archive51 else BASE
    if args.verify:
        check(not args.part and not args.from_id and not args.compile_only, "Verification does not launch a client")
        return verify(folder(root, args.verify))
    source = None
    if args.from_id:
        source = folder(root, args.from_id)
        previous = verify(source)
        check(args.part in NEXT[previous["part"]], "Chapter out of order")
    else:
        check(args.compile_only or args.part == "gather", "Supply a previous closed session")
    check(not args.archive51 or args.part in ("migrate", "restore"), "Invalid archive source")
    base = folder(BASE, str(int(time.time() * 1000)))
    base.mkdir(parents=True)
    client = build(base, args)
    if args.compile_only:
        return
    world = "absmod-supply-" + base.name
    if source:
        if args.part != "migrate":
            check(read_table(source / "profile.json") == read_table(base / "profile.json"), "Unexpected JAR change")
        world = copy_world(base, source, previous, args.restore_via)
    shutil.copytree(base / QUESTS, base / "quest-input")
    run.write(base / "options.txt", run.read(base / "options.txt").replace("maxFps:60", "maxFps:35")
              + "guiScale:2\nchatHeightUnfocused:0.10\n")
    run.write(base / "config/fml.toml", "earlyWindowControl = false\nversionCheck = false\n")
    run.write(base / "offline.hosts", "127.0.0.1 localhost\n::1 localhost\n")
    phase = "reload" if args.part in ("migrate", "restore", "recheck") else args.part
    props = ["-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8", "-Dabsmod.emptyField=" + world,
             "-Dabsmod.journey=" + phase, "-Djdk.net.hosts.file=offline.hosts", "-Djava.net.useSystemProxies=false",
             "-Dhttp.proxyHost=127.0.0.1", "-Dhttp.proxyPort=9", "-Dhttps.proxyHost=127.0.0.1",
             "-Dhttps.proxyPort=9", "-DsocksProxyHost=127.0.0.1", "-DsocksProxyPort=9",
             "-Dhttp.nonProxyHosts=localhost|127.*|[::1]"]
    start = time.time()
    code, log = run.launch_client(base, *client, props, 3200)
    report = dict(world=world, part=args.part, elapsed=round(time.time() - start, 3), start=start)
    if source:
        check(snapshot(source / "saves" / world) == previous["world_files"], "Original changed")
        report.update(source=source.name, archive51=args.archive51)
    for line in log.splitlines():
        if line.startswith(("FIELD_", "PATH_MARK", "PATH_WORKSHOP", "PATH_SOUL", "PATH_END", "PATH_START")):
            print(line)
    check(code == 0 and "FIELD_PASS " + phase + " " in log and "FIELD_FAIL " not in log
          and "All dimensions are saved" in log, "Failed client " + base.name)
    report["world_files"] = snapshot(base / "saves" / world)
    files = [p for name in ("classes", "mods", "screenshots", "quest-input")
             for p in (base / name).rglob("*") if p.is_file()]
    files.extend(base / name for name in ("profile.json", "origin.json", "launch.args", "qa.log", "geode.nbt",
                                         "compile.args", "options.txt") if (base / name).is_file())
    report["files"] = {p.relative_to(base).as_posix(): run.digest(p) for p in files}
    write(base / "seal.json", report)
    verify(base)


if __name__ == "__main__":
    main()
