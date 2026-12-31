"""Require a single paid third stage, complete refunds and matching personal and FTB records."""
from copy import deepcopy
from pathlib import Path
import struct
from uuid import UUID

from PIL import Image
from field_nbt import read_player
from review import closed_files
from third_cave_check import DIAMOND, LAPIS, SOUL, WORLD, stock
from verify import check, read_table, records
import run

PARTS = ("blockThird", "buyThird", "reloadThird")
BLADE = "absmod:meow_blade_stage_"
ENTRY = "absmod:progression/normal_stage_"
IDS = {2: ("3FA472D83CF0C5FF", "486FAD6523FD3837"), 3: ("3AAF35B040478285", "026C32A3E68F1BA1"),
       4: ("12780AC709DDADD0", "700F285A7C3B5BD1")}
TRUE = {True: "true", False: "false"}


def stamps(team, personal, stage, uid):
    check(UUID(team["uuid"]) == uid, "Changed FTB team")
    for i, (quest, task) in IDS.items():
        completed = i <= stage
        achievement = personal.get(ENTRY + str(i), {})
        check(bool(achievement.get("done")) == completed
              and set(achievement.get("criteria", {})) == ({"complete"} if completed else set())
              and team["task_progress"].get(task, 0) == int(completed),
              f"Wrong personal or FTB completion at stage {i}")
        for key in (task, quest):
            start, end = (team[k].get(key, 0) for k in ("started", "completed"))
            check(0 < start <= end if completed else start == end == 0,
                  "Missing or premature career timestamp " + key)


def save(world, stage, affection):
    level_file, player_file, team_file, journal_file, stats_file = closed_files(world)
    level = read_player(level_file, 64 << 20)["Data"]
    player = read_player(player_file)
    uid = UUID(player_file.stem)
    check(uid.bytes == player["UUID"] == level["Player"]["UUID"]
          and player["Inventory"] == level["Player"]["Inventory"]
          and "absmod_resonance" not in player and "absmod_resonance" not in level["Player"]
          and player["XpTotal"] == level["Player"]["XpTotal"] and player["playerGameType"] == 0,
          "Unclosed escrow or changed survival player")
    inventory = stock(player)
    blade, = [row for row in inventory.values() if row["id"].startswith(("absmod:meow_blade", "absmod:spectral_"))
              or "absmod:blade_soul" in row.get("components", {})]
    ref = UUID(SOUL).bytes
    record, = read_player(world / "data/absmod_blade_souls.dat")["data"]["records"]
    transfer, = (world / "data/absmod_spirit_transfers").glob("*.dat")
    check(record["owner_id"] == uid.bytes and record["route"] == "normal" and record["form"] == "sword"
          and record["stage"] == stage and record["soul_id"] == ref and struct.unpack(">d", record["affection"])[0] == affection
          and transfer.name == SOUL + ".dat" and read_player(transfer) == record
          and blade["count"] == 1 and blade["id"] == BLADE + str(stage) and not blade["components"].get("minecraft:damage", 0)
          and blade["components"]["absmod:blade_soul"]["soul_id"] == ref, "Sword, owner or durable journal mismatch")
    team, personal = read_table(team_file), read_table(journal_file)
    stamps(team, personal, stage, uid)
    return dict(inventory=inventory, slot=blade["Slot"], selected=player["SelectedItemSlot"], record=record,
                stats=read_table(stats_file)["stats"], xp=player["XpTotal"], team=team, personal=personal)


def exact_payment(before, after, paid):
    """Use the original inventory slot mapping. Extra blue stones must stay in their former slot."""
    inventory = {slot: dict(row) for slot, row in before["inventory"].items()}
    materials = {}
    for key, cost in ((DIAMOND, 2), (LAPIS, 16)):
        rows = [row for row in inventory.values() if row["id"] == key]
        check(len(rows) <= 1, "Expected one untouched cave stack for " + key)
        materials[key] = rows[0]["count"] if rows else 0
        if paid:
            check(rows and rows[0]["count"] >= cost, "Unfunded purchase")
            rows[0]["count"] -= cost
            if rows[0]["count"] == 0:
                del inventory[rows[0]["Slot"]]
    record = dict(before["record"])
    if paid:
        inventory[before["slot"]]["id"] = BLADE + "3"
        record.update(stage=3, revision=record["revision"] + 1)
    check(after["record"] == record and after["selected"] == before["slot"]
          and after["inventory"] == inventory and before["xp"] == after["xp"],
          "The trade changed the wrong items, slot, identity, experience or revision")
    for kind in ("picked_up", "mined", "dropped", "crafted", "broken", "killed"):
        key = "minecraft:" + kind
        check(before["stats"].get(key) == after["stats"].get(key), "Unexpected transaction " + key)
    team = deepcopy(after["team"])
    personal = dict(after["personal"])
    if paid:
        quest, task = IDS[3]
        for key in ("started", "completed"):
            for stamp in (quest, task):
                del team[key][stamp]
        del team["task_progress"][task]
        del personal[ENTRY + "3"]
    check(team == before["team"] and personal == before["personal"],
          "Unexpected quests, rewards, duplicate completion or rewritten stamps")
    return materials[DIAMOND], materials[LAPIS]


def workshop_trace(lines, part, revision, xp, diamonds, lapis):
    """Separate normal widget input from the explicitly replayed server request."""
    check(part in PARTS, "Unknown workshop step")
    buy, reload = part == "buyThird", part == "reloadThird"
    stage = 3 if reload else 2
    bond = 24 if part == "blockThird" else 25
    check((diamonds == 0 and 0 <= lapis <= 8) if reload else (diamonds == 2 and 16 <= lapis <= 24),
          "Wrong original material counts")
    left, extra = diamonds - (2 if buy else 0), lapis - (16 if buy else 0)
    carried = 0 if reload else lapis
    stock_in, stock_out = records(lines, "THIRD_STOCK")
    for row, event, paid in ((stock_in, "before", False), (stock_out, "after", buy)):
        check(row["event"] == event and row["soul"] == SOUL and int(row["bond"]) == bond
              and int(row["revision"]) == revision + paid and int(row["xp"]) == xp
              and int(row["diamonds"]) == (left if paid else diamonds) and int(row["lapis"]) == (extra if paid else lapis)
              and int(row["stage"]) == stage + paid and row["third"] == TRUE[reload or paid], "Wrong " + event + " stock")
    slots = {}
    moves = records(lines, "THIRD_MOVE")
    expected = [(0, BLADE + str(stage), 1), (1, DIAMOND, diamonds), (2, LAPIS, carried)]
    returns = [(2, LAPIS, 0 if reload else extra), (1, DIAMOND, left), (0, BLADE + str(stage + buy), 1)]
    for releasing, plan in ((False, expected), (True, returns)):
        for slot, item, amount in plan:
            if not amount:
                continue
            check(moves, "Missing transfer")
            row = moves.pop(0)
            source, destination = int(row["from"]), int(row["to"])
            if not releasing:
                check(27 <= source < 63 and source not in slots.values(), "Incorrect workshop source")
                slots[slot] = source
            route = (slot, slots[slot]) if releasing else (slots[slot], slot)
            check((source, destination) == route and row["item"] == item and int(row["count"]) == amount,
                  "Incorrect deposit, refund or returned slot")
    check(not moves, "Unexplained inventory transfer")
    buttons = records(lines, "THIRD_BUTTON")
    check([r["enabled"] for r in buttons] == (["true", "false"] if buy else ["false"])
          and all(r["handled"] in ("true", "false") for r in buttons)
          and (not buy or buttons[0]["handled"] == "true"), "Unexpected button availability")
    replay, = records(lines, "THIRD_REPLAY")
    menus = records(lines, "THIRD_MENU")
    check([r["event"] for r in menus] == (["ready", "clicked", "repeat", "late"] if buy else ["ready", "clicked", "late"])
          and replay["button"] == "0" and int(replay["id"]) > 0, "Unproven delayed request")
    tick = int(stock_in["tick"])
    for i, row in enumerate(menus):
        paid = buy and i > 0
        check(tick < int(row["tick"]) < int(stock_out["tick"]) and row["soul"] == SOUL and row["id"] == replay["id"]
              and int(row["stage"]) == stage + paid and int(row["next"]) == stage + 1 + paid
              and int(row["diamonds"]) == (left if paid else diamonds) and int(row["lapis"]) == (extra if paid else carried)
              and int(row["bond"]) == bond and int(row["revision"]) == revision + paid and row["paid"] == TRUE[paid],
              "Premature, missing or repeated payment")
        tick = int(row["tick"])
    observed = [s.split(" ", 1)[0] for s in lines if s.startswith(
        ("THIRD_STOCK ", "THIRD_MOVE ", "THIRD_BUTTON ", "THIRD_MENU ", "THIRD_REPLAY "))]
    events = ["THIRD_STOCK"] + ["THIRD_MOVE"] * (1 if reload else 3) + ["THIRD_MENU", "THIRD_BUTTON", "THIRD_MENU"]
    if buy:
        events += ["THIRD_BUTTON", "THIRD_MENU"]
    events += ["THIRD_REPLAY", "THIRD_MENU"] + ["THIRD_MOVE"] * sum(n > 0 for _, _, n in returns) + ["THIRD_STOCK"]
    check(observed == events, "Workshop events out of order")
    return dict(stage=stage + buy, revision=revision + buy, bond=bond, diamonds=left, lapis=extra, xp=xp)


def verify_workshop(home, parent, part):
    """Audit two closed worlds. The campaign launcher seals the files and verifies ancestry."""
    check(part in PARTS, "Unknown stage III checkpoint")
    home, parent = Path(home).resolve(), Path(parent).resolve()
    old, new = (p / "saves" / WORLD for p in (parent, home))
    check(home != parent and all(w.is_dir() and w.resolve() == w for w in (old, new)), "Expected two isolated saves")
    buy, reload = part == "buyThird", part == "reloadThird"
    bond = 24 if part == "blockThird" else 25
    a = save(old, 3 if reload else 2, bond)
    b = save(new, 2 if part == "blockThird" else 3, bond)
    check(read_player(old / "data/absmod_blade_growth.dat") == read_player(new / "data/absmod_blade_growth.dat"),
          "Unexpected change to daily bond records")
    diamonds, lapis = exact_payment(a, b, buy)
    lines = run.read(home / "qa.log").splitlines()
    check(any(s.startswith("FIELD_PASS " + part + " ") for s in lines)
          and not any(s.startswith("FIELD_FAIL ") for s in lines)
          and any("All dimensions are saved" in s for s in lines), "Unclosed workshop")
    result = workshop_trace(lines, part, a["record"]["revision"], a["xp"], diamonds, lapis)
    views = ["bench-" + part, "return-" + part] + (["bench-third-paid"] if buy else [])
    for name in views:
        with Image.open(home / "screenshots" / (name + ".png")) as frame:
            check(frame.size == (1080, 720), "Workshop frame size")
            frame.verify()
    print("THIRD_VERIFIED", home.name, part, result)
    return result
