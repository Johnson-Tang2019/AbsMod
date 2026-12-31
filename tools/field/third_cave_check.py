"""Read-only audit of the two exposed veins and the associated survival stock movements."""
from collections import Counter
from pathlib import Path
from uuid import UUID

from PIL import Image
from field_nbt import read_player
from reopen import snapshot
from review import closed_files
from tray_wild_check import chunk, point, state
from verify import check, read_table, records
import run

WORLD = "absmod-supply-1798728008913"
SOUL = "5a3d361f-ec26-4c61-bc99-74fe3a622687"
PICK = "minecraft:iron_pickaxe"
DIAMOND, LAPIS = "minecraft:diamond", "minecraft:lapis_lazuli"
LOWER, UPPER = (-305, -28, 1568), (-315, 9, 1582)
DEEP, BLUE = "minecraft:deepslate_diamond_ore", "minecraft:lapis_ore"
AIR = "minecraft:air"
SITES = [
    ((-305, -28, 1569), LOWER, "north", DEEP, DIAMOND),
    ((-304, -28, 1568), LOWER, "west", DEEP, DIAMOND),
    *(((-315, y, z), UPPER, "south", BLUE, LAPIS) for z in (1581, 1580) for y in (10, 9)),
]
SHOTS = ("cave-diamond", "cave-lapis", "cave-ready")


def check_terrain(world, mined):
    """Use existing FULL chunks only. Confirm both ledges and the unmined parts of both veins."""
    check(mined == 0 or 4 <= mined <= 6, "Bad quantity of cave blocks")
    expected = {pos: AIR if i < mined else ore for i, (pos, _, _, ore, _) in enumerate(SITES)}
    expected.update({(x, y, z): DEEP for x, y, z in (
        (-304, -28, 1569), (-304, -29, 1569), (-305, -29, 1569), (-304, -29, 1568))})
    expected.update({(-316, y, z): BLUE for y in (9, 10) for z in (1580, 1581)})
    for (x, y, z), floor in ((LOWER, "minecraft:deepslate"), (UPPER, "minecraft:dirt")):
        expected.update({(x, y, z): AIR, (x, y + 1, z): AIR, (x, y - 1, z): floor})
    chunks = {}
    for pos, name in expected.items():
        key = pos[0] // 16, pos[2] // 16
        if key not in chunks:
            _, chunks[key] = chunk(world, pos)
        data = chunks[key]
        check(data["Status"] == "minecraft:full" and state(data, pos)["Name"] == name,
              f"Unexpected cave terrain {pos}, expected {name}")


def stock(player):
    slots = {r["Slot"]: r for r in player["Inventory"]}
    check(len(slots) == len(player["Inventory"]) and all(r["count"] > 0 for r in slots.values()),
          "Repeated or empty inventory entry")
    return slots


def preflight_cave(parent):
    """Call after verifying the sealed 0.53 recheck and before copying its save."""
    parent = Path(parent).resolve()
    info = read_table(parent / "seal.json")
    original = parent / "saves" / WORLD
    check(info["part"] == "recheck53" and info["world"] == WORLD
          and snapshot(original) == info["world_files"], "Not the intact paid campaign")
    check_terrain(original, 0)
    player = read_player(closed_files(original)[1])
    slots = stock(player)
    check(player["XpTotal"] == 28 and player["playerGameType"] == 0 and player["SelectedItemSlot"] == 6
          and 5 not in slots and slots[14] == {"Slot": 14, "id": PICK, "count": 1, "components": {"minecraft:damage": 24}}
          and slots[6]["id"] == "absmod:meow_blade_stage_2"
          and slots[6]["components"]["absmod:blade_soul"]["soul_id"] == UUID(SOUL).bytes
          and not any(s["id"] in (DIAMOND, LAPIS) for s in slots.values()), "Unexpected cave starting inventory")
    return original


def sequence(lines):
    """Derive a ledger from confirmed breaks. Reject additional mining after reaching the cost."""
    aims = records(lines, "CAVE_AIM")
    keys = records(lines, "CAVE_KEY")
    breaks = records(lines, "CAVE_BREAK")
    takes = records(lines, "CAVE_TAKE")
    done, = records(lines, "CAVE_DONE")
    count = len(aims)
    check(count == int(done["mined"]) == len(breaks) == len(takes) and 4 <= count <= len(SITES)
          and len(keys) == 2 * count, "Unexpected cave mining length")
    names = [s.split(" ", 1)[0] for s in lines if s.startswith("CAVE_")]
    check(names == ["CAVE_AIM", "CAVE_KEY", "CAVE_BREAK", "CAVE_KEY", "CAVE_TAKE"] * count + ["CAVE_DONE"],
          "Missing or out-of-order client input")
    balance = Counter()
    tick = assisted = 0
    xp = 28
    for i, (aim, brk, take) in enumerate(zip(aims, breaks, takes, strict=True)):
        pos, feet, face, ore, item = SITES[i]
        hold, release = keys[i * 2:i * 2 + 2]
        check(all(point(r["pos"]) == pos for r in (aim, hold, brk, release, take))
              and point(aim["feet"]) == feet and aim["face"] == face and aim["ore"] == ore
              and (hold["down"], release["down"]) == ("true", "false")
              and take["item"] == item, "Unexpected mining target or key state")
        start, stop, pickup = map(int, (aim["tick"], brk["tick"], take["tick"]))
        check(tick < start < stop < pickup and (20 if i < 2 else 13) <= stop - start < 110
              and pickup - stop >= 30, "Invalid mining or pickup timing")
        tick = pickup
        gained = int(take["gained"])
        check(int(aim["before"]) == balance[item] and int(aim["wear"]) == 24 + i
              and int(take["wear"]) == 25 + i and 0 <= int(take["assisted"]) <= gained
              and (gained == 1 if i < 2 else balance[item] < 16 and 4 <= gained <= 9),
              "Wrong survival roll, wear or excess mining")
        balance[item] += gained
        assisted += int(take["assisted"])
        check(int(take["total"]) == balance[item] and int(take["xp"]) >= xp, "Broken mining ledger")
        xp = int(take["xp"])
    check(int(done["diamonds"]) == balance[DIAMOND] == 2 and int(done["lapis"]) == balance[LAPIS] >= 16
          and int(done["tick"]) > tick and int(done["wear"]) == 24 + count
          and 28 < int(done["xp"]) <= 28 + 14 + 5 * (count - 2) and xp <= int(done["xp"]),
          "Mining totals or experience")
    return dict(diamonds=2, lapis=balance[LAPIS], mined=count, wear=24+count, xp=int(done["xp"]), assisted=assisted)


def stacks(player):
    """Compare whole stacks, excluding their inventory slot number after vanilla hotbar selection."""
    result = {}
    for row in stock(player).values():
        entry = {k: v for k, v in row.items() if k != "Slot"}
        key = entry.pop("id")
        check(key not in result, "Repeated campaign item " + key)
        result[key] = entry
    return result


def cave_stats(original, after, totals):
    before, current = (read_table(path)["stats"] for path in (original, after))
    expected = {"mined": {DEEP: 2, BLUE: totals["mined"] - 2}, "picked_up": {DIAMOND: 2, LAPIS: totals["lapis"]},
                "used": {PICK: totals["mined"]}, "broken": {}, "dropped": {}, "crafted": {}, "killed": {}}
    for name, delta in expected.items():
        stat = "minecraft:" + name
        check(Counter(current.get(stat, {})) == Counter(before.get(stat, {})) + Counter(delta), "Wrong " + stat)
    for key in ("deaths", "fish_caught", "mob_kills", "drop"):
        stat = "minecraft:" + key
        check(current["minecraft:custom"].get(stat, 0) == before["minecraft:custom"].get(stat, 0),
              "Unexpected " + stat)


def verify_cave(home, parent):
    """Audit a single closed cave chapter. The caller handles CLI, binary manifests and source ancestry."""
    home, parent = Path(home).resolve(), Path(parent).resolve()
    original = preflight_cave(parent)
    world = home / "saves" / WORLD
    check(world != original and world.resolve() == world, "Expected isolated save copy")
    lines = run.read(home / "qa.log").splitlines()
    check(any(s.startswith("FIELD_PASS ") for s in lines) and not any(s.startswith("FIELD_FAIL ") for s in lines)
          and any("All dimensions are saved" in s for s in lines), "Unclosed cave chapter")
    totals = sequence(lines)
    check_terrain(world, totals["mined"])
    _, old_file, _, _, old_stats = closed_files(original)
    level_file, player_file, _, _, stats = closed_files(world)
    old, new = read_player(old_file), read_player(player_file)
    level = read_player(level_file, 64 << 20)["Data"]
    check(old["UUID"] == new["UUID"] == level["Player"]["UUID"] and new["Inventory"] == level["Player"]["Inventory"]
          and new["playerGameType"] == 0 and new["SelectedItemSlot"] == 6
          and new["XpTotal"] == level["Player"]["XpTotal"] == totals["xp"],
          "Player identity, survival or duplicate inventory copy")
    expected = stacks(old)
    expected[PICK]["components"] = {"minecraft:damage": totals["wear"]}
    expected.update({DIAMOND: {"count": 2}, LAPIS: {"count": totals["lapis"]}})
    check(stacks(new) == expected, "Changed original gear or wrong received stock")
    cave_stats(old_stats, stats, totals)
    for suffix in ("souls", "growth"):
        path = Path("data") / ("absmod_blade_" + suffix + ".dat")
        check(read_player(world / path) == read_player(original / path), "Changed blade " + suffix)
    identity = records(lines, "PATH_SOUL")
    check(len(identity) == 2 and all(s["soul"] == SOUL and s["revision"] == "399" and s["stage"] == "2"
          and s["bond"] == "10" and s["form"] == "sword" for s in identity), "Changed blade identity")
    for name in SHOTS:
        with Image.open(home / "screenshots" / (name + ".png")) as picture:
            check(picture.size == (1080, 720), "Unexpected cave screenshot resolution")
            picture.verify()
    print("CAVE_VERIFIED", home.name, totals)
    return totals
