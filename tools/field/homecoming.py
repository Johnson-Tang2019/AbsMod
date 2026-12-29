"""Play two optional Homecoming trips in a disposable world, then read the same character after a cold start."""
import argparse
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

BASE = run.ROOT / "build/season45/homecoming"
STAMPS = "sample victory picnic deep wish encore".split()
CRAFTS = ["minecraft:diamond_sword", "absmod:meow_blade", "absmod:resonance_heart", "absmod:field_guide"]
EARLY_FRAMES = ["02-early", "03-reinvite", "03-pending", "03-fresh"]
PAIR_FRAMES = ["02-switch", "02-other-win", "02-unfinished"]
DARK = "absmod:dark_meow_blade_stage_8"
FRAMES = ["01-start", "02-sampled", "03-won", "04-welcome", "05-first",
          "06-deep", "07-won", "08-wish", "09-encore", "10-guest", "11-restored"]
SEQUENCE = [("ready", 0, 0, 0), ("sample0", 1, 0, 1), ("victory0", 2, 0, 3), ("finish0", 0, 1, 7),
            ("sample1", 1, 1, 15), ("victory1", 2, 1, 15), ("finish1", 0, 2, 63),
            ("closed", 0, 2, 63), ("reopen", 0, 2, 63)]


def early_meal(log, spirit, first):
    events = re.findall(r"(?m)^(TRIP_EARLY \w+|PICNIC_CUP \d|TRIP_BOSS \d|TRIP_FOOD \w+|TRIP_AUDIT \w+) ", log)
    check(events == ["TRIP_AUDIT ready", "TRIP_AUDIT sample0", "PICNIC_CUP 0", "TRIP_EARLY served",
                     "TRIP_BOSS 0", "TRIP_AUDIT victory0", "TRIP_EARLY won", "TRIP_EARLY hint",
                     "TRIP_FOOD old", "TRIP_EARLY ate", "TRIP_AUDIT ordinary", "PICNIC_CUP 1",
                     "TRIP_EARLY hint", "TRIP_FOOD 0", "TRIP_AUDIT finish0", "TRIP_AUDIT sample1",
                     "TRIP_BOSS 1", "TRIP_AUDIT victory1", "PICNIC_CUP 2", "TRIP_FOOD 1",
                     "TRIP_AUDIT finish1", "TRIP_AUDIT closed"], "Wrong early invitation order")
    served, start, expires = map(int, re.search(
        r"TRIP_EARLY served tick=(\d+) start=(\d+) expires=(\d+) soul=" + spirit, log).groups())
    won, remaining = map(int, re.search(r"TRIP_EARLY won tick=(\d+) remaining=(\d+)", log).groups())
    ate, entry, elapsed = map(int, re.search(r"TRIP_EARLY ate tick=(\d+) entry=(\d+) elapsed=(\d+)", log).groups())
    check(start < served < won < ate < expires and won + remaining == expires and 0 < expires - served <= 1200
          and ate - start == elapsed < first, "Expired table or reset trip clock")
    check(re.findall(r"(?m)^TRIP_EARLY hint page=229 key=pin\.absmod\.hint\.(\S+) text=.+$", log)
          == ["homecoming.reinvite", "picnic.eat"], "Stale or missing client hint")
    food = "dew_cherries blossom_dumplings cherry_tart blossom_tea dew_cherry_cordial".split()
    old, fresh, encore = [food.index(item) for item in re.findall(r"(?m)^TRIP_FOOD \w+ id=(\w+) ", log)]
    check(old != fresh and max(old, fresh) < 3 <= encore and entry == old * 4, "Wrong ordinary meal")
    latest = encore * 4 + 1
    wished = (1 << entry) | (1 << latest)
    return dict(combinations=wished | (1 << (fresh * 4)), wished=wished, paired=1 << latest,
                camp=0, moon=0, latest=latest)


def pair_result(log, bosses, original, spirit, owner):
    """Require actual losses on both weapons and the second blade's decisive hit in the first duel."""
    identity, = re.findall(r"(?m)^TRIP_PAIR ready first=([\w-]+) other=([\w-]+) item=dark_meow_blade_stage_8$", log)
    first, other = identity
    check(first == original and len({UUID(s) for s in (owner, spirit, first, other)}) == 4, "Wrong blade identities")
    hits = re.findall(r"(?m)^TRIP_PAIR hit boss=([\w-]+) weapon=([\w-]+) before=([\d.]+) after=([\d.]+)$", log)
    reports = re.findall(r"(?m)^TRIP_PAIR report wins=(\d+) hits=(\d+) ticks=(\d+) first=(\d+) other=(\d+)$", log)
    expected = [boss for boss, report in zip(bosses, reports) for _ in range(int(report[1]))]
    check(len(reports) == 3 and [row[0] for row in hits] == expected, "Unaccounted hits")
    for i, (boss, report) in enumerate(zip(bosses, reports)):
        wins, count, ticks, points, second = map(int, report)
        check(wins == i + 1 and count >= 2 and ticks > 0 and points == [4, 9, 17][i] and second == 9,
              "Solo report or finishing weapon credit mismatch")
        health, half = 96, False
        for target, weapon, before, after in hits:
            if target != boss:
                continue
            check(health == float(before) and 0 <= float(after) < health
                  and weapon == (other if i == 0 and health <= 48 else first), "Discontinuous or wrong blade hits")
            health = float(after)
            half |= health == 48
        check(half and health == 0, "Missing phase or lethal hit")
    return other, dict(wins=3, hits=int(reports[-1][1]), last=int(reports[-1][2]), best=min(int(r[2]) for r in reports))


def persisted(folder, owner, team, record, item, weapon, spirit, album, pair):
    personal = read_table(folder / "advancements" / f"{owner}.json")
    ftb = read_table(folder / "ftbquests" / f"{team}.snbt")
    check(UUID(ftb["uuid"]) == UUID(team), "Wrong team")
    times = []
    for index, name in enumerate(STAMPS, 0xC9):
        goal = personal["absmod:progression/homecoming/" + name]
        task, quest = (f"56D0715C{kind}0000{index:02X}" for kind in ("22", "11"))
        check(goal.get("done") and "complete" in goal["criteria"] and ftb["task_progress"][task] == 1
              and ftb["completed"][task] > 0 and ftb["completed"][quest] > 0, "Missing completion " + name)
        times.append((goal["criteria"]["complete"], ftb["completed"][task], ftb["completed"][quest]))
    if album is not None:
        for index, name in enumerate(("share", "wish"), 0x9F):
            goal = personal["absmod:progression/picnic/" + name]
            task, quest = (f"56D0715C{kind}0000{index:02X}" for kind in ("22", "11"))
            check(goal.get("done") and ftb["task_progress"][task] == 1
                  and times[1][1] < ftb["completed"][task] < times[2][1]
                  and times[1][2] < ftb["completed"][quest] < times[2][2], "Old meal not recorded before homecoming")
            times.append((goal["criteria"]["complete"], ftb["completed"][task], ftb["completed"][quest]))
    if pair is not None:
        review = personal["absmod:progression/review/clear"]
        task, quest = "56D0715C2200007B", "56D0715C1100007B"
        check(review.get("done") and ftb["task_progress"][task] == 1
              and times[0][1] < ftb["completed"][task] < times[1][1]
              and times[0][2] < ftb["completed"][quest] < times[1][2], "Expected victory before trip credit")
        times.append((review["criteria"]["complete"], ftb["completed"][task], ftb["completed"][quest]))
    host = read_player(folder / "level.dat", limit=64 << 20)["Data"]["Player"]
    duplicate = read_player(folder / "playerdata" / f"{owner}.dat", limit=16 << 20)
    saved = []
    for player in (host, duplicate):
        if album is not None:
            check(player["NeoForgeData"]["PlayerPersisted"]["absmod:picnics"][spirit] == album,
                  "Old and new combinations did not survive")
        route = player["NeoForgeData"]["PlayerPersisted"]["absmod:homecoming"]
        check(bytes(route["owner"]) == UUID(owner).bytes and route == dict(record, owner=route["owner"]),
              "Clock, owner or state mismatch")
        originals = [s for s in player["Inventory"] if "meow_blade" in s["id"]]
        blades = {s["Slot"]: s for s in originals}
        slots = {0, 5, 17} if pair else {0, 5}
        check(len(originals) == len(slots) and set(blades) == slots and blades[0]["id"] == "absmod:meow_blade"
              and blades[5]["id"] == item
              and all(s["count"] == 1 for s in blades.values()), "Lost or repeated original")
        if pair is not None:
            other, report = pair
            second = blades[17]["components"]["absmod:weapon_mastery"]
            check(blades[17]["id"] == item == DARK and UUID(other).bytes == bytes(second["id"])
                  and [second[k] for k in ("rank", "art", "points", "kills")] == [1, 2, 9, 5],
                  "Lost the other dark blade's identity or credit")
            saved_data = player["NeoForgeData"]["PlayerPersisted"]
            summary = saved_data["absmod:guardian_reviews"]["bell_hare"]
            roles = saved_data["absmod:guardian_roles"]["bell_hare"]
            check(all(summary[k] == roles[k] == v for k, v in report.items()) and roles["v"] == 1
                  and all(roles[k] == struct.pack(">d", 96 if k == "blade" else 0)
                          for k in ("blade", "bow", "staff", "gun", "other")),
                  "Missing or overwritten solo record")
        guest = blades[0]["components"]
        combat = blades[5]["components"]
        check(guest.get("minecraft:custom_name") == '"April"' and "absmod:weapon_mastery" not in guest
              and bytes(guest.get("absmod:blade_soul", {}).get("soul_id", b"")) == UUID(spirit).bytes
              and "absmod:blade_soul" not in combat and "absmod:weapon_mastery" in combat, "Wrong original in hotbar")
        growth = combat["absmod:weapon_mastery"]
        check(bytes(growth["id"]) == UUID(weapon).bytes
              and [growth[k] for k in ("rank", "art", "points", "kills")] == [2, 2, 17, 9], "Wrong original or rank")
        reserve = combat["minecraft:custom_data"]["absmod:reserve_art"]
        check(reserve["id"] == growth["id"] and reserve["art"] == 1 and reserve["uses"] == 6, "Wrong reserve")
        saved.append(blades)
    check(saved[0] == saved[1], "Player and world saves contain different blades")
    return times, saved[0]


def verify(base, jar, starter=False, early=False, wrong=False):
    profile = read_table(base / "profile.json")
    check(profile == {p.name: run.digest(p) for p in (base / "mods").glob("*.jar")}
          and profile.get(jar.name) == run.digest(jar), "JAR or dependency mismatch")
    log = run.read(base / "first.log")
    after = run.read(base / "qa.log")
    check("PICNIC_PASS reopen=false" in log and "PICNIC_PASS reopen=true" in after
          and "PICNIC_FAIL" not in log + after, "Client failure")
    row, = re.findall(r"(?m)^TRIP_OWNER ([0-9a-f-]+) weapon=([0-9a-f-]+) team=([0-9a-f-]+)$", log)
    owner, weapon, team = row
    spirit, = re.findall(r"(?m)^PICNIC_OWNER " + owner + " team=" + team + r" spirit=([0-9a-f-]+) ", log)
    check(len({UUID(owner), UUID(weapon), UUID(spirit)}) == 3, "Weapon or spirit ID")
    props = run.read(base / "launch.args").splitlines()
    check(("-Dabsmod.homecomingStarter=true" in props) == starter,
          "Wrong mode. Use --starter only for crafted stage I runs")
    check(("-Dabsmod.homecomingEarlyInvite=true" in props) == early and "TRIP_EARLY " not in after,
          "Wrong --early-invite setting or replayed invitation")
    check(("-Dabsmod.homecomingWrongBlade=true" in props) == wrong and "TRIP_PAIR " not in after,
          "Wrong --wrong-blade setting or replayed fight")
    check(re.findall(r"(?m)^TRIP_CRAFT (.+)$", log) == (CRAFTS if starter else [])
          and "TRIP_CRAFT " not in after, "Workbench output mismatch")
    episodes = re.findall(r"(?m)^TRIP_AUDIT (\w+) stage=(\d+) count=(\d+) mask=(\d+) last=(\d+) best=(\d+)$",
                          log + "\n" + after)
    expected = SEQUENCE.copy()
    if early:
        expected.insert(3, ("ordinary", 2, 0, 3))
    if wrong:
        expected.insert(2, ("other", 1, 0, 1))
    check([(name, int(stage), int(count), int(mask)) for name, stage, count, mask, _, _ in episodes] == expected,
          "Missing or out-of-order checkpoints")
    first, second = [int(row[4]) for row in episodes if row[0] in ("finish0", "finish1")]
    check(min(first, second) > 0, "Nonpositive time")
    for _, _, count, _, last, best in episodes:
        expected = [(0, 0), (first, first), (second, min(first, second))][int(count)]
        check((int(last), int(best)) == expected, "Previous time overwritten")
    targets = re.findall(r"(?m)^TRIP_TRAINING points=(\d+) uuid=([0-9a-f-]+)$", log)
    rounds = 2 if wrong else 1
    check([int(n) for n, _ in targets] == [1, 2, 3, 4] * rounds + [10, 11, 12]
          and len({t for _, t in targets}) == len(targets), "Missing or repeated training target")
    purchases = re.findall(r"(?m)^TRIP_TEMPER rank=(\d+) reserve=(\w+) spirit=(\d+)$", log)
    check(purchases == [("1", "false", "4")] * rounds + [("2", "false", "12"), ("2", "true", "12")], "Workshop costs")
    check(re.findall(r"(?m)^TRIP_MINED round=(\d+) gain=[1-9]\d* ", log) == ["0", "1"], "Missing opal pickup")
    battles = re.findall(r"(?m)^TRIP_BOSS (\w+) uuid=([0-9a-f-]+)$", log)
    bosses = [boss for _, boss in battles]
    check([key for key, _ in battles] == (["other", "0", "1"] if wrong else ["0", "1"])
          and len(bosses) == len(set(bosses)) and "TRIP_BOSS " not in after, "Unexpected fight")
    meals = ([("old", "true")] if early else []) + [("0", "false"), ("1", "true")]
    check(re.findall(r"(?m)^TRIP_FOOD (\w+) id=\w+ match=(\w+)$", log) == meals
          and log.count("PICNIC_RECALL original=true affection=1 copies=1") == 2, "Meal or recall")
    record = dict(version=1, completions=2, best=min(first, second), last=second)
    world = base / "saves" / ("absmod-picnic-" + base.name)
    stats = read_table(world / "stats" / f"{owner}.json")["stats"]
    used = {key for key in stats["minecraft:used"] if "meow_blade" in key}
    item = DARK if wrong else "absmod:meow_blade" if starter else "absmod:meow_blade_stage_9"
    kills = {"minecraft:husk": len(targets), "absmod:bell_hare": len(bosses)}
    check(used == {item} and stats["minecraft:killed"] == kills
          and stats["minecraft:mined"] == {"absmod:dawn_opal_ore": 1, "absmod:deepslate_dawn_opal_ore": 1}
          and stats["minecraft:custom"].get("minecraft:deaths", 0) == 0, "Survival stats mismatch")
    if starter:
        check(stats["minecraft:crafted"] == dict.fromkeys(CRAFTS, 1)
              and stats["minecraft:custom"].get("minecraft:interact_with_crafting_table") == 1,
              "Expected four recipes at a single workbench visit")
    pair = pair_result(log, bosses, weapon, spirit, owner) if wrong else None
    originals = owner, team, record, item, weapon, spirit, early_meal(log, spirit, first) if early else None, pair
    check(persisted(base / "initial", *originals) == persisted(world, *originals),
          "An award or weapon changed on reload")
    shots = base / "screenshots"
    slots = re.findall(r"(?m)^TRIP_SLOT (.+)$", log)
    check(slots == ["9 bag=1", "5 hotbar=6"] * rounds + ["35 bag=27", "5 hotbar=6"], "Backpack numbering mismatch")
    frames = FRAMES + (["00-" + item.split(":")[1] for item in CRAFTS] if starter else [])
    if early:
        frames.extend(EARLY_FRAMES)
    if wrong:
        frames.extend(PAIR_FRAMES)
    check({p.stem for p in shots.glob("*.png")} == set(frames), "Missing screenshots")
    for frame in frames:
        with Image.open(shots / f"{frame}.png") as image:
            check(image.size == (960, 720), "Wrong dimensions")
            if not frame.startswith("00-") and frame not in ("04-welcome", "08-wish", "10-guest",
                    "02-early", "03-reinvite", "03-fresh", "02-switch", "02-other-win"):
                # Verify the active band in the 308 x 214 menu at GUI scale three.
                viewport = image.convert("RGB")
                stop = 1 if frame in ("02-sampled", "02-unfinished", "06-deep") else 0
                if frame in ("03-won", "03-pending", "07-won"):
                    stop = 2
                for i in range(3):
                    color = (37, 97, 81) if i < stop else (146, 46, 85) if i == stop else (217, 198, 207)
                    check(viewport.getpixel(((6 + 9) * 3, (13 + 48 + i * 24) * 3)) == color,
                          f"Wrong itinerary indicator on {frame}/{i}")
    print(f"HOMECOMING_FIELD_PASS {base.name} jar={profile[jar.name]} trips=2 first={first} last={second} "
          f"best={min(first, second)} solo={len(bosses)} stamps=6 tasks=6 frames={len(frames)} reloaded=true "
          f"stage={8 if wrong else 1 if starter else 9} crafted={len(CRAFTS) if starter else 0} "
          f"early_invite={early} wrong_blade={wrong}", flush=True)


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--jar", type=Path, required=True)
    cli.add_argument("--lang", choices=["zh_cn", "en_us"], default="zh_cn")
    cli.add_argument("--starter", action="store_true", help="Craft the stage I blade, heart and guide at a workbench")
    cli.add_argument("--early-invite", action="store_true",
                     help="Serve the first cup before the duel and check both the stale and replacement meal")
    cli.add_argument("--wrong-blade", action="store_true",
                     help="Use two dark stage VIII blades and switch away from the sampled original at half health")
    cli.add_argument("--timeout", type=int, default=420)
    group = cli.add_mutually_exclusive_group()
    group.add_argument("--verify", type=str)
    group.add_argument("--compile-only", action="store_true")
    args = cli.parse_args()
    if args.wrong_blade and (args.starter or args.early_invite):
        cli.error("--wrong-blade is a separate scenario, incompatible with --starter and --early-invite")
    if args.verify:
        check(re.fullmatch(r"\d{13}", args.verify), "Expected an existing test ID")
        base = BASE / args.verify
    else:
        java_tools()
        run.TESTS = BASE
        base = BASE / str(time.time_ns() // 1_000_000)
        check(base.resolve() == base, "Linked test directory")
        libs, classes, config = run.prepare("picnic", base, args.jar)
        if args.compile_only:
            return
        run.write(base / "options.txt", run.read(base / "options.txt").replace("lang:zh_cn", "lang:" + args.lang)
                  + "guiScale:3\n")
        name = "absmod-picnic-" + base.name
        for reopen in (False, True):
            props = ["-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8", "-Dabsmod.homecomingTrip=true",
                     "-Dabsmod.homecomingStarter=" + str(args.starter).lower(),
                     "-Dabsmod.homecomingEarlyInvite=" + str(args.early_invite).lower(),
                     "-Dabsmod.homecomingWrongBlade=" + str(args.wrong_blade).lower(),
                     "-Dabsmod.picnicField=" + name, "-Dabsmod.picnicLanguage=" + args.lang,
                     "-Dabsmod.picnicReopen=" + str(reopen).lower()]
            code, log = run.launch_client(base, libs, classes, config, props, args.timeout)
            for line in log.splitlines():
                if line.startswith(("TRIP_CRAFT ", "TRIP_EARLY ", "TRIP_PAIR ", "TRIP_AUDIT ", "TRIP_BOSS ",
                                    "PICNIC_PASS", "PICNIC_FAIL")):
                    print(line, flush=True)
            check(code == 0 and "PICNIC_FAIL" not in log and "PICNIC_PASS" in log, f"See {base / 'qa.log'}")
            if not reopen:
                shutil.copy2(base / "qa.log", base / "first.log")
                for source in ("playerdata", "advancements", "ftbquests"):
                    shutil.copytree(base / "saves" / name / source, base / "initial" / source)
                shutil.copy2(base / "saves" / name / "level.dat", base / "initial/level.dat")
    verify(base, args.jar, args.starter, args.early_invite, args.wrong_blade)


if __name__ == "__main__":
    main()
