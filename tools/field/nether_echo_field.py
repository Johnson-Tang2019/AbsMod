"""Complete three solo Nether fights in one new local world and leave the seals unspent."""
import argparse
from pathlib import Path
import re
import time

from ore_mining import java_tools
import run
from verify import check


BASE = Path(__file__).resolve().parents[2] / "build/season49/nether-echo"


def folder(stamp):
    check(re.fullmatch("[0-9]{13}", stamp), "Expected a numeric field session")
    base = BASE / stamp
    check(base.resolve() == base, "Linked session")
    return base


def launch(args):
    java_tools()
    base = folder(str(time.time_ns() // 1_000_000))
    check(not base.exists(), "Use a new session")
    previous = run.TESTS
    run.TESTS = BASE
    try:
        client = run.prepare("netherecho", base, args.jar, private_window=True, quests_from=args.quests)
    finally:
        run.TESTS = previous
    if args.compile_only:
        return
    run.write(base / "options.txt", run.read(base / "options.txt") + "guiScale:2\nchatHeightUnfocused:0.24\n")
    props = ["-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8",
             "-Dabsmod.netherEchoField=absmod-nether-echo-" + base.name,
             "-Dabsmod.echoRifles=" + ("true" if args.rifles else "false")]
    code, log = run.launch_client(base, *client, props, 720)
    for line in log.splitlines():
        if line.startswith(("ECHO_STATE ", "ECHO_WIN ", "ECHO_PASS ", "ECHO_FAIL ")):
            print(line)
    check(code == 0 and "ECHO_PASS " in log and "ECHO_FAIL " not in log, f"Failed {base}, exit {code}")
    from nether_echo_field_check import verify
    verify(base)


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--jar", type=Path)
    cli.add_argument("--quests", type=Path, help="Optional copy of the required quest definitions")
    cli.add_argument("--compile-only", action="store_true")
    cli.add_argument("--rifles", action="store_true", help="Use one fresh stage-matched TaCZ rifle per guardian")
    cli.add_argument("--verify", nargs="+", help="Read existing sessions after all game processes have closed")
    args = cli.parse_args()
    if args.verify:
        if args.jar or args.quests or args.compile_only or args.rifles:
            cli.error("Use --verify with session IDs only")
        from nether_echo_field_check import verify
        for stamp in args.verify:
            verify(folder(stamp))
    else:
        if not args.jar:
            cli.error("Specify the candidate with --jar")
        launch(args)
