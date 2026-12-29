"""Cross real Nether portals twice before an inventory-dropping death in an isolated survival world."""

import argparse
from collections import Counter
import gzip
import io
import json
from pathlib import Path
import re
import shutil
import struct
import time
from uuid import UUID
import zlib

import inspect_trophies as trophies
import run
from field_nbt import TagArray, TagList, read_player
from verify import check, read_table


BASE = run.ROOT / "build/season45/portal"
MODES = ("fresh", "return", "proof")
PICTURES = ("win-1", "win-2", "fresh-gate", "fresh-charge", "fresh-across",
            "return-gate", "return-charge", "return-across", "respawn", "reopen")


def launch(jar, timeout, conflict):
    run.TESTS = BASE
    base = BASE / str(time.time_ns() // 1_000_000)
    lib, classes, cfg = run.prepare("trophyportal", base, jar)
    run.write(base / "options.txt", run.read(base / "options.txt") + "guiScale:2\n")
    existing = ""
    name = "absmod-portal-" + base.name
    for phase in MODES:
        flags = ["-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8", "-Dabsmod.trophyPortalField=" + name,
                 "-Dabsmod.portalExisting=" + existing,
                 "-Dabsmod.trophyMode=" + phase, "-Dabsmod.trophyConflict=" + str(conflict).lower()]
        code, log = run.launch_client(base, lib, classes, cfg, flags, timeout)
        for source, ext in (("qa.log", ".log"), ("launch.args", ".args")):
            (base / source).rename(base / (phase + ext))
        for line in log.splitlines():
            if line.startswith(("TROPHY_GATE", "TROPHY_STATE", "TROPHY_PASS", "TROPHY_RETRY",
                                "TROPHY_FAIL", "TROPHY_REOPEN", "TROPHY_EXISTING")):
                print(line, flush=True)
        check(code == 0 and "TROPHY_FAIL" not in log and "TROPHY_PASS mode=" + phase in log, "See " + str(base))
        world = base / "saves" / name
        check(world.resolve() == world and world.is_dir(), "Expected the generated trophy world")
        snapshot = base / ("snapshot-" + phase)
        for pattern in ("level.dat", "playerdata/*.dat", "ftbquests/*.snbt", "stats/*.json", "advancements/*.json"):
            source, = world.glob(pattern)
            dest = snapshot / source.relative_to(world)
            dest.parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(source, dest)
            check(run.digest(source) == run.digest(dest), "Incomplete snapshot")
        for source in regions(world):
            dest = snapshot / source.relative_to(world)
            dest.parent.mkdir(parents=True, exist_ok=True)
            shutil.copyfile(source, dest)
            check(run.digest(source) == run.digest(dest), "Incomplete entity snapshot")
        if phase == "fresh":
            existing = ",".join(sorted(ground(snapshot)))
    return base


def record(log, phase, conflict=False):
    check("TROPHY_FAIL" not in log and log.count("TROPHY_PASS mode=") == 1, "Missing clean exit " + phase)
    check(f"TROPHY_PASS mode={phase} rounds=" + ("2" if phase == "fresh" else "0") in log, "Wrong round count")
    rows = re.findall(r"(?m)^TROPHY_STATE label=(\w+) wins=(\d+) pending=(\d+) held=(\d+) "
                      r"blocked=(\d+) delivered=(\d+) malformed=(\d+)$", log)
    states = {key: tuple(map(int, counters)) for key, *counters in rows}
    check(len(states) == len(rows) and "closed" in states, "Duplicate or missing audit")
    if conflict:
        check(states["closed"][5] >= 2, "Missing malformed-ticket observations")
        if phase != "fresh":
            check(re.search(r"(?m)^TROPHY_REOPEN type=(9|11) values=431,432$", log), "Lost synthetic queue")
    else:
        check(states["closed"][5] == 0, "Unexpected legacy queue")
    full, paid = (2, 2, 0), (2, 0, 2)
    expected = {
        "fresh": {"open": (0, 0, 0), "win1": (1, 1, 0), "win2": full, "gate": full, "landing": full,
                  "across": full, "closed": full},
        "return": {"open": full, "gate": full, "landing": full, "across": full, "before_death": full,
                   "after_death": paid, "closed": paid},
        "proof": {"open": paid, "closed": paid},
    }[phase]
    check(list(states) == list(expected) and all(states[k][:3] == v for k, v in expected.items()),
          "Wrong order, win count or trophy ownership")
    payments = re.findall(r"(?m)^TROPHY_RETRY tick=(\d+) before=(\d+) after=(\d+) slot=(\d+) held=(\d+)$", log)
    check(log.count("TROPHY_RETRY ") == len(payments) and len(payments) == (2 if phase == "return" else 0),
          "Unexpected delivery")
    if phase == "fresh":
        check(len(set(re.findall(r"(?m)^TROPHY_SPAWN round=\d+ id=([0-9a-f-]+)$", log))) == 2,
              "Expected two distinct guardians")
    elif phase == "return":
        first, second = (tuple(map(int, p)) for p in payments)
        check(first[1:] == (2, 1, 0, 1) and second[1:] == (1, 0, 1, 2)
              and (first[0], second[0]) == (20, 40) and states["closed"][4] == 2,
              "Unexpected payment schedule")
        check(log.index("label=before_death ") < log.index("TROPHY_RETRY ") < log.index("label=after_death "),
              "Claim outside death and respawn")
    crossings = re.findall(r"(?m)^TROPHY_GATE from=minecraft:(\w+) to=minecraft:(\w+) charge=(\d+) pending=2 held=0$", log)
    check(len(crossings) == log.count("TROPHY_GATE ") == (0 if phase == "proof" else 1), "Wrong portal count")
    if crossings:
        pair = ("overworld", "the_nether")
        check(crossings[0][:2] == (pair if phase == "fresh" else pair[::-1]) and int(crossings[0][-1]) == 80
              and states["across"][3] > states["gate"][3] >= 1, "Portal or full-bag retry mismatch")
    owner, = re.findall(rf"(?m)^TROPHY_PROFILE mode={phase} player=([0-9a-f-]{{36}})$", log)
    return owner


def check_vault(folder, player, phase, conflict):
    initial = phase == "fresh"
    data = read_player(folder / "level.dat", limit=64 << 20)["Data"]
    check(data["WorldGenSettings"]["seed"] == 7044 and data["allowCommands"] == data["GameType"] == 0
          and data["GameRules"]["keepInventory"] == "false", "Expected the solo death-drop fixture")
    bag = trophies.check_backup(folder, inbox_only=conflict)
    pending = ("bell_hare_crest",) * (2 if initial else 0)
    check(bag.queue == (() if conflict else pending) and bag.inbox == (pending if conflict else ())
          and bag.held == (() if initial else tuple(enumerate(["bell_hare_crest"] * 2)))
          and bag.free == (0 if initial else 34), "Incorrect persisted payments")
    host = data["Player"]
    copy = read_player(folder / "playerdata" / (player + ".dat"), limit=16 << 20)
    check(host["Inventory"] == copy["Inventory"], "Separate inventories differ")
    for who in host, copy:
        check(str(trophies.owner(who)) == player and who["playerGameType"] == 0 and not who["abilities"]["invulnerable"]
              and struct.unpack(">f", who["Health"])[0] > 0
              and who["Dimension"] == ("minecraft:the_nether" if initial else "minecraft:overworld"), "Owner or mode")
        root = who["NeoForgeData"]
        saved = root["PlayerPersisted"]
        check("absmod:homecoming" not in saved, "An unsampled weapon started a return journey")
        check((trophies.INBOX in root) == (initial and conflict), "Inbox was not drained")
        if conflict:
            value = saved[trophies.KEY]
            intact = (isinstance(value, TagList) and value.element_type == 3 and value == [431, 432]
                      or isinstance(value, TagArray) and value.kind == 11 and value == struct.pack(">ii", 431, 432))
            check(intact, "Old pending data changed")
        else:
            check((trophies.KEY in saved) == initial, "Queue was not drained")
        row = saved["absmod:guardian_reviews"]["bell_hare"]
        roles = saved["absmod:guardian_roles"]["bell_hare"]
        check(row["wins"] == 2 and roles["blade"] == struct.pack(">d", 96.0)
              and all(row[k] == roles[k] for k in ("wins", "best", "last", "hits", "losses", "clean")),
              "Guardian record mismatch")
        check(roles == host["NeoForgeData"]["PlayerPersisted"]["absmod:guardian_roles"]["bell_hare"], "Roles differ")
    inventory = host["Inventory"]
    check(len(inventory) == (41 if initial else 2) and all(i["count"] == 1 for i in inventory), "Gear count")
    if initial:
        gear = Counter(["minecraft:wooden_shovel"] * 34 + ["absmod:cherry_crystal", "absmod:meow_blade_stage_9",
                       "minecraft:carrot", "minecraft:netherite_boots", "minecraft:netherite_leggings",
                       "minecraft:netherite_chestplate", "minecraft:netherite_helmet"])
        check(Counter(i["id"] for i in inventory) == gear, "Incorrect pre-death equipment")
    return roles, [{k: v for k, v in i.items() if k != "Slot"} for i in inventory]


def regions(world):
    files = sorted(world.glob("**/entities/*.mca"))
    check(all(p.resolve() == p and p.is_file() and p.stat().st_size <= 32 << 20 for p in files),
          "Unexpected entity region file")
    return files


def chunks(file):
    """Read nonempty internal zlib chunks in an isolated Java Edition entity region."""
    with file.open("rb") as region:
        table = region.read(4096)
        if not table:
            return
        check(len(table) == 4096, "Short location table")
        for index in range(0, 4096, 4):
            offset = int.from_bytes(table[index:index+3], "big")
            pages = table[index+3]
            if not offset and not pages:
                continue
            check(offset >= 2 and pages > 0, "Invalid entity chunk location")
            region.seek(offset * 4096)
            size = int.from_bytes(region.read(4), "big")
            check(1 < size <= pages * 4096 - 4 and region.read(1) == b"\x02", "Expected a local zlib chunk")
            decoder = zlib.decompressobj()
            raw = decoder.decompress(region.read(size - 1), 8 << 20)
            check(decoder.eof and not decoder.unused_data, "Malformed entity chunk")
            yield read_player(io.BytesIO(gzip.compress(raw)), limit=8 << 20)


def ground(world):
    found = {}
    forbidden = {"absmod:" + name for name in trophies.NAMES}
    for file in regions(world):
        for chunk in chunks(file):
            for entity in chunk["Entities"]:
                if entity["id"] != "minecraft:item":
                    continue
                stack = entity["Item"]
                key = str(UUID(bytes=entity["UUID"]))
                check(key not in found, "Duplicate item entity UUID")
                check(stack["id"] not in forbidden, "A trophy reached the ground")
                found[key] = (file.parent.relative_to(world).as_posix(), stack)
    return found


def check_drops(world, traces, gear):
    """Compare live UUIDs and complete saved item components against the pre-death inventory."""
    observations = []
    for mode in MODES:
        groups = re.findall(r"(?m)^TROPHY_DROPS \{(.+)\}$", traces[mode])
        check(len(groups) == {"fresh": 0, "return": 2, "proof": 1}[mode], "Missing drop audit")
        for group in groups:
            items = dict(pair.split("=") for pair in group.split(", "))
            check(len(items) == 41 and Counter(items.values()) == Counter(i["id"] for i in gear), "Drop mismatch")
            observations.append(items)
    check(observations[0] == observations[1] == observations[2], "Entity identities changed at restart")
    base = world.parent.parent
    initial = {}
    final = ground(world)
    snapshots = [base / ("snapshot-" + mode) for mode in MODES]
    # The first two normal controls kept only the final region and rejected any other item.
    if regions(snapshots[0]) or "TROPHY_EXISTING " in traces["return"]:
        check(all(regions(folder) for folder in snapshots), "Missing entity snapshots")
        initial, dropped, reopened = map(ground, snapshots)
        ids, = re.findall(r"(?m)^TROPHY_EXISTING ids=([0-9a-f,-]*)$", traces["return"])
        check(ids == ",".join(sorted(initial)), "Existing item identities differ from initial save")
        check(not any(stack["id"] in {i["id"] for i in gear} for _, stack in initial.values()),
              "A gear duplicate already existed before death")
        check(dropped == reopened == final, "Ground items changed on restart")
    left, seen = gear.copy(), {}
    for key, old in initial.items():
        check(final.pop(key, None) == old, "An unrelated item disappeared or changed")
    for key, (where, stack) in final.items():
        check(where == "entities" and stack in left, "A saved item was changed or duplicated")
        left.remove(stack)
        seen[key] = stack["id"]
    check(not left and seen == observations[0], "Death drops missing or replaced in the saved regions")
    if "TROPHY_EXISTING " in traces["return"]:
        print("TROPHY_PRIOR", "other_items=" + str(len(initial)))
    return world / "entities/r.0.0.mca"


def check_progress(folder, player, phase):
    team = read_table(folder / "ftbquests" / (player + ".snbt"))
    adv = read_table(folder / "advancements" / (player + ".json"))
    stats = read_table(folder / "stats" / (player + ".json"))["stats"]
    custom = stats["minecraft:custom"]
    check(stats["minecraft:killed"]["absmod:bell_hare"] == 2 and custom["minecraft:damage_dealt"] == 1920
          and custom.get("minecraft:deaths", 0) == (0 if phase == "fresh" else 1), "Wrong combat or death statistics")
    check(stats.get("minecraft:dropped", {}).get("minecraft:wooden_shovel", 0) == 0,
          "Unexpected manual slot release")
    timestamps = []
    for suffix, name in (("7B", "clear"), ("7C", "again")):
        quest = "56D0715C110000" + suffix
        task = "56D0715C220000" + suffix
        check(adv["absmod:progression/review/" + name]["done"] and team["task_progress"][task] == 1,
              "Missing solo progress " + name)
        timestamps.extend(team["completed"][key] for key in (quest, task))
    check(min(timestamps) > 0, "Missing completion timestamp")
    return timestamps


def check_quests(base, traces):
    """Match the copied FTB chapters and language tables with every client/server load."""
    quests = base / "config/ftbquests/quests"
    chapters = {p.stem: read_table(p)["quests"] for p in (quests / "chapters").glob("*.snbt")}
    route = [(quest["id"], task["id"], task["advancement"]) for quest in chapters["absmod_progression"]
             for task in quest["tasks"] if task.get("advancement", "").startswith("absmod:progression/homecoming/")]
    tables = {lang: set(read_table(quests / f"lang/{lang}.snbt")) for lang in ("zh_cn", "en_us")}
    main, total = len(chapters["absmod_progression"]), sum(map(len, chapters.values()))
    check(tables["zh_cn"] == tables["en_us"] and tables["zh_cn"], "Language key mismatch")
    for mode, log in traces.items():
        check(f"Loaded 1 chapter groups, {len(chapters)} chapters, {total} quests," in log,
              "Incomplete chapter load " + mode)
        for lang, keys in tables.items():
            check(f"received translation table {lang} (with {len(keys)} entries) from server" in log,
                  "Incomplete translation load " + mode)
        # A normal ritual must not enter the mining route or satisfy any of its quests.
        folder = base / ("snapshot-" + mode)
        team_file, = (folder / "ftbquests").glob("*.snbt")
        adv_file, = (folder / "advancements").glob("*.json")
        team, awards = read_table(team_file), read_table(adv_file)
        for quest, task, key in route:
            check(quest not in team["completed"] and task not in team["completed"]
                  and not team["task_progress"].get(task) and not awards.get(key, {}).get("done"),
                  "Unsampled weapon advanced " + key)
    print("TROPHY_FTB", "main=" + str(main), "other=" + str(total - main),
          "entries=" + str(len(tables["zh_cn"])), "unsampled_checks=" + str(len(route)))


def counterexamples(base, traces, gear, player, conflict):
    """Change copies in memory only. Each must be rejected for the intended reason."""
    from unittest.mock import patch

    rejected = 0

    def reject(reason, operation):
        nonlocal rejected
        try:
            operation()
        except ValueError as failure:
            check(str(failure) == reason, f"Wrong rejection: {failure}")
            rejected += 1
        else:
            raise AssertionError("Accepted a counterexample: " + reason)

    for old, new, reason in (
        ("charge=80", "charge=1", "Portal or full-bag retry mismatch"),
        ("from=minecraft:the_nether", "from=minecraft:overworld", "Portal or full-bag retry mismatch"),
        ("TROPHY_RETRY tick=40", "TROPHY_RETRY tick=40 before=1 after=0 slot=1 held=2\nTROPHY_RETRY tick=60",
         "Unexpected delivery"),
        ("tick=40", "tick=60", "Unexpected payment schedule"),
        ("slot=1 held=2", "slot=3 held=2", "Unexpected payment schedule"),
        ("label=closed wins=2 pending=0", "label=closed wins=2 pending=2", "Wrong order, win count or trophy ownership"),
    ):
        changed = traces["return"].replace(old, new)
        reject(reason, lambda: record(changed, "return", conflict))
    bad = {"fresh": traces["fresh"].replace("entries) from server", "missing)")}
    reject("Incomplete translation load fresh", lambda: check_quests(base, bad))
    world = base / "saves" / ("absmod-portal-" + base.name)
    wrong = [dict(i, components={"minecraft:damage": 981}) if i["id"] == "absmod:meow_blade_stage_9"
             else i for i in gear]
    reject("A saved item was changed or duplicated", lambda: check_drops(world, traces, wrong))
    first = re.search(r"(?m)^TROPHY_DROPS \{([0-9a-f-]+)=", traces["proof"])[1]
    swapped = dict(traces, proof=traces["proof"].replace(first, str(UUID(int=1))))
    reject("Entity identities changed at restart", lambda: check_drops(world, swapped, gear))

    load = read_player

    def corrupt(path, **kwargs):
        value = load(path, **kwargs)
        if path.name == "level.dat":
            saved = value["Data"]["Player"]["NeoForgeData"]["PlayerPersisted"]
            saved[trophies.KEY] = (TagArray(11, struct.pack(">ii", 432, 431)) if conflict
                                   else TagList(8, ["bell_hare_crest"]))
        return value

    with patch(__name__ + ".read_player", corrupt):
        reject("Old pending data changed" if conflict else "Queue was not drained",
               lambda: check_vault(base / "snapshot-proof", player, "proof", conflict))
    for name in trophies.NAMES:
        entity = {"id": "minecraft:item", "UUID": UUID(int=1).bytes, "Item": {"id": "absmod:" + name, "count": 1}}
        with patch(__name__ + ".chunks", return_value=[{"Entities": [entity]}]):
            reject("A trophy reached the ground", lambda: ground(world))
    print("TROPHY_NEGATIVES", "rejected=" + str(rejected))


def verify(base, jar, conflict, *, negatives=False):
    check(base.resolve() == base and base.parent == BASE and re.fullmatch(r"\d{13}", base.name), "Unexpected profile")
    mods = {p.name: run.digest(p) for p in (base / "mods").glob("*.jar")}
    check(mods == read_table(base / "profile.json") and mods.get(jar.name) == run.digest(jar), "Wrong release")
    photos = {p.stem for p in (base / "screenshots").glob("*.png")}
    check(photos == set(PICTURES), "Missing or unexpected captures")
    traces = {mode: run.read(base / (mode + ".log")) for mode in MODES}
    check(("TROPHY_CONFLICT values=431,432" in traces["fresh"]) == conflict, "Wrong conflict fixture")
    check_quests(base, traces)
    players = {record(log, mode, conflict) for mode, log in traces.items()}
    check(len(players) == 1, "Player changed across restart")
    player, = players
    names = re.findall(r"(?m)^TROPHY_FRAME ([\w-]+)$", "\n".join(traces.values()))
    check(names == list(PICTURES), "Screenshots were captured out of order")
    files = [base / "profile.json", *(base / (mode + ".log") for mode in MODES)]
    for name in PICTURES:
        frame = base / "screenshots" / (name + ".png")
        image = frame.read_bytes()
        check(image.startswith(b"\x89PNG\r\n\x1a\n") and image[16:24] == bytes.fromhex("000003c0000002d0")
              and image[-8:-4] == b"IEND", "Invalid capture " + name)
        files.append(frame)
    progress, roles = [], []
    for mode in MODES:
        snapshot = base / ("snapshot-" + mode)
        progress.append(check_progress(snapshot, player, mode))
        files.extend([snapshot / "level.dat", snapshot / "playerdata" / (player + ".dat"),
                      snapshot / "ftbquests" / (player + ".snbt"), snapshot / "stats" / (player + ".json"),
                      snapshot / "advancements" / (player + ".json")])
        files.extend(regions(snapshot))
        row, bag = check_vault(snapshot, player, mode, conflict)
        roles.append(row)
        if mode == "fresh":
            gear = bag
    files.append(check_drops(base / "saves" / ("absmod-portal-" + base.name), traces, gear))
    check(roles[0] == roles[1] == roles[2], "Kill records changed on death or reopening")
    check(progress[0] == progress[1] == progress[2], "Progress paid again")
    check(all(p.resolve() == p and p.is_file() for p in files), "Unexpected evidence path")
    proof = dict(release=mods[jar.name], sha256={p.relative_to(base).as_posix(): run.digest(p) for p in files})
    report = base / "trophy-portal-proof.json"
    if negatives:
        check(report.is_file(), "Run the original check before counterexamples")
    if report.exists():
        check(proof == read_table(report), "Evidence has changed")
    else:
        with report.open("x", encoding="utf-8", newline="\n") as stream:
            json.dump(proof, stream, indent=2)
            stream.write("\n")
    if negatives:
        counterexamples(base, traces, gear, player, conflict)
    print("TROPHY_VERIFIED", base.name, "conflict=" + str(conflict),
          "starts=3 copies=6 kills=2 gates=2 deaths=1 drops=41 pending_at_portal=2 claims=2 extra=0")


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--jar", type=Path, required=True)
    cli.add_argument("--verify", help="Recheck a closed trophy fixture and its evidence")
    cli.add_argument("--counterexamples", action="store_true", help="Try in-memory negative cases during --verify")
    cli.add_argument("--timeout", type=int, default=320)
    cli.add_argument("--conflict", action="store_true", help="Start with an incompatible queue in a fresh test world")
    args = cli.parse_args()
    check(not args.verify or re.fullmatch(r"\d{13}", args.verify), "Invalid session")
    check(not args.counterexamples or args.verify, "Counterexamples require a closed profile")
    base = BASE / args.verify if args.verify else launch(args.jar, args.timeout, args.conflict)
    verify(base, args.jar, args.conflict, negatives=args.counterexamples)


if __name__ == "__main__":
    main()
