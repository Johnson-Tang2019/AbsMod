"""Open the orchard handbook in a new hidden client or verify a sealed narrow-screen session."""
import argparse
from pathlib import Path
import re
import time

from ore_mining import java_tools
import run
from verify import check


BASE = run.ROOT / "build/season48/orchard-journal"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", required=True, type=Path)
    parser.add_argument("--lang", choices=("zh_cn", "en_us"), default="zh_cn")
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--compile-only", action="store_true")
    mode.add_argument("--verify", metavar="SESSION")
    args = parser.parse_args()
    stamp = args.verify or str(time.time_ns() // 1_000_000)
    check(re.fullmatch(r"[0-9]{13}", stamp), "Expected a field session identifier")
    base = BASE / stamp
    check(base.resolve() == base, "Linked session path")
    if not args.verify:
        java_tools()
        prior = run.TESTS
        run.TESTS = BASE
        try:
            client = run.prepare("orchardjournal", base, args.jar, private_window=True)
        finally:
            run.TESTS = prior
        if args.compile_only:
            return
        options = run.read(base / "options.txt").replace("lang:zh_cn", "lang:" + args.lang)
        run.write(base / "options.txt", options + "guiScale:3\nchatHeightUnfocused:0.10\n")
        props = ["-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8",
                 "-Dabsmod.orchardJournal=absmod-orchard-journal-" + stamp, "-Dabsmod.testLocale=" + args.lang]
        code, log = run.launch_client(base, *client, props, 360)
        for line in log.splitlines():
            if line.startswith(("PLOT_PASS ", "PLOT_FAIL ", "PLOT_OPEN ", "PLOT_OVERFLOW ", "PLOT_STALE ")):
                print(line)
        check(code == 0 and "PLOT_PASS " in log and "PLOT_FAIL " not in log, f"Exit {code} in {base}")
    from orchard_journal_check import verify
    verify(base, args.jar, args.lang)


if __name__ == "__main__":
    main()
