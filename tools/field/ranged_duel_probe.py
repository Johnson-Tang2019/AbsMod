"""Reject tampered bow and staff evidence from a passing 'first' or 'paired' run, entirely in memory."""
import argparse
from pathlib import Path
import re

from PIL import Image

import run
from ranged_duel import BASE
from ranged_duel_check import parse, verify
from verify import check


def check_hud(base, cases):
    # Observe only the outer, solid-color borders. Localized text is checked visually in the original files.
    pink, jade, lilac = (255, 178, 200), (153, 233, 216), (228, 195, 249)
    practice = {(250, 210, 231), (159, 243, 228)}
    phases = {
        "HARE_FAST": (("start", pink), ("land", jade), ("arrow", jade), ("review", None)),
        "CRANE_FAST": (("start", pink), ("stripe", jade), ("spell", lilac), ("land", jade), ("review", None)),
    }
    for case, stages in phases.items():
        index = cases.index(case) + 1
        for suffix, color in stages:
            file = base / "screenshots" / f"ranged-{index}-{suffix}.png"
            with Image.open(file) as image:
                check(image.size == (960, 720), "Expected a 480 by 360 GUI at scale two")
                center = [image.getpixel((x, 392))[:3] for x in range(230, 730)]
                edge = [image.getpixel((x, 594))[:3] for x in range(754, 950)]
            if color:
                check(center.count(color) >= 150, f"Missing technique frame {file.name}")
                check(sum(rgb in practice for rgb in edge) < 100, f"Simultaneous practice tip {file.name}")
            else:
                check(sum(rgb in {pink, jade, lilac} for rgb in center) < 100, f"Stale technique frame {file.name}")
                check(sum(rgb in practice for rgb in edge) >= 190, f"Practice tip did not resume {file.name}")
    print("RANGED_DUEL_HUD", base.name, "frames=9")


def probe(base, jar, hud=False):
    evidence = verify(base, jar)
    cases = [r["case"] for r in evidence["results"]]
    if hud:
        check_hud(base, cases)
    lines = run.read(base / "qa.log").splitlines()
    altered = []

    def change(case, tag, key, value, reason, containing=""):
        prefix = f"DUEL_{tag} round={cases.index(case)+1} "
        i = next(i for i, row in enumerate(lines) if row.startswith(prefix) and containing in row)
        updated = lines.copy()
        updated[i], n = re.subn(rf"\b{key}=\S+", f"{key}={value}", updated[i])
        check(n == 1 and updated[i] != lines[i], "Did not alter " + key)
        try:
            parse(updated, cases, evidence["baseline"])
        except ValueError as error:
            check(str(error).startswith(reason), f"Unexpected rejection {error}")
            altered.append(f"{case}:{tag}.{key}")
            return
        raise AssertionError("Accepted " + key)

    missing = "Expected 1 successful movements"
    change("HARE_FAST", "FRAME", "slot", "2", "Unexpected hotbar change", "stance=REAR")
    change("HARE_FAST", "FRAME", "tick", "0", "Missing server tick", "stance=REST")
    change("HARE_FAST", "REVIEW", "started", "0", "Changed encounter start")
    change("HARE_FAST", "FRAME", "round", "0", "Unknown encounter")
    change("HARE_FAST", "FRAME", "original", "false", missing, "stance=REAR")
    change("HARE_FAST", "SHOT", "full", "false", missing)
    change("HARE_FAST", "SHOT", "tick", "0", missing)
    change("HARE_FAST", "HIT", "id", "unfired", "Unknown arrow")
    change("HARE_FAST", "HIT", "before", "999", "Interrupted HP history")
    change("HARE_FAST", "REVIEW", "wins", "999", "Wrong record")
    change("CRANE_FAST", "OPEN", "move", "WHEEL", missing)
    change("CRANE_FAST", "HIT", "x", "99", missing)
    change("CRANE_FAST", "LAND", "z", "-90", missing)
    change("CRANE_FAST", "HIT", "id", "not-owner", "Not a direct player spell")
    change("CRANE_FAST", "FRAME", "original", "false", missing, "stance=REAR")
    change("CRANE_FAST", "FRAME", "tick", "0", "Missing server tick", "stance=REAR")
    change("CRANE_FAST", "REVIEW", "last", "999", "Wrong record")
    change("CRANE_FAST", "REVIEW", "ftb", str(evidence["baseline"]).lower(), "Personal or FTB result")
    print("RANGED_DUEL_REJECTED", base.name, len(altered), ",".join(altered))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path, required=True)
    parser.add_argument("--hud", action="store_true", help="Inspect nine raw frames at GUI scale two")
    parser.add_argument("session")
    args = parser.parse_args()
    check(re.fullmatch(r"\d{13}", args.session), "Invalid session")
    folder = BASE / args.session
    check(folder.resolve() == folder and (folder / "ranged-results.json").is_file(), "Unverified run")
    probe(folder, args.jar, args.hud)
