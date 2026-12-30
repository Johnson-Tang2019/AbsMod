"""Independently replay the fox's half-health shot, genuine reload and first eligible follow-up."""
from collections import Counter, defaultdict
import json
import re
import struct
from uuid import UUID

from PIL import Image

from field_nbt import read_player
import run
from verify import check, profile, read_table, records


CASES = ("EMPTY", "SKIP", "LATE_START", "LATE_FINISH", "INTERRUPT", "SWAP_BACK", "EARLY", "EXPIRED",
         "RETREAT", "DELAYED", "QUICK", "DARK")
BOUNDARIES = ("LATE_FINISH", "EARLY", "DELAYED", "EXPIRED")
GOAL = "absmod:progression/duel/fox_reload"
TAGS = ("PLAN", "START", "SHOT", "HIT", "HALF", "SAMPLE", "BEGIN", "FINISH", "REQUEST", "RESUME",
        "FOLLOW", "LOSS", "LEAVE", "KILL", "GRANT", "REVIEW")


def tick(row):
    return int(row["tick"])


def line(row):
    # Server log order distinguishes old and new shots on the transition tick.
    return row["_line"]


def active(shot, hit, resume):
    return line(resume) < line(shot) < line(hit) and tick(resume) <= tick(shot) <= tick(hit) <= tick(resume) + 40


def reloads(events, half, resume, capacity):
    rows = sorted(events["BEGIN"] + events["FINISH"], key=line)
    stock = int(events["PLAN"][0]["stock"])
    cycles = []
    current, opened = None, None
    for row in rows:
        count = int(row["magazine"])
        during = line(half) < line(row) < line(resume)
        check((row["phase"] == "ASCEND") == during, "Wrong reload phase")
        if row["_tag"] == "BEGIN":
            opened = line(row)
            spent = sum(line(s) < line(row) for s in events["SHOT"])
            check(int(row["stock"]) == stock and stock + count + spent == 512 + capacity
                  and 0 <= count < capacity, "Ammo at start")
            current = dict(start=tick(row), loaded=count, began_awake=during, end=None, completed=False)
            cycles.append(current)
            continue
        check(current is not None and tick(row) > current["start"] and count == capacity, "Finish without real reload")
        stock -= count - current["loaded"]
        check(stock == int(row["stock"]) >= 0 and not any(opened < line(s) < line(row)
                                                        for s in events["SHOT"]), "Feed mismatch")
        partial = current["loaded"] > 0
        if partial:
            tactical = [s for s in events["SAMPLE"] if opened < line(s) < line(row)
                        and s["slot"] == "1" and s["tactical"] == "true"]
            check(row["tactical"] == "true" and tactical, "No tactical state")
            # The feed may precede the official finish by several ticks. Verify both independently.
            fed = [s for s in tactical if int(s["magazine"]) == capacity and int(s["stock"]) == stock]
            check(fed and all(int(s["magazine"]) == current["loaded"] and
                  int(s["stock"]) == stock + capacity - current["loaded"] for s in tactical[:len(tactical)-len(fed)])
                  and tactical[-len(fed):] == fed, "Unexplained tactical feed")
            current.update(feed=tick(fed[0]), fed_awake=line(fed[0]) < line(resume))
        switched = any(s["slot"] != "1" and line(s) < line(row) for s in events["SAMPLE"])
        valid = partial and int(half["magazine"]) > 0 and current["began_awake"] and during and not switched
        check(row["eligible"] == str(valid).lower(), "Wrong completion decision")
        current.update(end=tick(row), finished_awake=during, completed=valid)
        current = None
    check(stock == int(events["REVIEW"][0]["stock"]), "Unexplained reserve change")
    return cycles


def follow(events, shots, resume, cycles):
    candidates = [h for h in events["HIT"] if active(shots[h["bullet"]], h, resume)]
    swapped = [row for row in events["SAMPLE"] if row["slot"] != "1"]
    first = candidates[0] if candidates else None
    eligible = first is not None and any(c["completed"] for c in cycles) and not any(
        line(s) < line(first) for s in swapped)
    check(len(events["FOLLOW"]) == int(eligible), "Wrong number of qualifying rounds")
    if eligible:
        result, = events["FOLLOW"]
        delay = tick(first) - tick(resume)
        check(tick(result) == tick(first) and result["bullet"] == first["bullet"]
              and int(result["delay"]) == delay, "Not the first effective new round")
        return delay
    return None


def scenario(events, case, shots, half, resume, cycles, result):
    changed = [e for e in events["SAMPLE"] if e["slot"] == "2"]
    check(bool(changed) == (case in ("INTERRUPT", "SWAP_BACK")), "Wrong switch control")
    check((int(half["magazine"]) == 0) == (case == "EMPTY"), "Unexpected trigger ammo")
    partial = [c for c in cycles if c["loaded"]]
    check(len(partial) == len(events["REQUEST"]) == int(case not in ("EMPTY", "SKIP")), "Wrong reload group")
    canceled = [c for c in cycles if c["end"] is None]
    check(len(canceled) == int(case == "INTERRUPT"), "Unexpected aborted reload")
    check((result is not None) == (case in ("RETREAT", "DELAYED", "QUICK", "DARK")), "Wrong qualifying group")
    if case not in ("EARLY", "EXPIRED"):
        check(any(active(shots[h["bullet"]], h, resume) for h in events["HIT"]), "Control also missed the window")
    if not partial:
        if case == "EMPTY":
            check(any(c["began_awake"] and c["loaded"] == 0 for c in cycles), "Missing empty control")
        return
    cycle, = partial
    request, = events["REQUEST"]
    check(int(request["magazine"]) == cycle["loaded"] and (request["stance"] == "ASCEND")
          == (case != "LATE_START"), "Wrong reload request")
    check(cycle["began_awake"] == (case != "LATE_START"), "Wrong start window")
    if case == "INTERRUPT":
        check(cycle["end"] is None and any(cycle["start"] <= tick(e) and line(e) < line(changed[0])
              and e["tactical"] == "true" for e in events["SAMPLE"])
              and line(changed[-1]) < line(resume), "No actual interruption")
        return
    check(cycle["finished_awake"] == (case not in ("LATE_START", "LATE_FINISH")), "Wrong finish window")
    check(cycle["fed_awake"] == (case != "LATE_START"), "Wrong feed window")
    if case == "SWAP_BACK":
        check(changed and all(line(e) > line(resume) for e in changed), "Missing switch after reload")
    if case in ("EARLY", "EXPIRED"):
        premature = [s for s in events["SHOT"] if cycle["end"] < tick(s) and line(s) < line(resume)]
        followups = [h for h in events["HIT"] if line(shots[h["bullet"]]) > line(resume)]
        check(len(premature) == int(case == "EARLY") and followups
              and tick(followups[0]) > tick(resume) + 40, "Wrong firing control")
        if case == "EARLY":
            check(not any(line(s) > line(resume) and tick(s) <= tick(resume) + 40 for s in events["SHOT"]),
                  "Premature shot was followed by an in-window shot")


def battle(events, case):
    plan, = events["PLAN"]
    spawn, = events["START"]
    half, = events["HALF"]
    resume, = events["RESUME"]
    review, = events["REVIEW"]
    victory = case != "RETREAT"
    key, capacity = ("dark_blossom_gun_stage_4", 30) if case == "DARK" else ("blossom_gun_stage_3", 28)
    check(plan["case"] == case and plan["key"] == key and int(plan["magazine"]) == capacity
          and int(plan["stock"]) == 512 and len(events["KILL"]) == int(victory)
          and len(events["LEAVE"]) == int(not victory), "Wrong encounter or gun")
    finish, = events["KILL"] or events["LEAVE"]
    start, end = tick(spawn), tick(finish)
    check(tick(plan) < start < tick(half) < tick(resume) < end < tick(review) and float(spawn["hp"]) == 228
          and tick(resume) - tick(half) == 35 and resume["phase"] == "STARFALL", "Wrong phase or duration")
    samples = events["SAMPLE"]
    check(samples and tick(half) <= tick(samples[0]) <= tick(half) + 1
          and [tick(s) for s in samples] == list(range(tick(samples[0]), tick(resume) + 42))
          and all(s["slot"] in ("1", "2") and (s["phase"] == "ASCEND") == (line(s) < line(resume))
                  for s in samples), "Missing tactical observation")
    shots = {s["bullet"]: s for s in events["SHOT"]}
    check(len(shots) == len(events["SHOT"]) == int(review["shots"]) ==
          capacity + 512 - int(review["stock"]) - int(review["magazine"]), "Shot or ammo mismatch")
    for uid, shot in shots.items():
        UUID(uid)
        check(shot["gun"] == plan["original"] and start <= tick(shot) <= end
              and shot["vulnerable"] == str(line(shot) > line(resume)).lower()
              and (shot["phase"] == "ASCEND") == (line(half) < line(shot) < line(resume)), "Wrong launch identity")
    for sample in samples:
        spent = sum(line(s) < line(sample) for s in shots.values())
        check(int(sample["magazine"]) + int(sample["stock"]) + spent == capacity + 512, "Unbalanced sampled ammo")
    remaining, previous, trigger = 228, start, None
    direct = defaultdict(list)
    for i, hit in enumerate(events["HIT"], 1):
        shot = shots[hit["bullet"]]
        at, after = tick(hit), float(hit["after"])
        check(i == int(hit["n"]) and previous <= at <= end and tick(shot) <= at and line(shot) < line(hit)
              and remaining == float(hit["before"]) > after >= 0 and not line(half) < line(hit) < line(resume),
              "Invalid damage path")
        if after == 114:
            trigger = hit
        direct[hit["bullet"]].append(at)
        previous, remaining = at, after
    check(trigger is not None and tick(trigger) == tick(half) and trigger["bullet"] == half["bullet"]
          and trigger["magazine"] == half["magazine"] and int(half["magazine"]) + int(half["stock"])
          == capacity + 512 - sum(line(s) < line(half) for s in shots.values()), "Wrong half-health round")
    check(all(len(times) <= 2 and times[0] == times[-1] for times in direct.values()) and len(direct) < len(events["HIT"]),
          "Unexpected split projectile")
    if victory:
        check(remaining == 0 and spawn["target"] == finish["target"] and abs(end-start-int(finish["ticks"])) <= 1
              and previous == end, "Wrong victor timing")
    else:
        # LEAVE prints a Java float directly, while HIT widens that same value to a double.
        check(float(finish["distance"]) > 32 and remaining > 0
              and struct.pack(">f", float(finish["hp"])) == struct.pack(">f", remaining), "Missing retreat")
    hits, losses = len(events["HIT"]), len(events["LOSS"])
    check(all(int(e["n"]) == i and start <= tick(e) <= end and float(e["amount"]) > 0
              for i, e in enumerate(events["LOSS"], 1)), "Retaliation mismatch")
    check(int(review["hits"]) == hits and int(review["losses"]) == losses
          and 0 < float(review["walk"]) < 2.5 * (end-start+1), "Unexpected losses or motion")
    cycles = reloads(events, half, resume, capacity)
    result = follow(events, shots, resume, cycles)
    scenario(events, case, shots, half, resume, cycles, result)
    first = next(h for h in events["HIT"] if line(shots[h["bullet"]]) > line(resume))
    return dict(case=case, original=plan["original"], spare=plan["spare"], target=spawn["target"],
                victory=victory, ticks=int(finish.get("ticks", 0)), hits=hits, losses=losses,
                key=key, magazine=int(review["magazine"]), stock=int(review["stock"]), shots=len(shots),
                connected=len(direct), half=tick(half), reserve=int(half["magazine"]), resumed=tick(resume),
                first_launch=tick(shots[first["bullet"]]) - tick(resume), first_hit=tick(first) - tick(resume),
                cycles=cycles, return_delay=result, result=result if victory else None)


def parse(lines, boundaries=False):
    success, = records(lines, "FOX_PASS")
    owner = UUID(success["owner"])
    cases = BOUNDARIES if boundaries else CASES
    check(int(success["rounds"]) == len(cases) and not records(lines, "FOX_FAIL"), "Incomplete session")
    groups = [defaultdict(list) for _ in cases]
    for number, raw in enumerate(lines):
        if not raw.startswith("FOX_") or raw.startswith("FOX_PASS "):
            continue
        tag = raw.split()[0][4:]
        row = dict(re.findall(r"(\w+)=([^\s]+)", raw))
        index = int(row["round"]) - 1
        check(tag in TAGS and 0 <= index < len(groups), "Unknown event")
        groups[index][tag].append(dict(row, _line=number, _tag=tag))
    results, scores = [], []
    wins = 0
    for case, events in zip(cases, groups):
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
    if boundaries:
        check(scores == [40] and results[-1]["first_launch"] == 40 and results[-1]["first_hit"] == 41,
              "Timing missed the 40/41 boundary")
    else:
        check(len(scores) == 3 and scores[0] > scores[1], "Missing slow and fast returns")
    spare = UUID(results[0]["spare"])
    check(all(UUID(r["spare"]) == spare for r in results) and
          len({owner, spare, *(UUID(r[k]) for r in results for k in ("original", "target"))}) == 2 * len(results) + 2,
          "Reused gun or fox identity")
    return owner, results


def saved(player, owner, results):
    check(player["UUID"] == owner.bytes, "Wrong player")
    persisted = player["NeoForgeData"]["PlayerPersisted"]
    scores = [r["result"] for r in results if r["result"] is not None]
    ledger = persisted["absmod:duel_techniques"]
    check(ledger["schema"] == 1 and ledger["fox_reload"] == dict(wins=len(scores), best=min(scores), last=scores[-1]),
          "Persisted challenge score")
    won = [r for r in results if r["victory"]]
    last = won[-1]
    expected = dict(wins=len(won), best=min(r["ticks"] for r in won), last=last["ticks"], hits=last["hits"],
                    losses=last["losses"], clean=sum(r["losses"] == 0 for r in won))
    check(persisted["absmod:guardian_reviews"]["spring_fox"] == expected, "Wrong solo record")
    roles = {role: struct.pack(">d", 228 if role == "gun" else 0) for role in ("blade", "bow", "staff", "gun", "other")}
    check(persisted["absmod:guardian_roles"]["spring_fox"] == dict(v=1, **expected, **roles), "Wrong damage report")
    guns, totals = {}, Counter()
    for stack in player["Inventory"]:
        totals[stack["id"]] += stack["count"]
        if stack["id"] == "tacz:ammo":
            check(stack["components"]["minecraft:custom_data"]["AmmoId"] == "absmod:petal_charge", "Wrong rounds")
        if stack["id"] != "tacz:modern_kinetic_gun":
            continue
        data = stack["components"]
        key = UUID(bytes=data["absmod:weapon_mastery"]["id"])
        check(stack["count"] == 1 and key not in guns, "Duplicate rifle")
        guns[key] = data
    check(totals["absmod:cherry_crystal"] == 1 and totals["absmod:spring_fox_crest"] == len(won)
          and totals["tacz:ammo"] == last["stock"], "Ritual cost, ammo or reward")
    check(len(guns) == len(results) + 1, "Missing gun")
    spare = dict(key="blossom_gun_stage_3", original=results[0]["spare"], magazine=28, victory=False)
    for row in [*results, spare]:
        key = UUID(row["original"])
        item = guns[key]
        gun = item["minecraft:custom_data"]
        kills = int(row["victory"])
        check(gun["GunId"] == "absmod:" + row["key"] and gun["GunFireMode"] == "AUTO"
              and gun["GunCurrentAmmoCount"] == row["magazine"] and item["absmod:weapon_mastery"] ==
              dict(id=key.bytes, kills=kills, points=kills*5, rank=0, art=0), "Wrong gun, ammo or mastery")


def verify(base, jar):
    profile(base, None)
    manifest = read_table(base / "profile.json")
    check(manifest.get(jar.name) == run.digest(jar) and manifest == {
        f.name: run.digest(f) for f in (base / "mods").glob("*.jar")}, "Changed candidate or dependencies")
    args = run.read(base / "launch.args").splitlines()
    check("-Dabsmod.foxReloadField=absmod-foxreload-" + base.name in args, "Wrong field")
    boundaries = "-Dabsmod.foxBoundaries=true" in args
    owner, results = parse(run.read(base / "qa.log").splitlines(), boundaries)
    world = base / "saves" / ("absmod-foxreload-" + base.name)
    data, level = world / "playerdata" / f"{owner}.dat", world / "level.dat"
    saved(read_player(data), owner, results)
    saved(read_player(level, limit=64 << 20)["Data"]["Player"], owner, results)
    progress, quests = world / "advancements" / f"{owner}.json", world / "ftbquests" / f"{owner}.snbt"
    personal, team = read_table(progress), read_table(quests)
    check(UUID(team["uuid"]) == owner, "Wrong FTB team")
    for suffix, goal in (("D0", GOAL), ("20", "absmod:progression/spring_fox_victory")):
        task, quest = ("56D0715C" + group + "0000" + suffix for group in ("22", "11"))
        check(personal[goal]["done"] and team["task_progress"][task] == 1 and team["completed"][task] > 0
              and team["completed"][quest] > 0, "Missing personal or team progress " + goal)
    evidence = [data, level, progress, quests, base / "profile.json", base / "launch.args", base / "qa.log"]
    pack = base / "config/ftbquests/quests"
    evidence.extend(pack / name for name in ("chapters/absmod_progression.snbt", "lang/zh_cn.snbt", "lang/en_us.snbt"))
    for i in [*range(1, len(results) + 1), "wait", "fire", "secured"]:
        frame = base / "screenshots" / f"fox-{i}.png"
        with Image.open(frame) as image:
            check(image.size == (960, 720), "Wrong screenshot size")
            image.verify()
        evidence.append(frame)
    report = dict(owner=str(owner), candidate=manifest[jar.name], results=results,
                  sha256={p.relative_to(base).as_posix(): run.digest(p) for p in evidence})
    output = base / "fox-reload-result.json"
    if output.exists():
        check(json.loads(run.read(output)) == report, "Evidence changed")
    else:
        run.write(output, json.dumps(report, indent=2) + "\n")
    summary = "rounds=4 wins=4 scores=1 boundary=40/41" if boundaries else "rounds=12 wins=11 scores=3"
    print("FOX_RELOAD_PASS", base.name, report["candidate"], summary, "grants=1 snapshots=2")
    return report
