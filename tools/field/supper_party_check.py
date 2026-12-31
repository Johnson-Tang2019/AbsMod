"""Match client input and server meals with both inventories, individual criteria and team stamps."""
from collections import Counter
import json
from uuid import UUID

from PIL import Image
from echo_party_check import shared
from field_nbt import read_player
from party import PLAYERS
from verify import check, read_table, records
import run

A, B = PLAYERS
SIDES = ("server", A, B)
PLAN = ("JOIN", "CAST_A", "CAST_B", "START_A", "SERVE_A", "BORROW", "CONTROL_TEA", "START_B", "SERVE_B",
        "BOTH_EAT", "REJOIN", "BOTH_DRINK", "END")
FISH = ("CAST_A", "CAST_B")
COOK = ("START_A", "SERVE_A", "START_B", "SERVE_B")
DINE = ("BORROW", "CONTROL_TEA", "BOTH_EAT", "BOTH_DRINK")
TEA = "absmod:blossom_tea"
LAMP = "absmod:cherry_blossom_lantern"
BOTTLE = "minecraft:glass_bottle"
EDIBLE = ("minecraft:cod", "minecraft:salmon")
ALL = EDIBLE + ("minecraft:tropical_fish", "minecraft:pufferfish")
FISH_GOALS = tuple("spring_fishing/" + s for s in ("cast", "catch", "lantern", "pair", "steam", "gift"))
GOALS = tuple("spring_supper/" + s for s in ("meal", "tea", "cordial", "lantern", "cat", "menu"))


def active(step, name):
    return step.startswith("BOTH_") or (step.endswith("_A") if name == A else step.endswith("_B")
                                       or step in ("BORROW", "CONTROL_TEA"))


def frames(base, name, files):
    expected = set()
    for step in PLAN:
        if active(step, name):
            expected.update((step + "-ready", step + "-after"))
            if step in DINE:
                expected.add(step + "-using")
        else:
            expected.add(step + "-watch")
    pictures = sorted((base / name / "screenshots").glob("*.png"))
    check({p.stem for p in pictures} == expected, "Missing client views " + name)
    for p in pictures:
        with Image.open(p) as frame:
            check(frame.size == (920, 556), "Unexpected client size")
            frame.verify()
    files += pictures


def bag(counts, damage):
    order = (*EDIBLE, "minecraft:cooked_cod", "minecraft:cooked_salmon", "minecraft:bowl",
             "absmod:cherry_blossom_lantern")
    return "/".join(map(str, [*(counts[k] for k in order), damage]))


def audit_avatar(world, name, uid, counts, stat, damage, uses, pair, files):
    path = world / "playerdata" / (uid + ".dat")
    progress = world / "advancements" / (uid + ".json")
    profile = world / "ftbteams/player" / (uid + ".snbt")
    stats = world / "stats" / (uid + ".json")
    files += [path, progress, profile, stats]
    player = read_player(path)
    check(f'player_name: "{name}"' in run.read(profile) and player["UUID"] == UUID(uid).bytes
          and player["playerGameType"] == 0 and player["Dimension"] == "minecraft:overworld",
          "Changed player scope " + name)
    stacks = {row["Slot"]: row for row in player["Inventory"]}
    actual = Counter()
    for row in stacks.values():
        actual[row["id"]] += row["count"]
    check(len(stacks) == len(player["Inventory"]) and actual == counts and all(r["count"] > 0 for r in stacks.values())
          and stacks[0]["components"].get("minecraft:damage", 0) == damage and stacks[1]["id"] == "minecraft:bowl"
          and stacks[-106]["id"] == LAMP,
          f"Closed inventory mismatch {name} expected {counts} found {actual}")
    check(read_table(stats)["stats"]["minecraft:custom"]["minecraft:fish_caught"] == stat, "Wrong fish count")
    personal = read_table(progress)
    used = read_table(stats)["stats"]["minecraft:used"]
    for key in (TEA, "minecraft:cooked_cod", "minecraft:cooked_salmon"):
        check(used.get(key, 0) == uses[key], "Consumption mismatch " + name + key)
    mask = 1 if name == A else 11
    for i, goal in enumerate(FISH_GOALS):
        if i != 3:
            check(bool(personal.get("absmod:progression/" + goal, {}).get("done")) == (i < 3 or i == 4),
                  "Wrong fishing stamp " + name + goal)
    criteria = personal.get("absmod:progression/spring_supper/menu", {}).get("criteria", {})
    check(set(criteria) == (set() if name == A else {pair}), "Wrong partial menu for " + name)
    fire = [e for e in player.get("active_effects", []) if e["id"] == "minecraft:fire_resistance"]
    check((not fire if name == A else len(fire) == 1 and fire[0]["duration"] > 0
           and fire[0].get("amplifier", 0) == 0), "Saved tea effect " + name)
    for i, goal in enumerate(GOALS):
        check(bool(personal.get("absmod:progression/" + goal, {}).get("done")) == bool(mask & (1 << i)),
              "Wrong own goal " + name + " " + goal)

def audit_network(logs):
    stats = {}
    for side, lines in logs.items():
        installed = records(lines, "NET_INSTALL")
        samples = records(lines, "NET_STATS")
        names = Counter([A, B, A] if side == "server" else [A, A] if side == A else [B])
        check(Counter(r["player"] for r in installed) == names == Counter(r["player"] for r in samples)
              and all(r["delayMs"] == "100" for r in installed), "Missing delay installation " + side)
        check(all(int(r["delivered"]) > 0 and int(r["maxUs"]) >= int(r["meanUs"]) >= int(r["minUs"]) >= 100000
                  for r in samples), "Missing positive receive delay " + side)
        check(all(int(r["us"]) >= 100000 and int(r["out"]) - int(r["in"]) >= 95
                  for r in records(lines, "NET_READ")), "Traffic delay bypass " + side)
        stats[side] = samples
        if side == "server":
            continue
        check([r["step"] for r in records(lines, "NET_CLIENT")] == list(PLAN)
              and records(lines, "NET_EXIT") == [dict(player=side)], "Client sequence " + side)
        check(len(records(lines, "NET_RECONNECT")) == int(side == A), "Wrong client reconnect")
    return stats



def check_profile(base, files):
    meta = read_table(base / "profile.json")
    jar, = [k for k in meta if k.startswith("absmod-neoforge-")]
    plans = read_table(base / "plan.json")
    check(plans["profile"] == "supperparty" and plans["matrix"] == "pair" and not plans["separate"], "Wrong matrix")
    check(read_table(base / "exits.json") == {p: 0 for p in SIDES}, "Abnormal termination")
    logs = {}
    inputs = base / "config/ftbquests/quests"
    quests = {p.relative_to(inputs).as_posix(): run.digest(p) for p in inputs.rglob("*.snbt")}
    check(len(quests) == 6 and read_table(base / "quest-inputs.json") == {s: quests for s in SIDES}, "Quest input changed")
    files += [base / name for name in ("plan.json", "profile.json", "exits.json", "quest-inputs.json", "server/server.properties")]
    props = run.read(base / "server/server.properties").splitlines()
    check("server-ip=127.0.0.1" in props and "max-players=2" in props and "enable-query=false" in props
          and "enable-rcon=false" in props and f'server-port={plans["port"]}' in props, "Non-local profile")
    for name in SIDES:
        folder = base / name
        args = run.read(folder / "launch.args").splitlines()
        check(f'-Dabsfield.port={plans["port"]}' in args and "-Dabsfield.session=" + base.name in args
              and "-Dabsfield.profile=supperparty" in args, "Wrong runtime")
        check({p.name: run.digest(p) for p in (folder / "mods").glob("*.jar")} == meta, "Changed mod profile " + name)
        logs[name] = (folder / "session.log").read_text(encoding="utf-8", errors="replace").splitlines()
        check(not records(logs[name], "PAIR_FAIL"), "Failure " + name)
        if name == "server":
            check(any("4 chapters, 396 quests" in line for line in logs[name]), "Unloaded quest chapters")
        else:
            for lang in ("zh_cn", "en_us"):
                check(any(f"received translation table {lang} (with 831 entries)" in line for line in logs[name]),
                      "Missing translation " + name + " " + lang)
        files.extend([folder / "session.log", folder / "launch.args"])
    for root in (inputs, base / "server/config/ftbquests/quests"):
        chapter = read_table(root / "chapters/absmod_progression.snbt")
        index = {quest["id"]: quest for quest in chapter["quests"]}
        check(len(index) == len(chapter["quests"]) == 365, "Wrong chapter size")
        for i, goal in enumerate(FISH_GOALS + GOALS):
            task, = index[f"56D0715C110000{0xEB+i:02X}"]["tasks"]
            check(task["id"] == f"56D0715C220000{0xEB+i:02X}" and task["advancement"] == "absmod:progression/" + goal,
                  "Mismatched quest targets " + goal)
        files.extend(sorted(root.rglob("*.snbt")))
    files.extend(sorted((base / "fixture").rglob("*.java")))
    return logs, jar, meta[jar], quests



def actions(logs, states, begin):
    """Derive servings from rod rolls, allowing only the explicit transfer and four controls."""
    server = logs["server"]
    rods = records(server, "SUPPER_ROLL")
    dips = records(server, "SUPPER_DIP")
    bowls = records(server, "SUPPER_PRESS")
    events = records(server, "SUPPER_USE")
    caught = {}
    check([r["step"] for r in bowls] == list(COOK) and all(r["valid"] == "true" for r in bowls),
          "Wrong sequence of bowl clicks")
    check(len({r["hook"] for r in dips}) == len(dips) == len(rods) and all(
        (d["step"], d["attempt"]) == (r["step"], r["number"]) and int(r["tick"]) > int(d["tick"])
        for d, r in zip(dips, rods)), "Missing rod event or double reel")
    bounds = {step: (int(start["tick"]), int(last["tick"])) for step, start, last in zip(PLAN, begin, states[::2])}
    for event in rods + bowls + events:
        head, tail = bounds[event["step"]]
        check(head < int(event["tick"]) < tail and event["player"] in PLAYERS, "Out of phase")
    check(len(events) == 12 and all(r["valid"] == "true" for r in events)
          and all(r["step"] in FISH for r in rods), "Wrong use count")
    for name, cast in zip(PLAYERS, FISH):
        rolls = [r for r in rods if r["player"] == name]
        check(rolls and [int(r["number"]) for r in rolls] == list(range(1, len(rolls)+1))
              and all(r["step"] == cast and int(r["cost"]) in (1, 2) and int(r["qty"]) > 0 for r in rolls)
              and all(r["item"] not in EDIBLE for r in rolls[:-1]) and rolls[-1]["item"] in EDIBLE,
              "No eligible catch " + name)
        caught[name] = rolls[-1]["item"]
        for action in ("SUPPER_CAST", "SUPPER_REEL"):
            check([(r["step"], r["number"]) for r in rolls] ==
                  [(r["step"], r["number"]) for r in records(logs[name], action)], "Missing client rod input")
        start, serve = [r for r in bowls if r["player"] == name]
        check([r["step"] for r in (start, serve)] == [s for s in COOK if active(s, name)]
              == [r["step"] for r in records(logs[name], "SUPPER_PRESS")]
              and 60 <= int(serve["tick"]) - int(start["tick"]) < 300
              and start["fish"] == serve["fish"] == caught[name], "Non-personal cooking")
    meals = {p: f.replace(":", ":cooked_") for p, f in caught.items()}
    check(records(server, "SUPPER_HANDOFF") == [{"from": A, "to": B, "item": meals[A], "count": "1"}],
          "Missing transferred fish")
    samples = [dict(step=step, player=name, item=item, count="1") for step, name, item in (
        ("CONTROL_TEA", B, TEA), ("BOTH_EAT", A, meals[A]), ("BOTH_DRINK", A, TEA), ("BOTH_DRINK", B, TEA))]
    check(records(server, "SUPPER_SAMPLE") == samples, "Unexpected samples")
    for name in PLAYERS:
        plan = [s for s in DINE if active(s, name)]
        expected = [dict(step=s, player=name, item=meals[A] if s == "BORROW" else meals[name] if s == "BOTH_EAT"
                         else TEA) for s in plan]
        check(records(logs[name], "SUPPER_HOLD") == expected, "Missing client meal input")
        for data in expected:
            start, finish = [r for r in events if r["step"] == data["step"] and r["player"] == name]
            check(start["phase"] == "start" and finish["phase"] == "finish"
                  and start["item"] == finish["item"] == data["item"]
                  and 30 <= int(finish["tick"]) - int(start["tick"]) <= 33, "Interrupted use accepted")
    for step in ("BOTH_EAT", "BOTH_DRINK"):
        a, b = [int(r["tick"]) for r in events if r["step"] == step and r["phase"] == "start"]
        check(abs(a - b) < 30, "Courses did not overlap")
    return caught, meals, rods


def timeline(logs):
    server = logs["server"]
    states = records(server, "SUPPER_STATE")
    begin = records(server, "PAIR_BEGIN")
    check([r["step"] for r in begin] == list(PLAN)
          and [(r["step"], r["player"]) for r in states] == [(s, p) for s in PLAN for p in PLAYERS]
          and all(a["tick"] == b["tick"] and a["world"] == b["world"] for a, b in zip(states[::2], states[1::2]))
          and all(int(a["tick"]) < int(b["tick"]) for a, b in zip(begin, states[::2]))
          and all(int(a["tick"]) < int(b["tick"]) and int(a["world"]) < int(b["world"])
                  for a, b in zip(states[::2], states[2::2])), "Incomplete checkpoints")
    caught, meals, rods = actions(logs, states, begin)
    ledger = {}
    for name in PLAYERS:
        counts = Counter({"minecraft:fishing_rod": 1, "minecraft:bowl": 1, LAMP: 1})
        uses = Counter()
        stat = damage = 0
        timers = {}
        pair = caught[name].split(":")[1] + "_tea"
        for r in [x for x in states if x["player"] == name]:
            step = r["step"]
            i = PLAN.index(step)
            for row in [event for event in rods if event["step"] == step and event["player"] == name]:
                damage += int(row["cost"])
                counts[row["item"]] += int(row["qty"])
                stat += int(row["item"] in ALL)
            if step == ("SERVE_A" if name == A else "SERVE_B"):
                counts[caught[name]] -= 1
                counts[meals[name]] += 1
            if step == "BORROW":
                counts[meals[A]] -= 1
                if name == B:
                    counts[meals[A]] += 1
                    uses[meals[A]] += 1
            if step == "BOTH_EAT":
                counts[meals[name]] += int(name == A) - 1
                uses[meals[name]] += 1
            if step == "BOTH_DRINK" or (name == B and step == "CONTROL_TEA"):
                counts[BOTTLE] += 1
                uses[TEA] += 1
            check(r["bag"] == bag(counts, damage) and int(r["bottles"]) == counts[BOTTLE]
                  and int(r["tea"]) == 0 and int(r["stat"]) == stat
                  and all(n >= 0 for n in counts.values()), f"Wrong stock {step} {name}")
            owns = i >= PLAN.index("CAST_A" if name == A else "CAST_B")
            boiled = i >= PLAN.index("SERVE_A" if name == A else "SERVE_B")
            ate = i >= PLAN.index("BOTH_EAT")
            complete = i >= PLAN.index("BOTH_DRINK")
            success = complete and name == B
            seconds = tuple(int(r[k]) for k in ("cod", "salmon"))
            check(all(0 <= t <= 300 for t in seconds)
                  and bool(sum(seconds)) == (owns and not boiled)
                  and (not sum(seconds) or seconds[EDIBLE.index(caught[name])] > 0), "Wrong fish clock")
            valid = boiled and i < PLAN.index("REJOIN" if name == A else "BOTH_DRINK")
            status = ("drink" if ate else "eat") if valid else "none"
            remaining = int(r["seconds"])
            check(status == r["status"] and (0 < remaining <= (120 if ate else 300) if valid else remaining == 0),
                  f"Wrong dinner window {name} {step}")
            if valid:
                # Rounded-up seconds give an interval of possible absolute cutoffs.
                edge = int(r["world"]) + 20 * remaining
                low, high = timers.get(status, (edge - 19, edge))
                low, high = max(low, edge - 19), min(high, edge)
                check(low <= high, "Window changed when a teammate acted")
                timers[status] = low, high
            check(int(r["personal"]) == (11 if success else int(ate))
                  and int(r["shared"]) == (11 if complete else int(ate))
                  and int(r["pairs"]) == ((1 if pair == "cod_tea" else 4) if success else 0)
                  and (0 < int(r["fire"]) <= 1200 if success else int(r["fire"]) == 0),
                  f"Unexpected sharing {name} {step}")
        ledger[name] = (counts, stat, damage, uses, pair)
    return ledger, 11, states


def verify(base, archive=False):
    files = []
    logs, jar, sha, quests = check_profile(base, files)
    lines = logs["server"]
    team, = records(lines, "PAIR_TEAM")
    check(len({UUID(x) for x in team.values()}) == 3
          and records(lines, "PAIR_PASS") == [dict(mode="supperparty", steps=str(len(PLAN)), team=team["team"],
                                             rolls=str(len(records(lines,"SUPPER_ROLL"))))]
          and any("All dimensions are saved" in line for line in lines), "Missing completion")
    leave, = records(lines, "PAIR_LEAVE")
    offline, = records(lines, "PAIR_OFFLINE")
    back, = records(lines, "PAIR_RETURN")
    check(leave["uuid"] == team["alpha"] == back["uuid"] and leave["bag"] == back["bag"]
          and int(leave["tick"]) < int(offline["tick"]) < int(back["tick"]) and offline["players"] == "1",
          "Not a real reconnect")
    start, = [r for r in records(lines, "PAIR_BEGIN") if r["step"] == "REJOIN"]
    done, = [r for r in records(lines, "SUPPER_STATE") if r["step"] == "REJOIN" and r["player"] == A]
    check(int(start["tick"]) < int(leave["tick"]) < int(back["tick"]) < int(done["tick"])
          and int(done["tick"]) - int(start["tick"]) < 1200, "Rejoin not inside the drink window")
    network = audit_network(logs)
    balances, flags, stages = timeline(logs)
    world = base / "server" / ("absmod-party-" + base.name)
    files += [world / "region/r.0.0.mca", world / "level.dat"]
    for name, uid in ((A,team["alpha"]), (B, team["beta"])):
        frames(base, name, files)
        audit_avatar(world, name, uid, *balances[name], files)
    shared(world, team, "tray", 0, files)
    ftb = read_table(world / "ftbquests" / (team["team"] + ".snbt"))
    for i, goal in enumerate(GOALS):
        quest, task = (f"56D0715C{part}0000{0xF1+i:02X}" for part in ("11", "22"))
        found = bool(flags & (1 << i))
        check(ftb["task_progress"].get(task, 0) == int(found)
              and all((ftb["completed"].get(v, 0)>0) == found for v in (quest, task)), "Unmatched " + goal)
    payload = dict(session=base.name, jar=jar, sha256=sha, quests=quests, team=team, timeline=stages,
                   reconnect=[leave, offline, back], network=network, rolls=records(lines, "SUPPER_ROLL"),
                   bowls=records(lines, "SUPPER_PRESS"), uses=records(lines, "SUPPER_USE"), pictures=sum(p.suffix == ".png" for p in files),
                   files={p.relative_to(base).as_posix(): run.digest(p) for p in files})
    result = base / "supper-party-result.json"
    if archive:
        check(not result.exists(), "Existing seal")
        run.write(result, json.dumps(payload, indent=2) + "\n")
    else:
        check(read_table(result) == payload, "Evidence changed")
    print("SUPPER_VERIFIED", base.name, sha, "pictures", payload["pictures"],
          "rejoin_ticks", int(back["tick"])-int(leave["tick"]), "messages", len(payload["uses"]),
          "mask", flags, "report", run.digest(result))
    return payload
