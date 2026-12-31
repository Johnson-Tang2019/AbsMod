"""Audit guide crafting, the existing empty supply page and the one-shard loan after shutdown."""
from collections import Counter
import struct
from uuid import UUID

from third_company_check import COD, SHARD, SOUL, SOUTH, SHELTER, _Save, _photos, _selected, _xyz
from tray_wild_check import chunk, state
from verify import check, records
import run


ROOT = (-210, 63, 1567)
CANE = "minecraft:sugar_cane"
PICK = "minecraft:stone_pickaxe"
GUIDE = "absmod:field_guide"
HIDE, BEEF = "minecraft:leather", "minecraft:beef"
PAPER, BOOK = "minecraft:paper", "minecraft:book"
GOAL = "absmod:progression/field_guide"
QUEST, TASK, START = "2EE6DAB584A476BC", "21B6C1008BBDB981", "5093C5A19DFEFCB0"


def _pick(saved):
    tool, = [s for s in saved.player["Inventory"] if s["id"] == PICK]
    check(tool["count"] == 1 and set(tool.get("components", {})) == {"minecraft:damage"}, "Unexpected stone pick")
    return tool["components"]["minecraft:damage"]


def _preflight(saved):
    cane = chunk(saved.world, ROOT)[1]
    check(all(state(cane, (-210, y, 1567))["Name"] == CANE for y in range(63, 67))
          and state(cane, (-210, 67, 1567))["Name"] == "minecraft:air", "Original four-high cane not present")
    check(not any(saved.bag[k] for k in (CANE, BEEF, HIDE, PAPER, BOOK, GUIDE)) and saved.bag[COD] >= 1
          and saved.bag[SHARD] >= 2 and 10 <= saved.bond < 24 and 0 < _pick(saved) < 123,
          "Need the previous pick, one cod, reserve shards and an uncrafted guide")
    check(START in saved.ftb.get("completed", {}) and QUEST not in saved.ftb["completed"]
          and TASK not in saved.ftb["completed"] and not saved.journal.get(GOAL, {}).get("done"),
          "Guide already complete or missing prerequisite")


def _drops(rows):
    animals = records(rows, "BOOK_COW")
    drops = records(rows, "BOOK_DROP")
    hits = records(rows, "BOOK_HIT")
    keys = records(rows, "BOOK_KEY")
    count = len(animals)
    check(1 <= count <= 8 and count == len(drops) and len({UUID(r["id"]) for r in animals}) == count
          and len(hits) == count * 4 and keys[0] == {"attack": "upper-cane"}
          and keys[-1] == {"use": "guide", "shard": "1", "hit": "MISS"},
          "Wrong number of natural cattle, attacks or guide interactions")
    beef = tick = index = 0
    requests = [r["attack"] for r in keys[1:-1]]
    check(all(request in {cow["id"] for cow in animals} for request in requests), "Action on unrelated target")
    for i, (cow, result) in enumerate(zip(animals, drops), 1):
        uid = cow["id"]
        check(cow["spawn"] in ("CHUNK_GENERATION", "NATURAL") and float(cow["hp"]) == 10
              and tick < int(cow["tick"]) and result["id"] == uid and int(result["kills"]) == i
              and int(result["hits"]) == 4 and 1 <= int(result["beef"]) - beef <= 3
              and int(result["leather"]) in ((1, 2) if i == count else (0,)),
              "Unexpected natural drops or unnecessary kill")
        tick = int(cow["tick"])
        while index < len(requests) and requests[index] == uid:
            index += 1
        check(requests.count(uid) >= 4, "Missing real input for " + uid)
        for nth, hit in enumerate(hits[(i - 1) * 4:i * 4], 1):
            check(hit["id"] == uid and int(hit["index"]) == nth and int(hit["tick"]) > tick
                  and int(hit["wear"]) == 8 * (i - 1) + 2 * nth
                  and float(hit["hp"]) == max(0, 10 - 3 * nth), "Wrong attack or durability change")
            tick = int(hit["tick"])
        beef = int(result["beef"])
        check(int(result["tick"]) >= tick + 20, "Missing natural pickup delay")
        tick = int(result["tick"])
    check(index == len(requests), "Late attack or reordered targets")
    return count, int(drops[-1]["leather"]), beef


def _inventory(before, after, kills, leather, beef):
    expected = before.bag.copy()
    expected.update({GUIDE: 1, HIDE: leather - 1, BEEF: beef, COD: -1})
    check(expected == after.bag and _pick(after) - _pick(before) == 8 * kills, "Wrong guide cost or pick wear")
    altered = {COD, SHARD, GUIDE, HIDE, BEEF}
    for saved in (before, after):
        check(all(not row.get("components") for row in saved.player["Inventory"] if row["id"] in altered),
              "Unexpected modified ingredient or output")
    def kept(saved):
        return sorted(({k: v for k, v in row.items() if k != "Slot"} for row in saved.player["Inventory"]
                       if row["id"] != PICK and row["id"] not in altered), key=repr)
    check(kept(before) == kept(after) and before.soul == after.soul and before.day == after.day,
          "Unrelated inventory or original blade changed")
    selected, = [r for r in after.player["Inventory"] if r["Slot"] == after.player["SelectedItemSlot"]]
    check(selected["id"] == GUIDE and after.bag[SHARD] == before.bag[SHARD] and after.bag[GUIDE] == 1,
          "Guide or returned shard missing")


def _stats(before, after, kills, leather, beef):
    def delta(group):
        key = "minecraft:" + group
        values = Counter(after.stats.get(key, {}))
        values.subtract(before.stats.get(key, {}))
        return values
    check(delta("killed") == Counter({"minecraft:cow": kills}) and delta("mined") == Counter({CANE: 1})
          and delta("picked_up") == Counter({CANE: 3, HIDE: leather, BEEF: beef})
          and delta("crafted") == Counter({PAPER: 3, BOOK: 1, GUIDE: 1}), "Missing real collection or crafting stats")


def _ledger(before, after, rows, kills, leather, beef):
    recipes = records(rows, "PATH_CRAFT")
    check([(r["item"], int(r["count"]), int(r["total"])) for r in recipes] ==
          [(PAPER, 3, 3), (BOOK, 1, 1), (GUIDE, 1, 1)], "Expected exactly three crafting results")
    steps = records(rows, "THIRD_BOOK")
    phases = ("source", "cane", "leather", "paper", "book", "guide", "borrow", "empty", "return", "complete")
    check(tuple(r["step"] for r in steps) == phases, "Guide step missing or duplicated")
    last = before.clock
    for i, r in enumerate(steps):
        check(last <= int(r["tick"]) <= after.clock and int(r["bond"]) == before.bond
              and int(r["revision"]) == before.revision and r["plan"] == "NONE"
              and int(r["cod"]) == before.bag[COD] - int(i >= 5) and int(r["shards"]) == before.bag[SHARD]
              and int(r["off"]) == int(i in (6, 7)) and int(r["cane"]) == (3 if i in (1, 2) else 0)
              and int(r["cows"]) == (kills if i >= 2 else 0) and int(r["wear"]) == (kills * 8 if i >= 2 else 0)
              and int(r["beef"]) == (beef if i >= 2 else 0) and int(r["leather"]) == (leather if i >= 2 else 0) - int(i >= 4)
              and int(r["paper"]) == (3 if i == 3 else 0) and int(r["book"]) == int(i == 4)
              and int(r["guide"]) == int(i >= 5), "Incorrect stock or unintended payment at " + r["step"])
        last = int(r["tick"])
    check(int(steps[0]["xp"]) == before.xp and int(steps[-1]["xp"]) == after.xp
          and 0 <= after.xp - before.xp <= 3 * kills, "XP inconsistent with naturally killed cows")


def verify_book(home, parent):
    """Check the paid guide, empty plan UI, one borrowed shard and closed inventories."""
    before, after = _Save(parent), _Save(home)
    _preflight(before)
    before.double_pool()
    after.double_pool()
    rows = run.read(after.home / "qa.log").splitlines()
    start, = records(rows, "PATH_START")
    end, = records(rows, "PATH_END")
    check(after.world.name == before.world.name and before.home != after.home
          and before.owner == after.owner == UUID(start["player"]) and start["phase"] == "book"
          and start["empty"] == "false" and int(start["xp"]) == before.xp and int(end["xp"]) == after.xp
          and before.clock < int(start["tick"]) == int(start["day"]) < int(end["tick"]) == int(end["day"]) <= after.clock
          and _selected(rows, "FIELD_PASS") == ["FIELD_PASS book seed=18744"] and not _selected(rows, "FIELD_FAIL")
          and any("All dimensions are saved" in row for row in rows), "Unexpected book session or shutdown")
    for saved in (before, after):
        check("absmod:supply_plan" not in saved.player.get("NeoForgeData", {}).get("PlayerPersisted", {}),
              "Reading the empty plan wrote a selection")
    kills, leather, beef = _drops(rows)
    _inventory(before, after, kills, leather, beef)
    _stats(before, after, kills, leather, beef)
    _ledger(before, after, rows, kills, leather, beef)
    moves = [_xyz(line, "feet") for line in _selected(rows, "PATH_MOVE")]
    check(moves[:2] == [(-210, 63, 1568), ROOT] and moves[-2:] == [(-348, 81, 1511), SOUTH]
          and tuple(struct.unpack(">d", v)[0] for v in after.player["Pos"]) == (-325.5, 84., 1512.5)
          and state(chunk(after.world, ROOT)[1], ROOT)["Name"] == CANE
          and all(after.block(pos) == before.block(pos) for pos in SHELTER), "Missing cane root, bank or return")
    check(after.journal.get(GOAL, {}).get("done") and after.ftb.get("task_progress", {}).get(TASK) == 1
          and all(after.ftb["completed"].get(code, 0) > 0 for code in (TASK, QUEST))
          and all(after.ftb["completed"].get(k) == v for k, v in before.ftb["completed"].items())
          and all(after.journal.get(k) == v for k, v in before.journal.items() if k.startswith("absmod:progression/")
                  and v.get("done")) and after.ftb.get("claimed_rewards") == before.ftb.get("claimed_rewards"),
          "Guide advancement or FTB completion mismatch")
    screens = _photos(after.home, ["book-" + k for k in ("cane", "leather", "guide", "shard", "plan-empty", "return")])
    return dict(part="book", clock=after.clock, xp=after.xp, bond=after.bond, soul=str(SOUL), revision=after.revision,
                guide=after.bag[GUIDE], cod=after.bag[COD], shards=after.bag[SHARD], cows=kills, leather=leather,
                beef=beef, wear=_pick(after) - _pick(before), plan="NONE", quest=QUEST, screens=screens)
