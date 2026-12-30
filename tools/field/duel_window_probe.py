"""Recheck sealed duel evidence, exercise negative controls in memory and inspect raw HUD borders."""
import argparse
from pathlib import Path
import re
from uuid import UUID

from PIL import Image

from field_nbt import read_player
import fox_reload_check
import hart_counter_check
import run
from verify import check, read_table


def hud(base, kind, cases):
    # The localized instructions themselves are reviewed in the original captures.
    pink, jade, lilac = (255, 178, 200), (153, 233, 216), (228, 195, 249)
    practice = {(250, 210, 231), (159, 243, 228)}
    if kind == "hart":
        stages = {"HEALTH": None, "ABSORPTION": None, "DELAYED": pink, "strike": jade, "secured": jade}
    else:
        stages = {"LATE_FINISH": pink, "DELAYED": lilac, "wait": lilac, "fire": jade, "secured": jade}
    for stage, expected in stages.items():
        suffix = cases.index(stage) + 1 if stage in cases else stage
        path = base / "screenshots" / f"{kind}-{suffix}.png"
        with Image.open(path) as image:
            check(image.size == (960, 720), "Expected 480 by 360 at GUI scale two")
            center = [image.getpixel((x, 392))[:3] for x in range(230, 730)]
            corner = [image.getpixel((x, 594))[:3] for x in range(754, 950)]
        if expected is None:
            check(sum(c in {pink, jade, lilac} for c in center) < 100, "Stale hint after injury " + stage)
        else:
            check(center.count(expected) >= 150, "Missing duel hint " + stage)
            check(sum(c in practice for c in corner) < 100, "Concurrent practice hint " + stage)
    return len(stages)


def probe(kind, stamp, jar):
    hart = kind == "hart"
    verifier = hart_counter_check if hart else fox_reload_check
    group = "hart-counter" if hart else "fox-reload"
    base = run.ROOT / "build/season47" / group / stamp
    check(base.resolve() == base and (base / (group + "-result.json")).is_file(), "Unsealed evidence")
    report = verifier.verify(base, jar)
    results = report["results"]
    cases = [row["case"] for row in results]
    owner = UUID(report["owner"])
    lines = run.read(base / "qa.log").splitlines()
    mode = () if hart else (tuple(cases) == fox_reload_check.BOUNDARIES,)
    rejections = []

    def reject(label, reason, test, *args):
        try:
            test(*args)
        except ValueError as error:
            check(str(error).startswith(reason), f"Wrong rejection of {label}: {error}")
            rejections.append(label)
            return
        raise AssertionError("Accepted altered evidence " + label)

    def position(case, tag, contains=""):
        prefix = f"{kind.upper()}_{tag} round={cases.index(case)+1} "
        return next(i for i, row in enumerate(lines) if row.startswith(prefix) and contains in row)

    def change(case, tag, field, value, reason, contains=""):
        i = position(case, tag, contains)
        updated = lines.copy()
        updated[i], count = re.subn(rf"\b{field}=\S+", f"{field}={value}", updated[i])
        check(count == 1 and lines[i] != updated[i], "No change to " + field)
        reject(f"{case}/{tag}/{field}", reason, verifier.parse, updated, *mode)

    for key in ("accepted", "grants", "best", "last"):
        change("DELAYED", "REVIEW", key, "999", "Wrong live results")
    change("DELAYED", "GRANT", "tick", 0, "Premature grant")
    change("DELAYED", "HIT", "before", 999, "Invalid authorized hit" if hart else "Invalid damage path")
    if hart:
        change("HEALTH", "HEAT", "health", 0, "Heat did not isolate")
        change("ABSORPTION", "HEAT", "shield", 0, "Heat did not isolate")
        changed = lines.copy()
        changed.insert(position("HEALTH", "OPEN"), changed.pop(position("HEALTH", "HEAT")))
        reject("heat-before-warning", "Heat did not isolate", verifier.parse, changed)
        change("DELAYED", "SAMPLE", "blade", owner, "Wrong sword")
        change("DELAYED", "LAND", "x", "nan", "Invalid warning geometry")
        change("DELAYED", "OPEN", "duration", 1, "Invalid starfall interval")
        change("DELAYED", "RETURN", "delay", 99, "Wrong return timing")
        change("DELAYED", "LAND", "injured", "true", "Missed player loss")
        change("SWAP_REST", "RETURN", "valid", "true", "Wrong return timing")
        change("SWAP_WARNING", "SAMPLE", "slot", 1, "Wrong sword", "slot=2")
        change("TWICE", "REVIEW", "last", results[-1]["windows"][1]["delay"], "Wrong live results")
    else:
        change("DELAYED", "SHOT", "gun", owner, "Wrong launch identity")
        change("DELAYED", "SHOT", "vulnerable", "true", "Wrong launch identity")
        change("DELAYED", "SAMPLE", "stock", 999, "Unbalanced sampled ammo")
        change("DELAYED", "BEGIN", "phase", "REST", "Wrong reload phase", "phase=ASCEND")
        for key, reason in (("eligible", "Wrong completion decision"), ("tactical", "No tactical state")):
            change("DELAYED", "FINISH", key, "false", reason, "phase=ASCEND")
        change("DELAYED", "REQUEST", "stance", "REST", "Wrong reload request")
        change("DELAYED", "FOLLOW", "bullet", owner, "Not the first effective new round")
        change("DELAYED", "FOLLOW", "delay", 41, "Not the first effective new round")
        change("LATE_FINISH", "RESUME", "phase", "ASCEND", "Wrong phase or duration")
        if "EMPTY" in cases:
            change("EMPTY", "HALF", "magazine", 1, "Wrong half-health round")
            change("INTERRUPT", "SAMPLE", "slot", 3, "Missing tactical observation", "slot=2")

    world = base / "saves" / ("absmod-" + group.replace("-", "") + "-" + stamp)
    player = world / "playerdata" / f"{owner}.dat"
    for key in ("best", "last", "wins"):
        altered = read_player(player)
        data = altered["NeoForgeData"]["PlayerPersisted"]["absmod:duel_techniques"]
        data["hart_return" if hart else "fox_reload"][key] = 999
        reject("persisted-" + key, "Persisted challenge score", verifier.saved, altered, owner, results)
    altered = read_player(player)
    item = next(s for s in altered["Inventory"] if "absmod:weapon_mastery" in s.get("components", {}))
    item["components"]["absmod:weapon_mastery"]["points"] = 999
    reject("mastery", "Wrong wear" if hart else "Wrong gun", verifier.saved, altered, owner, results)
    # New solo profiles must not grant any of the other three branches.
    personal = read_table(world / "advancements" / f"{owner}.json")
    team = read_table(world / "ftbquests" / f"{owner}.snbt")
    expected = "hart_return" if hart else "fox_reload"
    for key, tail in (("hart_return", "CF"), ("fox_reload", "D0"), ("hare_draw", "D1"), ("wing_cast", "D2")):
        goal = "absmod:progression/duel/" + key
        check(bool(personal.get(goal, {}).get("done")) == (key == expected), "Unexpected advancement " + key)
        check(all((team["completed"].get("56D0715C" + group_id + "0000" + tail, 0) > 0) == (key == expected)
                  for group_id in ("11", "22")), "Unexpected FTB completion " + key)
    frames = hud(base, kind, cases)
    print("DUEL_WINDOW_PROBE_PASS", stamp, "rejected", len(rejections), "hud", frames, "branches", 4)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path, required=True)
    parser.add_argument("kind", choices=["fox", "hart"])
    parser.add_argument("session")
    args = parser.parse_args()
    check(re.fullmatch(r"[0-9]{13}", args.session), "Invalid session")
    probe(args.kind, args.session, args.jar)
