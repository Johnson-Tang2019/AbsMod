"""Play matched guardian fights or a four-bout rifle reload trial in a disposable 1.21.1 client."""
import argparse
from pathlib import Path
import re
import time

from ore_mining import java_tools
import run
from verify import check


BASE = run.ROOT / "build/season46/midranks"


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--jar", type=Path, required=True)
    scenario = cli.add_mutually_exclusive_group()
    scenario.add_argument("--offset", type=int, choices=range(4), default=0, help="Rotate the starting role")
    scenario.add_argument("--fox-reload", action="store_true", help="Compare empty and awakening reloads on four foxes")
    mode = cli.add_mutually_exclusive_group()
    mode.add_argument("--compile-only", action="store_true")
    mode.add_argument("--verify", help="Verify a completed session by number without starting a client")
    args = cli.parse_args()
    stamp = args.verify or str(time.time_ns() // 1_000_000)
    check(re.fullmatch(r"[0-9]{13}", stamp), "Invalid session")
    base = BASE / stamp
    check(base.resolve() == base, "Unexpected directory alias")
    if not args.verify:
        check(not base.exists(), "Expected a fresh session")
        java_tools()
        original = run.TESTS
        run.TESTS = BASE
        try:
            profile = run.prepare("midranks", base, args.jar, private_window=True)
        finally:
            run.TESTS = original
        if args.compile_only:
            return
        run.write(base / "options.txt", run.read(base / "options.txt") + "guiScale:2\nchatHeightUnfocused:0.10\n")
        props = ["-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8", "-Dabsmod.midranksField=absmod-midranks-" + stamp,
                 f"-Dabsmod.midranksOffset={args.offset}"]
        if args.fox_reload:
            props.append("-Dabsmod.midranksFoxReload=true")
        code, log = run.launch_client(base, *profile, props, 660)
        for line in log.splitlines():
            if line.startswith(("MID_WIN ", "MID_PASS ", "MID_FAIL ")):
                print(line, flush=True)
        check(code == 0 and "MID_FAIL" not in log and "MID_PASS" in log, f"Exit {code}, see {base / 'qa.log'}")
    from midranks_check import verify
    verify(base, args.jar)


if __name__ == "__main__":
    main()
