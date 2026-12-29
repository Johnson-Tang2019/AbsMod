"""Run three ranged Homecoming trips against the packaged mod in one disposable 1.21.1 world."""
import argparse
import json
import os
from pathlib import Path
import re
import shutil
import struct
import time
from uuid import UUID

from PIL import Image

import run
from field_nbt import read_player
from ore_mining import java_tools
from verify import check, read_table


BASE = run.ROOT / "build/season45/ranged"
ROLES = ("BOW", "STAFF", "GUN")
GOALS = ("sample", "victory", "picnic", "deep", "wish", "encore")
DUSK = (("moonveil_hart", 320, "moonveil_heart"), ("spring_fox", 228, "spring_fox_crest"),
        ("dew_crane", 156, "dew_crane_crest"))
DUSK_GOALS = {0x1A: "moonveil_call", 0x1B: "moonveil_phase", 0x1C: "moonveil_victory",
              0x1F: "dew_crane_victory", 0x20: "spring_fox_victory"}


def quest_files(folder):
    return {f.relative_to(folder).as_posix(): run.digest(f) for f in sorted(folder.rglob("*")) if f.is_file()}


def prepare(base, jar, dark=False):
    """Reuse the picnic event loop, table, natural ore scan and TaCZ operator only in the isolated test mod."""
    original, tests = run.MOD, run.TESTS
    overlay = base / "qa"
    folder = Path("java/test/local/absfield")
    target = overlay / "src/homecomingrangedfield" / folder
    target.mkdir(parents=True)
    for group, name in (("picnic", "PicnicField"), ("picnic", "PicnicTable"),
                        ("homecomingrecovery", "RecoveryOre"), ("rolereview", "RoleGun")):
        source = original / f"src/{group}field" / folder / (name + ".java")
        text = run.read(source)
        if name == "PicnicField":
            dispatch = ("if (homecoming) new HomecomingRoute(this).schedule(reopen);\n"
                        "        else new PicnicRoute(this).schedule(reopen);")
            check(text.count(dispatch) == 1 and text.count("season45/homecoming") == 1, "Unexpected field driver")
            text = text.replace("season45/homecoming", "season45/ranged").replace(dispatch,
                    'check(homecoming && !reopen, "Unexpected ranged profile");\n        new RangedHomecoming(this).schedule();')
        if name == "RoleGun":
            text = text.replace("import static test.local.absfield.RoleLedger.check;",
                                "import static test.local.absfield.PicnicField.check;")
            if dark:
                # Change only the private overlay's starting kit, not the TaCZ firing path.
                for original_value, replacement in (("CAPACITY = 40", "CAPACITY = 38"),
                                                    ('"blossom_gun_stage_9"', '"dark_blossom_gun_stage_8"')):
                    check(text.count(original_value) == 1, "Unexpected rifle fixture")
                    text = text.replace(original_value, replacement)
        run.write(target / source.name, text)
    for source in (original / "src/homecomingrangedfield" / folder).glob("*.java"):
        shutil.copy2(source, target / source.name)
    shutil.copy2(original / "runtime-mods.json", overlay)
    run.TESTS, run.MOD = BASE, overlay
    try:
        mods = Path(os.getenv("FIELD_MODS", original / "build/trail-chosen/mods"))
        profile = run.prepare("homecomingranged", base, jar, mods_from=mods)
        if dark:
            # FTB can normalize its own config at runtime. Keep the actual pre-launch input with the evidence.
            path = Path("config/ftbquests/quests")
            source = run.ROOT / "quest-packs/ftb-1.21.1" / path
            original_quests = overlay / "quest-inputs"
            shutil.copytree(base / path, original_quests)
            before = quest_files(original_quests)
            check(before == quest_files(source), "Working-tree quests changed while preparing the client")
            print("TRANGE_FTB", len(before), before["chapters/absmod_progression.snbt"],
                  before["lang/zh_cn.snbt"], before["lang/en_us.snbt"], flush=True)
        return profile
    finally:
        run.MOD, run.TESTS = original, tests


def verify(base, jar, prior, dark=False):
    check(base.resolve() == base and re.fullmatch(r"[0-9]{13}", base.name), "Invalid session")
    profile = read_table(base / "profile.json")
    check(profile.get(jar.name) == run.digest(jar) and profile == {p.name: run.digest(p)
            for p in (base / "mods").glob("*.jar")}, "Candidate or dependencies changed")
    log = run.read(base / "qa.log")
    check(log.count("PICNIC_PASS reopen=false") == 1 and "PICNIC_FAIL" not in log
          and log.count("PICNIC_RECALL original=true affection=1 copies=1") == 3, "Incomplete world or recall")

    def events(tag, role=None):
        rows = [dict(field.split("=", 1) for field in line.split()[1:])
                for line in log.splitlines() if line.startswith("TRANGE_" + tag + " ")]
        return rows if role is None else [row for row in rows if row["role"] == role]

    kit, = events("KIT")
    owner = UUID(kit["owner"])
    check(kit.get("dark", "false") == str(dark).lower(), "Wrong weapon route. Use --dark for dark trips.")
    matches = DUSK if dark else (("bell_hare", 96, "bell_hare_crest"),) * len(ROLES)
    if dark:
        rejected, = events("REJECT")
        check(rejected["kind"] == "moonveil_hart" and int(rejected["time"]) < 13000
              and rejected["crystals"] == "3" and rejected["offerings"] == "1" and rejected["weapon"] == kit["bow"]
              and int(events("STATE", "BOW")[0]["tick"]) < int(rejected["tick"]) < int(events("SUMMON")[0]["tick"]),
              "Wrong daytime rejection")
        check([row["role"] for row in events("PHASE")] == list(ROLES), "Missing or repeated awakening")
    check(len({owner, *(UUID(kit[role.lower()]) for role in ROLES)}) == 4, "Duplicate identity")
    for tag in ("MINE", "SUMMON", "KILL", "WIN"):
        check([row["role"] for row in events(tag)] == list(ROLES), "Missing or repeated " + tag)
    check(len(events("STATE")) == 9 and len({row["target"] for row in events("SUMMON")}) == 3
          and len({row["pos"] for row in events("MINE")}) == 3, "Expected three independent trips")
    check(len({row["projectile"] for row in events("SHOT")}) == len(events("SHOT")), "Repeated launch")
    results = []
    last = best = limit = 0
    for index, role in enumerate(ROLES):
        kind, full, _ = matches[index]
        original = kit[role.lower()]
        mine, = events("MINE", role)
        start, victory, meal = events("STATE", role)
        summon, = events("SUMMON", role)
        death, = events("KILL", role)
        win, = events("WIN", role)
        check(summon.get("kind", "bell_hare") == kind, "Unexpected encounter")
        if dark:
            phase, = events("PHASE", role)
            check(phase["kind"] == kind and phase["target"] == summon["target"] and float(phase["hp"]) == full / 2
                  and int(summon["tick"]) < int(phase["tick"]) < int(death["tick"])
                  and (index != 0 or 13000 <= int(summon["time"]) < 23000), "Invalid night or phase")
        check(mine["deep"] == str(index > 0).lower() and re.fullmatch(r"-?\d+,-?\d+,-?\d+", mine["pos"]),
              "Wrong ore type")
        check([int(row["step"]) for row in (start, victory, meal)] == [1, 2, 0]
              and [int(row["slot"]) for row in (start, victory, meal)] == [40, 3 + index, -1]
              and start["weapon"] == victory["weapon"] == death["weapon"] == original
              and meal["weapon"] == "null" and UUID(death["owner"]) == owner, "Wrong weapon or role")
        for row in (start, victory):
            check([int(row[k]) for k in ("count", "last", "best")] == [index, last, best], "Early or stale settlement")
        origin = int(start["tick"]) - int(start["elapsed"])
        check(int(victory["tick"]) - int(victory["elapsed"]) == origin and limit < origin <= int(start["tick"])
              < int(summon["tick"]) < int(death["tick"]) <= int(win["tick"]) <= int(victory["tick"])
              < int(meal["tick"]), "Changed timer or out-of-order event")
        limit = int(meal["tick"])
        last = int(meal["last"])
        best = min(last, best) if best else last
        check(int(victory["elapsed"]) < last <= limit - origin and int(meal["best"]) == best
              and int(meal["count"]) == index + 1 and int(meal["elapsed"]) == 0, "Invalid timing or finish")
        hits = events("HIT", role)
        shots = events("SHOT", role)
        fired = {s["projectile"]: int(s["tick"]) for s in shots}
        cost = int(win["cost"])
        check(summon["target"] == death["target"] and float(summon["hp"]) == float(win["hp"]) == full
              and int(win["points"]) == 5 and int(win["shots"]) == len(shots)
              and int(win["hits"]) == len(hits) >= 2 and int(win["ticks"]) > 0, "Wrong guardian or credit")
        if role == "STAFF":
            check(not shots and cost >= len(hits), "Staff cast count")
        else:
            projectile = "Arrow" if role == "BOW" else "EntityKineticBullet"
            check(cost == len(shots) > 0 and all(s["type"] == projectile for s in shots)
                  and all(int(summon["tick"]) <= t <= int(death["tick"]) for t in fired.values()),
                  "Wrong ammunition or projectile")
            if role == "BOW":
                check(len(events("DRAW")) == cost and all(int(d["ticks"]) >= 24 for d in events("DRAW")),
                      "Missing full draw")
        health = full
        for sequence, hit in enumerate(hits, 1):
            check(float(hit["before"]) == health and int(hit["seq"]) == sequence
                  and 0 <= float(hit["after"]) < health, "Unattributed health loss")
            if role == "STAFF":
                check(UUID(hit["direct"]) == owner, "Unexpected staff source")
            else:
                check(int(summon["tick"]) <= fired[hit["direct"]] <= int(hit["tick"]), "Missing launch")
            health = float(hit["after"])
        check(health == 0 and hits[-1]["direct"] == death["direct"] and hits[-1]["tick"] == death["tick"],
              "Wrong killing blow")
        if dark:
            halves = [i for i, hit in enumerate(hits) if float(hit["after"]) == full / 2]
            check(len(halves) == 1 and halves[0] + 1 < len(hits) and int(hits[halves[0]]["tick"]) <= int(phase["tick"])
                  < int(hits[halves[0] + 1]["tick"]), "Phase not observed between hits")
        if role == "GUN":
            # TaCZ applies regular and armor-ignoring portions of one round on the same server tick.
            groups = [[int(h["tick"]) for h in hits if h["direct"] == uid] for uid in fired]
            check(all(len(group) <= 2 and len(set(group)) <= 1 for group in groups), "Repeated bullet damage")
            counts = [sum(len(group) == n for group in groups) for n in range(3)]
            print(f"TRANGE_GUN rounds={len(groups)} no_loss={counts[0]} single={counts[1]} double={counts[2]}")
        results.append(dict(role=role, ore=mine["pos"], hits=len(hits), cost=cost, battle=int(win["ticks"]), trip=last))
        if dark:
            results[-1].update(guardian=kind, damage=full)
    stop, = events("DONE")
    check(UUID(stop["owner"]) == owner and int(stop["best"]) == best, "Incomplete final record")
    world = base / "saves" / ("absmod-picnic-" + base.name)
    player, level = world / "playerdata" / f"{owner}.dat", world / "level.dat"
    progress, tasks = world / "advancements" / f"{owner}.json", world / "ftbquests" / f"{owner}.snbt"
    for data in (read_player(player), read_player(level, limit=64 << 20)["Data"]["Player"]):
        persisted = data["NeoForgeData"]["PlayerPersisted"]
        check(persisted["absmod:homecoming"] == dict(version=1, owner=owner.bytes, completions=3, best=best, last=last),
              "Saved clock differs from runtime")
        inventory = {piece["Slot"]: piece for piece in data["Inventory"]}
        check(len(inventory) == len(data["Inventory"]) and sum(
            s["count"] for s in inventory.values() if "absmod:weapon_mastery" in s.get("components", {})) == 3,
            "Unexpected slot reuse or duplicated original")
        for index in (range(3) if dark else (2,)):
            kind, full, trophy = matches[index]
            role = ROLES[index].lower()
            row = persisted["absmod:guardian_reviews"][kind]
            report = persisted["absmod:guardian_roles"][kind]
            check(row["wins"] == (1 if dark else 3) and row["hits"] == results[index]["hits"]
                  and row["last"] == results[index]["battle"] and all(report[k] == v for k, v in row.items())
                  and all(report[key] == struct.pack(">d", full if key == role else 0)
                          for key in ("blade", "bow", "staff", "gun", "other")), "Saved battle " + kind)
            check(sum(s["count"] for s in inventory.values() if s["id"] == "absmod:" + trophy) == row["wins"],
                  "Wrong number of trophies for " + kind)
        for index, role in enumerate(ROLES):
            piece = inventory[3 + index]
            weapon = ("absmod:dark_blossom_" if dark else "absmod:blossom_") + role.lower() + (
                "_stage_8" if dark else "_stage_9")
            check(piece["count"] == 1 and piece["components"]["absmod:weapon_mastery"]
                  == dict(id=UUID(kit[role.lower()]).bytes, rank=1, art=1, kills=1, points=5), "Lost " + role)
            if role == "GUN":
                custom = piece["components"]["minecraft:custom_data"]
                check(piece["id"] == "tacz:modern_kinetic_gun" and custom["GunId"] == weapon
                      and custom["GunCurrentAmmoCount"] == (38 if dark else 40) - results[index]["cost"],
                      "Gun or ammunition changed")
            else:
                check(piece["id"] == weapon
                      and piece["components"]["minecraft:damage"] == results[index]["cost"], "Wrong wear " + role)
        check(inventory[9]["id"] == "minecraft:arrow" and inventory[9]["count"] == 32 - results[0]["cost"]
              and inventory[0]["id"] == "absmod:meow_blade", "Arrow count or companion sword mismatch")
    personal, team = read_table(progress), read_table(tasks)
    check(UUID(team["uuid"]) == owner, "Wrong FTB team")
    goals = {n: "homecoming/" + name for n, name in enumerate(GOALS, 0xC9)}
    if dark:
        goals.update(DUSK_GOALS)
    for number, name in goals.items():
        task, quest = (f"56D0715C{kind}0000{number:02X}" for kind in ("22", "11"))
        goal = personal["absmod:progression/" + name]
        check(goal["done"] and set(goal["criteria"]) == {"complete"} and team["task_progress"][task] == 1
              and team["completed"][task] > 0 and team["completed"][quest] > 0, "Missing personal or FTB task " + name)
    files = [player, level, progress, tasks, base / "profile.json", base / "qa.log"]
    if dark:
        before = base / "qa/quest-inputs"
        inputs = quest_files(before)
        check({"chapters/absmod_progression.snbt", "lang/zh_cn.snbt", "lang/en_us.snbt"} <= inputs.keys(),
              "Missing pre-launch quest evidence")
        files.extend(before / path for path in inputs)
    scenes = ("fight", "awakened", "meal") if dark else ("fight", "meal")
    frames = [f"{name}-{number}" for number in range(3) for name in scenes]
    if dark:
        frames.append("daylight")
    for name in frames:
        frame = base / "screenshots" / f"{name}.png"
        with Image.open(frame) as image:
            check(image.size == (960, 720), "Unexpected frame size")
            image.verify()
        files.append(frame)
    report = dict(candidate=profile[jar.name], owner=str(owner), results=results, best=best,
                  sha256={p.relative_to(base).as_posix(): run.digest(p) for p in files})
    output = base / "ranged-result.json"
    if prior:
        check(json.loads(run.read(output)) == report, "Previous evidence changed")
    else:
        run.write(output, json.dumps(report, indent=2) + "\n")
    print("TRANGE_PASS", base.name, results, f"ftb={len(goals)} meals=3 best=", best)


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--jar", type=Path, required=True)
    cli.add_argument("--timeout", type=int, default=420)
    cli.add_argument("--dark", action="store_true", help="Use dark VIII originals against the hart, fox and crane")
    mode = cli.add_mutually_exclusive_group()
    mode.add_argument("--compile-only", action="store_true")
    mode.add_argument("--verify", help="Recheck the supplied 13-digit session without launching Minecraft")
    args = cli.parse_args()
    if args.verify:
        check(re.fullmatch(r"[0-9]{13}", args.verify), "Expected a numeric session")
        base = BASE / args.verify
    else:
        java_tools()
        base = BASE / str(time.time_ns() // 1_000_000)
        check(base.resolve() == base and not base.exists(), "Expected a new isolated session")
        libs, classes, cfg = prepare(base, args.jar, args.dark)
        if args.compile_only:
            return
        options = "guiScale:2\nchatHeightUnfocused:0.10\n" if args.dark else "guiScale:3\n"
        run.write(base / "options.txt", run.read(base / "options.txt") + options)
        props = ["-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8", "-Dabsmod.homecomingTrip=true",
                 "-Dabsmod.rangedDark=" + str(args.dark).lower(),
                 "-Dabsmod.picnicField=absmod-picnic-" + base.name, "-Dabsmod.picnicLanguage=zh_cn"]
        code, log = run.launch_client(base, libs, classes, cfg, props, args.timeout)
        for line in log.splitlines():
            if line.startswith(("TRANGE_STATE ", "TRANGE_WIN ", "PICNIC_PASS ", "PICNIC_FAIL ")):
                print(line, flush=True)
        check(code == 0 and "PICNIC_FAIL" not in log and "PICNIC_PASS" in log, f"See {base / 'qa.log'}")
    verify(base, args.jar, bool(args.verify), args.dark)


if __name__ == "__main__":
    main()
