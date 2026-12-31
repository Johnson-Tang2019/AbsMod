"""Reconcile natural rod events, closed inventories, personal advancements and FTB progress."""
from collections import Counter
from uuid import UUID

from field_nbt import read_player
from review import closed_files
import run
from tray_session import screenshots, seal
from verify import check, profile, read_table, records

GOALS = ("cast", "catch", "lantern", "pair", "steam", "gift")
FISH = {"minecraft:" + key for key in ("cod", "salmon", "tropical_fish", "pufferfish")}


def validate_reels(lines, result, interruptions):
    rolls = records(lines, "ANGLING_ROLL")
    checks = records(lines, "ANGLING_STATE")
    sequence = {rec["point"]: rec for rec in checks}
    count = int(result["reels"])
    order = ["cold", "cold-empty", "cast", "empty", "cancelled", "without-catch"]
    check(len(rolls) == count + 1 and rolls[0]["cancelled"] == "true"
          and [int(r["sequence"]) for r in rolls] == list(range(1, count + 2))
          and all(r["cancelled"] == "false" for r in rolls[1:])
          and all(int(r.get("vanillaCost", 1)) == (2 if r["grounded"] == "true" else 1) for r in rolls), "Missing roll or cancellation")
    for name in order:
        row = sequence[name]
        check(int(row["mask"]) == (0 if name.startswith("cold") else 1)
              and all(int(row[k]) == 0 for k in ("stat", "cod", "salmon", "pair", "breath")),
              "Unearned spring credit at " + name)
    check(len(checks) == len(sequence) and all(int(a["tick"]) < int(b["tick"]) for a, b in zip(checks, checks[1:])),
          "Duplicate or reordered checkpoint")
    first = None
    mask = 1
    gifts = 0
    fish = Counter()
    last = None
    wear = int(rolls[0].get("vanillaCost", 1))
    check(wear == int(sequence["cancelled"]["wear"]), "Cancelled rod damage")
    for i, roll in enumerate(rolls[1:], 1):
        kind = roll["item"]
        wear += int(roll.get("vanillaCost", 1))
        step = f"reel-{i}"
        row = sequence[step]
        order.append(step)
        if kind in FISH:
            check(int(roll["count"]) == 1, "Multiple fish")
            fish[kind] += 1
            mask |= 6
            if first and first != kind:
                check(1730 < int(row["breath"]) <= 1800, "Water breathing duration")
                mask |= 8
                first = None
            else:
                first = kind
            if kind in ("minecraft:cod", "minecraft:salmon"):
                check(297 <= int(row[kind.split(":")[1]]) <= 300, "Missing cooking window")
                last = kind
        check(int(row["tick"]) > int(roll["tick"]) and int(row["mask"]) == mask
              and int(row["stat"]) == sum(fish.values()) and int(row["wear"]) == wear, "Unexpected " + step)
        if kind == "minecraft:cod" and not gifts:
            gifts = 1
            mask |= 32
            order.append("gift")
            check(int(sequence["gift"]["mask"]) == mask and int(sequence["gift"]["cod"]) == 0, "Unpaid gift")
            last = None
    order.append("interrupted")
    if interruptions:
        order.extend(("cold-pot", "expired-pot"))
        check(all(int(sequence[step]["mask"]) == mask and int(sequence[step][last.removeprefix("minecraft:")]) > 0
                  for step in order[-2:]) and int(sequence["expired-pot"]["tick"]) - int(sequence["cold-pot"]["tick"]) >= 300,
              "Cooking interruption advanced a task or spent the catch")
    order.extend(("cooked", "complete"))
    check(order == list(sequence) and mask == 47 and gifts == 1 and last == result["meal"]
          and int(sequence["interrupted"]["mask"]) == mask and int(sequence["interrupted"][last.removeprefix("minecraft:")]) > 0
          and all(int(sequence[name]["mask"]) == 63 and sequence[name][last.removeprefix("minecraft:")] == "0" for name in order[-2:]),
          "Missing or consumed meal opportunity")
    check(sum(fish.values()) == int(result["fish"]) == int(sequence["complete"]["stat"])
          and int(result["damage"]) == wear
          and all(fish["minecraft:" + key] == int(result[key]) for key in ("cod", "salmon")), "Wrong total")
    return fish

def saved(world, result, fish):
    level, primary, ftb, progress, stats = closed_files(world)
    data = read_player(level, 64 << 20)["Data"]
    player = read_player(primary)
    owner = UUID(result["owner"])
    check(player["UUID"] == data["Player"]["UUID"] == owner.bytes
          and player["Inventory"] == data["Player"]["Inventory"]
          and player["playerGameType"] == data["Player"]["playerGameType"] == 0
          and data["allowCommands"] == 0 and data["DayTime"] == 14000, "Wrong test world state")
    team, adv = read_table(ftb), read_table(progress)
    check(UUID(team["uuid"]) == owner, "Wrong team")
    for i, key in enumerate(GOALS, 0xEB):
        task, quest = (f"56D0715C{kind}0000{i:02X}" for kind in ("22", "11"))
        check(adv.get("absmod:progression/spring_fishing/" + key, {}).get("done", False)
              and team["task_progress"].get(task, 0) == 1
              and all(team["completed"].get(k, 0) > 0 for k in (task, quest)), "Missing saved progress " + key)
    check(read_table(stats)["stats"]["minecraft:custom"]["minecraft:fish_caught"] == int(result["fish"]),
          "Catches disagree with the vanilla statistics")
    items = {r["Slot"]: r for r in player["Inventory"]}
    check(len(items) == len(player["Inventory"]), "Duplicate stack on disk")
    bag = Counter()
    for row in items.values():
        bag[row["id"]] += row["count"]
    expected = fish.copy()
    expected["minecraft:cod"] -= 1
    expected["minecraft:salmon"] += 2
    expected[result["meal"]] -= 1
    cooked = result["meal"].replace("minecraft:", "minecraft:cooked_")
    check(all(bag[k] == expected[k] for k in FISH) and items[-106]["id"] == cooked
          and bag[cooked] == bag["minecraft:bowl"] == bag["absmod:meow_blade"] == bag["absmod:cherry_blossom_lantern"] == 1
          and items[0]["id"] == "minecraft:fishing_rod"
          and items[0]["components"]["minecraft:damage"] == int(result["damage"]), "Wrong meal, gift or rod wear on disk")
    return list(closed_files(world))


def verify(base, archive=False):
    config = read_table(base / "angling.json")
    jar = base / "mods" / config["file"]
    world = base / "saves" / config["world"]
    check(config["world"] == "absmod-spring-tray-" + base.name and config["locale"] in ("zh_cn", "en_us")
          and run.digest(jar) == config["sha256"] and profile(base, None) == config["sha256"][:12], "Profile mismatch")
    pack = base / "quest-input"
    tasks = read_table(pack / "chapters/absmod_progression.snbt")["quests"]
    check(len(tasks) == 359 and len(list(pack.rglob("*.snbt"))) == 6, "Incomplete quest input")
    lines = run.read(base / "qa.log").splitlines()
    check(not records(lines, "TRAY_FAIL") and any("4 chapters, 390 quests" in l for l in lines)
          and any("All dimensions are saved" in l for l in lines), "Incomplete client run")
    passed, = records(lines, "TRAY_PASS")
    result, = records(lines, "ANGLING_PASS")
    check(passed["mode"] == "angling" and passed["owner"] == result["owner"] and passed["locale"] == config["locale"],
          "Different player or language")
    notices = records(lines, "ANGLING_TEXT")
    check({n["key"] for n in notices} >= {"cast", "single", "needed", "lantern", "pair", "start", "wait", "stop", "ready", "steam"}
          and all(n["overlay"] == "true" and 0 < int(n["width"]) <= int(n["available"]) for n in notices)
          and not any("angling.absmod." in l for l in lines if l.startswith("ANGLING_TEXT ")), "Hints missing or clipped")
    pond, = records(lines, "ANGLING_POND")
    check(int(pond.get("delay", 0)) == config.get("delay", 0), "Wrong bite delay")
    if config.get("delay", 0):
        dips = Counter(r["sequence"] for r in records(lines, "ANGLING_DIP"))
        check(dips == {str(i + 2): config["delay"] for i in range(int(result["reels"]))}, "Missing bite observation")
    fish = validate_reels(lines, result, config.get("interruptions"))
    files = saved(world, result, fish)
    expected = ["01-warm", "02-gift", "03-start", "04-ready", "05-steam"]
    expected.extend(f"catch-{i}" for i in range(1, int(result["reels"]) + 1))
    if config.get("interruptions"):
        expected.extend(("heat-stopped", "time-stopped"))
        check(sum(r["key"] == "stop" for r in notices) >= 3, "Missing interruption notices")
    files.extend(screenshots(base, sorted(expected)))
    files.extend(pack.rglob("*.snbt"))
    files.extend(base / name for name in ("qa.log", "angling.json", "profile.json", "options.txt", "launch.args", "compile.args"))
    files.extend((base / "mods").glob("*.jar"))
    seal(base, "angling-result.json", dict(config=config, result=result, fish=fish), files, archive)
    print("ANGLING_SAVE_PASS", base.name, config["locale"], dict(fish), "personal=6 ftb=6 meal=" + result["meal"])
