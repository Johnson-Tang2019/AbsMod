"""Reconstruct counter eligibility from combat evidence, then check both saved players and their quests."""
from collections import Counter, defaultdict
import json
from math import isfinite
import re
import struct
from uuid import UUID

from PIL import Image

from field_nbt import read_player
import run
from verify import check, profile, read_table, records


CASES = ("HEALTH", "ABSORPTION", "CONTINUE", "STAY", "SWAP_WARNING", "SWAP_REST", "MISSED", "DARK", "RETREAT",
         "DELAYED", "RETRY", "QUICK", "TWICE")
GOAL = "absmod:progression/duel/hart_return"
TAGS = ("PLAN", "START", "OPEN", "SAMPLE", "LAND", "RETURN", "HIT", "LOSS", "HEAT", "KILL", "LEAVE", "GRANT", "REVIEW")


def tick(row):
    return int(row["tick"])


def outside(origin, point):
    dx = float(point["x"]) - float(origin["x"])
    dz = float(point["z"]) - float(origin["z"])
    radius = float(origin["radius"])
    check(isfinite(dx) and isfinite(dz) and isfinite(radius) and radius > 0, "Invalid warning geometry")
    return dx * dx + dz * dz > radius * radius


def window(events, index, plan, start, end):
    """Use the server's signed-off positions and damage journal, never the quest or its stored score."""
    def rows(tag):
        return [r for r in events[tag] if int(r["index"]) == index]

    opening, = rows("OPEN")
    opened = tick(opening)
    samples = rows("SAMPLE")
    check(start < opened <= end and samples and not outside(opening, samples[0]), "Missing initial position")
    check([tick(s) for s in samples] == list(range(opened, opened + len(samples)))
          and tick(samples[-1]) <= end, "Gap in window observations")
    for sample in samples:
        slot = int(sample["slot"])
        check(slot in (1, 2) and sample["blade"] == plan["original" if slot == 1 else "spare"], "Wrong sword")
    hits = rows("HIT")
    early = [h for h in hits if h["stance"] == "STARFALL"]
    follow = [h for h in hits if h["stance"] == "REST" and h["previous"] == "STARFALL"]
    lands = rows("LAND")
    if not lands:
        check(index > 1 and not follow and not rows("RETURN") and end <= opened + int(opening["duration"])
              and all(s["stance"] == "STARFALL" for s in samples), "Missing landing")
        return None
    landing, = lands
    landed = tick(landing)
    check(landed - opened == int(opening["duration"]) and landed <= end
          and all(s["stance"] == ("STARFALL" if tick(s) < landed else "REST") for s in samples)
          and all(opened <= tick(h) <= landed and opening["_line"] < h["_line"] < landing["_line"] for h in early)
          and all(landing["_line"] < h["_line"] for h in follow), "Invalid starfall interval")
    safe = outside(opening, landing)
    check(landing["outside"] == str(safe).lower(), "Landing geometry mismatch")
    suffered = any(tick(e) == landed and e["stance"] == "STARFALL" for e in events["LOSS"])
    check(safe != suffered, "Wrong landing damage")
    heat = rows("HEAT")
    hazard = index == 1 and plan["case"] in ("HEALTH", "ABSORPTION")
    check(len(heat) == int(hazard), "Wrong environmental damage control")
    if heat:
        event, = heat
        life, shield = float(event["health"]), float(event["shield"])
        check(opened <= tick(event) <= landed and opening["_line"] < event["_line"] < landing["_line"]
              and life >= 0 and shield >= 0
              and (life > 0) == (plan["case"] == "HEALTH") and (shield > 0) == (plan["case"] == "ABSORPTION"),
              "Heat did not isolate the intended damage")
    observations = [opening, *(s for s in samples if tick(s) <= landed)]
    check(all(0 < float(s["health"]) <= 20 and 0 <= float(s["shield"]) <= 8 for s in observations),
          "Invalid player health")
    drops = {field for field in ("health", "shield") if any(float(a[field]) > float(b[field])
             for a, b in zip(observations, observations[1:]))}
    if hazard:
        check(drops == ({"health"} if plan["case"] == "HEALTH" else {"shield"}), "Wrong player loss")
    injured = bool(heat or suffered or drops)
    check(landing["injured"] == str(injured).lower(), "Missed player loss")
    returned = tick(follow[0]) if follow else None
    changed = {s["stance"] for s in samples if int(s["slot"]) == 2 and (not follow or s["_line"] < follow[0]["_line"])}
    valid = not early and not changed and not injured and safe and plan["case"] != "DARK" and returned is not None
    witness = rows("RETURN")
    check(len(witness) == int(bool(follow)), "Wrong number of first contacts")
    delay = None if returned is None else returned - landed
    if returned is not None:
        check(0 <= delay <= int(landing["duration"]) and tick(witness[0]) == returned
              and int(witness[0]["delay"]) == delay and witness[0]["valid"] == str(valid).lower(),
              "Wrong return timing or eligibility")
    else:
        check(tick(samples[-1]) >= min(landed + int(landing["duration"]) - 1, end - 1), "Truncated recovery")
    return dict(opened=opened-start, landed=landed-start, during=len(early), outside=safe, changed=sorted(changed),
                drops=sorted(drops), delay=delay, valid=valid)


def scenario(case, windows):
    first = windows[0]
    valid = [w["delay"] for w in windows if w["valid"]]
    if case in ("CONTINUE", "RETRY"):
        check(first["during"] > 0, "Expected an early hit")
    else:
        check(first["during"] == 0, "Unexpected damage during warning")
    check(first["outside"] == (case != "STAY"), "Wrong landing group")
    changes = {"SWAP_WARNING": ["STARFALL"], "SWAP_REST": ["REST"]}
    check(first["changed"] == changes.get(case, []), "Wrong swap group")
    check((first["delay"] is None) == (case in ("MISSED", "RETRY")), "Wrong first recovery group")
    if case == "RETRY":
        check(len(windows) >= 2 and not first["valid"] and windows[1]["valid"], "Second window not earned")
    elif case == "TWICE":
        check(len(valid) == 2 and valid[0] > valid[1], "Need distinct returns, slower first")
    elif case in ("DELAYED", "QUICK", "RETREAT"):
        check(first["valid"], "Expected clean first window")
    else:
        check(not valid, "Invalid window accepted")
    return valid[0] if valid else None


def battle(events, case):
    plan, = events["PLAN"]
    spawn, = events["START"]
    review, = events["REVIEW"]
    victory = case != "RETREAT"
    check(plan["case"] == case and len(events["KILL"]) == int(victory) and len(events["LEAVE"]) == int(not victory),
          "Wrong encounter group")
    finish, = events["KILL"] or events["LEAVE"]
    start, end = tick(spawn), tick(finish)
    check(tick(plan) < start < end < tick(review) and float(spawn["hp"]) == 320, "Wrong start or end")
    remaining, previous, phase = 320, start, None
    for number, hit in enumerate(events["HIT"], 1):
        at = tick(hit)
        after = float(hit["after"])
        check(number == int(hit["n"]) and previous <= at <= end and remaining == float(hit["before"]) > after >= 0
              and hit["weapon"] == plan["original"] and hit["stance"] != "ASCEND", "Invalid authorized hit")
        if after == 160:
            phase = at
        if after < 160:
            check(phase is not None and at >= phase + 35, "Invalid second phase")
        remaining, previous = after, at
    check(phase is not None and (remaining == 0) == victory, "Wrong health at exit")
    if victory:
        check(spawn["target"] == finish["target"] and abs(end-start-int(finish["ticks"])) <= 1
              and previous == end, "Wrong victor timing")
    else:
        # LEAVE prints a Java float directly, while HIT widens that same value to a double.
        check(float(finish["distance"]) > 32 and remaining > 0
              and struct.pack(">f", float(finish["hp"])) == struct.pack(">f", remaining), "Missing retreat")
    hits, losses = len(events["HIT"]), len(events["LOSS"])
    check(all(int(e["n"]) == i and start <= tick(e) <= end and float(e["amount"]) > 0
              for i, e in enumerate(events["LOSS"], 1)), "Retaliation mismatch")
    check(int(review["hits"]) == hits == int(review["wear"]) and int(review["losses"]) == losses
          and 0 < float(review["walk"]) < 2.5 * (end-start+1), "Unexpected wear or motion")
    count = len(events["OPEN"])
    check(count > 0 and all(1 <= int(row["index"]) <= count for tag in ("SAMPLE", "LAND", "RETURN", "HEAT")
                            for row in events[tag]), "Missing starfall")
    groups = [window(events, i, plan, start, end) for i in range(1, count + 1)]
    complete = [w for w in groups if w is not None]
    check(complete and complete[0]["opened"] + start >= phase + 35, "Missing first complete window")
    result = scenario(case, complete)
    return dict(case=case, original=plan["original"], spare=plan["spare"], target=spawn["target"],
                victory=victory, ticks=int(finish.get("ticks", 0)), hits=hits, losses=losses,
                windows=complete, result=result if victory else None)


def parse(lines):
    success, = records(lines, "HART_PASS")
    owner = UUID(success["owner"])
    check(int(success["rounds"]) == len(CASES) and not records(lines, "HART_FAIL"), "Incomplete session")
    groups = [defaultdict(list) for _ in CASES]
    for number, raw in enumerate(lines):
        if not raw.startswith("HART_") or raw.startswith("HART_PASS "):
            continue
        tag = raw.split()[0][5:]
        row = dict(re.findall(r"(\w+)=([^\s]+)", raw))
        index = int(row["round"]) - 1
        check(tag in TAGS and 0 <= index < len(groups), "Unknown fight or event")
        groups[index][tag].append(dict(row, _line=number))
    results, scores = [], []
    wins = 0
    for case, events in zip(CASES, groups):
        result = battle(events, case)
        results.append(result)
        wins += int(result["victory"])
        granted = result["result"] is not None and not scores
        if result["result"] is not None:
            scores.append(result["result"])
        review, = events["REVIEW"]
        check(int(review["wins"]) == wins and int(review["accepted"]) == len(scores)
              and int(review["last"]) == (scores[-1] if scores else -1) and int(review["best"]) == min(scores, default=-1)
              and int(review["grants"]) == int(bool(scores)), "Wrong live results")
        check(len(events["GRANT"]) == int(granted), "Early or duplicate achievement")
        if granted:
            grant, = events["GRANT"]
            check(UUID(grant["owner"]) == owner and tick(grant) >= tick(events["KILL"][0]), "Premature grant")
    check(len(scores) == 4 and scores[0] > scores[2], "Missing slow and fast returns")
    spare = UUID(results[0]["spare"])
    check(all(UUID(r["spare"]) == spare for r in results) and
          len({owner, spare, *(UUID(r[k]) for r in results for k in ("original", "target"))}) == 2 * len(results) + 2,
          "Reused sword or hart identity")
    return owner, results


def saved(player, owner, results):
    check(player["UUID"] == owner.bytes, "Wrong player")
    persisted = player["NeoForgeData"]["PlayerPersisted"]
    scores = [r["result"] for r in results if r["result"] is not None]
    ledger = persisted["absmod:duel_techniques"]
    check(ledger["schema"] == 1 and ledger["hart_return"] == dict(wins=len(scores), best=min(scores), last=scores[-1]),
          "Persisted challenge score")
    won = [r for r in results if r["victory"]]
    last = won[-1]
    expected = dict(wins=len(won), best=min(r["ticks"] for r in won), last=last["ticks"], hits=last["hits"],
                    losses=last["losses"], clean=sum(r["losses"] == 0 for r in won))
    check(persisted["absmod:guardian_reviews"]["moonveil_hart"] == expected, "Wrong solo record")
    roles = {role: struct.pack(">d", 320 if role == "blade" else 0) for role in ("blade", "bow", "staff", "gun", "other")}
    check(persisted["absmod:guardian_roles"]["moonveil_hart"] == dict(v=1, **expected, **roles), "Wrong damage report")
    swords, souls, totals = {}, set(), Counter()
    for stack in player["Inventory"]:
        totals[stack["id"]] += stack["count"]
        if "meow_blade" not in stack["id"]:
            continue
        data = stack["components"]
        mastery = data["absmod:weapon_mastery"]
        key = UUID(bytes=mastery["id"])
        soul = UUID(bytes=data["absmod:blade_soul"]["soul_id"])
        check(stack["count"] == 1 and key not in swords and soul not in souls, "Duplicate original")
        souls.add(soul)
        swords[key] = stack
    check(totals["absmod:cherry_crystal"] == 1 and totals["absmod:moonveil_heart"] == len(won), "Ritual cost or reward")
    check(len(swords) == len(results) + 1, "Missing sword")
    for row in [*results, dict(case="SPARE", original=results[0]["spare"], hits=0, victory=False)]:
        key = UUID(row["original"])
        stack = swords[key]
        data = stack["components"]
        kills = int(row["victory"])
        expected = dict(id=key.bytes, kills=kills, points=kills*5, rank=0, art=0)
        item = "dark_meow_blade_stage_4" if row["case"] == "DARK" else "meow_blade_stage_4"
        check(stack["id"] == "absmod:" + item and data["absmod:weapon_mastery"] == expected
              and data.get("minecraft:damage", 0) == row["hits"], "Wrong wear, route or mastery")


def verify(base, jar):
    profile(base, None)
    manifest = read_table(base / "profile.json")
    check(manifest.get(jar.name) == run.digest(jar) and manifest == {
        f.name: run.digest(f) for f in (base / "mods").glob("*.jar")}, "Changed candidate or dependencies")
    args = run.read(base / "launch.args").splitlines()
    check("-Dabsmod.hartCounterField=absmod-hartcounter-" + base.name in args, "Wrong field")
    owner, results = parse(run.read(base / "qa.log").splitlines())
    world = base / "saves" / ("absmod-hartcounter-" + base.name)
    data, level = world / "playerdata" / f"{owner}.dat", world / "level.dat"
    saved(read_player(data), owner, results)
    saved(read_player(level, limit=64 << 20)["Data"]["Player"], owner, results)
    progress, quests = world / "advancements" / f"{owner}.json", world / "ftbquests" / f"{owner}.snbt"
    personal, team = read_table(progress), read_table(quests)
    check(UUID(team["uuid"]) == owner, "Wrong FTB team")
    for suffix, goal in (("CF", GOAL), ("1A", "absmod:progression/moonveil_call"),
                         ("1B", "absmod:progression/moonveil_phase"), ("1C", "absmod:progression/moonveil_victory")):
        task, quest = ("56D0715C" + group + "0000" + suffix for group in ("22", "11"))
        check(personal[goal]["done"] and team["task_progress"][task] == 1 and team["completed"][task] > 0
              and team["completed"][quest] > 0, "Missing personal or team progress " + goal)
    evidence = [data, level, progress, quests, base / "profile.json", base / "launch.args", base / "qa.log"]
    pack = base / "config/ftbquests/quests"
    evidence.extend(pack / name for name in ("chapters/absmod_progression.snbt", "lang/zh_cn.snbt", "lang/en_us.snbt"))
    for i in [*range(1, len(results) + 1), "strike", "secured"]:
        frame = base / "screenshots" / f"hart-{i}.png"
        with Image.open(frame) as image:
            check(image.size == (960, 720), "Wrong screenshot size")
            image.verify()
        evidence.append(frame)
    report = dict(owner=str(owner), candidate=manifest[jar.name], results=results,
                  sha256={p.relative_to(base).as_posix(): run.digest(p) for p in evidence})
    output = base / "hart-counter-result.json"
    if output.exists():
        check(json.loads(run.read(output)) == report, "Evidence changed")
    else:
        run.write(output, json.dumps(report, indent=2) + "\n")
    print("HART_COUNTER_PASS", base.name, report["candidate"], "rounds=13 wins=12 scores=4 grants=1 snapshots=2")
    return report
