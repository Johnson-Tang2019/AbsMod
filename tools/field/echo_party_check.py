"""Reconcile two client logs with audited game events, personal NBT, advancements and the FTB party file."""
from collections import Counter
import json
import re
import struct
from uuid import UUID

from PIL import Image
from field_nbt import read_player
from party import PLAYERS
import run
from verify import check, read_table, records

A, B = PLAYERS
SIDES = ("server", A, B)
FIGHTS = ("ASSIST", "LION", "SCORPION", "PHOENIX")
TENDING = ("SOW", "RIPE", "TINT", "FIRST", "SECOND", "THIRD")
STEPS = {"echo": (*FIGHTS, "PREVIEW", "CONFIRM", "RECEIPT", "END"), "tray": ("PLAIN", "PINK", "END"),
         "relay": ("PLAIN", *TENDING, "PINK", "END")}
GOALS = {"echo": ("lion", "scorpion", "phoenix", "trio", "exchange", "repeat"),
         "tray": ("seed", "chime", "harvest", "tint", "blossom", "harmony")}
GOALS["relay"] = GOALS["tray"]
KINDS = ("cinder_lion", "magma_scorpion", "ember_phoenix")


def battle(log):
    left, = records(log, "PAIR_LEFT")
    check(left["step"] == "ASSIST", "Expected one actual withdrawal")
    starts, kills = (records(log, "PAIR_" + event) for event in ("START", "KILL"))
    check(all([row["step"] for row in seq] == list(FIGHTS) for seq in (starts, kills))
          and len({UUID(row["target"]) for row in starts}) == 4, "Missing or reused guardian")
    results = []
    for i, (start, kill, full) in enumerate(zip(starts, kills, (420, 420, 560, 720), strict=True)):
        hits = [hit for hit in records(log, "PAIR_HIT") if hit["step"] == start["step"]]
        begin, end, ticks = int(start["tick"]), int(kill["tick"]), int(kill["ticks"])
        check(start["target"] == kill["target"] and float(start["hp"]) == full and int(start["crystals"]) == 5 - i
              and end - begin > 35 and abs(end - begin - ticks) <= 1, "Bad target or clock")
        if i:
            check(int(kills[i-1]["tick"]) < begin, "Overlapping fights")
        owners = [B] * (i == 0) + [A] * int(kill["hits"])
        check([h["player"] for h in hits] == owners and int(kill["assists"]) == int(i == 0)
              and int(kill["hits"]) > 0, "Wrong contribution sequence")
        if i == 0:
            check(int(hits[0]["tick"]) <= int(left["tick"]) <= int(hits[1]["tick"])
                  and float(hits[0]["after"]) == float(left["hp"]) > 0, "Unproven withdrawal")
        remaining, previous, half = full, begin, None
        for hit in hits:
            tick = int(hit["tick"])
            check(previous <= tick <= end and remaining == float(hit["before"]) > float(hit["after"]) >= 0,
                  "Broken health trail")
            remaining, previous = float(hit["after"]), tick
            if remaining == full / 2:
                half = tick
            if remaining < full / 2:
                check(half is not None and tick >= half + 35, "Awakening bypass")
        check(previous == end and remaining == 0, "Missing finisher")
        results.append(dict(step=start["step"], target=start["target"], ticks=ticks, hits=int(kill["hits"]),
                            damage=full, assist_events=int(kill["assists"])))
    return results


def harvest(log):
    by_step = records(log, "PAIR_CROP")
    check([c["step"] for c in by_step] == ["PLAIN", "PINK"], "Missing harvest")
    result = []
    for data, count in zip(by_step, (4, 2), strict=True):
        step = data["step"]
        taps = [e for e in records(log, "PAIR_USE") if e["step"] == step]
        check([e["age"] for e in taps] == ["3"] + ["0"] * (len(taps) - 1)
              and all(e["empty"] == "true" and e["player"] in PLAYERS for e in taps), "More than one ready use")
        ticks = [[int(e["tick"]) for e in taps if e["player"] == name] for name in PLAYERS]
        check(all(times == sorted(times) and len(times) >= 4 and times[-1] - times[0] >= 12 for times in ticks),
              "Both players must sustain use")
        gap = abs(ticks[0][0] - ticks[1][0])
        gains = [int(data[key]) for key in ("alpha", "beta")]
        check(gap == int(data["gap"]) <= 3 and [len(t) for t in ticks] == [int(data["usesA"]), int(data["usesB"])]
              and sorted(gains) == [0, count] and data["drops"] == "0" and data["replanted"] == "false"
              and PLAYERS[gains.index(count)] == taps[0]["player"], "Harvest duplicated or awarded to other client")
        result.append(dict(step=step, winner=taps[0]["player"], quantity=count, gap=gap, use_ticks=ticks))
    return result


def tended(log):
    uses = records(log, "PAIR_TEND")
    growth = records(log, "PAIR_GROW")
    states = records(log, "PAIR_GARDEN")
    check([e["step"] for e in uses] == ["SOW", "TINT", "FIRST", "SECOND", "THIRD"]
          and [e["step"] for e in states] == list(TENDING), "Missing handoff")
    check([e["age"] for e in growth] == ["1", "2", "3"], "Missing age")
    start = int(uses[0]["world"])
    transitions = {record["step"]: int(record["tick"]) for record in records(log, "PAIR_STEP")}
    for use in uses:
        index = STEPS["relay"].index(use["step"])
        check(transitions[STEPS["relay"][index - 1]] < int(use["tick"]) <= transitions[use["step"]],
              "Use outside the reported phase")
    for i, event in enumerate(growth):
        check(i * 900 <= int(event["elapsed"]) == int(event["world"]) - start <= i * 900 + 1,
              "Abbreviated growth")
    check(int(uses[1]["world"]) > int(growth[-1]["world"]), "Tint before maturity")
    previous = None
    for index, state in enumerate(states):
        notes = max(index - 2, 0)
        edge = state["edge"]
        check(edge in ("north", "south", "west", "east") and state["age"] == ("1" if not index else "3")
              and state["pink"] == str(index >= 2).lower() and int(state["notes"]) == notes
              and int(state["wearA"]) == int(notes == 3) and int(state["wearB"]) == min(2, notes)
              and state["crystals"] == "4" and int(state["flowers"]) == int(index < 2)
              and state["drops"] == "0", "Bad handoff state")
        if index != 1:
            actual = uses[index - int(index > 1)]
            check(actual["player"] == (A if index in (0, 5) else B)
                  and actual["age"] == ("0" if index == 0 else "3")
                  and int(actual["notes"]) == max(notes - 1, 0)
                  and int(actual["damage"]) == int(index == 4)
                  and actual["pink"] == str(index >= 3).lower(), "Wrong actor, item or chime")
            if index >= 2:
                check(previous == actual["edge"] and (edge == previous) == (index == 2), "Wrong lit rim")
        previous = edge
    return dict(growth=growth, actions=uses, states=states)


def chronology(log, mode, events):
    history = records(log, "PAIR_STEP")
    check([i["step"] for i in history] == list(STEPS[mode])
          and all(int(a["tick"]) < int(b["tick"]) for a, b in zip(history, history[1:])), "Bad step chronology")
    expected, masks = [], [0, 0]
    for step in ("JOIN", *STEPS[mode]):
        if mode == "echo":
            masks[0] = {"JOIN": 0, "ASSIST": 0, "LION": 1, "SCORPION": 3, "PHOENIX": 15, "PREVIEW": 15}.get(step, 31)
        elif step in ("PLAIN", "PINK"):
            row, = [entry for entry in events if entry["step"] == step]
            masks[PLAYERS.index(row["winner"])] |= 4 if step == "PLAIN" else 48
        elif step == "SOW":
            masks[0] |= 1
        elif step == "TINT":
            masks[1] |= 8
        elif step == "THIRD":
            masks[0] |= 2
        for name, flags in zip(PLAYERS, masks):
            paid = int(mode == "echo" and flags == 31)
            expected.append(dict(step=step, player=name, personal=str(flags), ftb=str(masks[0] | masks[1]),
                                 mask=str(flags & 7 if not paid and mode == "echo" else 0),
                                 rounds=str(paid), shards=str(paid)))
    check(records(log, "PAIR_STATE") == expected, "FTB and personal chronology do not match the events")
    return masks


def saved_player(world, name, uid, mode, flags, events, files):
    data = world / "playerdata" / (uid + ".dat")
    goals = world / "advancements" / (uid + ".json")
    profile = world / "ftbteams/player" / (uid + ".snbt")
    files += [data, goals, profile]
    check(f'player_name: "{name}"' in run.read(profile), "Wrong player name")
    player_data(read_player(data), read_table(goals), name, uid, mode, flags, events)


def player_data(saved, progress, name, uid, mode, flags, events):
    check(saved["UUID"] == UUID(uid).bytes and saved["playerGameType"] == 0
          and saved["Dimension"] == "minecraft:overworld", "Wrong saved avatar")
    branch = "nether_echoes" if mode == "echo" else "spring_tray"
    for index, goal in enumerate(GOALS[mode]):
        key = "absmod:progression/" + branch + "/" + goal
        check(progress.get(key, {}).get("done", False) == bool(flags & (1 << index)), "Wrong personal " + key)
    inventory = {item["Slot"]: item for item in saved["Inventory"]}
    check(len(inventory) == len(saved["Inventory"]), "Stack overlap")
    counts = Counter()
    for row in inventory.values():
        counts[row["id"]] += row["count"]
    tags = saved.get("NeoForgeData", {}).get("PlayerPersisted", {})
    table = tags.get("absmod:nether_echoes")
    expected = dict(schema=1, rounds=1, mask=0) if mode == "echo" and name == A else None
    check(table == expected, "Unexpected paid seals")
    if mode != "echo":
        if mode == "relay":
            brush = inventory.get(5, {})
            check(brush.get("id") == "minecraft:brush" and brush.get("count") == 1
                  and brush.get("components", {}).get("minecraft:damage") == (1 if name == A else 2)
                  and saved["SelectedItemSlot"] == 7, "Wrong handoff brush or held slot")
            counts.subtract({"minecraft:brush": 1})
        check(saved["SelectedItemSlot"] not in inventory and -106 not in inventory
              and counts == Counter({"minecraft:amethyst_shard": 4 if flags & 4 else 0,
                                    "absmod:cherry_crystal": 2 if flags & 48 else 0}), "Wrong tray inventory")
        return
    paid = int(name == A)
    check(counts["minecraft:echo_shard"] == paid and counts["absmod:field_guide"] == 1
          and counts["absmod:rose_gold_ingot"] == 1 - paid and counts["minecraft:amethyst_shard"] == 4 * (1 - paid)
          and saved["SelectedItemSlot"] == 8 and ((-106 not in inventory) == bool(paid)), "Wrong trade inventory")
    for kind, fight in zip(KINDS, events[1:], strict=True):
        review = tags.get("absmod:guardian_reviews", {}).get(kind)
        role = tags.get("absmod:guardian_roles", {}).get(kind)
        check(counts["absmod:" + kind + "_crest"] == paid * (2 if kind == KINDS[0] else 1), "Wrong crest")
        if paid:
            check(review["wins"] == role["wins"] == 1 and review["hits"] == fight["hits"]
                  and review["last"] == review["best"] == fight["ticks"]
                  and role["staff"] == struct.pack(">d", fight["damage"]), "Incorrect solo review " + kind)
        else:
            check(review is None and role is None, "Partner has a solo review")


def shared(world, team, mode, flags, files):
    profile = world / "ftbteams/party" / (team["team"] + ".snbt")
    quests = world / "ftbquests" / (team["team"] + ".snbt")
    files += [profile, quests]
    text = run.read(profile)
    ranks = re.search(r"\branks:\s*\{([^}]*)}", text)
    check(ranks and dict(re.findall(r'([0-9a-f-]{36}):\s*"(\w+)"', ranks[1]))
          == {team["alpha"]: "owner", team["beta"]: "member"}, "Incorrect party")
    party_data(read_table(quests), team, mode, flags)


def party_data(ftb, team, mode, flags):
    check(UUID(ftb["uuid"]) == UUID(team["team"]), "Wrong team UUID")
    for i, key in enumerate(GOALS[mode]):
        suffix = (0xD9 if mode == "echo" else 0xDF) + i
        task, quest = (f"56D0715C{part}0000{suffix:02X}" for part in ("22", "11"))
        earned = bool(flags & (1 << i))
        check(ftb.get("task_progress", {}).get(task, 0) == int(earned)
              and all((ftb.get("completed", {}).get(k, 0) > 0) == earned for k in (task, quest)), "Wrong FTB " + key)


def definitions(base, mode):
    """Check task/advancement IDs from both the initial definitions and the server's serialized quest file."""
    start, branch = (0xD9, "nether_echoes") if mode == "echo" else (0xDF, "spring_tray")
    for parent in (base, base / "server"):
        root = parent / "config/ftbquests/quests"
        chapter = read_table(root / "chapters/absmod_progression.snbt")
        quests = {quest["id"]: quest for quest in chapter["quests"]}
        check(len(quests) == len(chapter["quests"]), "Duplicate quest")
        for i, label in enumerate(GOALS[mode]):
            suffix = f"{start+i:02X}"
            quest = quests["56D0715C110000" + suffix]
            task, = quest["tasks"]
            check(task["id"] == "56D0715C220000" + suffix
                  and task["advancement"] == "absmod:progression/" + branch + "/" + label,
                  "Unexpected condition " + label)


def client(base, name, mode, lines, files, garden):
    check([e["step"] for e in records(lines, "PAIR_CLIENT")] == list(STEPS[mode])
          and records(lines, "PAIR_EXIT") == [dict(player=name)], "Incomplete client " + name)
    if mode == "echo":
        preview, = records(lines, "PAIR_PREVIEW")
        action, = records(lines, "PAIR_SUBMIT")
        check(preview == dict(player=name, enabled=str(name == A).lower()) and action["player"] == name
              and action["requests"] == "2" and int(action["menu"]) > 0, "Wrong preview, submit or repeat")
        pictures = {"overview", "preview", "receipt", "ASSIST-fight"}
        if name == A:
            pictures |= {stage + suffix for stage in FIGHTS for suffix in ("-fight", "-win")}
    else:
        pictures = {stage + suffix for stage in ("PLAIN", "PINK") for suffix in ("-ready", "-empty")}
        if mode == "relay":
            pictures.update((*TENDING, "BUD"))
            actions = (("SOW", "6"), ("THIRD", "5")) if name == A else (("TINT", "6"), ("FIRST", "5"), ("SECOND", "5"))
            presses = records(lines, "PAIR_PRESS")
            check([(e["step"], e["slot"]) for e in presses] == list(actions), "Wrong client use sequence")
            edges = {action["step"]: action["edge"] for action in garden["actions"]}
            for event in presses:
                expected = "up" if event["slot"] == "6" else edges[event["step"]]
                check(event["side"] == expected, "Client missed lit edge")
    found = sorted((base / name / "screenshots").glob("*.png"))
    check({image.stem for image in found} == pictures, "Wrong client images " + name)
    for path in found:
        with Image.open(path) as frame:
            check(frame.size == (920, 556), "Unexpected viewport")
            frame.verify()
        files.append(path)
    return len(found)


def verify(base, archive=False):
    plan = read_table(base / "plan.json")
    mode = plan["profile"]
    check(mode in STEPS and not plan["separate"] and plan["matrix"] == "pair", "Unexpected party plan")
    definitions(base, mode)
    check(read_table(base / "exits.json") == {name: 0 for name in SIDES}, "Missing normal exits")
    manifest = read_table(base / "profile.json")
    jar, = [key for key in manifest if key.startswith("absmod-neoforge-")]
    logs = {}
    files = [base / file for file in ("profile.json", "plan.json", "exits.json", "server/server.properties")]
    for side in SIDES:
        folder = base / side
        check({p.name: run.digest(p) for p in (folder / "mods").glob("*.jar")} == manifest, "Changed " + side)
        log = folder / "session.log"
        lines = log.read_text(encoding="utf-8", errors="replace").splitlines()
        check(not records(lines, "PAIR_FAIL"), "Failure " + side)
        logs[side] = lines
        args = run.read(folder / "launch.args").splitlines()
        check("-Dabsfield.session=" + base.name in args and "-Dabsfield.profile=" + mode in args
              and f'-Dabsfield.port={plan["port"]}' in args, "Wrong parameters")
        files.extend((log, folder / "launch.args"))
    config = run.read(base / "server/server.properties").splitlines()
    check("server-ip=127.0.0.1" in config and "max-players=2" in config, "Local two-player profile required")
    server = logs["server"]
    team, = records(server, "PAIR_TEAM")
    check(len({UUID(x) for x in team.values()}) == 3
          and records(server, "PAIR_PASS") == [dict(mode=mode, steps=str(len(STEPS[mode])), team=team["team"])]
          and any("All dimensions are saved" in line for line in server), "Server or party incomplete")
    events = battle(server) if mode == "echo" else harvest(server)
    garden = tended(server) if mode == "relay" else None
    flags = chronology(server, mode, events)
    world = base / "server" / ("absmod-party-" + base.name)
    count = 0
    for i, name in enumerate(PLAYERS):
        count += client(base, name, mode, logs[name], files, garden)
        saved_player(world, name, team[("alpha", "beta")[i]], mode, flags[i], events, files)
    shared(world, team, mode, flags[0] | flags[1], files)
    report = dict(mode=mode, session=base.name, team=team, jar=jar, sha256=manifest[jar], personal=flags,
                  shared=flags[0] | flags[1], events=events, photos=count,
                  files={file.relative_to(base).as_posix(): run.digest(file) for file in files})
    if garden:
        report["garden"] = garden
    output = base / "pair-result.json"
    if archive:
        check(not output.exists(), "Existing sealed result")
        run.write(output, json.dumps(report, indent=2) + "\n")
    else:
        check(read_table(output) == report, "Sealed evidence changed")
    print("PAIR_VERIFIED", base.name, mode, "flags", flags, "shared", report["shared"], "photos", count)
    return report
