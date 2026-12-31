"""Cold restart and second personal exchange using sealed, closed Nether campaign copies."""
import argparse
import json
from pathlib import Path
import shutil
import time

from echo_journal_check import verify as verify_first
from echo_journal_save import BASE as HISTORY, folder, origin
from echo_repeat_check import BASE, FIRST, FIRST_REPORT, JUST_PAID, RELEASE, STAGING, path_for, sealed, verify
from ore_mining import java_tools
from reopen import snapshot
import run
from verify import check


def launch(args, mode, session):
    home = JUST_PAID if mode == "REOPEN" else BASE
    base = folder(home, str(time.time_ns() // 1_000_000))
    details = None
    if not args.compile_only:
        if mode == "REOPEN":
            details = origin("REOPEN", session)
            check(details[2]["report"] == FIRST_REPORT, "Expected the documented first exchange")
        else:
            details = sealed(mode, session)
    java_tools()
    old = run.TESTS
    run.TESTS = home
    try:
        # Ordinary replays use the old pack. A migration must opt into a complete new pack.
        quests = args.quests if args.upgrade else folder(HISTORY, FIRST) / "config/ftbquests/quests"
        client = run.prepare("echojournal" if mode == "REOPEN" else "echorepeat", base, args.jar, private_window=True,
                             quests_from=quests)
    finally:
        run.TESTS = old
    if args.compile_only:
        return
    original, _, proof = details
    if mode == "REOPEN":
        world = "absmod-echo-journal-" + base.name
        props = ["-Dabsmod.echoJournal=" + world, "-Dabsmod.echoMode=REOPEN", "-Dabsmod.testLocale=zh_cn"]
        success, failure = "ECHO_PASS ", "ECHO_FAIL "
    else:
        world = "absmod-echo-repeat-" + base.name
        props = ["-Dabsmod.echoRepeat=" + world, "-Dabsmod.echoPhase=" + mode]
        success, failure = "REPEAT_PASS ", "REPEAT_FAIL "
    target = base / "saves" / world
    shutil.copytree(original, target, ignore=shutil.ignore_patterns("session.lock"))
    check(snapshot(target) == proof["files"] == snapshot(original), "Changed source or copy")
    run.write(base / "source.json", json.dumps(proof, indent=2) + "\n")
    run.write(base / "options.txt", run.read(base / "options.txt") + "guiScale:2\nchatHeightUnfocused:0.10\n")
    args_vm = ["-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8", *props]
    code, log = run.launch_client(base, *client, args_vm, 360)
    for line in log.splitlines():
        if line.startswith(("REPEAT_", "ECHO_BAG ", success, failure)):
            print(line)
    check(snapshot(original) == proof["files"], "Original world changed")
    check(code == 0 and success in log and failure not in log, f"Exit {code} in {base}")
    if mode == "REOPEN":
        return verify_first(base, args.jar, archive=True)
    return verify(base, args.jar, archive=True)


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--jar", type=Path, help="Expected JAR (default: 0.49 for a new run, archived JAR for --verify)")
    cli.add_argument("--quests", type=Path, help="0.50 four-chapter FTB input for --upgrade")
    operation = cli.add_mutually_exclusive_group(required=True)
    operation.add_argument("--first", action="store_true", help="Reopen the archived first trade independently")
    operation.add_argument("--trade", metavar="RIFLE_TRIO", help="Spend the second set of seals")
    operation.add_argument("--upgrade", metavar="SECOND_TRADE", help="Read a 0.49 trade on 0.50 with updated FTB")
    operation.add_argument("--restart", metavar="SECOND_TRADE", help="Read the second exchange after restart")
    operation.add_argument("--verify", nargs="+", metavar="SESSION", help="Verify sealed reports without launching")
    operation.add_argument("--compile-only", action="store_true")
    args = cli.parse_args()
    if args.quests and not args.upgrade:
        cli.error("--quests is only for --upgrade. Other modes use the sealed quest input.")
    if not args.verify and not args.jar:
        args.jar = run.ROOT / "build/season49/rc1/absmod-neoforge-0.49.0+1.21.1.jar"
    if args.upgrade:
        release = json.loads(run.read(run.ROOT / "docs/RELEASE_1211.json"))
        check(args.quests and release["version"] == "0.50.0+1.21.1" and args.jar.name == release["file"]
              and run.digest(args.jar) == release["sha256"], "Upgrade needs --quests and the 0.50 release")
    elif not args.verify:
        check(run.digest(args.jar) == RELEASE, "Use the recorded 0.49.0 release JAR")
    if args.verify:
        for session in args.verify:
            first_roots = {JUST_PAID, STAGING / "build/season49/echo-journal"}
            first = any((folder(p, session) / "echo-journal-result.json").is_file() for p in first_roots)
            if first:
                base = path_for(session, first_roots, "echo-journal-result.json")
            else:
                base = path_for(session, (BASE, STAGING / "build/season50/echo-repeat"), "echo-repeat-result.json")
            recorded, = (base / "mods").glob("absmod-neoforge-*.jar")
            if args.jar:
                check(args.jar.name == recorded.name and run.digest(args.jar) == run.digest(recorded),
                      "Expected JAR differs from archived candidate " + session)
            if first:
                check(run.digest(recorded) == RELEASE, "First trade was on 0.49")
                check(verify_first(base, recorded)["source"] == FIRST, "Wrong first trade")
            else:
                verify(base, recorded)
            print("REPEAT_ARCHIVE", session, recorded.name, run.digest(recorded))
    elif args.first:
        launch(args, "REOPEN", FIRST)
    elif args.restart or args.upgrade:
        launch(args, "restart", args.restart or args.upgrade)
    else:
        launch(args, "trade", args.trade)


if __name__ == "__main__":
    main()
