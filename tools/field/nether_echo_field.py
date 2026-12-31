"""Win three solo Nether fights in a fresh world or a verified copy of the first exchange."""
import argparse
import json
from pathlib import Path
import re
import shutil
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


def archive(stamp):
    """Only accept unique closed sessions with a completed report, including the isolated release tests."""
    active = folder(stamp)
    build = run.ROOT / "build"
    folders = {active, build / "season49/nether-echo" / stamp,
               build / "season49/echo-qa/build/season49/nether-echo" / stamp,
               build / "season50/gun-qa/build/season49/nether-echo" / stamp}
    sealed = [p for p in folders if (p / "echo-result.json").is_file()]
    check(len(sealed) == 1 and sealed[0].resolve() == sealed[0], "Expected one sealed, unlinked session")
    return sealed[0]


def launch(args):
    java_tools()
    base = folder(str(time.time_ns() // 1_000_000))
    check(not base.exists(), "Use a new session")
    if args.replay:
        from echo_journal_save import origin
        from reopen import snapshot
        original, _, witness = origin("REOPEN", args.replay)
        check(run.digest(args.jar) == witness["candidate"], "Use the original release for this replay")
        campaign = json.loads(run.read(original.parents[1] / "echo-journal-result.json"))["source"]
        check(re.fullmatch("[0-9]{13}", campaign), "Expected an original campaign")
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
    if args.replay:
        target = base / "saves" / ("absmod-nether-echo-" + base.name)
        shutil.copytree(original, target, ignore=shutil.ignore_patterns("session.lock"))
        check(snapshot(target) == witness["files"] == snapshot(original), "Source or initial copy changed")
        run.write(base / "source.json", json.dumps(witness, indent=2) + "\n")
        props.append("-Dabsmod.echoReplay=absmod-nether-echo-" + campaign)
    code, log = run.launch_client(base, *client, props, 720)
    if args.replay:
        check(snapshot(original) == witness["files"], "First exchange save changed")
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
    cli.add_argument("--replay", metavar="TRADE", help="Fight on a copy of a completed first exchange with --rifles")
    cli.add_argument("--verify", nargs="+", help="Read existing sessions after all game processes have closed")
    args = cli.parse_args()
    if args.replay and not args.rifles:
        cli.error("--replay requires --rifles")
    if args.verify:
        if args.jar or args.quests or args.compile_only or args.rifles:
            cli.error("Use --verify with session IDs only")
        from nether_echo_field_check import verify
        for stamp in args.verify:
            verify(archive(stamp))
    else:
        if not args.jar:
            cli.error("Specify the candidate with --jar")
        launch(args)
