"""Two boots of a disposable solo workshop. Use real menus, combat, owner cues and saved inventory."""
import argparse
import gzip
import io
import json
from pathlib import Path
import re
import shutil
import time
from uuid import UUID

from PIL import Image

import run
from ore_mining import java_tools
from verify import check, read_table


BASE = run.ROOT / "build/season40/reserve"
KEYS = ("fit", "trigger", "refill", "dawn", "ember", "tide")
GRANTS = ["fit", "refill", "trigger", "tide", "dawn", "ember"]
FRAMES = ("01-named", "02-fit-offer", "02-fit-paid", "03-refill-offer", "03-refill-paid", "04-full",
          "05-tide-offer", "05-tide-paid", "06-dawn-offer", "06-dawn-paid", "07-primary", "08-tide",
          "09-dormant", "10-dawn", "11-ember", "12-reloaded", "13-preserved")
REJECT = ("named slot=1 state=MATERIAL", "same slot=1 state=PRIMARY", "delayed slot=2 state=READY",
          "rank slot=4 state=RANK", "duplicate slot=1 state=OWNER", "replaced slot=1 state=CHANGED",
          "02-fit-replay slot=1 state=FINISHED", "03-refill-replay slot=1 state=FINISHED",
          "full slot=1 state=FULL", "occupied slot=1 state=OCCUPIED", "05-tide-replay slot=2 state=FINISHED",
          "06-dawn-replay slot=3 state=FINISHED")
# Equipped primary, actually triggered art, HP before, HP after.
KILLS = {"cancel-primary": (1, 0, 18, 18), "primary": (1, 1, 18, 20), "cooldown": (1, 0, 20, 20),
         "tide": (1, 2, 20, 20), "dormant": (2, 0, 20, 20), "cancel-dawn": (2, 0, 18, 18),
         "dawn": (2, 1, 18, 20), "ember": (1, 3, 20, 20)}
AURAS = ("NONE", "RISE", "TRAIL", "HALO")
STATES = {"empty": 0, "denied": 0, "fit": 1, "transfer": 1, "refilled": 5, "ready": 5, "cancel-primary": 5,
          "primary": 5, "cooldown": 5, "tide": 39, "changed": 39, "dormant": 39, "cancel-dawn": 39, "dawn": 47, "ember": 63}


def read_player(path):
    """Bounded NBT reader for the four test slots, retaining the original 16-byte UUID fields."""
    with gzip.open(path, "rb") as f:
        raw = f.read(2**22)
    check(len(raw) < 2**22, "Unexpected player size")
    source = io.BytesIO(raw)

    def take(count):
        check(0 <= count <= len(raw), "Bad data length")
        data = source.read(count)
        check(len(data) == count, "Truncated player data")
        return data

    def number(size):
        return int.from_bytes(take(size), "big", signed=True)

    def text():
        return take(int.from_bytes(take(2), "big")).decode("utf8", "replace")

    def tag(kind, depth):
        check(depth < 64, "Unexpected player nesting")
        if 1 <= kind <= 4:
            return number(1 << (kind-1))
        if kind in (5, 6):
            return take(4 << (kind-5))
        if kind in (7, 11, 12):
            return take(number(4) * {7: 1, 11: 4, 12: 8}[kind])
        if kind == 8:
            return text()
        if kind == 9:
            subtype, size = number(1), number(4)
            check(0 <= size <= len(raw), "Bad list length")
            return [tag(subtype, depth+1) for _ in range(size)]
        check(kind == 10, "Unknown NBT kind")
        value = {}
        while subtype := number(1):
            name = text()
            check(name not in value, "Duplicate NBT key")
            value[name] = tag(subtype, depth+1)
        return value

    check(number(1) == 10 and text() == "", "Bad NBT header")
    result = tag(10, 0)
    check(source.tell() == len(raw), "Trailing player data")
    return result


def persisted(world, player, team, ids, deadline):
    data = read_player(world / "playerdata" / f"{player}.dat")
    bag = {row["Slot"]: row for row in data["Inventory"]}
    check(len(bag) == len(data["Inventory"]), "Duplicate slot")
    check(data["NeoForgeData"]["PlayerPersisted"]["absmod:mastery_ready"] == deadline, "Lost cooldown deadline")
    expected = [("meow_blade", 1, 1, 3, 11), ("blossom_staff", 2, 5, 2, 5), ("blossom_staff", 2, 2, 1, 5),
                ("blossom_bow", 1, 0, 0, 0)]
    for slot, (name, main, kills, backup, uses) in enumerate(expected, 1):
        stack = bag[slot]
        parts = stack["components"]
        mastery = parts["absmod:weapon_mastery"]
        reserve = parts.get("minecraft:custom_data", {}).get("absmod:reserve_art")
        check(stack["id"] == "absmod:" + name and stack["count"] == 1 and mastery == {
              "id": ids[slot-1].bytes, "rank": 1 if slot == 4 else 2, "art": main, "kills": kills, "points": kills},
              f"Incorrect saved weapon {slot}")
        check(reserve == ({"v": 1, "id": ids[slot-1].bytes, "art": backup, "uses": uses} if backup else None),
              f"Incorrect reserve on {slot}")
        wear = parts.get("minecraft:damage", 0)
        check(wear > 0 if slot == 1 else wear == kills, f"Incorrect wear on {slot}")
    check(bag[5]["id"] == "minecraft:glass_bottle" and bag[6]["id"] == "absmod:ember_silver_ingot"
          and bag[6]["count"] == 1 and "minecraft:custom_name" in bag[6]["components"],
          "Lost potion bottle or spent the renamed ingot")
    check(sum("absmod:weapon_mastery" in row.get("components", {}) for row in bag.values()) == 4,
          "A transfer copy escaped")
    marks = read_table(world / "advancements" / f"{player}.json")
    ftb = read_table(world / "ftbquests" / f"{team}.snbt")
    check(UUID(ftb["uuid"]) == team, "Different team")
    for suffix, goal in enumerate(KEYS, 0xBD):
        key = "absmod:progression/reserve/" + goal
        task, quest = f"56D0715C220000{suffix:02X}", f"56D0715C110000{suffix:02X}"
        check(marks[key]["done"] and "complete" in marks[key]["criteria"]
              and ftb["task_progress"].get(task) == 1 and all(ftb["completed"].get(k, 0) > 0 for k in (task, quest)),
              "Incomplete reserve mark " + goal)
    return [(marks["absmod:progression/reserve/" + name], ftb["completed"][f"56D0715C110000{i:02X}"])
            for i, name in enumerate(KEYS, 0xBD)]

def combat(events):
    uuids, clocks, previous = set(), {}, 0
    for label, kill, feedback in zip(KILLS, events("KILL"), events("CUE"), strict=True):
        primary, active, start, end = KILLS[label]
        role = "BLADE" if label == "ember" else "STAFF"
        paid = int(bool(active and active != primary))
        m = re.fullmatch(fr"{label} uuid=(\S+) hits=(\d+) health={start}->{end} main={primary} actual={active} "
                         fr"paid={paid} canceled={int(label.startswith('cancel'))} cooldown=(\d+) tick=(\d+)", kill)
        cue = re.fullmatch(fr"{label} role={role} art={active or primary} aura={AURAS[active]} tick=(\d+) cooldown=(\d+)", feedback)
        check(m and cue and UUID(m[1]) not in uuids and (int(m[2]) >= 2 if role == "BLADE" else int(m[2]) == 1),
              "Unexpected battle or packet " + kill + " / " + feedback)
        uuids.add(UUID(m[1]))
        tick, cd, later, left = int(cue[1]), int(cue[2]), int(m[4]), int(m[3])
        check(previous < tick <= later <= tick+30 and max(0, tick+cd-later) == left, "Cooldown drift " + kill)
        if label == "cooldown":
            check(clocks["primary"] == tick+cd and 0 < cd < 200, "Early cooldown reset")
        elif active:
            check(cd == 200 and tick >= max(clocks.values(), default=0), "Double spend")
            clocks[label] = tick+cd
        else:
            check(cd == 0, "Suppressed art charged cooldown")
        previous = later
    return clocks["ember"]


def verify_states(events, reopened, deadline):
    phases = {"cold": 63, "readOnly": 63} if reopened else STATES
    uses = [11, 5, 5] if reopened else [0, 0, 0]
    kills = [1, 5, 2] if reopened else [0, 0, 0]
    left = [0, 0, 0, 0] if reopened else [1, 1, 0, 1]
    staff = 2 if reopened else 1
    latest = 0
    for (label, mask), row in zip(phases.items(), events("STATE"), strict=True):
        if label == "denied":
            left[2] = 2
        if label in ("fit", "refilled"):
            uses[0] += 6
            left[2] -= 1
        if label == "ready":
            uses[1:] = [6, 6]
            left[:2] = [0, 0]
        if label == "changed":
            staff = 2
            left[3] = 0
        if label in KILLS:
            slot = 0 if label == "ember" else 2 if label.endswith("dawn") else 1
            kills[slot] += 1
            uses[slot] -= int(label in ("ember", "dawn", "tide"))
        records = [f"{a}:{b if n else 0}:{n}:{k}" for a, b, n, k in zip([1, staff, 2], [3, 2, 1], uses, kills)]
        record = ",".join(records + ["1:0:0:0"])
        items = ",".join(map(str, left))
        m = re.fullmatch(fr"{label} personal={mask} ftb={mask} record={record} left={items} cooldown=(\d+) tick=(\d+)", row)
        check(m and int(m[2]) > latest, "Incorrect accounting " + row)
        latest = int(m[2])
        if reopened or label == "ember":
            check(int(m[1]) == max(0, deadline-latest), "Restart timer " + row)
    return latest


def verify_log(base, jar, reopened, prior, initial):
    profile = read_table(base / "profile.json")
    check(profile == {p.name: run.digest(p) for p in (base / "mods").glob("*.jar")}
          and profile.get(jar.name) == run.digest(jar), "Changed test dependencies")
    log = run.read(base / ("qa.log" if reopened else "first.log"))

    def events(label):
        key = "RESERVE_" + label + " "
        return [line[len(key):] for line in log.splitlines() if line.startswith(key)]

    check("RESERVE_FAIL" not in log and events("PASS") == ["reopen=" + str(reopened).lower()], "Missing save")
    owner, = events("OWNER")
    identity = re.fullmatch(r"(\S+) team=(\S+) ids=(\S+)", owner)
    check(identity, "Missing identity")
    player, team = UUID(identity[1]), UUID(identity[2])
    ids = list(map(UUID, identity[3].split(",")))
    check(len(set(ids)) == len(ids) == 4, "Duplicate weapon")
    check(events("GRANT") == ([] if reopened else GRANTS), "Missing or repeated personal awards")
    if reopened:
        check(not any(events(k) for k in ("KILL", "CUE", "REJECT", "TRANSFER")), "Unexpected action on restart")
        login, = events("LOGIN")
        deadline = initial[1]
        m = re.fullmatch(fr"ready={deadline} now=(\d+) left=(\d+)", login)
        check(m and int(m[1]) >= initial[2] and max(0, deadline-int(m[1])) == int(m[2]), "Login timer " + login)
    else:
        check(events("REJECT") == list(REJECT), "Missing rejected button")
        check(events("TRANSFER") == ["ranged=32 blade=15"], "Missing transfer evidence")
        deadline = combat(events)
    last = verify_states(events, reopened, deadline)
    world = (base / "saves" / ("absmod-reserve-" + base.name)) if reopened else (base / "initial")
    settled = persisted(world, player, team, ids, deadline)
    if reopened:
        check(owner == initial[0] and settled == initial[3], "Changed prior progress or weapon IDs")
    frames = FRAMES[-2:] if reopened else FRAMES[:-2]
    check(events("FRAME") == list(frames), "Missing reserve screenshots")
    hashes = {}
    for frame in frames:
        path = base / "screenshots" / (frame + ".png")
        with Image.open(path) as image:
            check(image.size == (960, 720), "Unexpected screenshot size")
            image.verify()
        hashes[frame] = run.digest(path)
    evidence = base / ("reopen-frames.json" if reopened else "frames.json")
    if prior:
        check(read_table(evidence) == hashes, "Changed reserve screenshots")
    else:
        run.write(evidence, json.dumps(hashes, indent=2) + "\n")
    print("RESERVE_PASS", base.name, f"reopen={reopened} grants=6 kills=8 uses=11,5,5 deadline={deadline} frames={len(frames)}")
    return owner, deadline, last, settled


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path, required=True)
    parser.add_argument("--lang", choices=("zh_cn", "en_us"), default="zh_cn")
    parser.add_argument("--timeout", type=int, default=360)
    actions = parser.add_mutually_exclusive_group()
    actions.add_argument("--compile-only", action="store_true")
    actions.add_argument("--verify")
    args = parser.parse_args()
    if args.verify:
        check(re.fullmatch(r"\d{13}", args.verify), "Bad reserve run ID")
        base = BASE / args.verify
        check(base.resolve() == base and read_table(base / "reserve-test.json") == {"lang": args.lang}, "Different test options")
    else:
        java_tools()
        run.TESTS = BASE
        base = BASE / str(time.time_ns() // 1_000_000)
        check(base.resolve() == base, "Linked test profile")
        libs, classes, cfg = run.prepare("reserve", base, args.jar)
        if args.compile_only:
            return
        run.write(base / "options.txt", run.read(base / "options.txt").replace("lang:zh_cn", "lang:" + args.lang) + "guiScale:3\n")
        run.write(base / "reserve-test.json", json.dumps({"lang": args.lang}, indent=2) + "\n")
    initial = None
    for reopened in (False, True):
        if not args.verify:
            name = "absmod-reserve-" + base.name
            props = ["-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8", "-Dabsmod.reserveField=" + name,
                     "-Dabsmod.reserveLanguage=" + args.lang, "-Dabsmod.reserveReopen=" + str(reopened).lower()]
            code, log = run.launch_client(base, libs, classes, cfg, props, args.timeout)
            for line in log.splitlines():
                if line.startswith("RESERVE_"):
                    print(line, flush=True)
            check(code == 0 and "RESERVE_FAIL" not in log and "RESERVE_PASS" in log, f"See {base / 'qa.log'}")
            if not reopened:
                shutil.copy2(base / "qa.log", base / "first.log")
                for folder in ("playerdata", "advancements", "ftbquests"):
                    shutil.copytree(base / "saves" / name / folder, base / "initial" / folder)
        initial = verify_log(base, args.jar, reopened, bool(args.verify), initial)


if __name__ == "__main__":
    main()
