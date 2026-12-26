"""Opt-in two-player weapon mastery check using the existing local party runner."""

import argparse
from pathlib import Path
import re
import time

import party
import run


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path)
    parser.add_argument("--separate", action="store_true", help="Use individual FTB teams for the control run")
    parser.add_argument("--compile-only", action="store_true")
    parser.add_argument("--timeout", type=int, default=540)
    args = parser.parse_args()
    args.profile = "mastery"
    args.unbound_sync = "off"
    args.matrix = "beta_assists_alpha,beta,alpha,alpha_assists_beta"
    run.TESTS = run.ROOT / "build/forge18"
    base = run.TESTS / "mastery-party" / str(time.time_ns() // 1_000_000)
    _, classes, resources = run.prepare("masteryparty", base, args.jar)
    if args.compile_only:
        return
    party.setup(base, classes, resources, args)
    party.monitor(base, args)
    for name in party.PLAYERS:
        history = re.findall(rf"PARTY_SYNC player={name} kills=(\d+) points=(\d+)", party.session_log(base / name))
        if history != [("0", "0"), ("1", "1"), ("2", "2")]:
            raise RuntimeError(f"Unexpected client updates for {name}: {history}")
    party.report(base.name, "MASTERY_PARTY_PASS server=1 clients=2 sync=0,1,2")


if __name__ == "__main__":
    main()
