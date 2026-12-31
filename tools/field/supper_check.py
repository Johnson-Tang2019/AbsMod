"""Verify a natural spring dinner using closed survival inventory, FTB, advancement criteria and UI."""

from collections import Counter
from uuid import UUID

from angling_check import FISH
from echo_journal_save import folder
from field_nbt import read_player
from reopen import snapshot
from review import closed_files
import run
from tray_session import screenshots, seal
from verify import check, profile, read_table, records


BASE = run.ROOT / "build/season53/supper"
GOALS = ("meal", "tea", "cordial", "lantern", "cat", "menu")
PAIRS = ("cod_tea", "cod_cordial", "salmon_tea", "salmon_cordial")
SEQUENCE = {
    "first": [("start", 0, 0), ("not-yet", 0, 0), ("fish", 1, 0), ("not-drunk", 1, 0),
              ("cod-tea", 3, 1), ("final", 3, 1)],
    "finish": [("reload", 3, 1), ("cod-cordial", 31, 3), ("salmon-tea", 31, 7),
               ("salmon-cordial", 63, 15), ("final", 63, 15)],
    "recheck": [("reload-all", 63, 15), ("final", 63, 15)],
}
COURSES = {"first": ["cod-tea"], "finish": ["cod-cordial", "salmon-tea", "salmon-cordial"], "recheck": []}
PANELS = {
    "first": [("01-welcome", True), ("02-plate", False), ("04-missing", False), ("06-quarter", False)],
    "finish": [("07-reload", False), ("09-night", False), ("11-half", True), ("14-full", True)],
    "recheck": [("15-return", True)],
}
SCENES = {
    "first": ["03-bite", "05-tea"],
    "finish": ["08-guest", "10-cordial", "12-strong", "13-complete"],
    "recheck": [],
}
COD, SALMON = "minecraft:cooked_cod", "minecraft:cooked_salmon"
TEA, CORDIAL = "absmod:blossom_tea", "absmod:dew_cherry_cordial"
TAKES = {
    "first": [("early-tea", TEA), ("wrong-kind", SALMON), ("stop-fish", COD), ("cod-1", COD),
              ("stop-tea", TEA), ("tea-1", TEA)],
    "finish": [("cod-2", COD), ("cordial-1", CORDIAL), ("salmon-1", SALMON), ("tea-2", TEA),
               ("salmon-2", SALMON), ("cordial-2", CORDIAL)],
    "recheck": [],
}


def observe(lines, part, previous, result):
    """Reconcile the server's ledger with visible key holds and the hook event order."""
    states = records(lines, "SUPPER_STATE")
    check([(r["phase"], int(r["mask"]), int(r["menu"])) for r in states] == SEQUENCE[part],
          "Missing or reordered personal and FTB state")
    check(all(int(a["tick"]) < int(b["tick"]) for a, b in zip(states, states[1:])), "Reversed time")
    check(all(r["waiting"] == {"not-yet": "fish", "fish": "drink", "not-drunk": "drink"}.get(r["phase"], "none")
              for r in states), "Expired meal reused or interrupted food counted")
    rolls = records(lines, "ANGLING_ROLL")
    catches = records(lines, "SUPPER_CATCH")
    meals = records(lines, "SUPPER_COOK")
    check([r["tag"] for r in meals] == COURSES[part] and len(meals) == len(catches), "Wrong serving order")
    check([int(r["sequence"]) for r in rolls] == list(range(1, len(rolls) + 1))
          and all(r["cancelled"] == "false" and r["count"] == "1"
                  and int(r["vanillaCost"]) == (2 if r["grounded"] == "true" else 1) for r in rolls), "Wrong roll")
    last = 0
    for catch, meal in zip(catches, meals, strict=True):
        n = int(catch["roll"])
        check(last < n <= len(rolls)
              and rolls[n-1]["item"] == catch["item"] == meal["item"] == "minecraft:" + meal["tag"].split("-")[0]
              and 297 <= int(meal["seconds"]) <= 300, "No unique catch for meal")
        last = n
    check(last == len(rolls), "Unused catch after final meal")
    fish = Counter(previous.get("fish", {}))
    fish.update(r["item"] for r in rolls if r["item"] in FISH)
    wear = previous.get("wear", 0) + sum(int(r["vanillaCost"]) for r in rolls)
    check(int(result["fish"]) == sum(fish.values()) and int(result["wear"]) == wear, "Catch or durability error")

    takes = records(lines, "SUPPER_USE")
    check([(r["tag"], r["food"]) for r in takes] == TAKES[part], "Unexpected order of food or drinks")
    successful = 0
    for take in takes:
        paid = not take["tag"].startswith("stop-")
        successful += int(paid)
        check(take["stop"] == str(not paid).lower() and (int(take["ticks"]) >= 26) == paid
              and int(take["before"]) == int(take["after"]) + int(paid)
              and int(take["glass"]) == int(paid and take["food"] in (TEA, CORDIAL))
              and (take["off"] == "true") == (take["tag"] == "salmon-1"), "Wrong payment " + take["tag"])
    check(successful == int(result["uses"]), "Unexpected use count")
    if part == "finish":
        check([int(r["before"]) for r in takes] == [1, 2, 2, 1, 2, 1], "Wrong ingredient totals including the remaining control salmon")
    buffs = records(lines, "SUPPER_BUFF")
    check([r["id"] for r in buffs] == {"first": ["fire"], "finish": ["swim", "strong", "infinite"],
                                      "recheck": []}[part], "Missing buff test")
    for buff in buffs:
        key = buff["id"]
        duration = int(buff["duration"])
        check(buff["level"] == ("1" if key == "strong" else "0")
              and (730 < duration < 850 if key == "strong" else duration == -1 if key == "infinite"
                   else 1160 <= duration <= 1200), "Damaged existing effect")
    return fish, wear


def screens(base, lines, part, compact):
    expected = [name + "-" + tab for name, full in PANELS[part]
                for tab in (("book", "refresh", "menu", "steps", "drinks", "guests") if full else ("book", "menu"))]
    panels = records(lines, "SUPPER_PANEL")
    check([p["name"] for p in panels] == expected
          and all(p["rows"] == "5" and p["size"] == ("320x240" if compact else "480x360") for p in panels),
          "Missing or clipped dinner journal")
    labels = records(lines, "SUPPER_TEXT")
    check(all(not line.startswith("SUPPER_TEXT ") or ".absmod." not in line for line in lines)
          and all(int(label["width"]) > 0 and (label["overlay"] != "true"
                  or int(label["width"]) <= int(label["available"])) for label in labels), "Untranslated or long notice")
    check([l["key"] for l in labels if l["overlay"] == "true"] ==
          {"first": ["drink_cat", "tea"], "finish": ["drink_cat", "cordial", "drink_cat", "tea", "drink_cat", "cordial"],
           "recheck": []}[part], "Unexpected personal notice")
    expected.extend(SCENES[part])
    expected.extend("catch-" + str(i+1) for i in range(len(records(lines, "ANGLING_ROLL"))))
    check(Counter(r["name"] for r in records(lines, "TRAY_FRAME") + records(lines, "ANGLING_FRAME"))
          == Counter(expected), "Different screenshot log")
    return screenshots(base, sorted(expected))


def saved(world, part, result, fish, wear):
    level, person, ftb, progress, stats = closed_files(world)
    data = read_player(level, 64 << 20)["Data"]
    player = read_player(person)
    owner = UUID(result["owner"])
    check(data["Player"]["UUID"] == player["UUID"] == owner.bytes
          and player["Inventory"] == data["Player"]["Inventory"]
          and player["playerGameType"] == data["Player"]["playerGameType"] == 0
          and data["allowCommands"] == 0 and data["DayTime"] == 14000, "Incorrect world or player")
    team, adv = read_table(ftb), read_table(progress)
    check(UUID(team["uuid"]) == owner, "Unexpected team")
    _, mask, menu = SEQUENCE[part][-1]
    for i, key in enumerate(GOALS):
        expected = bool(mask & (1 << i))
        task, quest = (f"56D0715C{kind}0000{i + 0xF1:02X}" for kind in ("22", "11"))
        node = adv.get("absmod:progression/spring_supper/" + key, {})
        check(node.get("done", False) == expected and team["task_progress"].get(task, 0) == int(expected)
              and all((team["completed"].get(k, 0) > 0) == expected for k in (task, quest)), "Wrong saved goal " + key)
        criteria = {name for n, name in enumerate(PAIRS) if menu & (1 << n)} if key == "menu" else (
            {"complete"} if expected else set())
        check(set(node.get("criteria", {})) == criteria, "Saved personal criteria " + key)
    bag = Counter()
    inventory = {r["Slot"]: r for r in player["Inventory"]}
    check(len(inventory) == len(player["Inventory"]), "Duplicate stack")
    for stack in inventory.values():
        bag[stack["id"]] += stack["count"]
    first = part == "first"
    sets = fish.copy()
    sets["minecraft:cod"] -= 1 if first else 2
    sets["minecraft:salmon"] -= 0 if first else 2
    check(all(bag[k] == sets[k] for k in FISH) and min(sets.values()) >= 0, "Missing fish payment")
    check(bag[COD] == 0 and bag[SALMON] == 1 and bag[TEA] == (1 if first else 0)
          and bag[CORDIAL] == (2 if first else 0)
          and bag["minecraft:glass_bottle"] == int(result["bottles"]) == (2 if first else 5)
          and bag["minecraft:bowl"] == bag["absmod:field_guide"] == bag["absmod:cherry_blossom_lantern"] == 1
          and inventory[-106]["id"] == "absmod:cherry_blossom_lantern"
          and inventory[0]["id"] == "minecraft:fishing_rod"
          and inventory[0]["components"]["minecraft:damage"] == wear, "Wrong inventory " + str(bag))
    stats = read_table(stats)["stats"]
    check(stats["minecraft:custom"]["minecraft:fish_caught"] == sum(fish.values()), "Fish counter on disk")
    check(all(stats["minecraft:used"].get(k, 0) == count for k, count in
              [(COD, 1 if first else 2), (SALMON, 1 if first else 3), (TEA, 2 if first else 3),
               (CORDIAL, 0 if first else 2)]), "Wrong consumption stats")
    return list(closed_files(world))


def verify(base, archive=False):
    config = read_table(base / "supper.json")
    part = config["part"]
    check(part in SEQUENCE and config["locale"] in ("zh_cn", "en_us"), "Unknown chapter or locale")
    files, previous = [], {}
    if part != "first":
        source = folder(BASE, config["source"])
        previous = verify(source)
        origin = base / "source.json"
        check(read_table(origin) == {"session": source.name, "files": previous["world_files"]}
              and previous["config"]["part"] == ("first" if part == "finish" else "finish")
              and all(config[k] == previous["config"][k] for k in ("world", "locale", "file", "sha256")),
              "Inconsistent chapter source")
        files.append(origin)
    else:
        check(config["world"] == "absmod-spring-tray-" + base.name and config["source"] is None,
              "Wrong first world")
    world = base / "saves" / config["world"]
    jar = base / "mods" / config["file"]
    check(run.digest(jar) == config["sha256"] and profile(base, None) == config["sha256"][:12],
          "Wrong build")
    pack = base / "quest-input"
    tasks = read_table(pack / "chapters/absmod_progression.snbt")["quests"]
    check(len(tasks) == 365 and len(list(pack.rglob("*.snbt"))) == 6
          and all(len(read_table(pack / "lang" / f"{lang}.snbt")) == 831 for lang in ("zh_cn", "en_us")),
          "Wrong quest input")
    lines = run.read(base / "qa.log").splitlines()
    check(not records(lines, "TRAY_FAIL") and any("4 chapters, 396 quests" in l for l in lines)
          and any("All dimensions are saved" in l for l in lines), "Failed client or FTB load")
    completed, = records(lines, "TRAY_PASS")
    result, = records(lines, "SUPPER_PASS")
    check(completed["mode"] == "supper" and completed["owner"] == result["owner"] and result["part"] == part
          and completed["locale"] == config["locale"] and (not previous or result["owner"] == previous["result"]["owner"]),
          "Wrong owner or session")
    fish, wear = observe(lines, part, previous, result)
    files.extend(saved(world, part, result, fish, wear))
    files.extend(screens(base, lines, part, config["compact"]))
    files.extend(pack.rglob("*.snbt"))
    files.extend(base / name for name in ("qa.log", "supper.json", "profile.json", "options.txt", "launch.args", "compile.args"))
    files.extend((base / "mods").glob("*.jar"))
    report = dict(config=config, result=result, fish=dict(fish), wear=wear, world_files=snapshot(world))
    seal(base, "supper-result.json", report, files, archive)
    print("SUPPER_SAVE_PASS", base.name, config["locale"], part, "menu=" + str(SEQUENCE[part][-1][-1]),
          "catches=" + str(sum(fish.values())), "bottles=" + result["bottles"])
    return report
