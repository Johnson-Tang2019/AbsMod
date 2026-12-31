"""Read a closed two-tray chain and independently account for the sword, inventory and all quest credits."""

import argparse
from pathlib import Path
import re
from uuid import UUID

from field_nbt import read_player
from heart_check import check_quests
from reopen import snapshot
from review import closed_files
import run
from tray_session import CHAPTER, DIGEST, FILENAME
from trophy_portal import chunks, regions
from verify import check, read_table, records


# Each entry adds exactly these advancements and ends at this sword revision.
STEPS = {
    "heart": (0, "root field_guide resonance normal_stage_1 tempering/open "
                 "spring_tray/seed spring_tray/chime spring_tray/harvest"),
    "shore": (7, "manifest bond blossom_bath spirit_bath"),
    "follow": (13, ""),
    "spar": (17, "blossom_cut"),
    "upgrade": (18, "normal_stage_2"),
    "recheck": (18, ""),
}


def sealed(base):
    chain = []
    while True:
        check(base.is_relative_to(run.ROOT / "build") and base.resolve() == base
              and re.fullmatch("[0-9]{13}", base.name),
              "Expected an isolated local session")
        proof = base / ("heart-result.json" if (base / "heart-result.json").is_file() else "stage-result.json")
        check(proof.is_file() and len(chain) < len(STEPS), "No sealed result or invalid ancestry")
        row = read_table(proof)
        check(row["session"] == base.name and row["sha256"] == DIGEST == run.digest(base / "mods" / FILENAME),
              "Wrong session or release")
        check("All dimensions are saved" in run.read(base / "qa.log"), "Missing clean shutdown")
        chain.append((base, row, run.digest(proof)))
        if proof.name == "heart-result.json":
            check(len(chain) == len(STEPS), "Expected the last recheck and all five earlier worlds")
            return reversed(chain)
        base = run.ROOT / read_table(base / "source.json")["location"]


def progress(base, team, personal, expected, old_team, old_personal):
    check_quests(base, [])
    quests = read_table(base / "quest-input" / CHAPTER)["quests"]
    check(len(quests) == 347 and all(not q.get("rewards") and len(q["tasks"]) == 1 for q in quests),
          "Changed main chapter or reward")
    task = {q["tasks"][0]["advancement"]: (q["id"], q["tasks"][0]["id"]) for q in quests}
    check({k for k, v in personal.items() if k in task and v.get("done")} == expected, "Wrong personal unlocks")
    check(team["task_progress"] == {task[k][1]: 1 for k in expected}
          and set(team["completed"]) == {key for k in expected for key in task[k]}
          and all(v > 0 for v in team["completed"].values()), "Unexpected task credit")
    check(team["claimed_rewards"] == {} and team["rewards_blocked"] is False, "Unexpected reward activity")
    for field in ("completed", "task_progress", "started"):
        check(old_team.get(field, {}).items() <= team[field].items(), "Changed FTB history " + field)
    check(all(personal.get(k) == v for k, v in old_personal.items()), "An earlier criterion changed")


def inventory(world, data, player, phase, owner, soul, revision, previous):
    for p in (data["Player"], player):
        check(p["UUID"] == owner.bytes and p["Inventory"] == player["Inventory"] and not p["EnderItems"]
              and "absmod_resonance" not in p, "Wrong owner, inventory, ender chest or escrow")
    # These isolated flat worlds have no mobs, pickups or companions left at shutdown.
    check(not any(c["Entities"] for region in regions(world) for c in chunks(region)), "Uncleared entities")
    blade = "absmod:meow_blade" + ("_stage_2" if phase in ("upgrade", "recheck") else "")
    wanted = {-106: ("minecraft:amethyst_shard", 2), 2: ("absmod:resonance_heart", 1), 3: (blade, 1),
              4: ("minecraft:brush", 1), 5: ("absmod:field_guide", 1), 8: ("minecraft:iron_pickaxe", 1)}
    if phase in ("shore", "follow", "spar"):
        wanted.update({1: ("minecraft:amethyst_shard", 8), 7: ("minecraft:copper_ingot", 8)})
    bag = player["Inventory"]
    check(len(bag) == len(wanted) and {i["Slot"]: (i["id"], i["count"]) for i in bag} == wanted, "Stock drift")
    refs = [(i["Slot"], i["components"]["absmod:blade_soul"]["soul_id"])
            for i in bag if "absmod:blade_soul" in i.get("components", {})]
    check(refs == ([(3, soul.bytes)] if soul else []), "Missing or duplicate sword link")
    store = world / "data/absmod_blade_souls.dat"
    if not soul:
        check(not store.exists() or not read_player(store)["data"]["records"], "Pre-bound source")
        return
    record, = read_player(store)["data"]["records"]
    check(record["owner_id"] == owner.bytes and record["soul_id"] == soul.bytes and record["revision"] == revision
          and record["form"] == "sword" and "carrier" not in record and record["route"] == "normal"
          and record["stage"] == (2 if phase in ("upgrade", "recheck") else 1), "Changed soul or sword")
    # Combat changes the growth record, not the most recent form-transfer journal.
    journal, = (world / "data/absmod_spirit_transfers").glob("*.dat")
    check(journal.stem == str(soul) and read_player(journal) == (previous if phase == "spar" else record),
          "Unexpected handoff journal")
    return record


def audit(base):
    expected, team, personal, soul, prior_sword = set(), {}, {}, None, None
    for (home, row, digest), phase in zip(sealed(base), STEPS, strict=True):
        revision, adds = STEPS[phase]
        check(row.get("chapter", "heart") == phase, "Missing chapter " + phase)
        world = home / "saves" / ("absmod-spring-tray-" + home.name)
        check(world.resolve() == world, "Linked world")
        files = snapshot(world)
        if phase == "heart":
            owner = UUID(row["owner"])
            pack = snapshot(home / "quest-input")
        else:
            src = read_table(home / "source.json")
            check(src["session"] == row["source"] == previous and src["files"] == prior_files
                  and src["previous"] == prior_digest and row["saved"] == files, "Broken world handover")
            check(src["expected"] == (str(soul) if soul else "-"), "Changed declared soul")
            soul = soul or UUID(row["soul"])
            ids = records(run.read(home / "qa.log").splitlines(), "STAGE_ID")
            check(ids and all(r["soul"] == str(soul) for r in ids) and row["soul"] == str(soul)
                  and int(ids[-1]["revision"]) == row["revision"] == revision, "Changed soul trace")
        check(row["owner"] == str(owner) and snapshot(home / "quest-input") == pack, "Owner or quest input changed")
        check(all(Path(k).name != "session.lock" and (home / k).resolve() == home / k
                  and (home / k).is_relative_to(home) and run.digest(home / k) == v for k, v in row["files"].items()),
              "Sealed evidence changed")
        level, player, ftb, goals, _ = closed_files(world)
        prior_sword = inventory(world, read_player(level, 64 << 20)["Data"], read_player(player),
                                phase, owner, soul, revision, prior_sword)
        before_team, before_personal = team, personal
        team, personal = read_table(ftb), read_table(goals)
        check(UUID(team["uuid"]) == owner, "Wrong team")
        expected.update("absmod:progression/" + k for k in adds.split())
        progress(home, team, personal, expected, before_team, before_personal)
        previous, prior_files, prior_digest = home.name, files, digest
        print("CHAIN_OK", phase, home.name, "files", len(files), "soul", soul, "revision", revision,
              "quests", len(expected), "claims", len(team["claimed_rewards"]), digest)


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--verify", type=Path, required=True, help="Directory of the final sealed recheck checkpoint")
    audit(cli.parse_args().verify.absolute())
