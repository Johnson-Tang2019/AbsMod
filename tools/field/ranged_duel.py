"""Play the Bell Hare bow and Dew Crane staff challenges in a hidden survival client."""
import argparse
from pathlib import Path
import re
import time

from ore_mining import java_tools
import run
from verify import check

BASE = Path(__file__).resolve().parents[2] / "build/season47/ranged-duel"
SUITES = {
    "first": "HARE_FAST,CRANE_FAST",
    "paired": "HARE_FAR,CRANE_STILL,HARE_FAST,CRANE_FAST,HARE_SLOW,CRANE_SLOW",
    "swap": "HARE_SWITCH,CRANE_SWITCH",
    "timing": "HARE_SHORT,HARE_LATE,HARE_EARLY,CRANE_EXIT,CRANE_ABORT",
    "repeat": "HARE_LEAVE,CRANE_LEAVE,HARE_TWICE,CRANE_TWICE",
    "phase": "HARE_DARK,CRANE_DARK,CRANE_WHEEL,HARE_AWAKE,CRANE_AWAKE",
}
CASES = {case for suite in SUITES.values() for case in suite.split(",")}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path, required=True)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--compile-only", action="store_true")
    mode.add_argument("--verify", metavar="SESSION")
    tests = parser.add_mutually_exclusive_group()
    tests.add_argument("--suite", choices=SUITES, default="paired")
    tests.add_argument("--cases", help="Comma-separated cases, up to twelve encounters")
    parser.add_argument("--baseline", action="store_true", help="Check controls and geometry on a pre-duel JAR")
    parser.add_argument("--quests", type=Path, help="Read candidate definitions from an isolated export")
    args = parser.parse_args()
    key = args.verify or str(time.time_ns() // 1_000_000)
    check(re.fullmatch(r"[0-9]{13}", key), "Expected a field session")
    base = BASE / key
    check(base.resolve() == base, "No linked sessions")
    if not args.verify:
        cases = args.cases or SUITES[args.suite]
        check(len(cases.split(",")) <= 12 and set(cases.split(",")) <= CASES, "Invalid cases")
        java_tools()
        previous = run.TESTS
        run.TESTS = BASE
        try:
            client = run.prepare("rangedduel", base, args.jar, private_window=True, quests_from=args.quests)
        finally:
            run.TESTS = previous
        if args.compile_only:
            return
        run.write(base / "options.txt", run.read(base / "options.txt") + "guiScale:2\nchatHeightUnfocused:0.10\n")
        props = ["-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8", "-Dabsmod.rangedDuel=absmod-ranged-duel-" + key,
                 f"-Dabsmod.rangedCases={cases}", "-Dabsmod.rangedBaseline=" + str(args.baseline).lower()]
        code, log = run.launch_client(base, *client, props, 180 + 105 * len(cases.split(",")))
        for line in log.splitlines():
            if line.startswith(("DUEL_PLAN ", "DUEL_REVIEW ", "DUEL_PASS ", "DUEL_FAIL ")):
                print(line)
        check(code == 0 and "DUEL_FAIL " not in log and "DUEL_PASS " in log, f"Exit {code} in {base}")
    from ranged_duel_check import verify
    verify(base, args.jar)


if __name__ == "__main__":
    main()
