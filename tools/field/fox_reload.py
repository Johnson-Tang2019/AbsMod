"""Exercise the Spring Fox tactical reload challenge in a fresh private integrated client."""
import argparse
from pathlib import Path
import re
import time

from ore_mining import java_tools
import run
from verify import check


BASE = run.ROOT / "build/season47/fox-reload"


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path, required=True)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--compile-only", action="store_true")
    mode.add_argument("--boundaries", action="store_true", help="Aim for new hits exactly 40 and 41 ticks after immunity")
    mode.add_argument("--verify", help="Replay one completed local session without opening a client")
    args = parser.parse_args()
    stamp = args.verify or str(time.time_ns() // 1_000_000)
    check(re.fullmatch(r"[0-9]{13}", stamp), "Invalid session")
    folder = BASE / stamp
    check(folder.resolve() == folder, "Unexpected directory alias")
    if not args.verify:
        check(not folder.exists(), "Expected a new session")
        java_tools()
        original = run.TESTS
        run.TESTS = BASE
        try:
            profile = run.prepare("foxreload", folder, args.jar, private_window=True)
        finally:
            run.TESTS = original
        if args.compile_only:
            return
        run.write(folder / "options.txt", run.read(folder / "options.txt") + "guiScale:2\nchatHeightUnfocused:0.10\n")
        properties = ["-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8",
                      "-Dabsmod.foxReloadField=absmod-foxreload-" + stamp]
        if args.boundaries:
            properties.append("-Dabsmod.foxBoundaries=true")
        code, log = run.launch_client(folder, *profile, properties, 780)
        for line in log.splitlines():
            if line.startswith(("FOX_FOLLOW ", "FOX_REVIEW ", "FOX_PASS ", "FOX_FAIL ")):
                print(line, flush=True)
        check(code == 0 and "FOX_FAIL" not in log and "FOX_PASS" in log, f"Exit {code}, see {folder / 'qa.log'}")
    from fox_reload_check import verify
    verify(folder, args.jar)


if __name__ == "__main__":
    main()
