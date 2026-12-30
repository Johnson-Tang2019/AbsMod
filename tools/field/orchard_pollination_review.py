"""Cross-check client models, quest persistence and the server action transcript."""
import json
from uuid import UUID
from zipfile import ZipFile

from orchard_pollination import folder, snapshot, source
from verify import check, read_table, records

PLANT = "plant0 plant1 plant2 plant3 "
CASES = {
    "legacy": PLANT + "feed1_0 feed2_0 feed2_1 feed3_0 feed3_1 feed3_2",
    "upgrade": "oldGreen firstLoad oldPair markedAgain feed1_6 noBrushPick oldFruit emptyAgain loadBeforeQuit",
    "reopen": "afterReconnect savedPick savedRepeat feed1_0 feed1_1 feed1_2 nextOrdinary",
    "fresh": PLANT + "feed3_0 feed3_1 breakLoad breakPair breakRipe feedLoad feedPair feed1_5 "
                     "feed1_6 guardRipe fedPick fedRepeat sunLoad sunPair waitForSun sunPick sunRepeat",
    "controls": PLANT + "feed2_0 feed3_0 feed3_1 cancelLoad sameBud afterCancel changeLoad toTwin "
                        "backToOriginal afterChange replaceLoad swapInPlace afterReplace stickLoad stickPair "
                        "stickRipe stickPick priorLoad firstMark nextLoad noDuplicate otherMark",
}
EXPECTED = {
    # Final garden, number of bone meals, wear, quest mask, minimum fruit, maximum fruit.
    "legacy": ("0123", 26, 0, 0, 0, 0),
    "upgrade": ("0720", 25, 1, 3, 2, 3),
    "reopen": ("0020", 22, 1, 7, 7, 10),
    "fresh": (None, 28, 3, 7, 7, 9),
    "controls": ("0560", 29, 3, 3, 2, 3),
}
YIELDS = {"oldFruit": (2, 3), "savedPick": (3, 4), "nextOrdinary": (2, 3), "stickPick": (2, 3),
          "breakRipe": (1, 1), "fedPick": (3, 4), "sunPick": (3, 4)}
SLOTS = dict(PLANT=1, GROW=3, SWEEP=2, PICK=8, TAP=5, CHANGE=4, RETURN=2, REPLACE=2, SUN=8, REMOVE=8)
MESSAGES = {
    "collect": "firstLoad loadBeforeQuit breakLoad feedLoad sunLoad cancelLoad changeLoad replaceLoad "
               "stickLoad priorLoad nextLoad",
    "pollinate": "oldPair breakPair feedPair sunPair stickPair firstMark otherMark",
    "cancel": "sameBud",
    "need_bud": "oldGreen afterReconnect afterCancel afterChange afterReplace",
    "already": "markedAgain noDuplicate",
    "ripe": "noBrushPick guardRipe stickRipe",
    "harvest": "savedPick fedPick sunPick",
}
CUES = {step: key for key, names in MESSAGES.items() for step in names.split()}


def branch(before, step):
    prior, current = before["garden"], step["garden"]
    name, index, action = step["name"], int(step["branch"]), step["action"]
    check(len(prior) == len(current) == 4 and index in range(4), "Invalid fruit position")
    expected = {"breakRipe": "REMOVE", "toTwin": "CHANGE", "backToOriginal": "RETURN",
                "swapInPlace": "REPLACE", "waitForSun": "SUN", "stickPick": "TAP"}.get(name)
    if not expected:
        expected = ("PLANT" if name.startswith("plant") else "GROW" if name.startswith("feed") and "_" in name
                    else "SWEEP" if step["cue"] not in ("-", "harvest") else "PICK")
    check(expected == action, f"Incorrect interaction at {name}")
    old, new = prior[index], current[index]
    if action == "SUN":
        check(old == "5" and new == "7" and all(a <= b <= "3" for a, b in zip(prior[:2], current[:2]))
              and prior[3] == current[3] == "x", "Bad random growth")
        return
    check(prior[:index] + prior[index + 1:] == current[:index] + current[index + 1:],
          f"Unrelated branch changed at {name}")
    if action == "PLANT":
        valid = old == "x" and new == "0" and name == f"plant{index}"
    elif action == "GROW":
        valid = old in "01256" and new == str(int(old) + 1) and name == f"feed{index}_{old}"
    elif action == "REMOVE":
        valid = old == "7" and new == "x"
    elif action in ("PICK", "TAP"):
        stage = "7" if step["cue"] == "harvest" or action == "TAP" else "3" if name in YIELDS else "0"
        valid = old == stage and new == "0"
    elif step["cue"] == "pollinate":
        valid = old in "012" and new == str(int(old) + 5)
    else:
        allowed = {"collect": "0", "cancel": "0", "need_bud": "12", "already": "56", "ripe": "7", "-": "0"}
        valid = old == new and old in allowed[step["cue"]]
    check(valid, f"Wrong stage or mark at {name}")


def transcript(lines, cfg, report):
    mode, before, final = cfg["mode"], report["start"], report["final"]
    steps = report["steps"]
    check([s["name"] for s in steps] == CASES[mode].split(), "Unexpected sequence")
    garden, meal, wear, quests, low, high = EXPECTED[mode]
    if garden is None:
        check(final["garden"][2:] == "0x" and all(stage in "0123" for stage in final["garden"][:2]),
              "Random growth changed a harvested or broken fruit")
    else:
        check(final["garden"] == garden, "Unexpected final garden")
    check(tuple(int(final[k]) for k in ("flowers", "meal", "wear", "personal", "loose")) ==
          (4, meal, wear, quests, 0) and low <= int(final["fruit"]) <= high, "Unexpected final count")
    clicks, drops = records(lines, "POLLEN_CLICK"), records(lines, "POLLEN_DROP")
    used = [s for s in steps if s["action"] in ("PLANT", "GROW", "SWEEP", "PICK", "TAP")]
    check([s["name"] for s in used] == [r["name"] for r in clicks], "Duplicate or missing gesture")
    check([s["name"] for s in steps if s["name"] in YIELDS] == [r["name"] for r in drops]
          and len({UUID(r["uuid"]) for r in drops}) == len(drops), "Different physical drop evidence")
    for row, event in zip(used, clicks):
        x = (6, 7, 9, 10)[int(row["branch"])]
        pos = (x << 38) | (8 << 12) | (102 if row["action"] == "PLANT" else 101)
        check(int(event["pos"]) == pos and row["slot"] == event["slot"]
              and int(row["start"]) <= int(event["tick"]) <= int(row["tick"]), "Wrong server click")
        if row["action"] == "PLANT":
            check(event["face"] == "down", "Wrong leaf face")
        elif cfg.get("both_faces") and row["cue"] in ("pollinate", "harvest"):
            check(event["face"] == "north", "Wrong observation angle")
    for event in drops:
        row, = [r for r in steps if r["name"] == event["name"]]
        check(row["drops"] == event["amount"] and int(row["start"]) <= int(event["tick"]) <= int(row["tick"]),
              "Drop occurred outside the action")
    notices = records(lines, "POLLEN_NOTICE")
    check([r["key"] for r in notices if r["overlay"] == "true"] ==
          [s["cue"] for s in steps if s["cue"] != "-"], "Action bar differs from server results")
    check([r["key"] for r in notices if r["overlay"] == "false"] ==
          (["basket.ready"] if mode in ("fresh", "reopen") else []), "Incorrect first-pick tutorial")
    images = {"begin", "final"}
    for step in steps:
        name, action = step["name"], step["action"]
        cue = CUES.get(name, "-")
        check(step["cue"] == cue and int(step["slot"]) == SLOTS[action] and int(step["clicks"]) == int(step in used)
              and int(before["tick"]) < int(step["start"]) < int(step["tick"]), f"Wrong action {name}")
        branch(before, step)
        gain = {"collect": 1, "pollinate": 2, "harvest": 4}.get(cue, 0)
        check(int(step["personal"]) == (int(before["personal"]) | gain)
              and int(step["wear"]) == int(before["wear"]) + (gain == 2)
              and int(step["meal"]) == int(before["meal"]) - (action == "GROW")
              and int(step["flowers"]) == int(before["flowers"]) - (action == "PLANT"), f"Bad debit at {name}")
        lo, hi = YIELDS.get(name, (0, 0))
        check((step["ordinary"] == "true") == (before["ordinary"] == "true" or lo > 1)
              and lo <= int(step["drops"]) <= hi and int(step["fruit"]) + int(step["loose"]) ==
              int(before["fruit"]) + int(before["loose"]) + int(step["drops"]), f"Wrong yield at {name}")
        if action not in ("GROW", "PLANT") or name == "plant3":
            images.add(name)
        if cue in ("pollinate", "harvest"):
            images.add(name + "-before")
        if cue == "harvest" and cfg.get("both_faces"):
            images.add(name + "-south")
        before = step
    check(set(report["screenshots"]) == {"orchard-" + name + ".png" for name in images}, "Different screenshots")
    check(int(before["fruit"]) + int(before["loose"]) == int(final["fruit"]), "Did not collect every drop")
    grown = records(lines, "POLLEN_GROW")
    if mode == "fresh":
        check([r["stage"] for r in grown] in (["6", "7"], ["7"])
              and all(r["name"] == "waitForSun" for r in grown), "Missing natural growth")
    else:
        check(not grown, "Unexpected natural growth")
    if cfg.get("both_faces") and mode != "legacy":
        check(records(lines, "POLLEN_SHAPE") == [dict(stage=str(i), ordinary="4", marked="2") for i in range(4)],
              "Incorrect lower selection")
        hits = records(lines, "POLLEN_HIT")
        check([r["name"] for r in hits] == [r["name"] for r in steps if r["cue"] == "harvest"]
              and all(2 <= float(r["height"]) < 4 for r in hits), "Wrong position on lower cherry")


def models(jar, lines, legacy):
    rows = records(lines, "POLLEN_MODEL")
    if legacy and not rows:
        return
    check(len(rows) == 4, "Missing client models")
    with ZipFile(jar) as archive:
        def block_model(name):
            path = "assets/absmod/models/block/" + name + ".json"
            return sum(len(part["faces"]) for part in json.loads(archive.read(path))["elements"])
        if not legacy:
            states = json.loads(archive.read("assets/absmod/blockstates/hanging_cherries.json"))["multipart"]
            check(len(states) == 8, "Unexpected composite states")
        for age, row in enumerate(rows):
            base = "hanging_cherries_" + str(age)
            extra = "orchard/extra_cherry_" + str(age)
            check(row == dict(stage=str(age), base=str(block_model(base)), added=str(0 if legacy else block_model(extra))),
                  f"Different live model {age}")
            if not legacy:
                for name, flag in ((base, {}), (extra, {"pollinated": "true"})):
                    check(dict(when=dict(age=str(age), **flag), apply=dict(model="absmod:block/" + name)) in states,
                          f"Incorrect condition on {name}")


def progress(base, cfg, owner, start, final):
    world = base / "saves" / cfg["world"]
    adv = read_table(world / "advancements" / f"{owner}.json")
    team = read_table(world / "ftbquests" / f"{owner}.snbt")
    check(UUID(team["uuid"]) == owner, "Unrelated team")
    marks = int(final["personal"])
    check(final["quests"] == str(marks) and marks < 8, "Personal / quest mismatch")
    for i, key in enumerate(("gather", "pair", "pick", "cordial", "tart", "spring")):
        done = bool(marks & (1 << i))
        task = f"56D0715C220000D{i + 3}"
        node = f"56D0715C110000D{i + 3}"
        check(adv.get("absmod:progression/orchard/" + key, {}).get("done", False) == done
              and team["task_progress"].get(task, 0) == int(done)
              and all((team["completed"].get(k, 0) > 0) == done for k in (node, task)),
              f"Incorrect saved credit for {key}")
    check(adv.get("absmod:progression/harvest_dew_cherries", {}).get("done", False)
          == (final["ordinary"] == "true"), "Wrong ordinary progress")
    if cfg["origin"]:
        other = source(cfg["origin"], cfg["mode"])
        report = read_table(folder(cfg["origin"]) / "observations.json")
        check(snapshot(other) == read_table(base / "source.json") and other.name == world.name
              and str(owner) == report["owner"], "Changed source world or owner")
        for key, value in report["final"].items():
            if key not in ("mode", "tick"):
                check(value == start[key], f"Reload changed {key}")
        old = read_table(other / "ftbquests" / f"{owner}.snbt")
        check(old["uuid"] == team["uuid"] and old["name"] == team["name"], "Changed team")
        for field in ("task_progress", "started", "completed"):
            check(old[field].items() <= team[field].items(), f"Rewrote {field}")
        prior = read_table(other / "advancements" / f"{owner}.json")
        for key, state in prior.items():
            if key.startswith("absmod:progression/") and state.get("done"):
                check(adv.get(key) == state, f"Prior advancement rewritten {key}")
