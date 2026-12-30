"""Exercise the server-synchronized guardian journal and its links with real compact client fonts."""
import argparse
from pathlib import Path
import re
import time

from ore_mining import java_tools
import run
from verify import check

BASE = Path(__file__).resolve().parents[2] / "build/season47/duel-journal"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", required=True, type=Path)
    parser.add_argument("--lang", choices=("zh_cn", "en_us"), default="zh_cn")
    parser.add_argument("--quests", type=Path)
    group = parser.add_mutually_exclusive_group()
    group.add_argument("--compile-only", action="store_true")
    group.add_argument("--verify", metavar="SESSION")
    args = parser.parse_args()
    key = args.verify or str(time.time_ns() // 1_000_000)
    check(re.fullmatch(r"[0-9]{13}", key), "Expected a test ID")
    base = BASE / key
    check(base.resolve() == base, "Linked profile")
    if not args.verify:
        java_tools()
        prior = run.TESTS
        run.TESTS = BASE
        try:
            client = run.prepare("dueljournal", base, args.jar, private_window=True, quests_from=args.quests)
        finally:
            run.TESTS = prior
        if args.compile_only:
            return
        options = run.read(base / "options.txt").replace("lang:zh_cn", "lang:" + args.lang)
        run.write(base / "options.txt", options + "guiScale:3\nchatHeightUnfocused:0.10\n")
        props = ["-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8", "-Dabsmod.duelJournal=absmod-duel-journal-" + key,
                 "-Dabsmod.testLocale=" + args.lang]
        code, log = run.launch_client(base, *client, props, 410)
        for line in log.splitlines():
            if line.startswith(("JOURNAL_CASE ", "JOURNAL_PASS ", "JOURNAL_FAIL ", "JOURNAL_ERROR ")):
                print(line)
        check(code == 0 and "JOURNAL_PASS " in log and "JOURNAL_FAIL " not in log, f"Exit {code} in {base}")
    from duel_journal_check import verify
    verify(base, args.jar, args.lang)


if __name__ == "__main__":
    main()
