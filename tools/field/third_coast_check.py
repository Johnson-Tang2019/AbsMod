"""Verify saved, naturally spawned cod caught by ordinary melee, never by fishing or commands."""
from collections import Counter
from math import dist, floor, isfinite
from pathlib import Path
import struct
from uuid import UUID

from PIL import Image
from field_nbt import read_player
from review import closed_files
from third_cave_check import DIAMOND, LAPIS, PICK, WORLD, SOUL, stacks, stock
from tray_wild_check import chunk, state
from trophy_portal import chunks
from verify import check, read_table, records
import run

SEA = (-396, 62, 1463)
CAMP = (-348, 81, 1511)
COD, MEAL = "minecraft:cod", "minecraft:bone_meal"


def position(entity):
    return tuple(struct.unpack(">d", cell)[0] for cell in entity["Pos"])


def saved_cod(world):
    fish = {}
    for region in (world / "entities").glob("r.*.mca"):
        for data in chunks(region):
            for entity in data["Entities"]:
                if entity["id"] == COD:
                    key = str(UUID(bytes=entity["UUID"]))
                    check(key not in fish, "Duplicate cod UUID")
                    fish[key] = entity
    return fish


def school(world):
    """Only fish already present in the previous save qualify, even if more spawn during play."""
    water = chunk(world, SEA)[1]
    check(water["Status"] == "minecraft:full" and all(
          state(water, (SEA[0], y, SEA[2]))["Name"] == "minecraft:water" for y in range(58, 63))
          and state(water, SEA)["Properties"]["level"] == "0"
          and state(water, (SEA[0], 63, SEA[2]))["Name"] == "minecraft:air", "Original ocean is unavailable")
    return sorted(key for key, e in saved_cod(world).items()
                  if e.get("neoforge:spawn_type") == "NATURAL" and not e.get("NoAI") and not e.get("FromBucket")
                  and struct.unpack(">f", e["Health"])[0] == 3 and dist(SEA, position(e)) <= 74)


def supplies(world):
    level, player, _, _, stats = closed_files(world)
    avatar = read_player(player)
    data = read_player(level, 64 << 20)["Data"]
    slots, items = stock(avatar), stacks(avatar)
    check(player.stem == str(UUID(bytes=avatar["UUID"])) and avatar["UUID"] == data["Player"]["UUID"]
          and data["Player"]["Inventory"] == avatar["Inventory"] and data["Player"]["XpTotal"] == avatar["XpTotal"]
          and data["Difficulty"] == data["allowCommands"] == avatar["playerGameType"] == 0
          and all(data["GameRules"][key] == "true" for key in ("doMobSpawning", "doMobLoot", "doDaylightCycle"))
          and tuple(map(floor, position(avatar))) == CAMP and 18 <= avatar["foodLevel"] <= 20
          and set(slots) <= set(range(36)) and len(slots) <= 32 and avatar["SelectedItemSlot"] == 6
          and slots[6]["id"] == "absmod:meow_blade_stage_2"
          and slots[6]["components"]["absmod:blade_soul"]["soul_id"] == UUID(SOUL).bytes
          and {DIAMOND, LAPIS, PICK, "minecraft:bucket"}.issubset(items)
          and items["minecraft:bucket"]["count"] == 1 and "minecraft:water_bucket" not in items
          and items[DIAMOND] == {"count": 2} and 16 <= items[LAPIS]["count"] <= 24 and items[PICK]["count"] == 1,
          "Wrong player, supplies, hunger, home or world settings")
    return avatar, items, read_table(stats)["stats"]


def coast_options(parent, target=4):
    """Append these two JVM arguments, before launching a separate world copy."""
    check(type(target) is int and 3 <= target <= 5, "Reserve between three and five cod")
    world = Path(parent).resolve() / "saves" / WORLD
    ids = school(world)
    check(target <= len(ids) <= 200, f"Not enough eligible saved cod near the original coast: {len(ids)} for {target}")
    player, items, _ = supplies(world)
    check(36 - len(player["Inventory"]) >= 6 and not {COD, MEAL, "minecraft:cooked_cod"}.intersection(items)
          and 28 <= items[PICK]["components"]["minecraft:damage"] <= 30, "Expected the cave checkpoint")
    return [f"-Dabsmod.thirdCod={target}", "-Dabsmod.thirdSchool=" + ",".join(ids)]


def coast_trace(lines, ids, remaining, n, initial_wear):
    swimmers, takes = records(lines, "COAST_SWIM"), records(lines, "COAST_TAKE")
    check(len(swimmers) == n == len(takes) and [s.split(" ", 1)[0] for s in lines if s.startswith("COAST_")] ==
          ["COAST_STOCK"] + ["COAST_SWIM", "COAST_TAKE"] * n + ["COAST_STOCK"], "Incomplete coast sequence")
    first, last = records(lines, "COAST_STOCK")
    previous = int(first["tick"])
    caught = set()
    assisted = 0
    for i, (swim, take) in enumerate(zip(swimmers, takes, strict=True)):
        uid = swim["mob"]
        check(uid in ids and uid not in caught and uid not in remaining and uid == take["mob"]
              and swim["spawn"] == "NATURAL" and swim["ai"] == "true" and swim["bucket"] == "false"
              and float(swim["hp"]) == 3.0, "Target was not an original live wild cod")
        caught.add(uid)
        seen, strike, tick = int(swim["since"]), int(swim["tick"]), int(take["tick"])
        movement = float(swim["move"])
        check(previous < seen and 10 <= strike - seen <= 100 and 9 <= tick - strike < 100
              and 120 <= int(swim["air"]) <= 300 and isfinite(movement) and movement >= .05
              and 0 <= float(swim["dist"]) <= 4.25 and .999 <= float(swim["strength"]) <= 1.0
              and int(swim["wear"]) == initial_wear + 2*i and int(take["wear"]) == initial_wear + 2*i + 2
              and int(take["total"]) == i+1 and take["assisted"] in ("false", "true")
              and 18 <= int(take["food"]) <= 20, "Weak, mistimed or unexplained catch")
        previous = tick
        assisted += int(take["assisted"] == "true")
    check(previous < int(last["tick"]), "Catch after the return")
    return assisted


def verify_coast(home, parent):
    home, parent = Path(home).resolve(), Path(parent).resolve()
    old, new = (p / "saves" / WORLD for p in (parent, home))
    check(home != parent and all(w.is_dir() and w.resolve() == w for w in (old, new)), "Expected isolated copies")
    lines = run.read(home / "qa.log").splitlines()
    check(any(s.startswith("FIELD_PASS ") for s in lines) and not any(s.startswith("FIELD_FAIL ") for s in lines)
          and any("All dimensions are saved" in s for s in lines), "Unclosed coast chapter")
    first, last = records(lines, "COAST_STOCK")
    n = int(first["goal"])
    required = coast_options(parent, n)
    properties = [s.strip('"') for s in run.read(home / "launch.args").splitlines()]
    check(sorted(s for s in properties if s.startswith(("-Dabsmod.thirdCod=", "-Dabsmod.thirdSchool="))) == required,
          "Changed saved school or catch target")
    ids = set(required[1].split("=")[1].split(","))
    a, before, initial = supplies(old)
    b, after, current = supplies(new)
    wear = before[PICK]["components"]["minecraft:damage"]
    assisted = coast_trace(lines, ids, saved_cod(new), n, wear)
    meal = after.get(MEAL, {}).get("count", 0)
    for data, row, event, count, extra in ((a, first, "before", 0, 0), (b, last, "after", n, meal)):
        check(row["event"] == event and int(row["cod"]) == count and int(row["meal"]) == extra
              and int(row["food"]) == data["foodLevel"] and int(row["free"]) == 36 - len(data["Inventory"])
              and int(row["goal"]) == n and int(row["school"]) == len(ids) and int(row["wear"]) == wear+2*count
              and int(row["xp"]) == data["XpTotal"] and int(row["diamonds"]) == 2
              and int(row["lapis"]) == before[LAPIS]["count"], "Wrong food, space or ore reserves")
    expected = dict(before)
    expected[PICK] = {"count": 1, "components": {"minecraft:damage": wear+2*n}}
    expected[COD] = {"count": n}
    if meal:
        expected[MEAL] = {"count": meal}
    check(a["UUID"] == b["UUID"] and 0 <= b["XpTotal"]-a["XpTotal"] <= 3*n
          and 0 <= meal <= n and after == expected, "Wrong costs, player, drops or experience")
    for name in ("souls", "growth"):
        path = Path("data") / ("absmod_blade_" + name + ".dat")
        check(read_player(old/path) == read_player(new/path), "Changed sword " + name)
    delta = {"killed": {COD: n}, "used": {PICK: n}, "picked_up": {COD: n, MEAL: meal},
             "mined": {}, "dropped": {}, "crafted": {}, "broken": {}}
    for k, amount in delta.items():
        key = "minecraft:" + k
        check(Counter(current.get(key, {})) == Counter(initial.get(key, {})) + Counter(amount), "Changed " + key)
    for key, amount in (("fish_caught", 0), ("deaths", 0), ("mob_kills", n), ("damage_dealt", 30*n)):
        check(current["minecraft:custom"].get("minecraft:"+key, 0) ==
              initial["minecraft:custom"].get("minecraft:"+key, 0) + amount, "Wrong " + key)
    for name in ["coast-bag", *(f"coast-swim-{i+1}" for i in range(n))]:
        with Image.open(home / "screenshots" / (name + ".png")) as image:
            check(image.size == (1080, 720), "Unexpected coast screenshot")
            image.verify()
    result = dict(cod=n, bone_meal=meal, wear=wear+2*n, xp=b["XpTotal"], food=b["foodLevel"],
                  free=36-len(b["Inventory"]), school=len(ids), assisted=assisted)
    print("COAST_VERIFIED", home.name, result)
    return result
