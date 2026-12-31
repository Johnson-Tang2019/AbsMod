"""Cross-check the second-stage shore and companionship traces against closed Java saves."""
from collections import Counter
from pathlib import Path
import re
import struct
from uuid import UUID

from PIL import Image
from field_nbt import read_player
from review import closed_files
from tray_wild_check import chunk, state
from verify import check, read_table, records
import run


SOUL = UUID("5a3d361f-ec26-4c61-bc99-74fe3a622687")
POOL = (-326, 83, 1511)
EAST = (-325, 83, 1511)
SOUTH = (-326, 84, 1512)
SIDES = ((-325, 83, 1510), (-324, 83, 1511), (-325, 83, 1512))
TRAYS = ((-326, 84, 1510), (-327, 84, 1511))
SHELTER = ((-324, 84, 1511), (-324, 85, 1511), (-325, 85, 1511))
SAND = (-388, 63, 1463)
SEA = (-389, 62, 1463)
WOOD = "minecraft:cherry_planks"
COD = "minecraft:cod"
SHARD = "minecraft:amethyst_shard"
WATER = {"Name": "minecraft:water", "Properties": {"level": "0"}}
BATHS = {
    "blossom_bath": ("4EF1F46E453A04C0", "4EC12E877A6B9481"),
    "spirit_bath": ("42096E181CFBCBFF", "4565BF284D5262AF"),
}


def _xyz(line, name):
    hit = re.search(rf"\b{name}=(-?\d+),\s*(-?\d+),\s*(-?\d+)(?:\s|$)", line)
    check(hit, "Bad position in " + line)
    return tuple(map(int, hit.groups()))


def _selected(rows, prefix):
    return [line for line in rows if line.startswith(prefix + " ")]


def _truth(flag):
    return "true" if flag else "false"


def _inventory(player):
    rows = player["Inventory"]
    check(len({r["Slot"] for r in rows}) == len(rows)
          and all(0 <= r["Slot"] < 36 and r["count"] > 0 for r in rows), "Invalid slot or equipment")
    bag = Counter()
    for r in rows:
        bag[r["id"]] += r["count"]
    return bag


class _Save:
    def __init__(self, home):
        self.home = Path(home).resolve()
        self.world, = (self.home / "saves").glob("absmod-supply-*")
        check(re.fullmatch("absmod-supply-[0-9]{13}", self.world.name)
              and self.world.resolve() == self.world, "Unexpected campaign world")
        level, player, team, journal, stats = closed_files(self.world)
        data = read_player(level, 64 << 20)["Data"]
        self.clock = data["Time"]
        self.owner = UUID(player.stem)
        self.player = read_player(player)
        self.bag = _inventory(self.player)
        self.xp = self.player["XpTotal"]
        self.ftb = read_table(team)
        self.journal = read_table(journal)
        self.stats = read_table(stats)["stats"]
        self.terrain = chunk(self.world, POOL)[1]
        self.soul, = read_player(self.world / "data/absmod_blade_souls.dat")["data"]["records"]
        self.day, = read_player(self.world / "data/absmod_blade_growth.dat")["data"]["days"]
        self.bond, = struct.unpack(">d", self.soul["affection"])
        self.revision = self.soul["revision"]
        blade, = [s for s in self.player["Inventory"] if s["id"].startswith(("absmod:meow_blade", "absmod:spectral_"))]
        check(data["LevelName"] == self.world.name and data["DayTime"] == self.clock
              and data["WorldGenSettings"]["seed"] == 18744 and data["Difficulty"] == 0
              and data["GameType"] == data["allowCommands"] == self.player["playerGameType"] == 0
              and self.player["Dimension"] == "minecraft:overworld"
              and all(data["GameRules"][k] == "true" for k in ("doDaylightCycle", "doMobSpawning", "doMobLoot"))
              and all(self.player[k] == data["Player"][k] for k in ("UUID", "Inventory", "XpTotal"))
              and self.player["UUID"] == self.owner.bytes == self.soul["owner_id"]
              and UUID(self.ftb["uuid"]) == self.owner and not self.stat("custom", "deaths"),
              "World, survival owner or inventory mismatch")
        check(blade["id"] == "absmod:meow_blade_stage_2" and blade["count"] == 1
              and blade["components"]["absmod:blade_soul"]["soul_id"] == self.soul["soul_id"]
              == self.day["soul"] == SOUL.bytes and self.soul["stage"] == 2
              and self.soul["route"] == "normal" and self.soul["form"] == "sword"
              and not self.soul.get("carrier") and self.bond.is_integer() and 10 <= self.bond <= 25
              and self.day["day"] <= self.clock // 24000 and not self.day["targets"]
              and self.day["hits"] == self.day["combat"] == 0, "Closed sword identity or growth ledger mismatch")
        self.bond = int(self.bond)
        self.grid()

    def stat(self, group, name):
        return self.stats.get("minecraft:" + group, {}).get("minecraft:" + name, 0)

    def block(self, pos):
        return state(self.terrain, pos)

    def grid(self):
        check(self.block(POOL) == WATER and self.block((-326, 82, 1511))["Name"] == "absmod:blossom_spring_stone"
              and self.block((-325, 82, 1511))["Name"] == "minecraft:dirt"
              and all(self.block(pos)["Name"] == WOOD for pos in ((-326, 83, 1510), (-327, 83, 1511), (-326, 83, 1512))),
              "Lost original heat, water or supports")
        self.ages, self.deadlines = [], []
        for pos in TRAYS:
            tray = self.block(pos)
            check(tray["Name"] == "absmod:spring_crystal_tray" and tray["Properties"]["notes"] == "0"
                  and tray["Properties"]["tinted"] == "false", "Lost or retuned tray")
            timer, = [r for r in self.terrain["block_entities"] if (r["x"], r["y"], r["z"]) == pos]
            check(timer["id"] == "absmod:garden_timer" and not timer["Scent"], "Lost garden timer")
            self.ages.append(int(tray["Properties"]["age"]))
            self.deadlines.append(timer["Deadline"])
        check(all(1 <= age <= 3 for age in self.ages), "Empty tray at shutdown")

    def double_pool(self):
        check(self.block(EAST) == WATER and all(self.block(p)["Name"] == WOOD for p in SIDES)
              and all(self.block((x, 84, 1511))["Name"] == "minecraft:air" for x in (-326, -325)),
              "Missing second source, bank or bathing space")

    def bath(self, key):
        task, quest = BATHS[key]
        paid = bool(self.journal.get("absmod:progression/" + key, {}).get("done"))
        check(self.ftb.get("task_progress", {}).get(task, 0) == int(paid)
              and all((self.ftb.get("completed", {}).get(code, 0) > 0) == paid for code in (task, quest)),
              "FTB and personal progress differ for " + key)
        return paid


def _session(home, parent, part):
    before, after = _Save(parent), _Save(home)
    rows = run.read(after.home / "qa.log").splitlines()
    start, = records(rows, "PATH_START")
    end, = records(rows, "PATH_END")
    check(after.world.name == before.world.name and before.home != after.home
          and before.owner == after.owner == UUID(start["player"])
          and before.xp == after.xp == int(start["xp"]) == int(end["xp"])
          and start["phase"] == part and start["empty"] == "false"
          and before.clock < int(start["tick"]) == int(start["day"]) < int(end["tick"]) == int(end["day"])
          <= after.clock and int(end["wall"]) > int(start["wall"])
          and _selected(rows, "FIELD_PASS") == [f"FIELD_PASS {part} seed=18744"]
          and not _selected(rows, "FIELD_FAIL") and any("All dimensions are saved" in line for line in rows),
          "Missing clean shutdown, wrong source player or clock")
    check(tuple(struct.unpack(">d", v)[0] for v in after.player["Pos"]) == (-325.5, 84., 1512.5)
          and before.stats.get("minecraft:crafted") == after.stats.get("minecraft:crafted")
          and before.stats.get("minecraft:killed") == after.stats.get("minecraft:killed"),
          "Expected a return to the old south bank without crafting or kills")
    check(all(after.ftb["completed"].get(k) == v for k, v in before.ftb["completed"].items())
          and all(after.journal.get(k) == v for k, v in before.journal.items()
                  if k.startswith("absmod:progression/") and v.get("done"))
          and before.ftb.get("claimed_rewards") == after.ftb.get("claimed_rewards"), "Changed prior progress or rewards")
    return before, after, rows


def _cost(before, after, wood, fish, shards):
    expected = before.bag.copy()
    expected[WOOD] -= wood
    expected[COD] -= fish
    expected[SHARD] += shards
    check(expected == after.bag, f"Unexpected inventory change: {after.bag - expected}, {expected - after.bag}")
    plain = {WOOD, SHARD, COD, "minecraft:bucket"}
    for saved in (before, after):
        check(all(not row.get("components") for row in saved.player["Inventory"] if row["id"] in plain),
              "Expected ordinary materials")
    def untouched(saved):
        return sorted(({k: v for k, v in row.items() if k != "Slot"} for row in saved.player["Inventory"]
                       if row["id"] not in plain), key=repr)
    check(untouched(before) == untouched(after), "Unrelated item or blade components changed")


def _photos(home, names):
    paths = list((home / "screenshots").glob("*.png"))
    check({p.stem for p in paths} == set(names), "Missing or unexpected step screenshots")
    for path in paths:
        with Image.open(path) as image:
            check(image.size == (1080, 720), "Unexpected screenshot size")
            image.verify()
    return len(paths)


def verify_shore(home, parent):
    before, after, rows = _session(home, parent, "shore")
    _cost(before, after, 2, 0, 6)
    after.double_pool()
    check(before.soul == after.soul and before.day == after.day and before.bond == 10
          and before.bag["minecraft:bucket"] == 1 and not before.bag["minecraft:water_bucket"]
          and before.bag[SHARD] == 0 and before.bag[WOOD] >= 3 and before.ages == [3, 3] and after.ages == [1, 1]
          and before.block(EAST)["Name"] == WOOD and all(before.block(p)["Name"] == "minecraft:air" for p in SIDES)
          and all(after.block(p)["Name"] == "minecraft:air" for p in SHELTER)
          and state(chunk(before.world, SEA)[1], SEA) == WATER
          and not after.bath("spirit_bath"), "Wrong starting supplies, spring layout or unexpected bath")
    for key, name, count in (("mined", "cherry_planks", 1), ("used", "cherry_planks", 3),
                             ("picked_up", "cherry_planks", 1), ("used", "bucket", 1), ("used", "water_bucket", 1)):
        check(after.stat(key, name) - before.stat(key, name) == count, "Wrong shore stat " + key + "/" + name)
    keys = [
        ("scoop", SEA, "minecraft:bucket"),
        *((f"bank-{i}", (x, y - 1, z), WOOD) for i, (x, y, z) in enumerate(SIDES, 1)),
        ("divider", EAST, "minecraft:air"), ("fill", (-325, 82, 1511), "minecraft:water_bucket"),
        ("harvest-north", TRAYS[0], "minecraft:air"), ("harvest-west", TRAYS[1], "minecraft:air"),
        ("plant-north", TRAYS[0], SHARD), ("plant-west", TRAYS[1], SHARD),
    ]
    clicks = _selected(rows, "SHORE_KEY")
    check(len(clicks) == len(keys), "Wrong number of shore actions")
    for line, row, (label, pos, item) in zip(clicks, records(rows, "SHORE_KEY"), keys):
        check(row["step"] == label and _xyz(line, "block") == pos and row["face"] == "up"
              and row["key"] == ("attack" if label == "divider" else "use") and row["item"] == item,
              "Wrong input for " + label)
    moves = [_xyz(line, "feet") for line in _selected(rows, "PATH_MOVE")]
    sequence = [SOUTH, SAND, (-325, 84, 1511), SOUTH, (-325, 84, 1512), SOUTH, SOUTH]
    check(moves in (sequence, sequence[:4] + [EAST] + sequence[4:]), "Unexpected shore travel")
    trace = records(rows, "THIRD_SHORE")
    names = ["before", "scoop", "bank-1", "bank-2", "bank-3", "divider", "recover", "fill",
             "harvest-north", "harvest-west", "plant-north", "plant-west", "complete"]
    check([r["step"] for r in trace] == names, "Missing shore steps")
    last = before.clock
    for i, r in enumerate(trace):
        full = 1 <= i < 7
        planks = before.bag[WOOD] - min(3, max(0, i - 1)) + int(i >= 6)
        check(last < int(r["tick"]) == int(r["day"]) <= after.clock and r["center"] == "true"
              and r["east"] == _truth(i >= 7) and int(r["mined"]) == int(i >= 5)
              and int(r["filled"]) == int(full) and int(r["bucket"]) == int(not full)
              and int(r["wood"]) in ((planks, planks + 1) if i == 5 else (planks,))
              and int(r["shards"]) == ([0] * 8 + [4, 8, 7, 6, 6])[i]
              and int(r["northTray"]) == (3 if i < 8 else 0 if i < 10 else 1)
              and int(r["westTray"]) == (3 if i < 9 else 0 if i < 11 else 1), "Failed shore step " + names[i])
        last = int(r["tick"])
    for i, deadline in enumerate(after.deadlines, 10):
        check(int(trace[i - 1]["tick"]) < deadline - 900 <= int(trace[i]["tick"])
              and deadline > after.clock, "Missing fresh tray timer")
    screens = _photos(after.home, ["shore-" + s for s in ("before", "bucket", "enclosed", "extended", "eight", "replanted")])
    return dict(part="shore", clock=after.clock, xp=after.xp, soul=str(SOUL), bond=after.bond, revision=after.revision,
                wood=after.bag[WOOD], bucket=after.bag["minecraft:bucket"], shards=after.bag[SHARD],
                trays=after.ages, deadlines=after.deadlines, actions=len(keys), screens=screens)


def _flags(day, today):
    check(today >= day["day"], "Reversed day")
    if today > day["day"]:
        return False, False, False, 0, 0
    return bool(day["talked"]), bool(day["gifted"]), bool(day.get("bathed")), day["follow"], day["walking"]


def _walk(before, after, rows, start, finish):
    meadow, = _selected(rows, "PATH_MEADOW")
    moves = [_xyz(line, "feet") for line in _selected(rows, "PATH_MOVE")]
    check(moves == [_xyz(meadow, "center"), SOUTH], "Travel during the walking circuit")
    initial = int(start["walking"])
    credits = int(start["credits"])
    required = 6000 - initial
    points = records(rows, "THIRD_WALK")
    total = after.stat("custom", "walk_one_cm") - before.stat("custom", "walk_one_cm")
    elapsed = millis = meters = centimeters = credited = 0
    check(points and 0 <= credits < 4 and before.stat("custom", "sprint_one_cm") == after.stat("custom", "sprint_one_cm"),
          "Missing walking evidence or sprint detected")
    for i, p in enumerate(points):
        earned = int(i == len(points) - 1)
        current = int(p["elapsed"])
        paid = int(p["credited"])
        check(int(p["day"]) == int(start["day"]) and int(p["tick"]) == int(start["tick"]) + current
              and elapsed < current < 6700 and current - elapsed <= 700 and millis < int(p["millis"])
              and 0 <= float(p["range"]) < 16 and meters <= float(p["blocks"]) and centimeters <= int(p["cm"])
              and int(p["credits"]) == credits + earned and int(p["bond"]) == before.bond + earned
              and credited <= paid == 6000 * earned + int(p["walking"]) - initial <= current + 20,
              "Incorrect credited movement at sample " + str(i))
        elapsed, millis, meters, centimeters, credited = current, int(p["millis"]), float(p["blocks"]), int(p["cm"]), paid
    check(credited >= required and millis >= required * 44 and meters + 5 >= required * .14
          and centimeters + 500 >= required * 14 and centimeters <= total
          and points[-1]["tick"] == finish["tick"] and points[-1]["walking"] == finish["walking"],
          "Ordinary walking did not cover the remaining daily point")
    return dict(samples=len(points), elapsed=elapsed, millis=millis, blocks=round(meters, 3), cm=centimeters, credited=credited)


def verify_company(home, parent, part):
    """Verify one earned bath, daily visit, or threshold-crossing walk and the original blade's return."""
    check(part in ("bondBath", "bondDay", "bondWalk"), "Unknown companionship phase")
    before, after, rows = _session(home, parent, part)
    visit, walk = part == "bondDay", part == "bondWalk"
    before.double_pool()
    after.double_pool()
    expected = [] if walk else [pos for pos in SHELTER if before.block(pos)["Name"] != WOOD]
    planks = records(rows, "THIRD_PLANK")
    count = len(expected)
    check([(int(r["x"]), int(r["y"]), int(r["z"])) for r in planks] == expected
          and [int(r["used"]) for r in planks] == list(range(1, count + 1))
          and all(before.block(p)["Name"] == "minecraft:air" for p in expected)
          and all(after.block(p)["Name"] == WOOD if not walk else after.block(p) == before.block(p) for p in SHELTER)
          and after.stat("used", "cherry_planks") - before.stat("used", "cherry_planks") == count
          and before.stats.get("minecraft:mined") == after.stats.get("minecraft:mined"), "Wrong awning or material use")
    _cost(before, after, count, int(visit), 0)
    trace = records(rows, "THIRD_COMPANY")
    check(len(trace) >= 7, "Incomplete companionship trace")
    source, ready = trace[:2]
    day = int(ready["day"])
    chat, gift, bath, follow, initial = _flags(before.day, day)
    check(day == after.day["day"] == after.clock // 24000 and day >= int(source["day"])
          and int(ready["tick"]) - int(source["tick"]) <= 24000
          and (not visit or (not chat and not gift and before.bag[COD] >= 1))
          and (part != "bondBath" or not bath) and (not walk or follow < 4), "Wrong eligibility or daily reset")
    stages = ["source", "ready", "manifest"]
    shots = [f"bond-bank-{part}-{before.bond}"]
    if walk:
        stages.extend(("walk-start", "walk-done"))
        shots.append("bond-walk-" + str(before.bond))
    else:
        stages.extend(("bath-limit" if bath else "bath", "soak-limit"))
        shots.append("bond-bath-" + str(before.bond))
        if visit:
            stages.extend(("talk", "talk-limit", "gift"))
            if before.bag[COD] > 1:
                stages.append("gift-limit")
            shots.extend(("bond-talk-" + str(before.bond), "bond-gift-" + str(before.bond)))
    stages.extend(("recall", "bank"))
    check([r["event"] for r in trace] == stages, "Missing or repeated companionship step")
    last, revision, earned, paid, walked = before.clock, before.revision, 0, 0, initial
    for i, r in enumerate(trace):
        label, tick = r["event"], int(r["tick"])
        active = label not in ("source", "ready", "recall", "bank")
        if label == "bath":
            bath = True
            earned += 1
        elif label == "talk":
            chat = True
            earned += 1
        elif label == "gift":
            gift = True
            earned += 2
            paid = 1
        elif label == "walk-done":
            follow += 1
            earned += 1
        placed = 0 if i <= 1 else count
        actual_day = tick // 24000
        observed = int(r["walking"])
        check((i == 0 or actual_day == day) and actual_day == int(r["day"]) and last < tick <= after.clock
              and r["soul"] == str(SOUL) and r["stage"] == "2" and revision <= int(r["revision"]) <= after.revision
              and r["form"] == ("spirit" if active else "sword")
              and int(r["real"]) == int(not active) and int(r["links"]) == int(r["live"]) == int(active)
              and int(r["xp"]) == before.xp and int(r["bond"]) == before.bond + earned
              and int(r["gained"]) == earned and int(r["spent"]) == paid and int(r["placed"]) == placed
              and int(r["cod"]) == before.bag[COD] - paid and int(r["wood"]) == before.bag[WOOD] - placed,
              "Wrong cost, gain, ownership or timing at " + label)
        if i <= 1:
            values = _flags(before.day, actual_day)
            check(observed == values[4] and int(r["revision"]) == before.revision, "Unpaid reset on load")
        else:
            values = chat, gift, bath, follow, observed
            delta = observed - walked + (6000 if label == "walk-done" else 0)
            check(0 <= delta <= tick - last + 20, "Walking ledger jumped at " + label)
            walked = observed
        check(0 <= observed < 6000 and observed % 10 == 0 and r["chat"] == _truth(values[0])
              and r["gift"] == _truth(values[1]) and r["bath"] == _truth(values[2])
              and int(r["credits"]) == values[3], "Wrong daily flags at " + label)
        last, revision = tick, int(r["revision"])
    check(before.revision < revision == after.revision and _flags(after.day, day) == (chat, gift, bath, follow, walked)
          and before.bond + earned == after.bond, "Final daily ledger did not survive recall and save")
    if walk:
        details = _walk(before, after, rows, trace[3], trace[4])
    else:
        moves = [_xyz(line, "feet") for line in _selected(rows, "PATH_MOVE")]
        elapsed = int(trace[4]["tick"]) - int(trace[3]["tick"])
        check(moves == [SOUTH, POOL, SOUTH] and int(trace[3]["tick"]) - int(trace[1]["tick"]) >= 100
              and elapsed >= 105 and all(after.bath(key) for key in BATHS), "Bath or same-day rejection not established")
        details = dict(soak_limit_ticks=elapsed, bath_tasks=2)
    return dict(part=part, clock=after.clock, xp=after.xp, soul=str(SOUL), revision=after.revision, day=day,
                bond=after.bond, gain=earned, cod=after.bag[COD], spent=paid, wood=after.bag[WOOD], placed=count,
                talked=bool(chat), gifted=bool(gift), bathed=bool(bath), follow=follow, walking=walked,
                screens=_photos(after.home, shots), **details)
