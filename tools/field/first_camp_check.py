"""Read a closed post-hunt camp, matching mine, recipe and kill evidence to both player saves."""

from collections import Counter
import re
from uuid import UUID

from field_nbt import read_player
from reopen import snapshot
import run
from verify import check, profile, read_table, records


STAFF = "absmod:blossom_staff"
BLADE = "absmod:meow_blade"
PICK = "minecraft:iron_pickaxe"
MASTERY = "absmod:weapon_mastery"


def check_starters(base, world):
    """Compare independently saved progress with this session's quest definitions, including locked entries."""
    personal, = (world / "advancements").glob("*.json")
    team, = (world / "ftbquests").glob("*.snbt")
    personal, team = read_table(personal), read_table(team)
    quests = read_table(base / "config/ftbquests/quests/chapters/absmod_progression.snbt")["quests"]
    for name in ("root", "blossom_staff", "resonance", "cherry_crystal", "rose_vein", "rose_alloy"):
        key = "absmod:progression/" + name
        check(personal[key]["done"], "Missing survival advancement " + name)
        quest, = (quest for quest in quests if any(task.get("advancement") == key for task in quest["tasks"]))
        task, = quest["tasks"]
        done = bool(team["completed"].get(quest["id"]))
        check(bool(team["completed"].get(task["id"])) == done
              and team["task_progress"].get(task["id"], 0) == int(done), "FTB state mismatch " + name)
        if not done:
            check(name == "rose_alloy" and quest.get("dependencies") == ["0D575533E7E4BE32"]
                  and not team["completed"].get("0D575533E7E4BE32"), "Unexpected FTB gap " + name)
            print("CAMP_QUEST_LOCKED", key, quest["id"], "prerequisite", quest["dependencies"][0])
        else:
            if name == "rose_alloy" and base.parent.name == "forage":
                check(team["completed"][task["id"]] <= team["completed"]["56D0715C220000C9"],
                      "Rose ingot quest still pending at the opal sample")
            print("CAMP_QUEST_DONE", key, quest["id"])


def player_data(world, seed):
    save, = (world / "playerdata").glob("*.dat")
    owner = UUID(save.stem)
    saved = read_player(save)
    level = read_player(world / "level.dat", 64 << 20)["Data"]
    embedded = level["Player"]
    opts = level["WorldGenSettings"]
    check(opts["seed"] == seed and opts["generate_features"] and not opts["bonus_chest"]
          and not level["GameType"] and not level["allowCommands"], "Unexpected survival world")
    for player in (saved, embedded):
        check(player["UUID"] == owner.bytes and not player["playerGameType"] and not player["abilities"]["invulnerable"],
              "Unexpected owner or game mode")
    check(all(saved[k] == embedded[k] for k in ("Inventory", "XpLevel", "XpTotal", "Health")), "Player copies differ")
    stats = read_table(world / "stats" / (save.stem + ".json"))["stats"]
    check(not stats["minecraft:custom"].get("minecraft:deaths", 0), "Unexpected death")
    return saved, embedded, stats


def field(player):
    return player.get("NeoForgeData", {}).get("PlayerPersisted", {}).get("absmod:homecoming")


def counts(player):
    bag = Counter()
    for slot in player["Inventory"]:
        bag[slot["id"]] += slot["count"]
    return bag


def parts(player, item):
    record, = (slot for slot in player["Inventory"] if slot["id"] == item)
    check(record["count"] == 1, "Stacked unique item")
    return record.get("components", {})


def check_harvest(lines, delta):
    sites = {}
    for line in lines:
        if line.startswith("SUPPLY_SURVEY block="):
            block = line.split()[1].split("=")[1]
            sites[block] = set(re.findall(r"x=(-?\d+), y=(-?\d+), z=(-?\d+)", line.split(" found=")[1]))
    seen = set()
    mined = records(lines, "SUPPLY_BREAK")
    check(mined and Counter(row["block"] for row in mined) == delta("mined"), "Unexplained mining")
    acquired = Counter()
    for row in mined:
        where = tuple(row[k] for k in ("x", "y", "z"))
        check(where not in seen, "Repeated source block")
        seen.add(where)
        if row["block"] != row["goal"]:
            continue
        check(where in sites[row["block"]] and int(row["gained"]) > 0, "Not from pre-mining survey")
        check(row["tool"] == ("minecraft:air" if row["item"] == "minecraft:pink_petals" else PICK), "Wrong tool")
        acquired[row["item"]] += int(row["gained"])
    required = {"absmod:dawn_opal": 1, "minecraft:redstone": 4, "minecraft:diamond": 2,
                "minecraft:pink_petals": 1, "minecraft:amethyst_shard": 4}
    check(set(acquired) == required.keys(), "Unexpected harvested types")
    for item, minimum in required.items():
        check(acquired[item] >= minimum and acquired[item] == delta("picked_up")[item], "Drop mismatch for " + item)
    return acquired


def check_tasks(world, deep):
    goals, = (world / "advancements").glob("*.json")
    team, = (world / "ftbquests").glob("*.snbt")
    personal, ftb = read_table(goals), read_table(team)
    check(personal["minecraft:adventure/sleep_in_bed"]["done"], "No Sweet Dreams advancement")
    for part, suffix, expected in (("sample", "C9", True), ("victory", "CA", False),
                                   ("picnic", "CB", False), ("deep", "CC", deep)):
        check(bool(personal.get("absmod:progression/homecoming/" + part, {}).get("done")) == expected, part)
        for prefix in ("56D0715C110000", "56D0715C220000"):
            check(bool(ftb["completed"].get(prefix + suffix, 0)) == expected, "Quest " + suffix)
        check(ftb["task_progress"].get("56D0715C220000" + suffix, 0) == int(expected), "Task " + suffix)


def check_forage(previous, base, jar):
    origin = read_table(base / "origin.json")
    original, = (previous / "saves").glob("absmod-supply-*")
    world = base / "saves" / original.name
    check(snapshot(original) == origin["files"] and world.resolve() == world, "Invalid source world")
    profile(base, None)
    check(read_table(previous / "profile.json") == read_table(base / "profile.json")
          and run.digest(jar) == run.digest(base / "mods" / jar.name), "Different release")
    log = run.read(base / "qa.log")
    check("FIELD_PASS forage" in log and "FIELD_FAIL" not in log, "Incomplete field run")
    lines = log.splitlines()
    start, = records(lines, "CAMP_START")
    sample, = records(lines, "CAMP_SAMPLE")
    end, = records(lines, "CAMP_END")
    before, _, stats0 = player_data(original, origin["seed"])
    after, embedded, stats1 = player_data(world, origin["seed"])

    def delta(name):
        before_stats = Counter(stats0.get("minecraft:" + name, {}))
        after_stats = Counter(stats1.get("minecraft:" + name, {}))
        if name == "custom":
            # A successful night in bed resets this timer, unlike cumulative statistics.
            timer = "minecraft:time_since_rest"
            check(0 < after_stats.pop(timer) < before_stats.pop(timer), "Expected rest timer to restart")
        check(after_stats >= before_stats, "Stats decreased in " + name)
        return after_stats - before_stats

    village, = records(lines, "CAMP_VILLAGE")
    sleep, = records(lines, "CAMP_SLEEP")
    wake, = records(lines, "CAMP_WAKE")
    bed, = re.findall(r"(?m)^CAMP_SLEEP .+ bed=BlockPos\{x=(-?\d+), y=(-?\d+), z=(-?\d+)}", log)
    check(int(village["beds"]) > 0 and int(sleep["time"]) % 24000 >= 12500
          and int(wake["time"]) % 24000 < 150 and int(wake["duration"]) >= 99
          and int(wake["tick"]) - int(sleep["tick"]) == int(wake["duration"])
          and delta("custom")["minecraft:sleep_in_bed"] == 1
          and tuple(after["Spawn" + axis] for axis in "XYZ") == tuple(map(int, bed)),
          "No actual overnight sleep at this generated bed")
    weapon = parts(before, STAFF)
    mark = weapon[MASTERY]
    check(parts(after, STAFF) == weapon and mark["kills"] == mark["points"] == 33 and mark["rank"] == 3
          and start["id"] == sample["id"] == end["id"] == str(UUID(bytes=mark["id"]))
          and sample["slot"] == "40" and sample["role"] == end["role"] == "STAFF" and end["stage"] == "1",
          "Wrong staff or progression")
    trip = field(after)
    check(not field(before) and trip == field(embedded) and trip["owner"] == after["UUID"]
          and trip["weapon"] == mark["id"] and trip["role"] == "staff" and trip["completions"] == 0
          and "won" not in trip and trip["started"] > int(start["tick"]), "Invalid sample checkpoint")
    acquired = check_harvest(lines, delta)
    fish = {r["mob"]: r for r in records(lines, "CAMP_FISH")}
    attack, = records(lines, "CAMP_STRIKE")
    caught, = records(lines, "CAMP_CATCH")
    source = fish[attack["mob"]]
    check(source["spawn"] == "NATURAL" and source["ai"] == "true" and source["hp"] == source["max"]
          and attack["mob"] == caught["mob"] and attack["tool"] == PICK and float(attack["hp"]) == 0
          and delta("killed") == {"minecraft:cod": 1} and delta("picked_up")["minecraft:cod"] == 1, "Cod source")
    check(delta("crafted") == {"minecraft:pink_dye": 1, "minecraft:diamond_sword": 1, BLADE: 1}, "Unexpected craft")
    initial, final = counts(before), counts(after)
    payment = Counter({"minecraft:diamond": 2, "minecraft:stick": 1, "minecraft:pink_petals": 1,
                       "minecraft:amethyst_shard": 4})
    for item in set(acquired) | set(payment) | {"minecraft:cod", "minecraft:pink_dye", "minecraft:diamond_sword",
                                                STAFF, "absmod:resonance_heart"}:
        check(initial[item] + acquired[item] - payment[item] == final[item], "Resource change for " + item)
    check(not initial[BLADE] and final[BLADE] == 1 and MASTERY not in parts(after, BLADE), "Blade unexpectedly trained")
    deep = bool(delta("mined")["absmod:deepslate_dawn_opal_ore"])
    check_tasks(world, deep)
    print("CAMP_ORIGINAL", start["id"], "stage", end["stage"], "roles", STAFF, BLADE, "drops", dict(acquired),
          "cod", attack["mob"], "deep", deep)
