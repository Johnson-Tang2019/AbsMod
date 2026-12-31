"""Reconcile two actual clients' menu snapshots with the server and both closed inventories."""
from collections import Counter
import json
from pathlib import Path
import struct
from uuid import UUID
from zipfile import ZipFile

from PIL import Image
from field_nbt import read_player
import party
import run
from verify import check, read_table, records


A, B = party.PLAYERS
SIDES = ("server", A, B)
PLAN = ("JOIN OPEN OWNER REWIND THAW TOMORROW ORIGINAL SECOND CLEAR REJECT DANGLING BLANK "
        "RESTORE CLOSE REOPEN BORROW RECOVER LAST_CLOSE RETURN").split()
IDLE = {"JOIN", "CLOSE", "LAST_CLOSE", "RETURN"}
VIEWS = [s for s in PLAN if s not in IDLE]
SCREENSHOTS = ["OWNER", "REWIND", "TOMORROW", "SECOND", "BORROW", "RECOVER"]


def _profile(base, files):
    plan = read_table(base / "plan.json")
    check(plan["matrix"] == "pair" and plan["profile"] == "bondprivacy" and not plan["separate"],
          "Wrong private test matrix")
    check(read_table(base / "exits.json") == dict.fromkeys(SIDES, 0), "Abnormal exit")
    props = run.read(base / "server/server.properties").splitlines()
    check({"server-ip=127.0.0.1", "max-players=2", "enable-query=false", "enable-rcon=false",
           f'server-port={plan["port"]}', "difficulty=easy"}.issubset(props), "Wrong private server settings")
    files.extend(base / p for p in ("plan.json", "profile.json", "exits.json", "quest-inputs.json",
                                    "server/server.properties"))
    profile = read_table(base / "profile.json")
    jar, = [name for name in profile if name.startswith("absmod-neoforge-")]
    source = base / "config/ftbquests/quests"
    inputs = {p.relative_to(source).as_posix(): run.digest(p) for p in source.rglob("*.snbt")}
    check(len(inputs) == 6 and read_table(base / "quest-inputs.json") == dict.fromkeys(SIDES, inputs),
          "Changed input quests")
    logs = {}
    for name in SIDES:
        side = base / name
        launch = run.read(side / "launch.args").splitlines()
        check({"-Dabsfield.profile=bondprivacy", "-Dabsfield.session=" + base.name,
               f'-Dabsfield.port={plan["port"]}'}.issubset(launch), "Wrong launch profile")
        check({p.name: run.digest(p) for p in (side / "mods").glob("*.jar")} == profile, "Changed mods")
        files.extend([side / "launch.args", side / "session.log"])
        logs[name] = party.session_log(side).splitlines()
        check(not records(logs[name], "PAIR_FAIL"), "Fixture failed")
        if name == "server":
            check(any("All dimensions are saved" in l for l in logs[name])
                  and [l for l in logs[name] if l.startswith("PAIR_PASS ")]
                  == ["PAIR_PASS mode=bondprivacy sessions=2 steps=19 souls=4"], "Incomplete server")
        else:
            check("BOND_EXIT " + name in logs[name], "Incomplete client")
            photos = list((side / "screenshots").glob("*.png"))
            expected = {f"privacy-{prefix}{s}.png" for s in SCREENSHOTS for prefix in ("", "hover-")}
            check({p.name for p in photos} == expected, "Wrong picture set")
            for path in photos:
                with Image.open(path) as im:
                    check(im.size == (920, 556) and im.format == "PNG", "Wrong picture shape")
                    im.verify()
            files.extend(photos)
    files.extend((base / "fixture").rglob("*.java"))
    files.extend((base / "classes").rglob("*.class"))
    return logs, jar, profile[jar]


def _identity(lines):
    records_ = records(lines, "BOND_FIXTURE")
    ids = {(r["who"], r["dark"]): r for r in records_}
    check(len(records_) == len(ids) == 4 and len({r["soul"] for r in records_}) == 4
          and len({r["user"] for r in records_}) == 2, "Expected two players with two souls each")
    for who in (A, B):
        check(ids[who, "false"]["user"] == ids[who, "true"]["user"], "Wrong secondary owner")
    return ids


def _expect(step, who, ids):
    alpha = who == A
    user = ids[who, "false"]["user"]
    if step in ("OWNER", "REWIND", "THAW", "TOMORROW", "ORIGINAL", "RESTORE"):
        soul = ids[who, "false"]["soul"]
        if step == "TOMORROW":
            return soul, 10 if alpha else 17, "TALK", 1 if alpha else 17, 0, 0
        flags = 7 if alpha else 27
        if step != "THAW":
            flags += 256
        if step in ("REWIND", "THAW"):
            flags += 512
        return soul, 10 if alpha else 17, "BATH" if alpha else "GIFT", flags, 18020 if alpha else 7250, 0 if alpha else 3
    if step in ("SECOND", "RECOVER"):
        return (ids[who, "true"]["soul"], 11 if alpha else 6, "WALK" if alpha else "HUNT",
                271, 23990 if alpha else 24000, 0 if alpha else 9)
    if step == "BORROW":
        return ids[B if alpha else A, "false"]["soul"], -1, "HIDDEN", 0, 0, 0
    if step == "DANGLING":
        return user, -1, "HIDDEN", 0, 0, 0
    if step == "BLANK":
        return "-", 0, "MANIFEST", -1, 0, 0
    check(step in ("OPEN", "CLEAR", "REJECT", "REOPEN"), "Unknown menu")
    return "-", 0, "HIDDEN", 0, 0, 0


def _timeline(logs, ids):
    stages = records(logs["server"], "PAIR_BOND")
    ready = records(logs["server"], "PAIR_READY")
    check([row["phase"] for row in stages] == [r["phase"] for r in ready] == PLAN, "Wrong barrier sequence")
    prev = 0
    for idx, row in enumerate(stages):
        clock, tick = int(row["clock"]), int(row["tick"])
        good = (clock == 95960 if idx < 3 else clock == 49000 if idx == 3
                else 49000 < clock < 51000 if idx == 4 else 96120 < clock < 98120 if idx == 5 else clock == 84000)
        check(good and prev < int(ready[idx]["tick"]) < tick and 1 < int(ready[idx]["age"]) < 600,
              "Wrong calendar, server readiness or stage order")
        prev = tick
    for side in SIDES:
        if side != "server":
            sync = records(logs[side], "BOND_SYNC")
            check([r["step"] for r in sync] == PLAN and all(r["who"] == side and 1 <= int(r["wait"]) <= 240
                  and int(r["settle"]) == 14 and int(r["millis"]) > 0 for r in sync), "No bounded client sync")
            events = [row.split()[0] for row in logs[side]
                      if row.startswith(("BOND_SYNC ", "BOND_VIEW ", "BOND_IDLE "))]
            check(events == [mark for step in PLAN for mark in
                             ("BOND_SYNC", "BOND_IDLE" if step in IDLE else "BOND_VIEW")], "View before sync")
        rows = records(logs[side], "BOND_VIEW")
        idle = records(logs[side], "BOND_IDLE")
        players = [A, B] if side == "server" else [side]
        check(len(rows) == len(players)*len(VIEWS) and len(idle) == len(players)*len(IDLE), "Wrong view count")
        for who in players:
            own = [r for r in rows if r["who"] == who]
            check([r["step"] for r in own] == VIEWS and [r["step"] for r in idle if r["who"] == who]
                  == [s for s in PLAN if s in IDLE], "Wrong owner or sequence")
            first, second = int(own[0]["menu"]), int(own[-1]["menu"])
            check(first > 0 and second > 0 and first != second, "Expected a fresh menu ID")
            for view in own:
                step = view["step"]
                expected = _expect(step, who, ids)
                observed = (view["soul"], float(view["bond"]), view["hint"],
                            int(view["flags"]), int(view["walk"]), int(view["hits"]))
                check(observed == expected, f"Leaked or stale status on {side} at {step} for {who}")
                check(int(view["menu"]) == (first if PLAN.index(step) < PLAN.index("CLOSE") else second),
                      "Wrong menu identity")
                left = int(view["left"])
                check(1100 <= left <= 1200 if step == "TOMORROW" else left == 0, "Incorrect clock visibility")
                if side != "server":
                    server, = [r for r in records(logs["server"], "BOND_VIEW") if r["who"] == who and r["step"] == step]
                    check(server["menu"] == view["menu"] and 0 <= left-int(server["left"]) <= 3,
                          "Different server and client menu or calendar")
    return stages


def _translations(jar):
    with ZipFile(jar) as archive:
        locale = json.loads(archive.read("assets/absmod/lang/zh_cn.json"))
    prefix = "screen.absmod.resonance.advice."
    labels = {k.removeprefix(prefix): v for k, v in locale.items() if k.startswith(prefix)}
    check(labels["hover"] == "好感 · 悬停查看", "Missing Chinese bond label")
    return labels


def _expected_text(labels, hint, flags, walk, hits, left):
    """Compute the complete visible text from the installed Chinese resource and the fixture ledger."""
    if hint == "HIDDEN":
        return []
    key = hint.lower()
    text = [labels[key]]
    if hint == "BATH":
        text.extend((labels["bath.how"], labels["manifest.how"], labels["pool"]))
    elif hint == "HUNT":
        text.append(labels["hunt.how"] % (10 - hits % 10))
    else:
        text.append(labels["manifest.how"])
        how = labels[key + ".how"]
        text.append(how % ((6019 - walk % 6000) // 20) if hint == "WALK" else how)
    text.append(labels["claims"] % tuple(int(bool(flags & bit)) for bit in (2, 4, 8)))
    text.append(labels["counts"] % (walk // 6000, 4, hits // 10, 4))
    if flags & 256:
        text.append(labels["locked"])
    if flags & 512:
        text.append(labels["rewound"])
    if not flags & (256 | 512):
        text.append(labels["clock"] % left)
    return [*text, labels["reset"]]


def _hover(logs, ids, labels):
    check(not records(logs["server"], "BOND_HOVER"), "Unexpected dedicated-server render")
    results = []
    for who in (A, B):
        rows = logs[who]
        markers = [s for s in rows if s.startswith("BOND_HOVER ")]
        frames = records(markers, "BOND_HOVER")
        check([r["step"] for r in frames] == SCREENSHOTS, "Missing or duplicated hover on " + who)
        events = [s.split(" ", 1)[0] + ":" + s.split("step=", 1)[1].split()[0]
                  for s in rows if s.startswith(("BOND_VIEW ", "BOND_HOVER ", "BOND_IDLE "))]
        expected = []
        for step in PLAN:
            expected.append(("BOND_IDLE:" if step in IDLE else "BOND_VIEW:") + step)
            if step in SCREENSHOTS:
                expected.append("BOND_HOVER:" + step)
        check(events == expected, "Hover captured outside the synchronized page")
        views = {r["step"]: r for r in records(rows, "BOND_VIEW")}
        for marker, row in zip(markers, frames, strict=True):
            step = row["step"]
            view = views[step]
            _, _, hint, flags, walk, hits = _expect(step, who, ids)
            left = int(row["left"])
            rendered, gathers, colors = (int(row[k]) for k in ("frames", "gathers", "colors"))
            check(row["who"] == who and row["menu"] == view["menu"] and rendered >= 2
                  and row["size"] == "460x278" and row["mouse"] == "245,110"
                  and (row["hint"], int(row["flags"]), int(row["walk"]), int(row["hits"]))
                  == (hint, flags, walk, hits)
                  and (1100 <= left <= int(view["left"]) <= left + 3 if step == "TOMORROW" else left == 0),
                  f"Unexpected rendered menu or stale advice on {who}/{step}")
            x, y, w, h = map(int, row["box"].split(","))
            raw, lines, longest = (int(row[k]) for k in ("raw", "rows", "longest"))
            text = _expected_text(labels, hint, flags, walk, hits, left)
            check(marker.partition(" text=")[2] == (" | ".join(text) or "-") and raw == len(text),
                  f"Wrong localized tooltip on {who}/{step}")
            if step == "BORROW":
                check(gathers == colors == x == y == w == h == raw == lines == longest == 0,
                      "Borrowed soul exposed tooltip information")
            else:
                check(gathers == colors == rendered and x >= 4 and y >= 4 and w > 0 and h > 0
                      and x + w <= 457 and y + h <= 275 and lines >= raw > 0
                      and longest > 0 and (longest <= w or lines > raw), "Clipped or missing tooltip")
            results.append(dict(who=who, step=step, hint=hint, frames=rendered, lines=lines,
                                box=[x, y, w, h], text=text))
    return results


def _closed(world, ids, files):
    ledger = world / "data/absmod_blade_growth.dat"
    souls = world / "data/absmod_blade_souls.dat"
    files.extend([ledger, souls, world / "level.dat"])
    days = read_player(ledger)["data"]["days"]
    swords = read_player(souls)["data"]["records"]
    by_day = {UUID(bytes=d["soul"]): d for d in days}
    by_soul = {UUID(bytes=s["soul_id"]): s for s in swords}
    check(len(days) == len(swords) == len(by_day) == len(by_soul) == 4, "Extra or missing test record")
    for who in (A, B):
        user = UUID(ids[who, "false"]["user"])
        path = world / "playerdata" / (str(user) + ".dat")
        files.append(path)
        player = read_player(path)
        stacks = player["Inventory"]
        escrow = player.get("absmod_resonance", {})
        check(not escrow.get("cursor") and not any(escrow.get("inputs", [])) and not escrow.get("pending"),
              "Closed menu retained a second sword or unfinished settlement")
        bag = Counter()
        for row in stacks:
            bag[row["id"]] += row["count"]
        check(player["UUID"] == user.bytes and player["playerGameType"] == 0
              and bag["absmod:resonance_heart"] == bag["minecraft:stick"] == 1
              and bag["minecraft:cod"] == int(who == B), "Wrong final player or cost")
        blades = [s for s in stacks if s["id"].startswith(("absmod:meow_blade", "absmod:dark_meow_blade", "absmod:spectral_"))]
        check(len(blades) == 3 and bag["absmod:dark_meow_blade"] == 1
              and all("minecraft:lore" not in s.get("components", {}) for s in blades)
              and not any("absmod:blade_soul" in s.get("components", {}) for s in blades
                          if s["id"] == "absmod:dark_meow_blade"), "New, duplicate or modified blank blade")
        for dark in (False, True):
            item = "absmod:" + ("dark_" if dark else "") + "meow_blade_stage_2"
            row, = [s for s in blades if s["id"] == item]
            fixture = ids[who, str(dark).lower()]
            soul = UUID(fixture["soul"])
            saved, day = by_soul[soul], by_day[soul]
            _, bond, _, _, walk, hits = _expect("SECOND" if dark else "OWNER", who, ids)
            check(row["count"] == 1 and row["components"]["absmod:blade_soul"]["soul_id"] == soul.bytes
                  and saved["owner_id"] == user.bytes and saved["form"] == "sword" and saved["stage"] == 2
                  and saved["route"] == ("dark" if dark else "normal") and saved["revision"] == int(fixture["revision"])
                  and struct.unpack(">d", saved["affection"])[0] == bond, "Changed original")
            check(day["day"] == 3 and day["talked"] and bool(day["gifted"]) == (dark or who == A)
                  and bool(day.get("bathed")) == (dark or who == B) and day["hits"] == len(day["targets"]) == hits
                  and day["combat"] == 0 and day["follow"]*6000 + day["walking"] == walk, "Preview wrote the ledger")


def verify(base, archive=False):
    base = Path(base)
    files = []
    logs, jar, digest = _profile(base, files)
    ids = _identity(logs["server"])
    steps = _timeline(logs, ids)
    hovers = _hover(logs, ids, _translations(base / A / "mods" / jar))
    _closed(base / "server" / ("absmod-party-" + base.name), ids, files)
    markers = {f"{s}-{side}.ok" for s in PLAN for side in ("start", "input-" + A, "input-" + B, "server", A, B)}
    check({p.name for p in base.glob("*.ok")} == markers, "Extra or missing synchronization markers")
    payload = dict(session=base.name, jar=jar, sha256=digest, steps=steps, souls=len(ids), clients=2,
                   pictures=len(SCREENSHOTS) * 4, hovers=hovers,
                   hashes={p.relative_to(base).as_posix(): run.digest(p) for p in sorted(files)})
    seal = base / "privacy-result.json"
    if archive:
        check(not seal.exists(), "Existing evidence")
        run.write(seal, json.dumps(payload, indent=2) + "\n")
    else:
        check(read_table(seal) == payload, "Changed evidence")
    print("BOND_VERIFIED", base.name, digest, len(steps), "stages", len(VIEWS)*2,
          "paired views", len(hovers), "hover checks", payload["pictures"], "pictures",
          len(ids), "souls", "report", run.digest(seal), flush=True)
    return payload
