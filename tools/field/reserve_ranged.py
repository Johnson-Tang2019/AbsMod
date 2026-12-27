"""Check both confirmed ranged receipts and reserve triggers on one clean survival profile."""
import argparse
import json
from pathlib import Path
import re
import shutil
import time
from uuid import UUID

from PIL import Image

import run
from ore_mining import java_tools
from field_nbt import read_player
from verify import check, read_table


BASE = run.ROOT / "build/season43/reserveranged"


def prepare(base, jar):
    """Compile only a local copy of the existing workshop driver, click helpers and TaCZ operator."""
    original, tests = run.MOD, run.TESTS
    overlay = base / "qa"
    target = overlay / "src/reserverangedfield/java/test/local/absfield"
    target.mkdir(parents=True)
    for group, name in (("reserve", "ReserveField"), ("reserve", "ReserveChecks"),
                        ("reserve", "ReserveMenus"), ("rolereview", "RoleGun")):
        path = original / f"src/{group}field/java/test/local/absfield/{name}.java"
        text = run.read(path).replace("season40/reserve", "season43/reserveranged")
        text = text.replace("import static test.local.absfield.RoleLedger.check;",
                            "import static test.local.absfield.ReserveField.check;")
        text = text.replace("new ReserveRoute(this)", "new RangedReserveRoute(this)")
        run.write(target / path.name, text)
    route = original / "src/reserverangedfield/java/test/local/absfield/RangedReserveRoute.java"
    shutil.copy2(route, target / route.name)
    shutil.copy2(original / "runtime-mods.json", overlay)
    run.TESTS = BASE
    run.MOD = overlay
    try:
        return run.prepare("reserveranged", base, jar, mods_from=original / "build/trail-chosen/mods")
    finally:
        run.MOD, run.TESTS = original, tests


def verify(base, jar, prior):
    check(base.resolve() == base and re.fullmatch("[0-9]{13}", base.name), "Wrong session")
    profile = read_table(base / "profile.json")
    check(profile.get(jar.name) == run.digest(jar) and profile == {p.name: run.digest(p)
          for p in (base / "mods").glob("*.jar")}, "Wrong release")
    log = run.read(base / "qa.log")
    check("RESERVE_PASS reopen=false" in log and "RESERVE_FAIL" not in log, str(base))
    print("\n".join(k for k in log.splitlines() if k.startswith(("RANGED_", "RESERVE_"))))

    def events(tag):
        return [dict(field.split("=", 1) for field in line.split()[1:])
                for line in log.splitlines() if line.startswith("RANGED_" + tag + " ")]

    start, = events("START")
    player = UUID(start["owner"])
    check(len({UUID(s["projectile"]) for s in events("SHOT")}) == 2 and
          len({UUID(s["id"]) for s in events("TARGET")}) == 2 and start["bow"] != start["gun"], "Duplicate ID")
    check(int(events("DRAW")[0]["ticks"]) >= 22, "Short draw")
    states = events("STATE")
    check(states == [{"done": "0", "arrows": "4", "rounds": "40", "bow": "0:6", "gun": "0:6"},
                     {"done": "1", "arrows": "3", "rounds": "40", "bow": "1:5", "gun": "0:6"},
                     {"done": "2", "arrows": "3", "rounds": "39", "bow": "1:5", "gun": "1:5"}], "Bad costs")
    limit = 0
    for role, target, launch, death, active, cue in zip(("bow", "gun"), events("TARGET"), events("SHOT"),
                                                       events("KILL"), events("ACTIVE"), events("CUE"), strict=True):
        slot = 1 if role == "bow" else 2
        check(launch["type"] == ("Arrow" if role == "bow" else "EntityKineticBullet"), "Unexpected projectile")
        check(all(int(row["slot"]) == slot for row in (target, launch, death, active))
              and death["target"] == target["id"] and death["projectile"] == launch["projectile"]
              and death["weapon"] == start[role] and UUID(death["player"]) == player
              and death["full"] == str(role == "bow").lower() and float(target["hp"]) == 8, "Shot binding")
        check(limit <= int(target["tick"]) <= int(launch["tick"]) <= int(death["tick"]) <= int(active["tick"]),
              "Unexpected order or cooldown")
        limit = int(death["tick"]) + 200
        check(cue == {"role": role.upper(), "art": str(slot+1), "tick": death["tick"], "cooldown": "200"}
              and active["art"] == str(slot+1) and int(active["duration"]) > 25
              and int(active["deadline"]) == int(active["tick"]) + int(active["left"]) == limit, "Wrong reserve")
    world = base / "saves" / ("absmod-reserve-" + base.name)
    data_path = world / "playerdata" / f"{player}.dat"
    level_path = world / "level.dat"
    progress_path = world / "advancements" / f"{player}.json"
    team_path = world / "ftbquests" / f"{player}.snbt"
    data = read_player(data_path)
    level = read_player(level_path, limit=64 << 20)["Data"]
    check(level["Player"]["Inventory"] == data["Inventory"], "Saved inventories diverged")
    for record in (data, level["Player"]):
        check(record["NeoForgeData"]["PlayerPersisted"]["absmod:mastery_ready"] == limit,
              "Saved cooldown deadline changed")
    inventory = {entry["Slot"]: entry for entry in data["Inventory"]}
    for index, key in enumerate(("bow", "gun"), 1):
        piece = inventory[index]
        uid = UUID(start[key]).bytes
        check(piece["count"] == 1 and piece["components"]["absmod:weapon_mastery"]
              == {"id": uid, "art": 1, "rank": 2, "kills": 1, "points": 1}, "Lost mastery " + key)
        custom = piece["components"]["minecraft:custom_data"]
        check(custom["absmod:reserve_art"] == {"id": uid, "v": 1, "art": index+1, "uses": 5}, "Bad reserve")
        if index == 1:
            check(piece["id"] == "absmod:blossom_bow_stage_9" and piece["components"]["minecraft:damage"] == 1,
                  "Wrong bow or wear")
        else:
            check(piece["id"] == "tacz:modern_kinetic_gun" and custom["GunId"] == "absmod:blossom_gun_stage_9"
                  and custom["GunCurrentAmmoCount"] == 39, "Wrong gun or ammunition")
    check(inventory[9]["id"] == "minecraft:arrow" and inventory[9]["count"] == 3
          and all(i["id"] not in ("absmod:star_tide_crystal", "absmod:ember_silver_ingot")
                  for i in data["Inventory"]), "Wrong arrows or minerals")
    marks, ftb = read_table(progress_path), read_table(team_path)
    for suffix, goal in enumerate(("fit", "trigger", "refill", "dawn", "ember", "tide"), 0xBD):
        expected = goal not in ("refill", "dawn")
        task, quest = f"56D0715C220000{suffix:02X}", f"56D0715C110000{suffix:02X}"
        check(marks.get("absmod:progression/reserve/" + goal, {}).get("done", False) == expected
              and ftb["task_progress"].get(task, 0) == int(expected)
              and all((ftb["completed"].get(t, 0) > 0) == expected for t in (task, quest)), "Wrong progress " + goal)
    paths = [data_path, level_path, progress_path, team_path, base / "qa.log", base / "profile.json"]
    for role in ("bow", "gun"):
        for phase in ("offer", "paid", "ready", "active"):
            frame = base / "screenshots" / (role + "-" + phase + ".png")
            with Image.open(frame) as image:
                check(image.size == (960, 720), "Unexpected resolution")
                image.verify()
            paths.append(frame)
    report = {"jar": profile[jar.name], "deadline": limit, "time": level["Time"],
              "sha256": {p.relative_to(base).as_posix(): run.digest(p) for p in paths}}
    target = base / "ranged-result.json"
    if prior:
        check(read_table(target) == report, "Evidence changed")
    else:
        check(not target.exists(), "Existing evidence")
        run.write(target, json.dumps(report, indent=2) + "\n")
    print("RANGED_VERIFIED", base.name, "bow=1:5 gun=1:5 saved=2 progress=BD,BE,C1,C2 frames=8", flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", required=True, type=Path)
    action = parser.add_mutually_exclusive_group()
    action.add_argument("--verify")
    action.add_argument("--compile-only", action="store_true")
    args = parser.parse_args()
    if args.verify:
        check(re.fullmatch("[0-9]{13}", args.verify), "Invalid session")
        base = BASE / args.verify
    else:
        java_tools()
        base = BASE / str(time.time_ns() // 1_000_000)
        check(base.resolve() == base and not base.exists(), "Existing profile")
        libs, classes, cfg = prepare(base, args.jar)
        if args.compile_only:
            return
        run.write(base / "options.txt", run.read(base / "options.txt") + "guiScale:3\n")
        props = ["-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8", "-Dabsmod.reserveLanguage=zh_cn",
                 "-Dabsmod.reserveField=absmod-reserve-" + base.name]
        code, log = run.launch_client(base, libs, classes, cfg, props, 200)
        if code or "RESERVE_FAIL" in log or "RESERVE_PASS" not in log:
            print("\n".join(k for k in log.splitlines() if k.startswith(("RANGED_", "RESERVE_"))))
            raise RuntimeError(str(base / "qa.log"))
    verify(base, args.jar, bool(args.verify))


if __name__ == "__main__":
    main()
