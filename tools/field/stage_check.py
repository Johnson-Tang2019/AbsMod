"""Validate a sealed growth checkpoint against the predecessor's unmodified world and private player data."""
import json
import math
import struct
from uuid import UUID

from PIL import Image
from field_nbt import read_player
from review import closed_files
from reopen import snapshot
import run
from second_stage import PHASES
from spring_tray_check import GEM, region
from verify import check, profile, read_table, records

SHA = "4075c381d203355182406098d2b3e1e7d7fa5bde8df5119a7e32fa09ed966b2e"
LIST_PHASES = ("replace", "clear", "empty")
TIER_TWO = dict(role="blade", route="normal", stage=1, target=2, convert=0)
TIER_THREE = dict(role="blade", route="normal", stage=2, target=3, convert=0)


def verify(base, publish, *, review_jar=None):
    import second_stage
    world = second_stage.check_root(base)
    source = read_table(base / "source.json")
    last = run.ROOT / source["location"]
    previous = second_stage.check_root(last)
    check(source["files"] == snapshot(previous), "Original world changed")
    phase = source["chapter"]
    precursor = last / ("heart-result.json" if phase == "shore" else "stage-result.json")
    check(source["previous"] == run.digest(precursor), "Old handover changed")
    old = read_table(precursor)
    check(old["session"] == source["session"] == last.name, "Source ID mismatch")
    check(phase in PHASES, "Unknown checkpoint")
    prior_plan = {"clear": TIER_THREE, "empty": None}.get(phase, TIER_TWO)
    plan = {"replace": TIER_THREE, "clear": None, "empty": None}.get(phase, TIER_TWO)
    check(old["plan"] == prior_plan, "Wrong archived selection")
    if phase != "shore":
        check(old["chapter"] == PHASES[PHASES.index(phase) - 1], "Checkpoint skip")
        check(old["saved"] == source["files"], "Predecessor has changed")
    jar, = (base / "mods").glob("absmod-neoforge-*.jar")
    resume = review_jar is not None
    expected_sha = run.digest(review_jar) if resume else SHA
    check(profile(base, None) == expected_sha[:12] and run.digest(jar) == expected_sha, "Different build")
    if resume:
        check(phase == "replace" and jar.name == review_jar.name
              and base.parent == run.ROOT / "build/season51/review-transfer"
              and "-Dabsfield.resumeBill=true" in run.read(base / "launch.args").splitlines(),
              "Wrong 0.51 transfer checkpoint")
    log = run.read(base / "qa.log")
    lines = log.splitlines()
    end, = records(lines, "TRAY_PASS")
    phase_end, = records(lines, "STAGE_END")
    check("TRAY_FAIL " not in log and "All dimensions are saved" in log and end["mode"] == "resume"
          and phase_end["chapter"] == phase and end["locale"] == "zh_cn", "Incomplete test")
    check(end["owner"] == old["owner"], "Different player")
    owner, soul = UUID(end["owner"]), UUID(phase_end["soul"])
    check(phase == "shore" or old["soul"] == str(soul), "Soul replaced")
    level, player, team_file, progress, stats = closed_files(world)
    main = read_player(player)
    data = read_player(level, 64<<20)["Data"]
    check(data["DayTime"] == 0 and data["Time"] > old["ticks"], "Unexpected calendar")
    for p in (main, data["Player"]):
        check(p["UUID"] == owner.bytes and p["playerGameType"] == 0 and p["Inventory"] == main["Inventory"]
              and not p.get("absmod_resonance"), "Player mismatch or outstanding escrow")
        saved = p["NeoForgeData"]["PlayerPersisted"]
        check(saved.get("absmod:supply_plan") == plan and ("absmod:supply_plan" in saved) == (plan is not None),
              "Unexpected plan change")
    stage = 1 if phase in ("shore", "follow", "spar") else 2
    bag = {r["Slot"]: r for r in main["Inventory"]}
    check(len(bag) == len(main["Inventory"]), "Duplicate saved slot")
    blade, = [r for r in bag.values() if r["id"].startswith(("absmod:meow_blade", "absmod:spectral_meow_blade"))]
    check(blade["id"] == ("absmod:meow_blade_stage_2" if stage == 2 else "absmod:meow_blade") and blade["count"] == 1
          and blade["components"]["absmod:blade_soul"]["soul_id"] == soul.bytes, "Unexpected blade identity")
    check(bag[-106] == dict(id=GEM, count=2, Slot=-106) and bag[4]["components"]["minecraft:damage"] == 6,
          "Reserve or brush changed")
    for material in (GEM, "minecraft:copper_ingot"):
        count = sum(v["count"] for k, v in bag.items() if v["id"] == material and k >= 0)
        check(count == (8 if stage == 1 else 0), material)
    check(not any(v["id"] == "minecraft:cod" for v in bag.values()), "Gift not consumed")
    book = read_player(world / "data/absmod_blade_souls.dat")["data"]
    record, = book["records"]
    expected_bond = {"shore": 4, "follow": 6}.get(phase, 10)
    check(record["soul_id"] == soul.bytes and record["owner_id"] == owner.bytes and record["stage"] == stage
          and record["form"] == "sword" and "carrier" not in record and record["revision"] == int(phase_end["revision"])
          and struct.unpack(">d", record["affection"])[0] == expected_bond, "World soul disagrees")
    day, = read_player(world / "data/absmod_blade_growth.dat")["data"]["days"]
    fought = PHASES.index(phase) >= 2
    check(day["soul"] == soul.bytes and day["day"] == 0 and day["bathed"] == day["talked"] == day["gifted"] == 1
          and day["follow"] == (0 if phase == "shore" else 2) and day["combat"] == (4 if fought else 0)
          and len(set(day["targets"])) == len(day["targets"]) == (40 if fought else 0), "Unexpected daily record")
    actions = read_table(base / "quest-input/chapters/absmod_progression.snbt")["quests"]
    goals, team = read_table(progress), read_table(team_file)
    completed = read_table(closed_files(previous)[2])["completed"]
    check(UUID(team["uuid"]) == owner and all(team["completed"].get(k) == v for k, v in completed.items()),
          "Old progress or timestamps changed")
    credits = {}
    for name in (
        "manifest", "bond", "blossom_bath", "spirit_bath", "normal_stage_1", "normal_stage_2", "normal_stage_3",
        "tempering/open", "tempering/plan", "spring_tray/seed", "spring_tray/chime", "spring_tray/harvest",
    ):
        criterion = "absmod:progression/" + name
        q, = [q for q in actions if q["tasks"][0].get("advancement") == criterion]
        goal, task = q["id"], q["tasks"][0]["id"]
        done = name not in ("normal_stage_3", "tempering/plan") and (name != "normal_stage_2" or stage == 2)
        check(goals.get(criterion, {}).get("done", False) == done and team["task_progress"].get(task, 0) == int(done)
              and all((team["completed"].get(k, 0) > 0) == done for k in (task, goal)), "Credit " + name)
        if done:
            credits[name] = goal
    check(goals.get("absmod:progression/blossom_cut", {}).get("done", False) == fought
          and team["task_progress"].get("56D0715C22000016", 0) == int(fought)
          and all((team["completed"].get(key, 0) > 0) == fought for key in ("56D0715C11000016", "56D0715C22000016")),
          "First hostile hit not reflected in both logs")
    combat = read_table(stats)["stats"]["minecraft:custom"]
    check((combat.get("minecraft:damage_dealt", 0) > 0) == fought and not combat.get("minecraft:mob_kills"),
          "Unexpected damage or kill")
    photos = [r["name"] for r in records(lines, "TRAY_FRAME")]
    check(0 < len(photos) == len(set(photos)) == int(end["frames"]), "Missing screenshots")
    files = [base / name for name in ("qa.log", "profile.json", "launch.args", "source.json", "fixture.json")]
    for name in photos:
        check(name and name.isascii() and name.replace("-", "").isalnum(), "Invalid frame name")
        img = base / "screenshots" / (name + ".png")
        with Image.open(img) as frame:
            frame.load()
            check(frame.size == (960, 720), "Image size " + name)
        files.append(img)
    trays = region(world / "region/r.0.0.mca", True)
    audit(phase, lines, old, world, previous, bag, day, record, stats, trays, photos, resume=resume)
    report = dict(
        session=base.name, source=last.name, owner=str(owner), sha256=expected_sha, chapter=phase, soul=str(soul),
        revision=record["revision"], stage=stage, bond=expected_bond, ticks=data["Time"], plan=plan,
        wear=blade["components"].get("minecraft:damage", 0), trays=trays, credits=credits, images=photos,
        saved=snapshot(world), files={p.relative_to(base).as_posix(): run.digest(p) for p in files},
    )
    file = base / "stage-result.json"
    if publish:
        with file.open("x", encoding="utf8", newline="\n") as stream:
            json.dump(report, stream, ensure_ascii=False, indent=2)
            stream.write("\n")
    check(report == read_table(file), "Changed archive")
    print("STAGE_VERIFIED", phase, base.name, soul, report["stage"], report["bond"], len(photos), run.digest(file))
    return report


def audit(phase, lines, old, world, previous, bag, day, record, stats, trays, photos, *, resume=False):
    expected = {
        "shore": ["01-reopened", "02-only-copper", "03-ripe", "04-six", "05-four",
                  "06-materials-ready", "07-talk", "08-gift", "09-bath", "10-return"],
        "follow": ["11-follow-1", "11-follow-2", "12-back"],
        "spar": ["13-ready-low", "14-blocked", "15-first", "16-fortieth", "17-equipped"],
        "upgrade": ["18-ready", "19-confirm", "20-paid", "21-paid-list"],
        "recheck": ["22-reopen", "23-next-tier", "24-equipped"],
        "replace": ["25-old-list", "26-replace", "27-saved", "28-stage-three"],
        "clear": ["29-reopened", "30-cleared"],
        "empty": ["31-empty"],
    }
    if resume:
        expected["replace"] = ["24-paid-hud", "25-old-list", "25-resume", "26-replace", "27-saved", "28-stage-three"]
    check(photos == expected[phase], "Missing or out-of-order frames")
    original = {v["Slot"]: v for v in read_player(closed_files(previous)[1])["Inventory"]}
    for slot, key in ((2, "resonance_heart"), (5, "field_guide"), (8, None), (-106, None)):
        check(original[slot] == bag[slot] and (not key or bag[slot]["id"] == "absmod:" + key),
              "Unexpected collateral change")
    if phase != "shore":
        check(bag[4] == original[4], "Brush changed")
    if phase in ("follow", "recheck") or phase in LIST_PHASES:
        check(bag == original, "Inventory not conserved")
    check(set(bag) == ({1, 2, 3, 4, 5, 7, 8, -106} if record["stage"] == 1 else {2, 3, 4, 5, 8, -106}),
          "Unexpected carried item")
    check(record["route"] == "normal" and day["hits"] == 0, "Route or combat carryover")
    journal, = list((world / "data/absmod_spirit_transfers").glob("*.dat"))
    backup = read_player(journal)
    check(journal.stem == str(UUID(bytes=record["soul_id"])) and backup["soul_id"] == record["soul_id"]
          and backup["owner_id"] == record["owner_id"] and backup["stage"] == record["stage"]
          and backup["revision"] <= record["revision"] and (phase == "spar" or backup == record),
          "Transaction record")
    check(set(trays) == {"7", "9"} and all(t["age"] == ("1" if phase == "shore" else "3")
           and t["notes"] == "0" and t["tinted"] == "false" for t in trays.values()), "Lost planted tray")
    lists = records(lines, "STAGE_LIST")
    check([(s["status"], int(s["gems"]), int(s["copper"])) for s in lists] == {
        "shore": [("ACTIVE", 0, 0), ("ACTIVE", 0, 8), ("READY", 8, 8)],
        "follow": [], "spar": [("READY", 8, 8)], "upgrade": [("READY", 8, 8), ("ACTIVE", 0, 0)],
        "recheck": [("ACTIVE", 0, 0)], "replace": [("ACTIVE", 0, 0)], "clear": [], "empty": [],
    }[phase] and all((s["bond"], s["from"], s["to"]) == ("10", "1", "2") for s in lists), "Incorrect live list")
    identity = records(lines, "STAGE_ID")
    check(identity and all(UUID(line["soul"]).bytes == record["soul_id"]
              and (line["armed"], line["links"], line["active"]) ==
              (("1", "0", "0") if line["form"] == "sword" else ("0", "1", "1")) for line in identity), "Identity drift")
    if phase == "shore":
        check([r["key"] for r in records(lines, "TRAY_NOTICE")] ==
              ["bud", "note", "note", "chime", "harvest", "seed", "harvest", "seed"], "Bad fruit sequence")
        check("absmod:blade_soul" not in original[3].get("components", {}) and original[3]["id"] == "absmod:meow_blade",
              "Expected the unbound blade from the workbench")
        check(records(lines, "STAGE_FIXTURE") == [dict(copper="8", cod="1")], "Unexpected assistance")
        harvest = records(lines, "STAGE_HARVEST")
        check([(r["name"], int(r["gems"]), int(r["offhand"])) for r in harvest] ==
              [("six", 6, 2), ("seed-a", 5, 2), ("four", 9, 2), ("seed-b", 8, 2)], "Unbalanced harvest")
        check([(r["form"], r["bond"]) for r in identity] == [("spirit", "0"), ("sword", "4")], "Missing bath or gift")
    elif phase == "follow":
        steps = records(lines, "STAGE_TRACK")
        check(len(steps) >= 19 and all(0 < float(r["range"]) < 16 and 4 + int(r["credits"]) == float(r["bond"])
                                  for r in steps), "Tracking gap")
        dt = (int(steps[-1]["wall"]) - int(steps[0]["wall"])) / 1e9
        ticks = int(steps[-1]["tick"]) - int(steps[0]["tick"])
        counter = "minecraft:custom"
        prior = read_table(closed_files(previous)[4])["stats"][counter]
        now = read_table(stats)["stats"][counter]
        check(ticks >= 11960 and dt >= ticks / 20 - 1
              and now.get("minecraft:sprint_one_cm", 0) == prior.get("minecraft:sprint_one_cm", 0)
              and now["minecraft:walk_one_cm"] - prior["minecraft:walk_one_cm"] >= 230000, "Insufficient walking")
        check([int(r["bond"]) for r in identity] == [4, 4, 5, 6, 6], "Wrong follow sequence")
    elif phase in LIST_PHASES:
        check(len(identity) == 2 and all(row["form"] == "sword" and row["tier"] == "2"
              and int(row["revision"]) == old["revision"] == record["revision"] for row in identity),
              "Plan changed the blade")
        checklist(phase, lines, world, previous, resume=resume)
    else:
        workshop(phase, lines, old, bag, day, record)


def workshop(phase, lines, old, bag, day, record):
    swap, = records(lines, "STAGE_SWAP")
    paid = phase == "upgrade"
    clicks = records(lines, "STAGE_CLICK")
    # The screen may consume a disabled click. Only game state establishes payment.
    check([c["enabled"] for c in clicks] == (["true", "false"] if paid else ["false"])
          and (not paid or clicks[0]["accepted"] == "true"), "Wrong workshop click sequence")
    guards = records(lines, "STAGE_GUARD")
    blocked, held = ("1", "6", "false", "8"), ("1", "10", "false", "8")
    spent, low = ("2", "10", "true", "0"), ("2", "10", "false", "0")
    check([(g["tier"], g["bond"], g["done"], g["gems"]) for g in guards] == {
       "spar": [blocked, blocked], "upgrade": [held, spent, spent], "recheck": [low, low]
    }[phase] and all(g["gems"] == g["copper"] for g in guards), "Materials or tier mismatch")
    wear = int(swap["afterWear"])
    check(int(swap["beforeWear"]) == old["wear"] and int(swap["before"]) == old["stage"]
          and int(swap["after"]) == record["stage"] and int(swap["paid"]) == (8 if paid else 0)
          and wear == math.ceil(old["wear"] * int(swap["afterMax"]) / int(swap["beforeMax"]))
          and int(swap["beforeMax"]) == (1561 if old["stage"] == 1 else 1800)
          and int(swap["afterMax"]) == (1561 if record["stage"] == 1 else 1800)
          and swap["reserve"] == "2", "Wrong transaction")
    if phase == "spar":
        hits = records(lines, "STAGE_HIT")
        targets = [UUID(row["target"]).bytes for row in hits]
        check(len(hits) == 41 and targets[0] == targets[1] and targets[1:] == day["targets"]
              and all(int(r["wear"]) == n and float(r["before"]) > float(r["after"]) > 0
                      and (r["repeat"] == "true") == (n == 2) and float(r["bond"]) == 6 + max(1, n - 1) // 10
                      for n, r in enumerate(hits, 1)), "Combat credit or damage")
        wear = 41
    else:
        check(record["revision"] == old["revision"] + int(paid), "Settlement repeated")
    check(bag[3]["components"]["minecraft:damage"] == wear, "Wrong archived wear")


def checklist(phase, lines, world, previous, *, resume=False):
    before, after = closed_files(previous), closed_files(world)
    check(read_table(before[2]) == read_table(after[2]) and read_table(before[3]) == read_table(after[3]),
          "Checklist changed FTB or personal advancement data")
    for name in ("absmod_blade_souls.dat", "absmod_blade_growth.dat"):
        check(read_player(previous / "data" / name) == read_player(world / "data" / name),
              "Checklist changed soul or daily growth")
    check(not records(lines, "STAGE_SWAP") and not records(lines, "STAGE_HIT"), "Unexpected combat or settlement")
    check([r["key"] for r in records(lines, "STAGE_BUTTON")] == {
        "replace": ["mastery.absmod.tab.2", "supply.absmod.next" if resume else "mastery.absmod.plan.open",
                    "supply.absmod.replace"],
        "clear": ["supply.absmod.clear"], "empty": [],
    }[phase], "Wrong planner or guide clicks")
    buttons = records(lines, "STAGE_PLAN")
    check([(r["saved"], r["slot"], r["bond"], r["tier"], r["target"]) for r in buttons] ==
          ([("false", "3", "10", "2", "2"), ("true", "3", "10", "2", "3")] if phase == "replace" else []),
          "Saved badge or tier mismatch")
    full = ("ACTIVE", "25", "2", "16")
    empty = ("NONE", "0", "0", "0")
    check([(r["frame"], r["status"], r["bond"], r["diamonds"], r["lapis"]) for r in records(lines, "STAGE_CHECKLIST")] == {
        "replace": [("28-stage-three", *full)],
        "clear": [("29-reopened", *full), ("30-cleared", *empty)],
        "empty": [("31-empty", *empty)],
    }[phase], "Guide values or removal mismatch")
