"""Continue the sealed stage II campaign, one closed survival session at a time."""
import argparse
import shutil
import time
from pathlib import Path

from echo_journal_save import folder
from empty_pack import QUESTS, copy_world, write
from ore_mining import java_tools
from reopen import snapshot
import run
from third_pack_check import BASE, NEXT, inputs, manifest, origin, require_next, verify
from verify import check


def build(home, options, group="third"):
    java_tools()
    old = run.TESTS
    run.TESTS = home.parent
    try:
        return run.prepare(group, home, options.jar, private_window=True, quests_from=options.quests)
    finally:
        run.TESTS = old


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("part", nargs="?", choices=sorted(set.union(*NEXT.values())))
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--compile-only", action="store_true")
    mode.add_argument("--verify", nargs="+", metavar="SESSION")
    parser.add_argument("--jar", type=Path)
    parser.add_argument("--quests", type=Path)
    parser.add_argument("--from-id", metavar="SESSION")
    parser.add_argument("--cod", type=int, choices=(3, 4, 5), default=5)
    opts = parser.parse_args()
    if opts.verify:
        check(not opts.from_id and not opts.part, "Replaying an archive must not launch a client")
        for identifier in opts.verify:
            verify(folder(BASE, identifier), full=True)
        return
    check(opts.jar and opts.quests and (opts.compile_only or opts.part and opts.from_id), "Missing campaign inputs")
    if not opts.compile_only:
        source = origin(opts.from_id)
        before = verify(source)
        require_next(source, before, opts.part)
    home = folder(BASE, str(time.time_ns() // 1_000_000))
    home.mkdir(parents=True)
    client = build(home, opts)
    if opts.compile_only:
        print("THIRD_COMPILED", home.name)
        return
    shutil.copytree(home / QUESTS, home / "quest-input")
    inputs(home, source, opts.part)
    world = copy_world(home, source, before, None)
    run.write(home / "options.txt", run.read(home / "options.txt").replace("maxFps:60", "maxFps:35")
              + "guiScale:2\nchatHeightUnfocused:0.10\n")
    run.write(home / "config/fml.toml", "earlyWindowControl = false\nversionCheck = false\n")
    run.write(home / "offline.hosts", "127.0.0.1 localhost\n::1 localhost\n")
    props = ["-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8", "-Dabsmod.emptyField=" + world,
             "-Dabsmod.journey=" + opts.part, "-Djdk.net.hosts.file=offline.hosts",
             "-Djava.net.useSystemProxies=false", "-Dhttp.proxyHost=127.0.0.1", "-Dhttp.proxyPort=9",
             "-Dhttps.proxyHost=127.0.0.1", "-Dhttps.proxyPort=9", "-DsocksProxyHost=127.0.0.1",
             "-DsocksProxyPort=9", "-Dhttp.nonProxyHosts=localhost|127.*|[::1]"]
    if opts.part == "coast":
        from third_coast_check import coast_options
        props += coast_options(source, opts.cod)
    start = time.time()
    code, log = run.launch_client(home, *client, props, 3200)
    check(snapshot(source / "saves" / world) == before["world_files"], "Original changed")
    for line in log.splitlines():
        if line.startswith(("FIELD_", "PATH_MARK", "PATH_SOUL", "PATH_END", "PATH_START", "THIRD_")):
            print(line, flush=True)
    check(code == 0 and "FIELD_PASS " + opts.part + " " in log and "FIELD_FAIL " not in log
          and "All dimensions are saved" in log, "Failed client " + home.name)
    write(home / "seal.json", dict(world=world, source=source.name, previous=run.digest(source / "seal.json"),
                                    part=opts.part, elapsed=round(time.time()-start, 3), start=start,
                                    world_files=snapshot(home / "saves" / world), files=manifest(home)))
    verify(home)


if __name__ == "__main__":
    main()
