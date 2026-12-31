"""Compare the captured player, FTB completion times, exact item deltas and original campaign proof."""
import json
from pathlib import Path

from PIL import Image

from echo_journal_check import quest_files
from echo_journal_save import ECHO, GEM, GOLD, GUIDE, KEY, REVIEW, folder, origin, original, retained, state
from reopen import snapshot
from review import closed_files
import run
from verify import check, profile, read_table, records


RELEASE = "d944ec3ab6a475877b5babe46760361eeb4f4a9781c7fd85d9615ee72bcb5dd5"
FIRST = "1798595168951"
FIRST_REPORT = "03447902706bc1c72bb319a959d2d1a0a386881ea44fb4c69c971af711ff70ec"
STAGING = run.ROOT / "build/season50/relay-qa"
LOCAL = Path(__file__).resolve().parents[2]
BASE = LOCAL / "build/season50/echo-repeat"
JUST_PAID = LOCAL / "build/season49/echo-journal"
GUNS = run.ROOT / "build/season50/gun-qa/build/season49/nether-echo"
TASK = "56D0715C220000DE"
QUEST = "56D0715C110000DE"
GOAL = "absmod:progression/nether_echoes/repeat"


def path_for(session, parents, name):
    matches = [path for path in {folder(root, session) for root in parents} if (path / name).is_file()]
    check(len(matches) == 1, "Expected a unique closed QA session")
    return matches[0]


def dependencies(base, jar=None):
    profile(base, None)
    manifest = read_table(base / "profile.json")
    name, expected = ("absmod-neoforge-0.49.0+1.21.1.jar", RELEASE) if jar is None else (jar.name, run.digest(jar))
    check(manifest.get(name) == expected
          and manifest == {p.name: run.digest(p) for p in (base / "mods").glob("*.jar")}, "Different QA profile")


def sealed(mode, session):
    """Require a second set of real victories, or the verified exchange made from that campaign."""
    check(mode in ("trade", "restart"), "Unknown relay phase")
    trade = mode == "trade"
    filename = "echo-result.json" if trade else "echo-repeat-result.json"
    roots = (GUNS, run.ROOT / "build/season49/nether-echo") if trade else (BASE, STAGING / "build/season50/echo-repeat")
    base = path_for(session, roots, filename)
    proof = base / filename
    report = read_table(proof)
    owner = report["owner"]
    world = base / "saves" / (("absmod-nether-echo-" if trade else "absmod-echo-repeat-") + session)
    check(world.resolve() == world and proof.resolve() == proof and report["world"] == world.name
          and all(p.resolve() == p and not p.is_symlink() for p in world.rglob("*"))
          and "All dimensions are saved" in run.read(base / "qa.log"), "Need a sealed, closed world")
    dependencies(base)
    evidence = report["files"]
    for path, expected in evidence.items():
        file = base / path
        check(file.resolve() == file and base in file.parents and run.digest(file) == expected,
              "Changed evidence " + path)
    for file in [*closed_files(world)[:4], base / "qa.log", base / "launch.args", base / "profile.json"]:
        check(file.relative_to(base).as_posix() in evidence, "Missing proof " + file.name)
    player = state(world, owner, 31 if trade else 63)
    ledger = dict(schema=1, mask=7 if trade else 0, rounds=1 if trade else 2)
    check(player["data"][KEY] == ledger, "Unexpected personal balance")
    bag = player["inventory"]
    check(bag[5]["id"] == GUIDE and original(bag.get(4), ECHO, 1 if trade else 2), "Missing original shard or book")
    if trade:
        _, first, witness = origin("REOPEN", FIRST)
        check(report["sha256"] == RELEASE and report["mask"] == 7 and report["rounds"] == 1
              and report["parent"] == FIRST and report["supply"] == {GUIDE: 1, GOLD: 1, GEM: 4, ECHO: 1}
              and witness["report"] == FIRST_REPORT and witness["owner"] == owner
              and read_table(base / "source.json") == witness, "Wrong parent or release")
        check([(r["role"], r["kind"], r["mask"]) for r in report["fights"]]
              == list(zip(["GUN"] * 3, REVIEW, (1, 3, 7))), "Need three renewed rifle seals")
        check(original(bag.get(-106), GOLD, 1) and original(bag.get(7), GEM, 4), "Wrong second payment supplies")
        for slot in (1, 2, 3, 4, 5, 7, -106):
            check(bag[slot] == first["inventory"][slot], "Original item changed " + str(slot))
        for boss in REVIEW:
            check(all(player["data"][key][boss]["wins"] == 2
                      for key in ("absmod:guardian_reviews", "absmod:guardian_roles")), "Missing second win")
        for key, value in first["team"]["completed"].items():
            check(player["team"]["completed"].get(key) == value, "Changed earlier FTB timestamp")
        for key, value in first["personal"].items():
            check(player["personal"].get(key) == value, "Changed original advancement")
    else:
        check(report["mode"] == "trade" and report["sha256"] == RELEASE and report["ledger"] == ledger,
              "Need a real second exchange")
        prior = read_table(base / "source.json")
        _, campaign, expected = sealed("trade", report["source"])
        check(expected == prior and expected["owner"] == owner, "Missing rifle parent")
        compare(campaign, player, True)
    witness = dict(mode=mode, session=session, owner=owner, candidate=RELEASE, report=run.digest(proof),
                   files=snapshot(world))
    print("REPEAT_PARENT", mode, session, "files", len(witness["files"]), flush=True)
    return world, player, witness


def compare(before, after, trade):
    """Predict the only permitted ledger and inventory changes. Keep original completion timestamps."""
    predicted = before.copy()
    if trade:
        predicted["data"] = before["data"] | {KEY: dict(schema=1, mask=0, rounds=2)}
        bag = predicted["inventory"] = before["inventory"].copy()
        del bag[-106], bag[7]
        bag[4] = dict(bag[4], count=2)
    retained("unchanged", predicted, after)
    check(set(after["personal"]) - set(before["personal"]) == ({GOAL} if trade else set()), "Wrong personal update")
    for key, table in before["team"].items():
        allowed = set()
        if trade:
            if key == "task_progress":
                allowed.add(TASK)
            elif key in ("started", "completed"):
                allowed.update([TASK, QUEST])
        added = set(after["team"][key]) - set(table)
        check(added <= allowed and (key == "started" or added == allowed), "Unexpected team update " + key)
    done = after["team"]["completed"]
    check(done[TASK] > done["56D0715C220000DD"] and done[QUEST] > done["56D0715C110000DD"],
          "Second task predates first payment")


def replay(lines, owner, trade, xp):
    mode = "trade" if trade else "restart"
    check(records(lines, "REPEAT_PASS") == [dict(mode=mode, owner=owner)]
          and not records(lines, "REPEAT_FAIL"), "Incomplete exchange or restart")
    states = []
    points = ("loaded", "overview", "preview", "confirmed", "closing") if trade else ("loaded", "closing")
    for point in points:
        paid = not trade or point in ("confirmed", "closing")
        states.append(dict(point=point, owner=owner, mask="0" if paid else "7", rounds="2" if paid else "1",
                           credits="63" if paid else "31", echo="2" if paid else "1", gold="0" if paid else "1",
                           amethyst="0" if paid else "4", xp=str(xp)))
    check(records(lines, "REPEAT_STATE") == states, "Wrong live balance or XP")
    clicks = records(lines, "REPEAT_CLICK")
    if trade:
        check([(r["page"], r["id"], r["duplicate"]) for r in clicks] == [
              ("overview", "9", "false"), ("preview", "9", "true")]
              and len({r["menu"] for r in clicks}) == 2, "Missing second confirmation or duplicate")
    else:
        check(not clicks, "Tried to trade on restart")
    notices = [dict(type="nether_echo.absmod.received", overlay="false", exact="true")] if trade else []
    check(records(lines, "REPEAT_NOTICE") == notices, "Unexpected exchange receipt")


def verify(base, jar, archive=False):
    fingerprint = run.digest(jar)
    upgrade = jar.name == "absmod-neoforge-0.50.0+1.21.1.jar"
    check(upgrade or fingerprint == RELEASE, "Wrong release")
    dependencies(base, jar if upgrade else None)
    source = read_table(base / "source.json")
    mode, owner = source["mode"], source["owner"]
    trade = mode == "trade"
    _, before, expected = sealed(mode, source["session"])
    check(expected == source, "Changed source evidence")
    world = base / "saves" / ("absmod-echo-repeat-" + base.name)
    launch = run.read(base / "launch.args").splitlines()
    check("-Dabsmod.echoRepeat=" + world.name in launch and "-Dabsmod.echoPhase=" + mode in launch,
          "Wrong world or phase")
    log = run.read(base / "qa.log")
    check("All dimensions are saved" in log, "World still open")
    replay(log.splitlines(), owner, trade, before["xp"][2])
    after = state(world, owner, 63)
    compare(before, after, trade)
    if upgrade:
        check(mode == "restart", "Do not spend a second time during migration")
        chapter, *languages = quest_files(base)
        quests = read_table(chapter)["quests"]
        check(len(quests) == 347 and all(len(read_table(p)) == 795 for p in languages), "Missing 0.50 pack")
        routes = ("seed", "chime", "harvest", "tint", "blossom", "harmony")
        for index, path in enumerate(routes, 0xDF):
            uid, tid = (f"56D0715C{prefix}0000{index:02X}" for prefix in ("11", "22"))
            quest, = [row for row in quests if row["id"] == uid]
            task, = quest["tasks"]
            goal = "absmod:progression/spring_tray/" + path
            check(task["id"] == tid and task["advancement"] == goal and goal not in after["personal"]
                  and not any(uid in table or tid in table for table in after["team"].values()),
                  "Missing or prematurely earned objective " + path)
    files = [base / name for name in ("source.json", "profile.json", "launch.args", "qa.log")]
    files.extend(closed_files(world))
    files.extend(quest_files(base))
    expected_frames = {"before", "overview", "preview", "paid"} if trade else {"restart"}
    shots = sorted((base / "screenshots").glob("*.png"))
    check({p.stem for p in shots} == expected_frames, "Missing or unexpected frame")
    for path in shots:
        with Image.open(path) as image:
            check(image.size == (960, 720), "Wrong screen size")
            image.verify()
        files.append(path)
    task = after["team"]["completed"]
    report = dict(mode=mode, world=world.name, owner=owner, source=source["session"], ledger=after["data"][KEY],
                  credits=63, xp=after["xp"][2], echo=after["inventory"][4]["count"], sha256=fingerprint,
                  completion={key: task["56D0715C110000" + key] for key in ("D9", "DA", "DB", "DC", "DD", "DE")},
                  files={p.relative_to(base).as_posix(): run.digest(p) for p in files})
    result = base / "echo-repeat-result.json"
    if archive and not result.exists():
        run.write(result, json.dumps(report, indent=2) + "\n")
    else:
        check(read_table(result) == report, "Changed report")
    print("REPEAT_VERIFIED", base.name, mode, "rounds=2 echo=2 credits=63 playerCopies=2", "frames", len(shots))
    return report
