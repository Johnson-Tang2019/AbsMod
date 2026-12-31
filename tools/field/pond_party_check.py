"""Correlate actual two-client rod use and cooking with the closed world, team and both inventories."""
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
PLAN = ("JOIN", "CAST_A", "DENY_FIRST", "DENY_REPEAT", "CAST_B", "START", "REJOIN", "SERVE", "RETRY",
        "RETRY_AGAIN", "RECAST_B", "NEW_START", "NEW_SERVE", "END")
FISH = ("CAST_A", "CAST_B", "RECAST_B")
BOTH = ("START", "SERVE", "RETRY", "RETRY_AGAIN")
B_ONLY = ("DENY_FIRST", "DENY_REPEAT", "NEW_START", "NEW_SERVE")
EDIBLE = ("minecraft:cod", "minecraft:salmon")
ALL = EDIBLE + ("minecraft:tropical_fish", "minecraft:pufferfish")
GOALS = tuple("spring_fishing/" + suffix for suffix in ("cast", "catch", "lantern", "pair", "steam", "gift"))


def active(step, name):
    return step in BOTH or (step == "CAST_A" if name == A else step in B_ONLY or step in FISH[1:])


def frames(base, name, files):
    expected = set()
    for step in PLAN:
        if active(step, name):
            expected.update((step + "-ready", step + "-after"))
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


def audit_avatar(world, name, uid, counts, stat, damage, mask, files):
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
          and stacks[-106]["id"] in ("minecraft:cooked_salmon", "minecraft:cooked_cod", *EDIBLE),
          f"Closed inventory mismatch {name} expected {counts} found {actual}")
    check(read_table(stats)["stats"]["minecraft:custom"]["minecraft:fish_caught"] == stat, "Wrong fish count")
    personal = read_table(progress)
    for i, goal in enumerate(GOALS):
        check(bool(personal.get("absmod:progression/" + goal, {}).get("done")) == bool(mask & (1 << i)),
              "Wrong own goal " + name + " " + goal)

def audit_network(logs):
    stats = {}
    for side, lines in logs.items():
        installed = records(lines, "NET_INSTALL")
        samples = records(lines, "NET_STATS")
        names = Counter([A, B, B] if side == "server" else [A] if side == A else [B, B])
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
        check(len(records(lines, "NET_RECONNECT")) == int(side == B), "Wrong client reconnect")
    return stats



def check_profile(base, files):
    meta = read_table(base / "profile.json")
    jar, = [k for k in meta if k.startswith("absmod-neoforge-")]
    plans = read_table(base / "plan.json")
    check(plans["profile"] == "pondparty" and plans["matrix"] == "pair" and not plans["separate"], "Wrong matrix")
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
              and "-Dabsfield.profile=pondparty" in args, "Wrong runtime")
        check({p.name: run.digest(p) for p in (folder / "mods").glob("*.jar")} == meta, "Changed mod profile " + name)
        logs[name] = (folder / "session.log").read_text(encoding="utf-8", errors="replace").splitlines()
        check(not records(logs[name], "PAIR_FAIL"), "Failure " + name)
        if name == "server":
            check(any("4 chapters, 390 quests" in line for line in logs[name]), "Unloaded quest chapters")
        else:
            for lang in ("zh_cn", "en_us"):
                check(any(f"received translation table {lang} (with 819 entries)" in line for line in logs[name]),
                      "Missing translation " + name + " " + lang)
        files.extend([folder / "session.log", folder / "launch.args"])
    for root in (inputs, base / "server/config/ftbquests/quests"):
        chapter = read_table(root / "chapters/absmod_progression.snbt")
        index = {quest["id"]: quest for quest in chapter["quests"]}
        check(len(index) == len(chapter["quests"]) == 359, "Wrong chapter size")
        for i, goal in enumerate(GOALS):
            task, = index[f"56D0715C110000{0xEB+i:02X}"]["tasks"]
            check(task["id"] == f"56D0715C220000{0xEB+i:02X}" and task["advancement"] == "absmod:progression/" + goal,
                  "Mismatched quest targets " + goal)
        files.extend(sorted(root.rglob("*.snbt")))
    files.extend(sorted((base / "fixture").rglob("*.java")))
    return logs, jar, meta[jar], quests



def timeline(logs):
    server = logs["server"]
    stages = records(server, "POND_STATE")
    rods = records(server, "POND_ROLL")
    press = records(server, "POND_PRESS")
    samples = records(server, "POND_SAMPLE")
    begin = records(server, "PAIR_BEGIN")
    check([r["step"] for r in begin] == list(PLAN)
          and [(r["step"], r["player"]) for r in stages] == [(s, p) for s in PLAN for p in PLAYERS],
          "Incomplete pond experiment")
    controls = {}
    for name in PLAYERS:
        sample, = [r for r in samples if r["player"] == name]
        check(sample["item"] in EDIBLE and sample["count"] == "1", "Bad control")
        controls[name] = sample["item"]
        uses = [s for s in PLAN if (s in BOTH or s in B_ONLY) and active(s, name)]
        seen = [r for r in press if r["player"] == name]
        check([r["step"] for r in seen] == uses == [r["step"] for r in records(logs[name], "POND_PRESS")]
              and all(r["valid"] == "true" and r["fish"] in EDIBLE for r in seen), "Wrong user actions " + name)
        player_rolls = [(r["step"], r["number"]) for r in rods if r["player"] == name]
        for key in ("POND_CAST", "POND_REEL"):
            check(player_rolls == [(r["step"], r["number"]) for r in records(logs[name], key)],
                  "Fishing events do not match local key presses")
        for start, end in (("START","SERVE"), ("RETRY","RETRY_AGAIN"), ("DENY_FIRST","DENY_REPEAT"),
                           ("NEW_START","NEW_SERVE")):
            if not active(start,name):
                continue
            first, last = [r for r in seen if r["step"] in (start,end)]
            check(60 <= int(last["tick"])-int(first["tick"]) < 300 and first["fish"] == last["fish"],
                  "Second click outside usable interval")
    check(len(rods) == sum(row["step"] in FISH for row in rods)
          and all(row["player"] in PLAYERS for row in rods), "Unassigned roll")
    check(len(press) == 12 and len(samples) == len(controls) == 2 and len(set(controls.values())) == 1,
          "Unknown third player or control")
    catches = {}
    for step in FISH:
        owner = A if step == "CAST_A" else B
        row = [r for r in rods if r["step"] == step]
        check(row and [int(r["number"]) for r in row] == list(range(1, len(row)+1))
              and row[-1]["item"] in EDIBLE and all(r["item"] not in EDIBLE for r in row[:-1])
              and all(r["player"] == owner and int(r["cost"]) in (1,2) for r in row), "Bad cast sequence")
        catches[step] = row[-1]["item"]
    check(catches["CAST_A"] == controls[A] and len(records(server, "POND_DIP")) == len(rods), "Unexpected sample")
    dips = records(server, "POND_DIP")
    check(len({r["hook"] for r in dips}) == len(dips) and all(
        (d["step"], d["attempt"]) == (roll["step"], roll["number"]) and int(roll["tick"]) > int(d["tick"])
        for d, roll in zip(dips, rods)), "Mismatched hooks")
    check(int(begin[0]["tick"]) < int(stages[0]["tick"])
          and all(int(rows[0]["tick"]) == int(rows[1]["tick"]) for rows in zip(stages[::2], stages[1::2]))
          and all(int(start["tick"]) < int(end["tick"]) for start, end in zip(begin, stages[::2]))
          and all(int(end["tick"]) < int(start["tick"]) for end, start in zip(stages[::2], begin[1:])),
          "Non-sequential checkpoints")
    shared = 0
    ledger = {}
    for name in PLAYERS:
        counts = Counter({"minecraft:fishing_rod": 1, "minecraft:bowl": 1, "absmod:cherry_blossom_lantern": 1})
        stat = damage = mask = 0
        for r in [x for x in stages if x["player"] == name]:
            step = r["step"]
            if step == "CAST_A":
                counts[controls[name]] += 1
            for fish in [n for n in rods if n["step"] == step and n["player"] == name]:
                damage += int(fish["cost"])
                counts[fish["item"]] += int(fish["qty"])
                stat += int(fish["item"] in ALL)
            if step == ("SERVE" if name == A else "NEW_SERVE"):
                meal = catches["CAST_A" if name == A else "RECAST_B"]
                counts[meal] -= 1
                counts[meal.replace(":", ":cooked_")] += 1
            now = PLAN.index(step)
            eligible = now >= PLAN.index("CAST_A" if name == A else "CAST_B")
            paid = now >= PLAN.index("SERVE" if name == A else "NEW_SERVE")
            credit = eligible and not paid and (name == A or now < PLAN.index("REJOIN") or now >= PLAN.index("RECAST_B"))
            mask = int(r["personal"])
            team_mask = int(r["shared"])
            expected = (7 if eligible else 0) | (16 if paid else 0)
            shared_expected = (7 if step != "JOIN" else 0) | (16 if now >= PLAN.index("SERVE") else 0)
            check(mask & ~8 == expected and team_mask & ~8 == shared_expected and (team_mask & mask) == mask,
                  "Shared progress granted to the wrong person")
            check(int(r["stat"]) == stat and r["bag"] == bag(counts, damage)
                  and int(r["cooked"]) == int(paid) and all(n >= 0 for n in counts.values()), "Unbalanced " + name + step)
            remaining = (int(r["cod"]), int(r["salmon"]))
            check(all(0 <= n <= 300 for n in remaining) and bool(sum(remaining)) == credit, "Wrong catch lifetime")
            if credit:
                kind = catches["CAST_A" if name == A else "CAST_B" if now < PLAN.index("REJOIN") else "RECAST_B"]
                check(remaining[EDIBLE.index(kind)] > 0, "Changed fish species")
            if step == "END":
                shared = team_mask
        ledger[name] = (counts, stat, damage, mask)
    check(shared == ledger[A][-1] | ledger[B][-1], "Team did not retain member progress")
    return ledger, shared, stages


def verify(base, archive=False):
    files = []
    logs, jar, sha, quests = check_profile(base, files)
    lines = logs["server"]
    team, = records(lines, "PAIR_TEAM")
    check(len({UUID(x) for x in team.values()}) == 3
          and records(lines, "PAIR_PASS") == [dict(mode="pondparty", steps=str(len(PLAN)), team=team["team"],
                                             rolls=str(len(records(lines,"POND_ROLL"))))]
          and any("All dimensions are saved" in line for line in lines), "Missing completion")
    leave, = records(lines, "PAIR_LEAVE")
    offline, = records(lines, "PAIR_OFFLINE")
    back, = records(lines, "PAIR_RETURN")
    check(leave["uuid"] == team["beta"] == back["uuid"] and leave["bag"] == back["bag"]
          and int(leave["tick"]) < int(offline["tick"]) < int(back["tick"]) and offline["players"] == "1",
          "Not a real reconnect")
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
        quest, task = (f"56D0715C{part}0000{0xEB+i:02X}" for part in ("11", "22"))
        found = bool(flags & (1 << i))
        check(ftb["task_progress"].get(task, 0) == int(found)
              and all((ftb["completed"].get(v, 0)>0) == found for v in (quest, task)), "Unmatched " + goal)
    payload = dict(session=base.name, jar=jar, sha256=sha, quests=quests, team=team, timeline=stages,
                   reconnect=[leave, offline, back], network=network, rolls=records(lines, "POND_ROLL"),
                   uses=records(lines, "POND_PRESS"), pictures=sum(p.suffix == ".png" for p in files),
                   files={p.relative_to(base).as_posix(): run.digest(p) for p in files})
    result = base / "pond-party-result.json"
    if archive:
        check(not result.exists(), "Existing seal")
        run.write(result, json.dumps(payload, indent=2) + "\n")
    else:
        check(read_table(result) == payload, "Evidence changed")
    print("POND_VERIFIED", base.name, sha, "pictures", payload["pictures"],
          "rejoin_ticks", int(back["tick"])-int(leave["tick"]), "messages", len(payload["uses"]),
          "mask", flags, "report", run.digest(result))
    return payload
