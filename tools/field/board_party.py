"""Exercise private commission accounts in one FTB party on a loopback server, then restart all three processes."""

import argparse
from pathlib import Path
import re
import subprocess
import time

import party
import run


SIDES = ("server", *party.PLAYERS)


def trial(base, phase, timeout):
    handles = []
    processes = {}
    passed = False
    for side in SIDES:
        launch = base / side / "launch.args"
        if phase == "reopen":
            args = run.read(launch)
            if "-Dabsfield.profile=initial" not in args:
                raise RuntimeError(f"Missing initial profile in {launch}")
            run.write(launch, args.replace("-Dabsfield.profile=initial", "-Dabsfield.profile=reopen"))
        run.write(base / side / (phase + ".args"), run.read(launch))

    def start(side):
        processes[side] = party.launch(base, side, handles)
        party.report(phase, f"launch {side}")

    deadline = time.monotonic() + timeout
    seen = {side: 0 for side in SIDES}
    second_at = None
    try:
        start("server")
        while not passed:
            if time.monotonic() > deadline:
                raise TimeoutError(f"{phase} timed out, inspect {base}")
            if second_at is not None and time.monotonic() > second_at:
                start(party.PLAYERS[1])
                second_at = None
            for side, proc in list(processes.items()):
                log = party.session_log(base / side)
                complete = log.rfind("\n") + 1
                fresh = log[seen[side]:complete]
                seen[side] = complete
                for line in fresh.splitlines():
                    if side == "server" and "Done (" in line and len(processes) == 1:
                        start(party.PLAYERS[0])
                        second_at = time.monotonic() + 3
                    if line.startswith("BOARD_") and not line.startswith(("BOARD_CLIENT ", "BOARD_TASKS ", "BOARD_CLOCK ")):
                        party.report(side, line[:460])
                    if line.startswith("BOARD_FAIL"):
                        raise RuntimeError(f"{phase} {side} {line}")
                    if side == "server" and line.startswith("BOARD_PASS " + phase + " "):
                        passed = True
                if proc.poll() is not None and not passed:
                    raise RuntimeError(f"{phase} {side} exited early, inspect {base}")
            if not passed:
                time.sleep(.4)
    finally:
        server = processes.get("server")
        if server and server.poll() is None and not passed:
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
                proc.wait(timeout=20)
        for handle in handles:
            handle.close()
        for side in processes:
            (base / side / "session.log").rename(base / side / (phase + ".log"))
    if len(processes) != 3 or any(p.returncode != 0 for p in processes.values()):
        raise RuntimeError(f"Abnormal shutdown {phase}, inspect {base}")
    verify(base, phase)
    party.report(phase, "verified three normal exits")


def verify(base, phase):
    def log(side):
        text = (base / side / (phase + ".log")).read_text(encoding="utf-8", errors="replace")
        if "BOARD_FAIL" in text:
            raise RuntimeError(f"{side} failed during {phase}")
        return text

    server = log("server")
    for name, mask, hunt, paper in zip(party.PLAYERS, [31, 3], [0, 1], [2, 7]):
        client = log(name)
        summary = f"BOARD_STAMPS {phase} {name} mask={mask} points={hunt} paper={paper} "
        if (summary not in client or f"BOARD_EXIT {phase} {name}" not in client
                or f"BOARD_TASKS {name} personal={mask} ftb=31" not in server):
            raise RuntimeError(f"Missing client or server proof for {name} {phase}")
        photos = sorted((base / name / "screenshots").glob(phase + "-*.png"))
        if len(photos) != (7 if phase == "initial" else 3) or any(not p.stat().st_size for p in photos):
            raise RuntimeError(f"Missing photos, got {len(photos)} for {name} {phase}")
    if phase == "initial":
        events = re.findall(r"(?m)^BOARD_HIT step=(\w+) alpha=(\d+) beta=(\d+)", server)
        if events != [(f"A{i}", str(i), "0") for i in range(1, 5)] + [("B1", "4", "1")]:
            raise RuntimeError(f"Wrong defeat attribution {events}")
        if not all(line in server for line in ("choices=left/right paid=1/1", "BOARD_TEA visitor=1 owner=0 visitorNotes=0",
                                                "BOARD_TEA visitor=1 owner=1 visitorNotes=0")):
            raise RuntimeError("Missing concurrent orders or real visitor tea race")
    else:
        clocks = re.findall(r"(?m)^BOARD_CLOCK (\w+) (\w+) due=(\d+) previous=(\d+) current=(\d+)", server)
        observed = {(name, route) for name, route, *_ in clocks}
        if (observed != {(party.PLAYERS[0], route) for route in ("KITCHEN", "WORKSHOP", "HUNT")}
                | {(party.PLAYERS[1], "KITCHEN")} or any(not 0 < int(now) < int(then) <= 12000
                                                       for _, _, _, then, now in clocks)
                or "BOARD_REPLAY stale=false early=false inventory=exact" not in server):
            raise RuntimeError("Missing cooldown, inventory or replay checks")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path)
    parser.add_argument("--timeout", type=int, default=660, help="Seconds per three-process run")
    parser.add_argument("--compile-only", action="store_true")
    args = parser.parse_args()
    run.TESTS = run.ROOT / "build/season19"
    base = run.TESTS / "boardparty" / str(time.time_ns() // 1_000_000)
    _, classes, resources = run.prepare("boardparty", base, args.jar)
    if args.compile_only:
        return
    args.profile, args.matrix, args.separate, args.unbound_sync = "initial", "board", False, "off"
    party.setup(base, classes, resources, args)
    for phase in ("initial", "reopen"):
        trial(base, phase, args.timeout)
    print("BOARD_PARTY_PASS players=2 launches=6 photos=20 ftb=31/31 personal=31/3", flush=True)


if __name__ == "__main__":
    main()
