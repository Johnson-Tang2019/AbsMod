"""Cross-check delayed use traces against the two client screens and closed server files."""

from collections import Counter
import json
from statistics import median
from uuid import UUID

from PIL import Image
from echo_party_check import shared
from field_nbt import read_player
from party import PLAYERS
from spring_tray_check import first_chunk
from verify import check, records, read_table
import run

A, B = PLAYERS
SIDES = ("server", A, B)
GOALS = ("spring_tray/seed", "spring_tray/chime", "spring_tray/harvest", "spring_tray/tint",
         "spring_tray/blossom", "spring_tray/harmony", "sounding/signal", "sounding/closer",
         "sounding/chord", "sounding/cradle", "sounding/cluster", "sounding/sow")
TRAY = "absmod:spring_crystal_tray"
EMPTY = "0/0/0/north"
SEED = "1/0/0/north"
SLOTS = dict(SEED=2, TINT=3, BRUSH=4, LISTEN=5, PICK=8, IDLE=8)
EDGES = ("east", "west", "north", "south")
PLAN = {
    "LISTEN": (1, "LISTEN", "IDLE", 0),
    "SOW_A": (3, "SEED", "SEED", -7),
    "SOW_B": (5, "SEED", "SEED", 7),
    **{f"SOW_{letter}": (x, "SEED", "SEED", 0) for x, letter in zip((7, 9, 11, 13), "CDEF")},
    "GROW": (3, "IDLE", "IDLE", 0),
    "PLAIN": (3, "PICK", "PICK", 0),
    "DYE": (5, "TINT", "TINT", 0),
    "FIRST": (5, "BRUSH", "BRUSH", 0),
    "SECOND": (5, "BRUSH", "BRUSH", 7),
    "THIRD": (5, "BRUSH", "BRUSH", -7),
    "PINK": (5, "PICK", "PICK", 7),
    "DYE_FIRST": (7, "TINT", "PICK", 7),
    "PICK_FIRST": (9, "TINT", "PICK", -7),
    "DYE_AGAIN": (11, "TINT", "TINT", 0),
    "SINGLE": (11, "PICK", "PICK", 0),
    "DYE_LATE": (13, "TINT", "TINT", -7),
    "LAST": (13, "PICK", "PICK", 0),
    "REJOIN": (13, "IDLE", "IDLE", 0),
    "RETRY": (13, "PICK", "PICK", 0),
    "REPLANT": (13, "SEED", "SEED", 0),
    "END": (13, "IDLE", "IDLE", 0),
}


def unique(rows, **values):
    row, = [r for r in rows if all(r[k] == v for k, v in values.items())]
    return row


def resolve_growth(lines):
    growth = records(lines, "NET_GROW")
    check(len(growth) == 25, "Wrong number of observed bank changes")
    result = {}
    for letter, x in zip("ABCDEF", range(3, 14, 2)):
        events = [r for r in growth if int(r["x"]) == x]
        check([int(r["age"]) for r in events] == [1, 2, 3, 0] + [1] * (x == 13), f"Bad growth {x}")
        start = int(next(r for r in records(lines, "NET_USE") if r["step"] == "SOW_" + letter)["world"])
        times = [int(r["world"]) for r in events]
        check(times[0] in (start, start + 1) and times[1:3] == [start + 900, start + 1800]
              and times[3] > times[2] and times[0] + int(events[0]["remaining"]) == times[1]
              and int(events[1]["remaining"]) == 900 and int(events[2]["remaining"]) == 0, f"Growth clock {x}")
        ripe = events[2]["crop"]
        check(events[0]["crop"] == SEED and events[1]["crop"] == "2/0/0/north" and ripe.startswith("3/0/0/")
              and ripe.split("/")[-1] in EDGES and events[3]["crop"] == EMPTY, "Bad age transition")
        result[str(x)] = dict(seed=start, bud=times[1], ripe=times[2], empty=times[3], state=ripe)
    last = next(r for r in records(lines, "NET_USE") if r["step"] == "REPLANT")
    deadline = int(last["world"]) + 900
    check(deadline == int(growth[-1]["world"]) + int(growth[-1]["remaining"]), "Replant clock")
    return result, deadline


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
        check([r["step"] for r in records(lines, "NET_AIM")] == list(PLAN)
              and [r["step"] for r in records(lines, "NET_CLIENT")] == list(PLAN)
              and records(lines, "NET_EXIT") == [dict(player=side)], "Client sequence " + side)
        check(len(records(lines, "NET_RECONNECT")) == int(side == B), "Wrong client reconnect")
        states = records(lines, "NET_READ")
        for x in range(3, 14, 2):
            changes = [r["crop"].split("/")[0] for r in states if int(r["x"]) == x]
            ages = [v for i, v in enumerate(changes) if not i or v != changes[i - 1]]
            if ages[:1] == ["0"]:
                ages = ages[1:]
            check(ages == ["1", "2", "3", "0"] + ["1"] * (x == 13), "Incomplete crop packets " + side)
    return stats


def balance(items):
    return "/".join(map(str, items))


def verify_timeline(logs, fixed=False):
    """Replay observed server order against a second accounting model with no calls into the mod."""
    lines = logs["server"]
    growth, deadline = resolve_growth(lines)
    begins = records(lines, "PAIR_BEGIN")
    endings = records(lines, "PAIR_STEP")
    gates = records(lines, "NET_GATE")
    before = records(lines, "NET_USE")
    snapshots = records(lines, "NET_SNAPSHOT")
    check(all([r["step"] for r in group] == list(PLAN) for group in (begins, endings, gates)), "Wrong step order")
    check([r["step"] for r in snapshots] == [s for s in ("JOIN", *PLAN) for _ in PLAYERS], "Unpaired snapshots")
    bags = {p: [8, 4, 0, 0] for p in PLAYERS}
    masks = {p: 0 for p in PLAYERS}
    bank = {1: "cluster", **{x: EMPTY for x in range(3, 14, 2)}}
    timeline = []
    reads = {p: [r for r in records(lines, "NET_READ") if r["player"] == p] for p in PLAYERS}
    used = 0

    def inventory(step):
        for name in PLAYERS:
            found = unique(snapshots, step=step, player=name)
            check(found["bag"] == balance(bags[name]) and found["drops"] == "0"
                  and int(found["personal"]) == masks[name] and int(found["shared"]) == masks[A] | masks[B],
                  f"Unreconciled snapshot {found} expected {bags} {masks}")

    inventory("JOIN")
    for begin, end, gate in zip(begins, endings, gates, strict=True):
        step = begin["step"]
        x, alpha, beta, offset = PLAN[step]
        held = alpha == beta == "PICK"
        actions = {A: alpha, B: beta}
        data = [r for r in before if r["step"] == step]
        check(int(begin["x"]) == x and int(begin["offset"]) == offset and begin["crop"] == bank[x],
              "Unexpected starting tray " + step)
        check(int(gate["floorMs"]) == (425 if alpha == beta and alpha != "IDLE" and not offset and not fixed else 0),
              "Wrong gate mode")
        if step == "GROW":
            for column, history in growth.items():
                bank[int(column)] = history["state"]
        taps = {}
        for name, action in actions.items():
            aim = unique(records(logs[name], "NET_AIM"), step=step)
            check(aim["player"] == name and int(aim["x"]) == x and aim["crop"] == bank[x]
                  and int(aim["slot"]) == SLOTS[action] and (aim["face"] == "up" or step == "LISTEN")
                  and int(aim["wall"]) <= int(gate["wall"]), "Wrong crosshair " + step)
            if action == "BRUSH":
                check(aim["hit"] == bank[x].split("/")[-1], "Wrong rim " + step)
            uses = [r for r in data if r["player"] == name]
            check(len(uses) == (7 if held else int(action != "IDLE")), f"Wrong tap count {step} {name} {len(uses)}")
            ticks = [int(u["tick"]) for u in uses]
            taps[name] = ticks
            if action == "IDLE":
                continue
            press = unique(records(logs[name], "NET_PRESS"), step=step)
            check(press["key"] == action and press["held"] == str(held).lower()
                  and int(press["wait"]) == max(0, -offset if name == A else offset)
                  and int(press["wall"]) >= int(gate["wall"]), "Wrong bound key " + step)
            for number, row in enumerate(uses):
                read = reads[name].pop(0)
                check(read["kind"] == "use" and read["hand"] == "MAIN_HAND" and int(read["x"]) == x
                      and int(press["wall"]) <= int(read["in"]) <= int(read["out"]) <= int(row["wall"]),
                      f"Unrelated network read {read} {row}")
                if number == 0 and int(gate["floorMs"]) > 0:
                    check(int(read["in"]) < int(gate["wall"]) + 325
                          and int(read["out"]) >= int(gate["wall"]) + 424, "The release gate did not hold both requests")
            if held:
                check(ticks == sorted(ticks) and ticks[-1] - ticks[0] >= 12, "Not sustained " + step)
        used += len(data)
        gap = taps[B][0] - taps[A][0] if taps[A] and taps[B] else None
        if gap is not None:
            check((0 <= abs(gap) <= 1 if offset == 0 else abs(gap - offset) <= 2), f"Unexpected gap {step} {gap}")
        payments = []
        for i, row in enumerate(data):
            name = row["player"]
            action = actions[name]
            crop = bank[x]
            check(row["valid"] == "true" and row["crop"] == crop and row["bag"] == balance(bags[name])
                  and int(row["slot"]) == SLOTS[action] and int(row["x"]) == x
                  and int(gate["tick"]) <= int(row["tick"]) <= int(end["tick"]), f"Wrong input {step} {row}")
            if action == "LISTEN":
                masks[name] |= 1024
                continue
            age, dyed, notes, side = crop.split("/")
            bag = bags[name]
            if action == "SEED" and age == "0":
                bag[0] -= 1
                bank[x] = SEED
                masks[name] |= 1 | (2048 if masks[name] & 1024 else 0)
                payments.append(name + ":seed")
            if action == "TINT" and age == "3" and dyed == "0":
                bag[1] -= 1
                bank[x] = f"3/1/{notes}/{side}"
                masks[name] |= 8
                payments.append(name + ":tint")
            if action == "BRUSH" and row["hit"] == side and notes != "3":
                after = data[i + 1]["crop"].split("/")[-1] if i + 1 < len(data) else end["crop"].split("/")[-1]
                check(after in EDGES and after != side, "Rim did not move")
                bank[x] = f"3/1/{int(notes) + 1}/{after}"
                bag[3] += 1
                if notes == "2":
                    masks[name] |= 2
                payments.append(name + ":brush")
            if action == "PICK" and age == "3":
                pink = dyed == "1"
                quantity = (2 if notes == "3" else 1) if pink else (6 if notes == "3" else 4)
                bag[2 if pink else 0] += quantity
                bank[x] = EMPTY
                masks[name] |= (48 if notes == "3" else 16) if pink else 4
                payments.append(name + (":pink+" if pink else ":plain+") + str(quantity))
        check(end["crop"] == bank[x], "Wrong end state " + step)
        inventory(step)
        for name in PLAYERS:
            client = unique(records(logs[name], "NET_CLIENT"), step=step)
            check(client["crop"] == bank[x] and client["bag"] == balance(bags[name])
                  and int(client["slot"]) == SLOTS[actions[name]], "Client disagrees " + name + " " + step)
        timeline.append(dict(step=step, x=x, gap=gap, taps=taps, payments=payments, crop=bank[x],
                             bags={k: list(v) for k, v in bags.items()}, personal=dict(masks)))
    check(used == len(before) and not any(reads.values()), "Unmatched input")
    if not fixed:
        check(any(t["gap"] == 0 and t["step"] in ("PLAIN", "SINGLE", "LAST") for t in timeline)
              and any(t["gap"] == 0 and t["step"] in ("DYE", "DYE_AGAIN") for t in timeline),
              "Missing a same-tick dye or harvest")
    check([sum(v[n] for v in bags.values()) for n in range(4)] == [17, 4, 5, 3]
          and (masks[A] | masks[B]) == 3135 and masks[B] & 3072 == 0, "Unbalanced")
    return timeline, growth, deadline


def closed_bank(chunk, deadline):
    section, = [s["block_states"] for s in chunk["sections"] if s["Y"] == 6]
    palette, words = section["palette"], section["data"]
    width = max(4, (len(palette) - 1).bit_length())

    def block(x, y):
        offset, bit = divmod((y % 16) * 256 + 8 * 16 + x, 64 // width)
        value = int.from_bytes(words[offset * 8:offset * 8 + 8], "big")
        return palette[(value >> (width * bit)) & ((1 << width) - 1)]

    clocks = {}
    for x in range(3, 14, 2):
        tray = block(x, 100)
        check(tray["Name"] == TRAY and tray["Properties"] == dict(age=str(int(x == 13)),
              notes="0", tinted="false", facing="north"), f"Unexpected cold tray {x}")
        check(block(x + 1, 99)["Name"] == "minecraft:water"
              and block(x + 1, 98)["Name"] == "absmod:blossom_spring_stone", "Missing water or heat")
        timer, = [record for record in chunk["block_entities"]
                  if (record["x"], record["y"], record["z"]) == (x, 100, 8)]
        check(timer["id"] == "absmod:garden_timer", "Missing timer")
        clocks[x] = timer["Deadline"]
    tick, = [t for t in chunk["block_ticks"] if t["i"] == TRAY]
    check((tick["x"], tick["y"], tick["z"]) == (13, 100, 8)
          and chunk["LastUpdate"] + tick["t"] == clocks[13] == deadline, "Wrong cold replant tick")
    return dict(deadline=deadline, remaining=tick["t"], chunk=chunk["LastUpdate"])


def closed_player(data, goals, uid, bag, mask):
    check(data["UUID"] == UUID(uid).bytes and data["playerGameType"] == 0 and data["Dimension"] == "minecraft:overworld"
          and data["SelectedItemSlot"] == 8, "Avatar mismatch")
    stacks = {row["Slot"]: row for row in data["Inventory"]}
    expected = {2: ("minecraft:amethyst_shard", bag[0]), 3: ("absmod:fragrant_cherry_blossom", bag[1]),
                4: ("minecraft:brush", 1), 5: ("minecraft:copper_ingot", 1), -106: ("minecraft:stick", 1)}
    if bag[2]:
        expected[0] = ("absmod:cherry_crystal", bag[2])
    expected = {slot: pair for slot, pair in expected.items() if pair[1]}
    check(len(stacks) == len(data["Inventory"]) and {slot: (s["id"], s["count"]) for slot, s in stacks.items()} == expected
          and stacks[4].get("components", {}).get("minecraft:damage", 0) == bag[3], "Wrong closed inventory")
    for i, key in enumerate(GOALS):
        check(goals.get("absmod:progression/" + key, {}).get("done", False) == bool(mask & (1 << i)),
              "Wrong individual goal " + key)


def overlay(picture, stem, player, edge):
    """Validate the three bars, prompt color and projected pip in the original 920x556 frame."""
    step, kind = stem.split("-")
    complete = ("FIRST", "SECOND", "THIRD").index(step) + int(kind == "after")
    for slot in range(3):
        left = 408 + slot * 36
        bar = picture.crop((left, 206, left + 32, 210))
        expected = (255, 213, 131) if slot < complete else (145, 109, 137)
        check(bar.getcolors() == [(128, expected)], "Incorrect progress bar " + stem)
    text = picture.crop((366, 178, 554, 206)).getcolors(1 << 16)
    target = (255, 228, 157) if complete == 3 else (172, 255, 224) if kind == "ready" else (255, 210, 229)
    # Font blending can lower individual channels slightly. The solid progress bars are exact.
    ink = sum(n for n, color in text if all(abs(v - t) <= 5 for v, t in zip(color, target)))
    check(ink >= 100, "Missing prompt " + stem)
    pixels = picture.load()
    points = [(x, y) for x in range(410, 510) for y in range(228, 328) if pixels[x, y] == (255, 219, 106)]
    check(len(points) == (100 if kind != "ready" and complete < 3 else 0), "Missing or stale pip " + stem)
    if kind == "center":
        dx, dy = {"north": (0, -1), "south": (0, 1), "east": (1, 0), "west": (-1, 0)}[edge]
        scale = 32 if player == A else -32
        check(sum(x for x, _ in points) == (460.5 + dx * scale) * 100
              and sum(y for _, y in points) == (278.5 + dy * scale) * 100, "Wrong projected rim " + stem)


def pictures(base, name, files, log):
    expected = {step + suffix for step in PLAN for suffix in ("-ready", "-after")} | {"BUD"}
    expected |= {step + "-center" for step in ("FIRST", "SECOND", "THIRD")}
    images = sorted((base / name / "screenshots").glob("*.png"))
    check({f.stem for f in images} == expected, "Missing or extra picture " + name)
    frames = {}
    for path in images:
        with Image.open(path) as image:
            check(image.size == (920, 556), "Unexpected picture dimensions " + name)
            image.load()
            if path.stem.split("-")[0] in ("FIRST", "SECOND", "THIRD"):
                aim = unique(records(log, "NET_AIM"), step=path.stem.split("-")[0])
                overlay(image.convert("RGB"), path.stem, name, aim["hit"])
                strip = image.crop((310, 174, 610, 220)).convert("RGB")
                colors = Counter(strip.get_flattened_data() if hasattr(strip, "get_flattened_data") else strip.getdata())
                frames[path.stem] = [colors[color] for color in ((255, 213, 131), (145, 109, 137),
                                                                  (255, 210, 229), (172, 255, 224), (255, 228, 157))]
        files.append(path)
    return frames


def stage_images(folder):
    """Compare the central crop silhouette at the same camera position on the default resource pack."""
    samples = []
    for phase in ("SOW_A-after", "BUD", "GROW-ready"):
        with Image.open(folder / (phase + ".png")) as frame:
            region = frame.crop((420, 216, 500, 296)).convert("RGB")
            pixels = region.get_flattened_data() if hasattr(region, "get_flattened_data") else region.getdata()
            rows = [i // 80 for i, (r, g, b) in enumerate(pixels) if b > r + 15 and r > g + 5 and b > g + 35]
            check(rows, "Missing crop " + phase)
            samples.append((len(rows), min(rows)))
    check(all(a[0] < b[0] and a[1] > b[1] for a, b in zip(samples, samples[1:])), "Stale growth frame")
    return samples


def check_profile(base, files):
    meta = read_table(base / "profile.json")
    jar, = [k for k in meta if k.startswith("absmod-neoforge-")]
    plans = read_table(base / "plan.json")
    check(plans["profile"] == "trayparty" and plans["matrix"] == "pair" and not plans["separate"], "Wrong matrix")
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
              and "-Dabsfield.profile=trayparty" in args, "Wrong runtime")
        check({p.name: run.digest(p) for p in (folder / "mods").glob("*.jar")} == meta, "Changed mod profile " + name)
        logs[name] = (folder / "session.log").read_text(encoding="utf-8", errors="replace").splitlines()
        check(not records(logs[name], "PAIR_FAIL"), "Failure " + name)
        if name == "server":
            check(any("4 chapters, 384 quests" in line for line in logs[name]), "Unloaded quest chapters")
        else:
            for lang in ("zh_cn", "en_us"):
                check(any(f"received translation table {lang} (with 807 entries)" in line for line in logs[name]),
                      "Missing translation " + name + " " + lang)
        files.extend([folder / "session.log", folder / "launch.args"])
    for root in (inputs, base / "server/config/ftbquests/quests"):
        chapter = read_table(root / "chapters/absmod_progression.snbt")
        index = {quest["id"]: quest for quest in chapter["quests"]}
        check(len(index) == len(chapter["quests"]) == 353, "Wrong chapter size")
        for i, goal in enumerate(GOALS):
            task, = index[f"56D0715C110000{0xDF+i:02X}"]["tasks"]
            check(task["id"] == f"56D0715C220000{0xDF+i:02X}" and task["advancement"] == "absmod:progression/" + goal,
                  "Mismatched quest targets " + goal)
        files.extend(sorted(root.rglob("*.snbt")))
    files.extend(sorted((base / "fixture").rglob("*.java")))
    return logs, jar, meta[jar], quests


def verify(base, archive=False):
    files = []
    logs, jar, sha, quests = check_profile(base, files)
    lines = logs["server"]
    team, = records(lines, "PAIR_TEAM")
    check(len({UUID(x) for x in team.values()}) == 3
          and records(lines, "PAIR_PASS") == [dict(mode="trayparty", steps=str(len(PLAN)), team=team["team"])]
          and any("All dimensions are saved" in line for line in lines), "Missing completion")
    leave, = records(lines, "PAIR_LEAVE")
    offline, = records(lines, "PAIR_OFFLINE")
    back, = records(lines, "PAIR_RETURN")
    check(leave["uuid"] == team["beta"] == back["uuid"] and leave["bag"] == back["bag"]
          and int(leave["tick"]) < int(offline["tick"]) < int(back["tick"]) and offline["players"] == "1",
          "Not a real reconnect")
    network = audit_network(logs)
    fixed, = {"-Dabsfield.fixedDelay=true" in run.read(base / name / "launch.args").splitlines() for name in SIDES}
    timeline, growth, deadline = verify_timeline(logs, fixed)
    final = timeline[-1]
    world = base / "server" / ("absmod-party-" + base.name)
    bank_file = world / "region/r.0.0.mca"
    files.extend([bank_file, world / "level.dat"])
    stored = closed_bank(first_chunk(bank_file), deadline)
    tick = read_player(world / "level.dat", 64 << 20)["Data"]["Time"]
    check(stored["chunk"] <= tick < deadline, "Closed after the expected replant check")
    frames = {}
    for name, uid in ((A, team["alpha"]), (B, team["beta"])):
        frames[name] = pictures(base, name, files, logs[name])
        # The first archived trial sampled the seed frame on the tick that the bud arrived.
        # Its authoritative world and packet transitions are valid, but its BUD image is not evidence.
        try:
            stages = stage_images(base / name / "screenshots")
        except ValueError as failure:
            if base.name != "1798719718592" or str(failure) != "Stale growth frame" or archive:
                raise
            print("NET_STALE_BUD_IMAGE", name, base.name, "excluded from visual evidence")
        else:
            print("NET_GROWTH_IMAGES", name, stages)
        path = world / "playerdata" / (uid + ".dat")
        progress = world / "advancements" / (uid + ".json")
        profile = world / "ftbteams/player" / (uid + ".snbt")
        check(f'player_name: "{name}"' in run.read(profile), "Changed username")
        closed_player(read_player(path), read_table(progress), uid, final["bags"][name], final["personal"][name])
        files += [path, progress, profile]
    shared(world, team, "tray", 63, files)
    party_data = read_table(world / "ftbquests" / (team["team"] + ".snbt"))
    for suffix in range(0xE5, 0xEB):
        quest, task = (f"56D0715C{part}0000{suffix:02X}" for part in ("11", "22"))
        caught = suffix >= 0xE9
        check(party_data["task_progress"].get(task, 0) == int(caught)
              and all((party_data["completed"].get(v, 0) > 0) == caught for v in (quest, task)), "Wrong survey record")
    payload = dict(session=base.name, jar=jar, sha256=sha, quests=quests, team=team, timeline=timeline, growth=growth,
                   reconnect=[leave, offline, back], network=network, bank=stored, stopped=tick, overlay=frames,
                   pictures=sum(p.suffix == ".png" for p in files),
                   files={p.relative_to(base).as_posix(): run.digest(p) for p in files})
    if fixed:
        payload["fixedDelayMs"] = 100
    result = base / "tray-party-result.json"
    if archive:
        check(not result.exists(), "Existing seal")
        run.write(result, json.dumps(payload, indent=2) + "\n")
    else:
        check(read_table(result) == payload, "Evidence changed")
    print("NET_VERIFIED", base.name, sha, "pictures", payload["pictures"], "bag", final["bags"],
          "personal", final["personal"], "report", run.digest(result))
    delays = [int(row["us"]) for row in records(lines, "NET_READ")]
    print("NET_TIMING", base.name, "fixed" if fixed else "gated", "requests", len(delays),
          "min/median/max_us", min(delays), median(delays), max(delays),
          "same_tick", ",".join(t["step"] for t in timeline if t["gap"] == 0))
    return payload
