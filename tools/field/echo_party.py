"""Exercise private Nether seals or held crystal-tray harvests with two loopback survival clients."""
import argparse
import json
from pathlib import Path
import re
import subprocess
import time

from ore_mining import java_tools
import party
import run
from verify import check

SIDES = ("server", *party.PLAYERS)
BASE = Path(__file__).resolve().parents[2] / "build/season50/echoparty"


def folder(session):
    check(re.fullmatch(r"[0-9]{13}", session), "Use a numeric session")
    path = BASE / session
    check(path.resolve() == path, "Linked session")
    return path


def archive(session):
    """Read a unique sealed field profile from either the normal build or a staged candidate."""
    primary = folder(session)
    build = run.ROOT / "build/season50"
    possible = {primary, build / "echoparty" / session, build / "party-qa/build/season50/echoparty" / session}
    found = [p for p in possible if (p / "pair-result.json").is_file()]
    check(len(found) == 1 and found[0] == found[0].resolve(), "Expected a unique unlinked test archive")
    return found[0]


def monitor(base, timeout):
    """Stop only the processes started in this isolated test if a side fails."""
    processes, handles = {}, []
    positions = {side: 0 for side in SIDES}
    deadline = time.monotonic() + timeout
    beta_at = None
    passed = False

    def start(side):
        print("PAIR_LAUNCH", side, flush=True)
        processes[side] = party.launch(base, side, handles)

    try:
        start("server")
        while not passed:
            if time.monotonic() >= deadline:
                raise TimeoutError(f"Test timed out in {base}")
            if beta_at is not None and time.monotonic() >= beta_at:
                start(party.PLAYERS[1])
                beta_at = None
            for side, proc in list(processes.items()):
                log = party.session_log(base / side)
                limit = log.rfind("\n") + 1
                for line in log[positions[side]:limit].splitlines():
                    if side == "server" and "Done (" in line and len(processes) == 1:
                        start(party.PLAYERS[0])
                        beta_at = time.monotonic() + 6
                    if line.startswith("PAIR_") and not line.startswith(("PAIR_USE ", "PAIR_HIT ", "PAIR_CLIENT ")):
                        print(side, line, flush=True)
                    if line.startswith("PAIR_FAIL "):
                        raise RuntimeError(f"{side} {line}")
                    if side == "server" and line.startswith("PAIR_PASS "):
                        passed = True
                positions[side] = limit
                if proc.poll() is not None and not passed:
                    raise RuntimeError(f"{side} exited early, inspect {base}")
            if not passed:
                time.sleep(.35)
    finally:
        server = processes.get("server")
        if server is not None and server.poll() is None and not passed:
            try:
                server.stdin.write(b"stop\n")
                server.stdin.flush()
            except OSError:
                pass
        for proc in processes.values():
            try:
                proc.wait(timeout=30)
            except subprocess.TimeoutExpired:
                proc.terminate()
                proc.wait(timeout=30)
        for handle in handles:
            handle.close()
        exits = {side: proc.returncode for side, proc in processes.items()}
        run.write(base / "exits.json", json.dumps(exits, indent=2) + "\n")
    check(exits == {name: 0 for name in SIDES}, f"Abnormal shutdown {exits}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path)
    parser.add_argument("--quests", type=Path)
    parser.add_argument("--mode", choices=("echo", "tray", "relay"))
    parser.add_argument("--compile-only", action="store_true")
    parser.add_argument("--verify", nargs="+", metavar="SESSION")
    parser.add_argument("--timeout", type=int, default=630)
    args = parser.parse_args()
    if args.verify:
        if args.jar or args.quests or args.mode or args.compile_only:
            parser.error("Only specify --verify and session numbers")
        from echo_party_check import verify
        for session in args.verify:
            verify(archive(session))
        return
    if not args.jar or not args.mode:
        parser.error("Supply --jar and --mode")
    java_tools()
    base = folder(str(time.time_ns() // 1_000_000))
    check(not base.exists(), "Fresh directory required")
    previous = run.TESTS
    run.TESTS = BASE
    try:
        _, classes, resources = run.prepare("echoparty", base, args.jar, private_window=True, quests_from=args.quests)
    finally:
        run.TESTS = previous
    if args.compile_only:
        print("PAIR_COMPILED", args.mode, base.name)
        return
    args.matrix, args.profile, args.separate, args.unbound_sync = "pair", args.mode, False, "off"
    party.setup(base, classes, resources, args)
    for side in SIDES:
        path = base / side / "launch.args"
        run.write(path, "-Dstdout.encoding=UTF-8\n-Dstderr.encoding=UTF-8\n" + run.read(path))
    monitor(base, args.timeout)
    from echo_party_check import verify
    verify(base, archive=True)


if __name__ == "__main__":
    main()
