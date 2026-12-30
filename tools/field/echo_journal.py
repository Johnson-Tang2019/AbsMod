"""Exercise the six Nether Echoes screens in a new test folder or verify an archived session."""
import argparse
import json
from pathlib import Path
import shutil
import time

from echo_journal_save import BASE, folder, origin
from ore_mining import java_tools
from reopen import snapshot
import run
from verify import check


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--jar", required=True, type=Path, help="Packaged NeoForge build")
    cli.add_argument("--quests", type=Path, help="Optional staged copy of the matching FTB quest pack")
    cli.add_argument("--lang", choices=("zh_cn", "en_us"), default="zh_cn")
    task = cli.add_mutually_exclusive_group(required=True)
    task.add_argument("--compile-only", action="store_true")
    task.add_argument("--verify", metavar="SESSION", help="Read existing logs, images and saves without launching")
    task.add_argument("--boundary", action="store_true", help="Fresh world with controlled materials and seals")
    task.add_argument("--legacy", metavar="NINE", help="A closed pre-echo nine-guardian QA session")
    task.add_argument("--relay", metavar="CAMPAIGN", help="A closed genuine Nether campaign with three seals")
    task.add_argument("--reopen", metavar="TRADE", help="A closed successful relay session")
    args = cli.parse_args()
    stamp = args.verify or str(time.time_ns() // 1_000_000)
    base = folder(BASE, stamp)
    if not args.verify:
        mode, source = next(((name.upper(), getattr(args, name)) for name in ("legacy", "relay", "reopen")
                             if getattr(args, name)), ("boundary", None))
        if source:
            original, _, witness = origin(mode, source)
        java_tools()
        prior = run.TESTS
        run.TESTS = BASE
        try:
            client = run.prepare("echojournal", base, args.jar, private_window=True, quests_from=args.quests)
        finally:
            run.TESTS = prior
        if args.compile_only:
            return
        name = "absmod-echo-journal-" + stamp
        if source:
            target = base / "saves" / name
            shutil.copytree(original, target, ignore=shutil.ignore_patterns("session.lock"))
            check(snapshot(target) == witness["files"] == snapshot(original), "Source or initial copy changed")
            run.write(base / "source.json", json.dumps(witness, indent=2) + "\n")
        options = run.read(base / "options.txt").replace("lang:zh_cn", "lang:" + args.lang)
        scale = 2 if mode == "REOPEN" else 3
        run.write(base / "options.txt", options + f"guiScale:{scale}\nchatHeightUnfocused:0.10\n")
        props = ["-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8", "-Dabsmod.echoJournal=" + name,
                 "-Dabsmod.echoMode=" + mode, "-Dabsmod.testLocale=" + args.lang]
        code, log = run.launch_client(base, *client, props, 420)
        for line in log.splitlines():
            if line.startswith(("ECHO_PASS ", "ECHO_FAIL ", "ECHO_CLIPPED ", "ECHO_NOTICE ", "ECHO_DUPLICATE ")):
                print(line, flush=True)
        if source:
            check(snapshot(original) == witness["files"], "Original save changed")
        check(code == 0 and "ECHO_PASS " in log and "ECHO_FAIL " not in log, f"Exit {code} in {base}")
    from echo_journal_check import verify
    verify(base, args.jar, archive=not args.verify)


if __name__ == "__main__":
    main()
