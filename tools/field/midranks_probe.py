"""Challenge the combat verifier with in-memory copies of a completed session."""
import argparse
from pathlib import Path
import re
from uuid import UUID

from field_nbt import read_player
from midranks import BASE
from midranks_check import ROLES, parse, saved, verify
import run
from verify import check, records


def reject(label, expected, test, *args):
    try:
        test(*args)
    except ValueError as error:
        if not str(error).startswith(expected):
            raise
        print("MIDRANKS_REJECT", label, error)
        return
    raise AssertionError("Accepted altered evidence: " + label)


def probe(base, jar):
    report = verify(base, jar)
    lines = run.read(base / "qa.log").splitlines()
    results = report["results"]
    fox_reload = "plan" in results[0]
    offset = 0 if fox_reload else ROLES.index(results[0]["role"])
    reject("order", "Wrong reload order" if fox_reload else "Wrong role order",
           parse, lines, (offset + 1) % len(ROLES), fox_reload)
    index = {trial["role"]: i for i, trial in enumerate(results[:4], 1)}

    def change(label, role, tag, field, value, expected, occurrence=0):
        prefix = f"MID_{tag} round={index.get(role, role)} "
        position = [i for i, line in enumerate(lines) if line.startswith(prefix)][occurrence]
        sample = lines.copy()
        sample[position], count = re.subn(rf"\b{field}=\S+", f"{field}={value}", sample[position])
        check(count == 1 and sample[position] != lines[position], "No mutation " + label)
        reject(label, expected, parse, sample, offset, fox_reload)

    if fox_reload:
        change("window", 1, "WINDOW", "magazine", "0", "Invalid awakening window")
        change("window_stock", 2, "WINDOW", "stock", "0", "Invalid awakening window")
        change("request", 2, "REQUEST", "stance", "REST", "Wrong tactical request context")
        change("request_count", 1, "PREPARE", "plan", "awaken", "Wrong tactical request count")
        if results[1]["tactical_completed"]:
            pos = next(i for i, cycle in enumerate(results[1]["cycles"]) if cycle["loaded"] > 0)
            change("timing", 2, "RELOAD", "stance", "IDLE", "Unexpected partial reload", 2 * pos)
    else:
        change("owner", "STAFF", "HIT", "direct", results[0]["target"], "Not a direct player attack")
        change("arrows", "BOW", "WIN", "wear", "100", "Arrow balance")
    change("weapon", 1, "PREPARE", "key", "blossom_staff_stage_4", "Wrong target")
    change("movement", 2, "WIN", "step", "3.5", "Invalid player movement")
    change("duration", "GUN", "WIN", "ticks", "1", "Clock or awakening mismatch")
    change("continuity", 3, "HIT", "before", "225", "Invalid health trajectory")
    change("finisher", "GUN", "KILL", "direct", report["owner"], "Wrong finisher")
    change("unfired", "GUN", "HIT", "direct", report["owner"], "No matching shot")
    first_bullet = next(r["direct"] for r in records(lines, "MID_SHOT") if int(r["round"]) == index["GUN"])
    change("duplicate", "GUN", "SHOT", "direct", first_bullet, "Projectile count", 1)
    change("stock", "GUN", "WIN", "stock", "512", "Ammo mismatch")
    change("reload", "GUN", "RELOAD", "magazine", "1", "Invalid reload")
    change("received", 4, "WIN", "received", "nan", "Retaliation or survival")
    owner = UUID(report["owner"])
    path = base / "saves" / ("absmod-midranks-" + base.name) / "playerdata" / f"{owner}.dat"
    player = read_player(path)
    saved(player, owner, results)
    rows = player["NeoForgeData"]["PlayerPersisted"]["absmod:guardian_roles"]
    rows["spring_fox"]["other"] = b"\xff" * 8
    reject("persisted_role", "Wrong last role", saved, player, owner, results)
    print("MIDRANKS_PROBE_PASS", base.name)


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--jar", type=Path, required=True)
    cli.add_argument("sessions", nargs="+")
    args = cli.parse_args()
    for stamp in args.sessions:
        check(re.fullmatch(r"[0-9]{13}", stamp), "Invalid session")
        folder = BASE / stamp
        check(folder.resolve() == folder and (folder / "midranks-result.json").is_file(), "Unverified session")
        probe(folder, args.jar)
