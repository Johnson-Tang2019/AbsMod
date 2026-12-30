"""Read sealed guardian saves, compare their two player copies and preserve every source file."""
import re
from uuid import UUID

from field_nbt import read_player
from reopen import snapshot
from review import closed_files
import run
from verify import check, profile, read_table


BASE = run.ROOT / "build/season49/echo-journal"
KEY = "absmod:nether_echoes"
GOALS = ("lion", "scorpion", "phoenix", "trio", "exchange", "repeat")
REVIEW = ("cinder_lion", "magma_scorpion", "ember_phoenix")
GOLD = "absmod:rose_gold_ingot"
GEM = "minecraft:amethyst_shard"
ECHO = "minecraft:echo_shard"
GUIDE = "absmod:field_guide"


def folder(parent, session):
    check(re.fullmatch("[0-9]{13}", session), "Expected a numeric field session")
    path = parent / session
    check(path.resolve() == path, "Unexpected linked session")
    return path


def state(world, owner, expected):
    level, player, team_file, progress_file, _ = closed_files(world)
    check(player.stem == team_file.stem == owner, "Wrong owner or FTB team")
    result = None
    for p in (read_player(player), read_player(level, 64 << 20)["Data"]["Player"]):
        check(p["UUID"] == UUID(owner).bytes and p["playerGameType"] == 0, "Expected survival player")
        data = p["NeoForgeData"]["PlayerPersisted"]
        inventory = {row["Slot"]: row for row in p["Inventory"]}
        check(len(inventory) == len(p["Inventory"]), "Duplicate slot")
        item = dict(data=data, inventory=inventory, xp=tuple(p[key] for key in ("XpLevel", "XpP", "XpTotal")))
        check(result is None or result == item, "Player and world owner snapshots disagree")
        result = item
    progress, team = read_table(progress_file), read_table(team_file)
    check(UUID(team["uuid"]) == UUID(owner), "Bad team owner")
    for i, key in enumerate(GOALS):
        goal = "absmod:progression/nether_echoes/" + key
        task, quest = (f"56D0715C{kind}0000{0xD9+i:02X}" for kind in ("22", "11"))
        done = bool(expected & (1 << i))
        check(bool(progress.get(goal, {}).get("done")) == done
              and team["task_progress"].get(task, 0) == int(done)
              and all((team["completed"].get(code, 0) > 0) == done for code in (quest, task)),
              "Unexpected personal or FTB state " + key)
    result["team"] = {k: team[k] for k in ("task_progress", "started", "completed", "claimed_rewards")}
    result["personal"] = {k: v for k, v in progress.items() if k.startswith("absmod:") and v.get("done")}
    return result


def original(row, item, count):
    return row and row["id"] == item and row["count"] == count and not row.get("components")


def origin(mode, session):
    """Only closed repository QA sessions with a separately sealed report are eligible."""
    if mode == "LEGACY":
        base = folder(run.ROOT / "build/season22/nine", session)
        name, proof, log = "absmod-nine-", "nine.json", "reopen.log"
    elif mode == "RELAY":
        paths = (BASE.parent / "nether-echo", BASE.parent / "echo-qa/build/season49/nether-echo")
        candidates = [p for p in (folder(parent, session) for parent in paths) if (p / "echo-result.json").is_file()]
        check(len(candidates) == 1, "Need one sealed Nether campaign")
        base, name, proof, log = candidates[0], "absmod-nether-echo-", "echo-result.json", "qa.log"
    else:
        check(mode == "REOPEN", "Unknown source")
        base = folder(BASE, session)
        name, proof, log = "absmod-echo-journal-", "echo-journal-result.json", "qa.log"
    world, report = base / "saves" / (name + session), base / proof
    check(report.is_file() and report.resolve() == report and world.resolve() == world
          and all(p.resolve() == p and not p.is_symlink() for p in world.rglob("*"))
          and "All dimensions are saved" in run.read(base / log), "Need a closed unlinked source and its report")
    proof_data = read_table(report)
    owner = proof_data["player" if mode == "LEGACY" else "owner"]
    jar, = (base / "mods").glob("absmod-neoforge-*.jar")
    profile(base, None)
    check(read_table(base / "profile.json") == {p.name: run.digest(p) for p in (base / "mods").glob("*.jar")},
          "Different source profile")
    evidence = proof_data["files" if mode == "RELAY" else "sha256"]
    for key, value in evidence.items():
        path = base / key
        check(base in path.resolve().parents and path.resolve() == path and run.digest(path) == value,
              "Source evidence changed " + key)
    for path in [*closed_files(world)[:4], base / log]:
        check(path.relative_to(base).as_posix() in evidence, "Missing proof " + path.name)
    marks = {"LEGACY": 0, "RELAY": 15, "REOPEN": 31}[mode]
    before = state(world, owner, marks)
    data, bag = before["data"], before["inventory"]
    for guardian in REVIEW:
        check(data["absmod:guardian_reviews"][guardian]["wins"] > 0
              and data["absmod:guardian_roles"][guardian]["wins"] > 0, "Missing recorded win " + guardian)
    if mode == "LEGACY":
        check(jar.name.startswith("absmod-neoforge-0.43.") and KEY not in data and len(proof_data["records"]) == 9
              and bag[2]["id"] == GUIDE and bag[-106]["id"] == "absmod:cherry_crystal" and 35 not in bag,
              "Not a pre-echo nine-win save")
    elif mode == "RELAY":
        check(proof_data["sha256"] == run.digest(jar) and proof_data["world"] == world.name
              and (proof_data["mask"], proof_data["rounds"]) == (7, 0)
              and [(f["kind"], f["mask"]) for f in proof_data["fights"]] == list(zip(REVIEW, [1, 3, 7]))
              and proof_data["supply"] == {GUIDE: 1, GOLD: 2, GEM: 8}
              and data[KEY] == dict(schema=1, mask=7, rounds=0)
              and bag[5]["id"] == GUIDE and original(bag.get(6), GOLD, 2) and original(bag.get(7), GEM, 8)
              and -106 not in bag, "Expected a real fresh three-seal campaign")
    else:
        check(proof_data["mode"] == "RELAY" and proof_data["world"] == world.name
              and proof_data["candidate"] == run.digest(jar) and proof_data["measurements"]["exchanges"] == 1
              and data[KEY] == dict(schema=1, mask=0, rounds=1)
              and bag[5]["id"] == GUIDE and original(bag.get(-106), GOLD, 1) and original(bag.get(7), GEM, 4),
              "Expected one completed exchange")
        _, campaign, prior = origin("RELAY", proof_data["source"])
        check(read_table(base / "source.json") == prior and prior["owner"] == owner, "Campaign changed")
        retained("RELAY", campaign, before)
    witness = dict(mode=mode, session=session, owner=owner, report=run.digest(report),
                   candidate=run.digest(jar), files=snapshot(world))
    print("ECHO_PARENT", session, mode, len(witness["files"]), "files", flush=True)
    return world, before, witness


def retained(mode, prior, after):
    """Predict the single transaction from the exact original inventory, without trusting receipt messages."""
    data = prior["data"].copy()
    inventory = prior["inventory"].copy()
    if mode == "RELAY":
        data[KEY] = dict(schema=1, mask=0, rounds=1)
        gold = inventory.pop(6)
        inventory[-106] = dict(gold, Slot=-106, count=1)
        inventory[7] = dict(inventory[7], count=4)
        check(not any(s["id"] == ECHO for s in inventory.values()), "Unexpected echo before trade")
        slot = next(i for i in range(36) if i not in inventory)
        inventory[slot] = dict(Slot=slot, id=ECHO, count=1)
    check(after["inventory"] == inventory and prior["xp"] == after["xp"], "Wrong item or XP change")
    check(data == after["data"], "Changed persistent records")
    check(all(after["personal"].get(k) == v for k, v in prior["personal"].items()), "Personal credit changed")
    for group, values in prior["team"].items():
        check(all(after["team"][group].get(k) == v for k, v in values.items()), "Changed team " + group)


def controlled(p):
    check(p["data"][KEY] == dict(schema=1, mask=0, rounds=2, future="keep"),
          "Expected two exchanges and preserved extension")
    inventory = p["inventory"]
    check(set(inventory) == {-106, 0, 2, 21, 31, 32} and inventory[0]["id"] == GUIDE
          and original(inventory[-106], GOLD, 1) and original(inventory[21], GEM, 4)
          and original(inventory[2], ECHO, 1), "Wrong controlled inventory")
    for slot, kind, size in ((31, GEM, 3), (32, ECHO, 63)):
        stack = inventory[slot]
        check(stack["id"] == kind and stack["count"] == size
              and "Set aside" in stack["components"]["minecraft:custom_name"], "Modified protected stack")
