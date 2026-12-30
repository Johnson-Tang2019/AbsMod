"""Reconstruct both challenges from observed movement, original weapon use and actual HP loss."""
from collections import Counter, defaultdict
import json
from math import hypot, isclose
from uuid import UUID
from zipfile import ZipFile

from PIL import Image

from duel_field_pack import check_credits, check_pack
from field_nbt import read_player
import run
from verify import check, profile, read_table, records


def tick(row):
    return int(row["tick"])


def position(origin, value):
    x, z = float(value["x"]) - float(origin["originX"]), float(value["z"]) - float(origin["originZ"])
    if origin["move"] == "PULSE":
        return hypot(x, z)
    dx, dz = float(origin["dx"]), float(origin["dz"])
    check(isclose(dx * dx + dz * dz, 1, abs_tol=1e-6), "Invalid locked axis")
    return x * dx + z * dz, abs(z * dx - x * dz)


def window(group, opening, end, shots):
    start = tick(opening)
    due = start + int(opening["duration"])
    marks = [e for e in group["FRAME"] if start <= tick(e) < due and e["stance"] == "REAR"]
    landed = next((e for e in group["LAND"] if tick(e) == due), None)
    check(marks and tick(marks[0]) == start, "Missing opening sample")
    if landed:
        check(list(map(tick, marks)) == list(range(start, due)), "Missing intervening samples")
        check(landed["order"] > marks[-1]["order"], "Impact before final warning tick")
    def kept(row):
        return row["original"] == "true" and row["slot"] == "1"
    def changed(last):
        return any(not kept(e) for e in group["FRAME"] if start <= tick(e) <= last)

    ordinary = not group["PLAN"][0]["weapon"].startswith("dark_")
    result = dict(move=opening["move"], start=start, impact=due if landed else None, score=None)
    if opening["move"] == "PULSE":
        check(float(opening["radius"]) == 3.25, "Different pulse radius")
        inside = any(position(opening, mark) <= 3.25 for mark in marks)
        outside = landed is not None and position(opening, landed) > 3.25
        result.update(inside=inside, outside=outside, switched=changed(min(due+40, end)))
        for hit in group["HIT"]:
            arrow = shots[hit["id"]]
            if not landed or hit["order"] <= landed["order"] or not (due <= tick(hit) <= due + 40):
                continue
            full = arrow["full"] == "true"
            check(tick(arrow) <= tick(hit), "Arrow arrived before release")
            early = arrow["order"] < landed["order"] or tick(arrow) < due
            result.update(shot=tick(arrow), hit=tick(hit), full=full, early=early)
            if (ordinary and inside and outside and kept(arrow) and kept(hit) and not changed(tick(hit))
                    and full and not early and float(hit["after"]) != 48):
                result["score"] = tick(hit) - due
                break
    else:
        def safe(point):
            forward, across = position(opening, point)
            return 0 < forward <= 3 and across < 1.2
        def track(point):
            forward, across = position(opening, point)
            return -2 <= forward <= 3 and 1.2 <= across <= 7
        entered = next((mark for mark in marks if track(mark)), None)
        hits = [e for e in group["HIT"] if start <= tick(e) <= due and e["stance"] == "REAR"
                and (not landed or e["order"] < landed["order"])
                and kept(e) and safe(e)]
        direct = next((e for e in hits if entered and e["order"] > entered["order"]), None)
        safe_at_end = landed is not None and safe(landed)
        result.update(entered=tick(entered) if entered else None, direct=tick(direct) if direct else None,
                      centered=len(hits), safe=safe_at_end, switched=changed(due))
        if ordinary and opening["move"] == "WINGS" and not changed(due) and safe_at_end and direct:
            result["score"] = tick(direct) - start
    return result


def expected(plan, windows, group):
    valid = [w for w in windows if w["score"] is not None]
    check(windows, "No warning " + plan)
    if plan.endswith(("_FAST", "_SLOW", "_LEAVE", "_TWICE", "_AWAKE")):
        count = 2 if plan.endswith("_TWICE") else 1
        check(len(valid) >= count, f"Expected {count} successful movements in {plan}, saw {windows}")
        if plan.endswith("_AWAKE"):
            half = 48 if plan == "HARE_AWAKE" else 78
            transition = next(tick(h) for h in group["HIT"] if float(h["after"]) == half)
            check(transition + 35 <= valid[0]["start"], "Attempted before awakening")
            if plan == "HARE_AWAKE":
                check(37 <= valid[0]["score"] <= 40, "Missed the late edge of the awakened window")
        return valid[0]["score"]
    check(not valid, f"Unexpected success in {plan}: {valid}")
    if plan == "HARE_DARK":
        ok = any(w["inside"] and w["outside"] and w.get("full") and not w["early"] for w in windows)
    elif plan in ("CRANE_DARK", "CRANE_WHEEL"):
        wanted = "WHEEL" if plan == "CRANE_WHEEL" else "WINGS"
        ok = any(w["direct"] and w["safe"] and w["move"] == wanted for w in windows)
    elif plan == "HARE_FAR":
        ok = any(not w["inside"] and w["outside"] and w.get("full") and not w["early"] for w in windows)
    elif plan == "HARE_SWITCH":
        ok = any(w["inside"] and w["outside"] and w["switched"] and w.get("full") and not w["early"]
                 for w in windows)
    elif plan == "HARE_SHORT":
        ok = any(w["inside"] and w["outside"] and w.get("full") is False for w in windows)
    elif plan == "HARE_LATE":
        full = {row["id"]: tick(row) for row in group["SHOT"] if row["full"] == "true"}
        ok = any(w["inside"] and w["outside"] and any(
            w["impact"] + 40 < full.get(e["id"], 0) <= tick(e) <= w["impact"] + 55
            for e in group["HIT"]) for w in windows)
    elif plan == "HARE_EARLY":
        ok = any(w["inside"] and w["outside"] and w.get("early") and w.get("full") and w["hit"] >= w["impact"]
                 for w in windows)
    elif plan == "CRANE_STILL":
        ok = any(w["entered"] is None and w["centered"] and w["safe"] for w in windows)
    elif plan == "CRANE_SWITCH":
        ok = any(w["switched"] and w["direct"] and w["safe"] for w in windows)
    elif plan == "CRANE_EXIT":
        ok = any(w["direct"] and w["impact"] and not w["safe"] for w in windows)
    elif plan == "CRANE_ABORT":
        ok = any(w["direct"] and not w["impact"] and any(tick(e) == w["direct"] and float(e["after"]) == 78
                  for e in group["HIT"]) for w in windows)
    else:
        raise ValueError(plan)
    check(ok, f"Missing control condition for {plan}: {windows}")
    return None


def parse(lines, cases, baseline):
    success, = records(lines, "DUEL_PASS")
    owner = success["owner"]
    check(not records(lines, "DUEL_FAIL") and int(success["rounds"]) == len(cases)
          and success["baseline"] == str(baseline).lower(), "Incomplete run")
    groups = [defaultdict(list) for _ in cases]
    for i, line in enumerate(lines):
        if not line.startswith("DUEL_") or line.startswith("DUEL_PASS "):
            continue
        tag = line.split()[0]
        row, = records([line], tag)
        row["order"] = i
        check(1 <= int(row["round"]) <= len(cases), "Unknown encounter")
        groups[int(row["round"])-1][tag[5:]].append(row)
    results = []
    attempts, victories = defaultdict(list), Counter()
    for plan, group in zip(cases, groups):
        bow = plan.startswith("HARE")
        label = "hare_draw" if bow else "wing_cast"
        hp = 96 if bow else 156
        kind = "bell_hare" if bow else "dew_crane"
        begin, = group["PLAN"]
        weapon = ("dark_" if plan.endswith("_DARK") else "") + ("blossom_bow" if bow else "blossom_staff")
        check(begin["weapon"] == weapon, "Wrong weapon or route")
        start, = group["START"]
        final, = group["REVIEW"]
        check(begin["case"] == plan and float(start["hp"]) == hp and float(final["step"]) < 2.5, "Invalid start")
        check(tick(begin) < tick(start) == int(final["started"]) < tick(final), "Changed encounter start")
        frames = list(map(tick, group["FRAME"]))
        check(frames and 0 <= frames[0]-tick(start) <= 1
              and frames == list(range(frames[0], frames[-1]+1)), "Missing server tick")
        switches = [r for r in group["FRAME"] if r["slot"] == "2"]
        check(bool(switches) == plan.endswith("_SWITCH")
              and all(r["original"] == "false" and r["stance"] == "REAR" for r in switches), "Unexpected hotbar change")
        previous_row = attempts[label]
        check((int(begin["wins"]), int(begin["last"]), int(begin["best"])) == (
            len(previous_row), previous_row[-1] if previous_row else 0, min(previous_row, default=0)),
            "Unexpected prior result")
        shots = {r["id"]: r for r in group["SHOT"]}
        check(len(shots) == int(final["shots"]) == len(group["SHOT"]), "Duplicate shot")
        check(not bow or int(final["wear"]) == len(shots), "Bow wear differs from releases")
        check(len(group["HIT"]) == int(final["hits"]) > 0, "Missing HP loss")
        check(int(final["losses"]) == len(group["LOSS"]), "Missing retaliation")
        if bow:
            check(len({h["id"] for h in group["HIT"]}) == len(group["HIT"]), "Double-counted arrow")
            check(0 <= int(begin["stock"]) - int(final["stock"]) <= len(shots), "Invalid arrow consumption")
        else:
            check(not shots and int(begin["stock"]) == int(final["stock"])
                  and int(final["wear"]) >= len(group["HIT"]), "Staff cost or unexpected projectiles")
        previous = hp
        half = None
        for hit in group["HIT"]:
            before, after = float(hit["before"]), float(hit["after"])
            check(previous == before > after >= 0 and hit["original"] == "true", "Interrupted HP history")
            if after == hp/2:
                half = tick(hit)
            if after < hp/2:
                check(half and tick(hit)-half >= 35, "Awakening immunity")
            if bow:
                check(hit["id"] in shots and shots[hit["id"]]["order"] < hit["order"], "Unknown arrow")
            else:
                check(hit["id"] == owner, "Not a direct player spell")
            previous = after
        interrupted = plan.endswith("_LEAVE")
        if interrupted:
            end, = group["LEAVE"]
            check(not group["KILL"] and previous > 0, "Unexpected kill")
        else:
            end, = group["KILL"]
            check(not group["LEAVE"] and previous == 0 and end["target"] == start["target"], "Missing solo victory")
            check(abs(tick(end) - tick(start) - int(end["ticks"])) <= 1, "Inconsistent encounter duration")
            victories[kind] += 1
        check(victories[kind] == int(final["solo"]), "Solo review mismatch")
        check(0 <= tick(end) - frames[-1] <= (2 if interrupted else 1)
              and tick(end) < tick(final), "Missing final server ticks")
        windows = [window(group, op, tick(end), shots) for op in group["OPEN"]]
        score = expected(plan, windows, group)
        if not interrupted and score is not None and not baseline:
            attempts[label].append(score)
        row = attempts[label]
        actual = tuple(int(final[k]) for k in ("wins", "last", "best"))
        check(actual == (len(row), row[-1] if row else 0, min(row, default=0)), f"Wrong record in {plan}: {actual} / {row}")
        check(final["personal"] == final["ftb"] == str(bool(row)).lower(), "Personal or FTB result differs")
        check(not row or final["schema"] == "1", "Invalid in-game schema")
        results.append(dict(case=plan, kind=kind, target=start["target"], windows=windows, first=score, weapon=final["weapon"],
                            hits=int(final["hits"]), shots=len(shots), wear=int(final["wear"]), ticks=tick(end)-tick(start)))
    return owner, attempts, victories, results


def check_messages(lines, jar, results):
    with ZipFile(jar) as archive:
        lang = json.loads(archive.read("assets/absmod/lang/zh_cn.json"))
    pattern = lang["duel.absmod.result"]
    prefix = "[CHAT] " + pattern.split("%s", 1)[0]
    scores = defaultdict(list)
    expected = []
    for index, entry in enumerate(results, 1):
        if entry["first"] is None or entry["case"].endswith("_LEAVE"):
            continue
        key = "hare_draw" if entry["kind"] == "bell_hare" else "wing_cast"
        title = lang["guide.absmod.duel.title." + key]
        scores[key].append(entry["first"])
        message = pattern % (title, entry["first"], min(scores[key]), len(scores[key]))
        start = next(i for i, line in enumerate(lines) if line.startswith(f"DUEL_KILL round={index} "))
        end = next(i for i, line in enumerate(lines) if line.startswith(f"DUEL_REVIEW round={index} "))
        check(any(line.endswith("[CHAT] " + message) for line in lines[start:end]), f"Missing result {message}")
        expected.append(message)
    actual = [line.split("[CHAT] ", 1)[1] for line in lines if prefix in line]
    check(actual == expected, f"Duplicate or unexpected technique result {actual}")


def verify(base, jar):
    digest = run.digest(jar)
    profile(base, None)
    check(read_table(base / "profile.json").get(jar.name) == digest
          and run.digest(base / "mods" / jar.name) == digest, "Wrong candidate")
    args = run.read(base / "launch.args").splitlines()
    cases, = (s.split("=",1)[1].split(",") for s in args if s.startswith("-Dabsmod.rangedCases="))
    baseline = "-Dabsmod.rangedBaseline=true" in args
    log = run.read(base / "qa.log")
    check("All dimensions are saved" in log, "Not a closed world")
    owner, attempts, victories, results = parse(log.splitlines(), cases, baseline)
    world = base / "saves" / ("absmod-ranged-duel-" + base.name)
    adv = read_table(world / "advancements" / f"{owner}.json")
    team = read_table(world / "ftbquests" / f"{owner}.snbt")
    check(UUID(team["uuid"]) == UUID(owner), "Wrong owner")
    check_credits(adv, team, {key for key, values in attempts.items() if values})
    for player in (read_player(world / "playerdata" / f"{owner}.dat"), read_player(world / "level.dat", 64 << 20)["Data"]["Player"]):
        check(player["UUID"] == UUID(owner).bytes and player["playerGameType"] == 0, "Unexpected player")
        data = player["NeoForgeData"].get("PlayerPersisted", {})
        receipt = data.get("absmod:duel_techniques", {})
        totals = Counter()
        for stack in player["Inventory"]:
            totals[stack["id"]] += stack["count"]
        check(totals["absmod:cherry_crystal"] == 24-len(cases), "Crystal cost")
        for index, trial in enumerate(results, 1):
            slot = 1 if index == len(cases) else 36-index
            saved, = [s for s in player["Inventory"] if s["Slot"] == slot]
            bow = trial["kind"] == "bell_hare"
            expected_item = ("dark_" if trial["case"].endswith("_DARK") else "") + ("blossom_bow" if bow else "blossom_staff")
            check(saved["id"] == "absmod:" + expected_item
                  and saved["components"]["minecraft:damage"] == trial["wear"], "Changed weapon")
            stats = saved["components"].get("absmod:weapon_mastery", {})
            kills = int(not trial["case"].endswith("_LEAVE"))
            check(stats.get("kills", 0) == kills and stats.get("points",0) == kills*5 and stats.get("rank",0) == 0,
                  "Unexpected weapon credit")
            if trial["weapon"] != "none":
                check(stats["id"] == UUID(trial["weapon"]).bytes, "Weapon identity changed")
        for kind in ("bell_hare", "dew_crane"):
            check(data.get("absmod:guardian_reviews", {}).get(kind, {}).get("wins",0) == victories[kind]
                  and totals["absmod:" + kind + "_crest"] == victories[kind], "Trophy or solo mismatch")
        for key in ("hare_draw", "wing_cast"):
            history = attempts[key]
            if history:
                check(receipt.get("schema") == 1 and receipt[key] == dict(wins=len(history), best=min(history), last=history[-1]),
                      "Saved technique mismatch")
            else:
                check(key not in receipt, "Unexpected stored record")
    captures = {}
    for round_no, plan in enumerate(cases, 1):
        required = {""}
        if not baseline:
            required.update(("-start", "-review"))
            if plan != "CRANE_ABORT":
                required.add("-land")
            if plan.startswith("HARE_"):
                required.add("-arrow")
            elif plan != "CRANE_STILL":
                required.add("-stripe")
                if plan not in ("CRANE_ABORT", "CRANE_SLOW"):
                    required.add("-spell")
        folder = base / "screenshots"
        check(all((folder / f"ranged-{round_no}{suffix}.png").is_file() for suffix in required),
              f"Missing gameplay capture for {plan}")
        for shot in sorted(folder.glob(f"ranged-{round_no}*.png")):
            if shot.stem.split("-")[1] != str(round_no):
                continue
            with Image.open(shot) as image:
                check(image.size == (960,720), "Expected gameplay frame")
                image.verify()
            captures[shot.name] = run.digest(shot)
    body = dict(sha256=digest, baseline=baseline, owner=owner, results=results)
    if not baseline:
        check_messages(log.splitlines(), jar, results)
        body["screenshots"] = captures
        body["chapter"] = check_pack(base, log)
    path = base / "ranged-results.json"
    if path.exists():
        check(read_table(path) == body, "Saved observations changed")
    else:
        run.write(path, json.dumps(body, indent=2) + "\n")
    print("RANGED_DUEL_VERIFIED", base.name, "baseline=" + str(baseline), [(r["case"], r["first"]) for r in results])
    return body
