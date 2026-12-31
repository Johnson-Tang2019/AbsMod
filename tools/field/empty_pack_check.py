"""Audit a closed empty-pack run without opening or repairing any Minecraft world."""
from collections import Counter
import re
import struct
from uuid import UUID

from PIL import Image
from echo_journal_save import folder
from field_nbt import read_player
from empty_backup import verify_transition
from empty_upgrade import CURRENT, STAGES, check_migration
from reopen import snapshot
from review import closed_files
import run
from tray_wild_check import chunk, geology, state
from verify import check, profile, read_table, records

BASE = run.ROOT / "build/season52/empty-pack"
ARCHIVE = run.ROOT / "build/season51/trail-run/sessions"
BASELINE = "0ebb75531946e36c49452b9206690be30cea34a1bd13d7e28c6684851887e6da"
ORDER = ("gather", "ore", "blossom", "coast", "feather", "spring", "seed", "heart", "blade",
         "friends", "company", "dawn", "walk1", "walk2", "walk3", "upgrade", "reload")
NEXT = {name: set(ORDER[i + 1:i + 2]) for i, name in enumerate(ORDER)}
NEXT["company"].add("blocked")
NEXT["reload"].update(("migrate", "restore"))
NEXT.update(blocked=set(), migrate={"recheck", "migrate53"}, restore=set(), recheck={"migrate53"},
            migrate53={"recheck53"}, recheck53=set())
REPLAYS = {"migrate", "restore", "recheck", *STAGES}
BOND = {"company": 4, "blocked": 4, "dawn": 7, "walk1": 8, "walk2": 9, "walk3": 10,
        "upgrade": 10, "reload": 10, **dict.fromkeys(REPLAYS, 10)}
GEM = (-338, 19, 1496)
MOTHER = (-338, 18, 1496)
POOL = (-326, 83, 1511)
TRAYS = ((-326, 84, 1510), (-327, 84, 1511))


def phase(part):
    """Reuse the real workbench gesture on each copied, paid blade."""
    return "reload" if part in REPLAYS else part


def ancestry(home):
    branches = []
    seen = set()
    while True:
        check(home.parent in (BASE, ARCHIVE, CURRENT) and home == folder(home.parent, home.name)
              and home not in seen and len(seen) < len(NEXT), "Invalid or cyclic source")
        seen.add(home)
        info = read_table(home / "seal.json")
        check(re.fullmatch("absmod-supply-[0-9]{13}", info["world"]), "Unknown world")
        if home.parent == ARCHIVE and info["part"] == "fishing":
            # The early fixture named its melee shoreline collection phase "fishing".
            info["part"] = "coast"
        check(info["part"] in NEXT and info["files"], "Unknown or empty session")
        check((home.parent == CURRENT) == (info["part"] in STAGES), "Unexpected campaign directory")
        for key, expected in info["files"].items():
            p = home / key
            check(p.resolve().is_relative_to(home) and p.is_file() and run.digest(p) == expected, "Changed " + key)
        check(snapshot(home / "saves" / info["world"]) == info["world_files"], "Closed save changed")
        pack = read_table(home / "profile.json")
        # The seal loop just hashed every archived JAR. Re-list the folder to catch unsealed additions.
        actual = {p.name: info["files"].get("mods/" + p.name) for p in (home / "mods").glob("*.jar")}
        check(profile(home, None) and pack == actual, "Different game files")
        if home.parent == ARCHIVE:
            check(pack.get("absmod-neoforge-0.51.0+1.21.1.jar") == BASELINE, "Different 0.51 baseline")
        if branches:
            child, config = branches[-1]
            origin = read_table(child / "origin.json")
            check(origin["files"] == info["world_files"] and origin["source"] == home.name
                  and config["world"] == info["world"] and config["part"] in NEXT[info["part"]], "Invalid checkpoint")
            verify_transition(child, config, home, info, BASE)
            if config["part"] in STAGES:
                check_migration(child, config, home, info)
            if config["part"] not in ("migrate", "migrate53"):
                check(read_table(child / "profile.json") == pack, "Unexpected update during a chapter")
        branches.append((home, info))
        if "source" not in info:
            check(info["part"] == "gather" and info["world"].endswith(home.name), "Missing world origin")
            return branches[::-1]
        parent = BASE if info["part"] == "migrate53" else ARCHIVE if info.get("archive51") else home.parent
        home = folder(parent, info["source"])


def progress(home, team_file, player_file, uid, age):
    team = read_table(team_file)
    check(UUID(team["uuid"]) == uid, "Different FTB team")
    personal = read_table(player_file)
    chapter = read_table(home / "quest-input/chapters/absmod_progression.snbt")
    ids = {task["advancement"]: (task["id"], quest["id"]) for quest in chapter["quests"]
           for task in quest["tasks"] if task.get("type") == "advancement"}
    expected = {"seed": ("spring_tray/seed", "spring_tray/chime", "spring_tray/harvest"),
                "heart": ("normal_stage_1", "resonance"), "company": ("manifest", "bond"),
                "upgrade": ("normal_stage_2",)}
    for phase, keys in expected.items():
        for key in keys:
            name = "absmod:progression/" + key
            task, quest = ids[name]
            done = age >= ORDER.index(phase)
            check(bool(personal.get(name, {}).get("done")) == done
                  and team.get("task_progress", {}).get(task, 0) == int(done)
                  and all((team.get("completed", {}).get(code, 0) > 0) == done for code in (task, quest)),
                  "Unexpected progression " + key)
    check(not any(k.startswith("absmod:progression/spring_fishing/") and v["done"]
                  for k, v in personal.items()), "Melee granted rod credit")


def materials(world, home, age, bag, part, rows, stats):
    def reached(phase):
        return age >= ORDER.index(phase)

    mined = stats["minecraft:mined"]
    picked = stats["minecraft:picked_up"]
    made = stats["minecraft:crafted"]
    check(mined["minecraft:amethyst_cluster"] == 1 and picked["minecraft:amethyst_shard"] == 4,
          "Unexpected external shard supply")
    if part == "gather":
        rock = read_player(home / "geode.nbt", 8 << 20)
        after = chunk(world, GEM)[1]
        check(all(geology(rock, GEM).values()) and state(rock, GEM)["Name"] == "minecraft:amethyst_cluster"
              and state(rock, MOTHER)["Name"] == state(after, MOTHER)["Name"] == "minecraft:budding_amethyst"
              and state(after, GEM)["Name"] == "minecraft:air", "Wrong natural geode")
    if reached("ore"):
        check(mined["minecraft:calcite"] == 5 and picked["minecraft:diamond"] == 2
              and made["minecraft:copper_ingot"] == 13 and made["minecraft:gold_ingot"] == 1
              and made["minecraft:iron_ingot"] == 6, "Missing mined supplies")
    if reached("blossom"):
        check(mined["minecraft:cherry_leaves"] >= 1 and picked["absmod:fragrant_cherry_blossom"] >= 1
              and made["absmod:blossom_spring_stone"] == 1 and made["absmod:spring_crystal_tray"] == 2,
              "Missing heater or trays")
    if reached("spring"):
        terrain = chunk(world, POOL)[1]
        check(state(terrain, (-326, 82, 1511))["Name"] == "absmod:blossom_spring_stone"
              and state(terrain, POOL) == {"Name": "minecraft:water", "Properties": {"level": "0"}},
              "Heat source lost")
        for point in TRAYS:
            slot = state(terrain, point)
            check(slot["Name"] == "absmod:spring_crystal_tray" and slot["Properties"]["notes"] == "0"
                  and int(slot["Properties"]["age"]) in ((1, 2, 3) if reached("seed") else (0,)), "Invalid tray")
    if reached("feather"):
        brush, = [row for row in rows if row["id"] == "minecraft:brush"]
        check(brush.get("components", {}).get("minecraft:damage", 0) == (3 if reached("seed") else 0),
              "Wrong brush wear")
    if reached("heart"):
        check(made["absmod:resonance_heart"] == made["minecraft:diamond_sword"] == made["absmod:meow_blade"] == 1
              and bag["absmod:resonance_heart"] == 1, "Wrong forge count")
    shards = (0 if reached("upgrade") else 8 if reached("blade") else 2 if reached("heart")
              else 10 if reached("seed") else 4)
    copper = (0 if reached("upgrade") else 8 if reached("feather") else 9 if reached("blossom")
              else 13 if reached("ore") else 0)
    fished = 3 if reached("friends") else 2 if reached("coast") else 0
    paid = sum(reached(k) for k in ("heart", "company", "dawn"))
    check((bag["minecraft:amethyst_shard"], bag["minecraft:copper_ingot"], bag["minecraft:cod"])
          == (shards, copper, fished - paid), f"Wrong material ledger for {part}")
    check(stats.get("minecraft:killed", {}).get("minecraft:cod", 0) == picked.get("minecraft:cod", 0) == fished
          and not stats["minecraft:custom"].get("minecraft:fish_caught"), "Wrong fish source")


def identity(world, uid, part, inventory, protocol, clock, previous):
    tier = 2 if phase(part) in ("upgrade", "reload") else 1
    soul, = read_player(world / "data/absmod_blade_souls.dat")["data"]["records"]
    day, = read_player(world / "data/absmod_blade_growth.dat")["data"]["days"]
    ref = UUID(bytes=soul["soul_id"])
    bond, = struct.unpack(">d", soul["affection"])
    blade, = [r for r in inventory if r["id"].startswith(("absmod:meow_blade", "absmod:spectral_"))]
    check(blade["id"] == ("absmod:meow_blade" if tier == 1 else "absmod:meow_blade_stage_2") and blade["count"] == 1
          and not blade["components"].get("minecraft:damage")
          and blade["components"]["absmod:blade_soul"]["soul_id"] == ref.bytes == day["soul"]
          and soul["owner_id"] == uid.bytes and soul["route"] == "normal" and soul["form"] == "sword"
          and soul["stage"] == tier and bond == BOND[part], "Wrong sword on disk")
    check(day["day"] == clock // 24000 and day["talked"] == day["gifted"] == 1
          and not day["targets"] and not day.get("bathed") and not day["combat"] and not day["hits"]
          and day["follow"] == (1 if part in ("company", "blocked") else bond - 7), "Unexpected daily credit")
    ids = records(protocol, "PATH_SOUL")
    check(ids and all(row["soul"] == str(ref) for row in ids)
          and int(ids[-1]["bond"]) == bond and ids[-1]["form"] == "sword"
          and int(ids[-1]["stage"]) == tier and int(ids[-1]["revision"]) == soul["revision"], "Tracking lost")
    if previous:
        check(previous[0] == ref, "Changed sword identity")
    if part in ("company", "dawn"):
        expected = [(0, 2), (1, 2), (3, 1), (3, 1), (4, 1), (4, 1)] if part == "company" else [(4, 1), (4, 1), (5, 1), (7, 0), (7, 0)]
        check([(int(r["bond"]), int(r["cod"])) for r in ids] == expected, "Unexpected daily gift")
    if part.startswith("walk") or part == "company":
        readings = records(protocol, "PATH_WALK")
        elapsed = int(readings[-1]["tick"]) - int(readings[0]["tick"])
        wall = int(readings[-1]["wall"]) - int(readings[0]["wall"])
        check(len(readings) >= 10 and int(readings[-1]["bond"]) == bond
              and int(readings[-1]["credits"]) == day["follow"]
              and all(0 <= float(r["range"]) < 16 for r in readings)
              and 5600 <= elapsed < 7200 and wall >= 275000 and float(readings[-1]["total"]) > 1100,
              "Missing ordinary movement")
    if phase(part) in ("blocked", "upgrade", "reload"):
        pay = part == "upgrade"
        rows = records(protocol, "PATH_WORKSHOP")
        clicks = records(protocol, "PATH_BUTTON")
        check([r["enabled"] for r in clicks] == (["true", "false"] if pay else ["false"])
              and [r["paid"] for r in rows] == (["false", "true", "true"] if pay else ["false", "false"])
              and previous[1] + int(pay) == soul["revision"]
              and all(UUID(r["soul"]) == ref and int(r["bond"]) == bond
                      and int(r["gems"]) == int(r["copper"]) == (8 if r["tier"] == "1" else 0) for r in rows),
              "Unexpected workshop transfer")
    return ref, soul["revision"]


def verify(home):
    trail = ancestry(home)
    previous = None
    clock = 0
    owner = None
    screens = 0
    wall = 0
    for root, info in trail:
        world = root / "saves" / info["world"]
        part = info["part"]
        age = ORDER.index("company" if part == "blocked" else phase(part))
        level, player_file, team_file, goals_file, stat_file = closed_files(world)
        data = read_player(level, 64 << 20)["Data"]
        player = read_player(player_file)
        uid = UUID(player_file.stem)
        check(player["UUID"] == data["Player"]["UUID"] == uid.bytes and (owner is None or owner == uid)
              and player["Inventory"] == data["Player"]["Inventory"] and not player["playerGameType"]
              and player["XpTotal"] == data["Player"]["XpTotal"], "Changed survival owner or inventory")
        owner = uid
        gen = data["WorldGenSettings"]
        generator = gen["dimensions"]["minecraft:overworld"]["generator"]
        rules = data["GameRules"]
        check(data["LevelName"] == info["world"] and data["GameType"] == data["allowCommands"] == data["Difficulty"] == 0
              and gen["seed"] == 18744 and gen["generate_features"] and not gen["bonus_chest"]
              and generator["type"] == "minecraft:noise" and generator["settings"] == "minecraft:overworld"
              and all(rules[k] == "true" for k in ("doDaylightCycle", "doMobSpawning", "doMobLoot"))
              and rules["randomTickSpeed"] == "3", "Not a normal Peaceful world")
        protocol = run.read(root / "qa.log").splitlines()
        start, = records(protocol, "PATH_START")
        end, = records(protocol, "PATH_END")
        check(records(protocol, "FIELD_PASS") and not records(protocol, "FIELD_FAIL")
              and any("All dimensions are saved" in l for l in protocol)
              and clock < int(start["tick"]) == int(start["day"]) < int(end["tick"]) == int(end["day"])
              <= data["Time"] == data["DayTime"] and UUID(start["player"]) == uid
              and start["empty"] == ("true" if part == "gather" else "false")
              and int(end["xp"]) == player["XpTotal"], "Broken journey time or player")
        clock = data["Time"]
        wall += info["elapsed"]
        if part == "gather":
            check(start["xp"] == "0", "Initial XP")
        stats = read_table(stat_file)["stats"]
        rows = player["Inventory"]
        check(len({r["Slot"] for r in rows}) == len(rows) and not stats["minecraft:custom"].get("minecraft:deaths"),
              "Duplicate slots or death")
        bag = Counter()
        for row in rows:
            check(row["count"] > 0, "Invalid stack")
            bag[row["id"]] += row["count"]
        materials(world, root, age, bag, part, rows, stats)
        progress(root, team_file, goals_file, uid, age)
        if part in BOND:
            previous = identity(world, uid, part, rows, protocol, clock, previous)
        for path in (root / "screenshots").glob("*.png"):
            with Image.open(path) as image:
                check(image.size == (1080, 720), "Unexpected screenshot size")
                image.verify()
            screens += 1
        print("EMPTY_STEP", part, root.name, "tick", clock, "xp", player["XpTotal"], "bond", BOND.get(part, 0))
    print("EMPTY_PASS", home.name, "chapters", len(trail), "screens", screens, "wall", round(wall, 1),
          "clock", clock, "soul", str(previous[0]) if previous else "-")
    return trail[-1][1]
