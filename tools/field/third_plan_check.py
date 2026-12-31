"""Audit the personal stage II to III bill independently of the resonance payment."""
from copy import deepcopy
from pathlib import Path
import struct
from zipfile import ZipFile
import json

from PIL import Image
from field_nbt import read_player
from review import closed_files
from third_cave_check import DIAMOND, LAPIS, WORLD, SOUL
from third_workshop_check import save
from verify import check, read_table, records
import run

KEY = "absmod:supply_plan"
EXPECTED = {"role": "blade", "route": "normal", "stage": 2, "convert": 0, "target": 3}
OPEN, COMBINED = ("absmod:progression/tempering/" + key for key in ("open", "plan"))
STATUSES = {OPEN: ("56D0715C11000044", "56D0715C22000044"), COMBINED: ("56D0715C1100004C", "56D0715C2200004C")}
SHARD = "minecraft:amethyst_shard"
GUIDE = "absmod:field_guide"
HEART = "absmod:resonance_heart"
STEPS = ["mastery.absmod.tab.2", "mastery.absmod.plan.open", "supply.absmod.keep"]
SCREENS = ("plan-route", "plan-quote", "plan-kept", "plan-ready")


def persisted(player):
    return player.get("NeoForgeData", {}).get("PlayerPersisted", {})


def plan_data(world, present):
    level, player_file, team_file, journal_file, _ = closed_files(world)
    player = read_player(player_file)
    local = read_player(level, 64 << 20)["Data"]["Player"]
    for avatar in (player, local):
        data = persisted(avatar)
        check((KEY in data) == present and data.get(KEY) == (EXPECTED if present else None),
              "The original two-to-three plan was removed, replaced or saved prematurely")
    team, personal = read_table(team_file), read_table(journal_file)
    for goal, (quest, task) in STATUSES.items():
        earned = present and goal == OPEN
        progress = personal.get(goal, {})
        check(bool(progress.get("done")) == earned
              and set(progress.get("criteria", {})) == ({"complete"} if earned else set())
              and team["task_progress"].get(task, 0) == int(earned), "Wrong advance " + goal)
        for key in (task, quest):
            start, done = (team[k].get(key, 0) for k in ("started", "completed"))
            check(0 < start <= done if earned else start == done == 0, "Unexpected quest mark " + key)
    return persisted(player)


def verify_plan_retained(home):
    """Use on intervening chapters, including the rejection branch and reload after payment."""
    return plan_data(Path(home).resolve() / "saves" / WORLD, True)[KEY]


def planned_save(world, stage):
    record, = read_player(world / "data/absmod_blade_souls.dat")["data"]["records"]
    bond, = struct.unpack(">d", record["affection"])
    check(bond.is_integer() and (bond == 25 if stage == 3 else 10 <= bond <= 25), "Unexpected friendship checkpoint")
    state = save(world, stage, int(bond))
    state["bond"] = int(bond)
    return state


def audit_preservation(before, after):
    """Only opening the planner may add a completion. Saving one step is not viewing a multi-step sum."""
    check(all(before[key] == after[key] for key in ("inventory", "selected", "record", "xp")),
          "Planner changed carried stock, XP or the original blade")
    for key in ("picked_up", "mined", "crafted", "dropped", "broken", "killed"):
        check(before["stats"].get("minecraft:"+key) == after["stats"].get("minecraft:"+key),
              "Unexpected inventory action during planning")
    team = deepcopy(after["team"])
    quest, task = STATUSES[OPEN]
    del team["task_progress"][task]
    for key in ("started", "completed"):
        del team[key][quest], team[key][task]
    personal = dict(after["personal"])
    del personal[OPEN]
    check(before["team"] == team and before["personal"] == personal, "Another quest, timestamp or reward changed")


def inspect_trace(lines, current, paid):
    inventory = current["inventory"]
    def count(item):
        return sum(r["count"] for r in inventory.values() if r["id"] == item)
    diamonds, lapis, shards = (count(item) for item in (DIAMOND, LAPIS, SHARD))
    check(count(HEART) == count(GUIDE) == 1 and shards >= 2 and -106 not in inventory
          and (diamonds == 0 and 0 <= lapis <= 8 if paid else diamonds == 2 and 16 <= lapis <= 24),
          "Expected the campaign heart, guide, shards and cave ledger")
    sequence = ["PLAN_STOCK"]
    if not paid:
        sequence += ["PLAN_HAND", "PLAN_USE", "PLAN_PRESS", "PLAN_PRESS", "PLAN_PREVIEW",
                     "PLAN_PRESS", "PLAN_PREVIEW", "PLAN_HAND"]
    sequence += ["PLAN_HAND", "PLAN_USE", "PLAN_BILL", "PLAN_COPY", "PLAN_HAND", "PLAN_STOCK"]
    check([s.split(" ", 1)[0] for s in lines if s.startswith("PLAN_")] == sequence,
          "Missing or out-of-order planner event")
    before, after = records(lines, "PLAN_STOCK")
    for row, name in ((before, "source"), (after, "after")):
        check(row["event"] == name and int(row["stage"]) == 2+paid and int(row["bond"]) == current["bond"]
              and int(row["revision"]) == current["record"]["revision"] and int(row["xp"]) == current["xp"]
              and int(row["diamonds"]) == diamonds and int(row["lapis"]) == lapis and int(row["shards"]) == shards
              and row["combined"] == "false" and row["opened"] == ("true" if paid or name == "after" else "false"),
              "Bad plan ledger " + name)
    expected = [(GUIDE, "true", "1"), (GUIDE, "false", "0")]
    uses = [{"reading": "true", "crouch": "false", "hit": "MISS"}]
    if not paid:
        expected = [(HEART, "true", "0"), (HEART, "false", "0")] + expected
        uses.insert(0, {"reading": "false", "crouch": "true", "hit": "MISS"})
    check([(row["item"], row["equipped"], row["off"]) for row in records(lines, "PLAN_HAND")] == expected
          and records(lines, "PLAN_USE") == uses, "Wrong hands or use gesture")
    check([r["key"] for r in records(lines, "PLAN_PRESS")] == ([] if paid else STEPS),
          "Unexpected edit or missing save")
    for saved, row in zip((() if paid else ("false", "true")), records(lines, "PLAN_PREVIEW"), strict=True):
        check(row["saved"] == saved and int(row["slot"]) == current["slot"] and row["soul"] == SOUL
              and int(row["stage"]) == 2 and int(row["target"]) == 3 and int(row["bond"]) == current["bond"],
              "Preview target, owner or version changed")
    ticks = [int(r["tick"]) for s in lines if s.startswith(("PLAN_STOCK ", "PLAN_HAND ", "PLAN_BILL ", "PLAN_PREVIEW "))
             for r in records([s], s.split(" ", 1)[0])]
    check(all(i < j for i, j in zip(ticks, ticks[1:])), "Planner inputs overlap")
    bill, = records(lines, "PLAN_BILL")
    check(bill["status"] == ("ACTIVE" if paid else "READY") and bill["kind"] == ("REACHED" if paid else "CURRENT")
          and int(bill["stage"]) == (3 if paid else 0) and int(bill["target"]) == 3 and int(bill["required"]) == 25
          and int(bill["diamonds"]) == 2 and int(bill["lapis"]) == 16
          and int(bill["shortDiamond"]) == 2-diamonds and int(bill["shortLapis"]) == max(0,16-lapis),
          "The original quote and the remaining gap disagree")
    return bill


def inspect_session(home, current, paid):
    lines = run.read(home / "qa.log").splitlines()
    check(any(s.startswith("FIELD_PASS ") for s in lines) and not any(s.startswith("FIELD_FAIL ") for s in lines)
          and any("All dimensions are saved" in s for s in lines), "Unclosed plan chapter")
    if paid:
        stock, = [i for i, line in enumerate(lines) if line.startswith("THIRD_STOCK event=after ")]
        source, = [i for i, line in enumerate(lines) if line.startswith("PLAN_STOCK event=source ")]
        check(stock < source, "Review must follow the successful workshop")
    bill = inspect_trace(lines, current, paid)
    key = "supply.absmod.paid" if paid else "supply.absmod.bond"
    jar, = (home / "mods").glob("absmod-neoforge-*.jar")
    with ZipFile(jar) as package:
        label = json.loads(package.read("assets/absmod/lang/zh_cn.json"))[key].replace("%s", "25").replace("%1$s", "25")
    check(f"PLAN_COPY key={key} text={label}" in lines and (paid or "25" in label), "Wrong localized explanation")
    for name in (("plan-after-third",) if paid else SCREENS):
        with Image.open(home / "screenshots" / (name + ".png")) as frame:
            check(frame.size == (1080, 720), "Wrong plan frame size")
            frame.verify()
    print("PLAN_VERIFIED", home.name, bill)
    return bill


def verify_plan(home, parent):
    """Verify a first one-step selection, before any stage III payment."""
    home, parent = Path(home).resolve(), Path(parent).resolve()
    old, new = (p / "saves" / WORLD for p in (parent, home))
    before = plan_data(old, False)
    after = plan_data(new, True)
    check({k: v for k, v in after.items() if k != KEY} == before, "Other permanent player settings changed")
    first, last = planned_save(old, 2), planned_save(new, 2)
    audit_preservation(first, last)
    check(read_player(old / "data/absmod_blade_growth.dat") == read_player(new / "data/absmod_blade_growth.dat"),
          "Daily ledger changed during planning")
    return inspect_session(home, last, False)


def verify_plan_review(home, parent):
    """Run alongside verify_workshop(home, parent, 'buyThird'). No extra client process is needed."""
    home, parent = Path(home).resolve(), Path(parent).resolve()
    check(verify_plan_retained(parent) == verify_plan_retained(home), "Changed the saved plan during payment")
    return inspect_session(home, planned_save(home / "saves" / WORLD, 3), True)
