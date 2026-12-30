"""Reconcile observed health, individual projectiles, resource deltas, solo reviews and two persisted players."""
from collections import Counter, defaultdict
import json
from math import isfinite
from statistics import median
import struct
from uuid import UUID

from PIL import Image

from field_nbt import read_player
import run
from verify import check, profile as verify_profile, read_table, records


ROLES = ("BLADE", "BOW", "STAFF", "GUN")
TARGETS = {"spring_fox": (3, 228, "spring_fox_crest"), "moonveil_hart": (4, 320, "moonveil_heart")}
FOX_PLANS = ("empty", "awaken", "awaken", "empty")


def rifle(events, fired, start, phase, end, capacity):
    """Reconcile server reloads with all rounds fired, including shots without a damage event."""
    prep, = events["PREPARE"]
    win, = events["WIN"]
    before, stock = int(prep["stock"]), int(win["stock"])
    magazine = int(win["magazine"])
    check(int(win["wear"]) == 0 and 0 <= magazine <= capacity and capacity + before - magazine - stock == len(fired),
          "Ammo mismatch")
    reloads = events["RELOAD"]
    check(reloads and [r["stage"] for r in reloads] == ["start", "finish"] * (len(reloads) // 2),
          "Incomplete reload")
    plan = prep.get("plan")
    reserve, previous = before, start
    cycles = []
    for begin, finish in zip(reloads[::2], reloads[1::2]):
        opened, filled = int(begin["tick"]), int(finish["tick"])
        loaded = int(begin["magazine"])
        missing = capacity - loaded
        check(0 <= loaded < capacity and int(finish["magazine"]) == capacity
              and int(begin["stock"]) == reserve and int(finish["stock"]) == reserve - missing >= 0
              and previous < opened < filled <= end
              and sum(previous <= tick <= opened for tick in fired.values()) == missing
              and all(not opened < tick < filled for tick in fired.values()), "Invalid reload")
        if loaded:
            check(plan == "awaken" and begin["stance"] == "ASCEND" and phase <= opened < phase + 35,
                  "Unexpected partial reload")
        cycles.append(dict(loaded=loaded, added=missing, start=opened-start, ticks=filled-opened,
                           during_awakening=finish.get("stance") == "ASCEND"))
        reserve -= missing
        previous = filled
    check(stock == reserve, "Reserve changed outside reloads")
    if not plan:
        check(not events["WINDOW"] and not events["REQUEST"], "Unexpected reload trial")
        return {}
    window, = events["WINDOW"]
    when, spent = int(window["tick"]), int(window["shots"])
    remaining = int(window["magazine"])
    check(phase <= when <= phase + 1 and 0 < remaining < capacity
          and sum(t < when for t in fired.values()) <= spent <= sum(t <= when for t in fired.values())
          and int(window["stock"]) + remaining == before + capacity - spent, "Invalid awakening window")
    requests = events["REQUEST"]
    partial = [cycle for cycle in cycles if cycle["loaded"]]
    check(len(requests) == int(plan == "awaken") and len(partial) <= len(requests), "Wrong tactical request count")
    if requests:
        attempt, = requests
        check(attempt["stance"] == "ASCEND" and 0 < int(attempt["magazine"]) < capacity,
              "Wrong tactical request context")
    next_damage = next(int(h["tick"]) for h in events["HIT"] if int(h["tick"]) > phase)
    return dict(plan=plan, half_tick=phase-start, half_shots=spent, half_magazine=remaining, cycles=cycles,
                next_damage_delay=next_damage-phase, tactical_requested=bool(requests), tactical_completed=bool(partial))


def fight(events, owner):
    """One attack is a projectile UUID for ranged fire and a single authorized HP loss otherwise."""
    prep, = events["PREPARE"]
    start, = events["START"]
    kill, = events["KILL"]
    win, = events["WIN"]
    role, kind = prep["role"], prep["kind"]
    tier, full, _ = TARGETS[kind]
    key = ("meow_blade" if role == "BLADE" else "blossom_" + role.lower()) + f"_stage_{tier}"
    check(prep["key"] == key and UUID(start["target"]) == UUID(kill["target"]) and float(start["hp"]) == full,
          "Wrong target, tier or weapon")
    start_tick, end_tick, ticks = int(start["tick"]), int(kill["tick"]), int(win["ticks"])
    seconds = int(kill["nanos"]) / 1e9
    check(abs(end_tick - start_tick - ticks) <= 1 and ticks > 35 and seconds > 0 and 0 < int(win["immune"]) < ticks,
          "Clock or awakening mismatch")
    check(0 < float(win["step"]) < 2.5 and float(win["step"]) <= float(win["walk"]) <= 2.5 * (ticks + 1)
          and 0 <= int(win["reach"]) <= ticks + 1, "Invalid player movement")
    shots = events["SHOT"]
    fired = {UUID(s["direct"]): int(s["tick"]) for s in shots}
    check(len(shots) == len(fired) == int(win["shots"]) and list(fired.values()) == sorted(fired.values())
          and all(start_tick <= tick <= end_tick for tick in fired.values()),
          "Projectile count, order or identity")
    if role in ("BOW", "GUN"):
        shot_type = "Arrow" if role == "BOW" else "EntityKineticBullet"
        check(shots and all(s["type"] == shot_type for s in shots), "Wrong projectile")
    else:
        check(not shots, "Unexpected projectiles")
    remaining, previous, phase = full, start_tick, None
    paired = defaultdict(list)
    for sequence, hit in enumerate(events["HIT"], 1):
        tick, source = int(hit["tick"]), UUID(hit["direct"])
        before, after = float(hit["before"]), float(hit["after"])
        check(sequence == int(hit["n"]) and previous <= tick <= end_tick and remaining == before > after >= 0,
              "Invalid health trajectory")
        if after == full / 2:
            phase = tick
        if after < full / 2:
            check(phase is not None and tick >= phase + 35, "Missing phase or damage during immunity")
        if fired:
            check(source in fired and start_tick <= fired[source] <= tick, "No matching shot")
        else:
            check(source == owner, "Not a direct player attack")
        paired[source if fired else sequence].append((tick, before - after))
        previous, remaining = tick, after
    check(remaining == 0 and previous == end_tick and kill["direct"] == events["HIT"][-1]["direct"]
          and len(events["HIT"]) == int(win["hits"]), "Wrong finisher or incomplete health history")
    check(all(len(parts) <= (2 if role == "GUN" else 1) and parts[0][0] == parts[-1][0]
              for parts in paired.values()), "Unexpected duplicate damage")
    wear = int(win["wear"])
    before, stock = int(prep["stock"]), int(win["stock"])
    magazine = int(win["magazine"])
    reloads = events["RELOAD"]
    details = {}
    if role == "GUN":
        details = rifle(events, fired, start_tick, phase, end_tick, 28 if tier == 3 else 30)
    else:
        check(not reloads and not events["WINDOW"] and not events["REQUEST"] and magazine == -1
              and wear >= len(paired), "Wrong wear or unexpected reload")
        if role == "BOW":
            check(wear == len(shots) and 0 <= before - stock <= wear, "Arrow balance")
        if role == "BLADE":
            check(wear == len(paired), "Blade wear differs from main hits")
    losses = int(win["losses"])
    damage = float(win["received"])
    check(losses >= 0 and isfinite(damage) and damage >= 0 and (damage > 0) == (losses > 0)
          and 0 < float(win["endHp"]) <= 20,
          "Retaliation or survival")
    attack_times = list(fired.values()) if fired else [int(h["tick"]) for h in events["HIT"]]
    differences = [b - a for a, b in zip(attack_times, attack_times[1:])]
    dealt = [sum(loss for _, loss in parts) for parts in paired.values()]
    return dict(role=role, kind=kind, weapon=prep["weapon"], key=key, target=start["target"], ticks=ticks,
                seconds=seconds, losses=losses, received=float(win["received"]), end_hp=float(win["endHp"]),
                hits=len(events["HIT"]), shots=len(shots), connected=len(paired), total=sum(dealt),
                mean_damage=sum(dealt) / len(dealt), median_damage=median(dealt), interval=median(differences),
                wear=wear, stock_before=before, stock=stock, magazine=magazine, reloads=len(reloads) // 2,
                walk=float(win["walk"]), step=float(win["step"]), reach=int(win["reach"]), **details)


def saved(player, owner, results):
    check(player["UUID"] == owner.bytes, "Wrong player")
    persisted = player["NeoForgeData"]["PlayerPersisted"]
    inventory = {piece["Slot"]: piece for piece in player["Inventory"]}
    check(len(inventory) == len(player["Inventory"]), "Duplicate slot")
    totals = Counter()
    for piece in inventory.values():
        totals[piece["id"]] += piece["count"]
    check(totals["absmod:cherry_crystal"] == 9 - len(results), "Ritual cost")
    for slot, trial in enumerate(results, 1):
        stack = inventory[slot]
        data = stack["components"]
        check(stack["count"] == 1 and data["absmod:weapon_mastery"] == dict(
            id=UUID(trial["weapon"]).bytes, kills=1, points=5, rank=0, art=0), "Wrong mastery")
        if trial["role"] == "GUN":
            gun = data["minecraft:custom_data"]
            check(stack["id"] == "tacz:modern_kinetic_gun" and gun["GunId"] == "absmod:" + trial["key"]
                  and gun["GunCurrentAmmoCount"] == trial["magazine"], "Rifle or rounds changed")
        else:
            check(stack["id"] == "absmod:" + trial["key"] and data["minecraft:damage"] == trial["wear"],
                  "Wrong weapon or wear")
    for role, supply, count in (("BOW", "minecraft:arrow", 64), ("GUN", "tacz:ammo", 512)):
        for r in results:
            if r["role"] == role:
                check(r["stock_before"] == count, "Unexplained supply change " + role)
                count = r["stock"]
        check(count == totals[supply], "Unexplained final supply " + role)
    for kind, (_, full, trophy) in TARGETS.items():
        group = [r for r in results if r["kind"] == kind]
        if not group:
            check(totals["absmod:" + trophy] == 0, "Unexpected trophy")
            continue
        last = group[-1]
        expected = dict(wins=4, hits=last["hits"], losses=last["losses"], last=last["ticks"],
                        best=min(r["ticks"] for r in group), clean=sum(r["losses"] == 0 for r in group))
        check(totals["absmod:" + trophy] == 4 and persisted["absmod:guardian_reviews"][kind] == expected,
              "Wrong trophy count or summary " + kind)
        damage = {role.lower(): struct.pack(">d", full if role == last["role"] else 0) for role in (*ROLES, "OTHER")}
        check(persisted["absmod:guardian_roles"][kind] == dict(v=1, **expected, **damage), "Wrong last role " + kind)


def parse(lines, offset, fox_reload=False):
    success, = records(lines, "MID_PASS")
    owner = UUID(success["owner"])
    count = len(FOX_PLANS) if fox_reload else 8
    check(success["rounds"] == str(count) and not records(lines, "MID_FAIL"), "Incomplete run")
    fights = [defaultdict(list) for _ in range(count)]
    for tag in ("PREPARE", "START", "SHOT", "RELOAD", "WINDOW", "REQUEST", "HIT", "KILL", "WIN"):
        for event in records(lines, "MID_" + tag):
            index = int(event["round"]) - 1
            check(0 <= index < len(fights), "Unexpected round")
            fights[index][tag].append(event)
    results = [fight(events, owner) for events in fights]
    check(len({owner, *(UUID(r[k]) for r in results for k in ("weapon", "target"))}) == count * 2 + 1, "Reused identity")
    if fox_reload:
        check(offset == 0 and all(r["kind"] == "spring_fox" and r["role"] == "GUN" and r.get("plan") == plan
                                  for r, plan in zip(results, FOX_PLANS)), "Wrong reload order")
        return owner, results
    check(not any("plan" in r for r in results) and offset in range(len(ROLES)) and [(r["kind"], r["role"]) for r in results] ==
          [(kind, role) for kind in TARGETS for role in ROLES[offset:] + ROLES[:offset]], "Wrong role order")
    for kind in TARGETS:
        group = {r["role"]: r for r in results if r["kind"] == kind}
        check(group["GUN"]["interval"] < group["BOW"]["interval"]
              and group["GUN"]["median_damage"] < group["BOW"]["median_damage"], "Check bow and rifle profiles")
    return owner, results


def verify(base, jar):
    verify_profile(base, None)
    profile = read_table(base / "profile.json")
    check(profile.get(jar.name) == run.digest(jar) and profile == {
        f.name: run.digest(f) for f in (base / "mods").glob("*.jar")}, "Candidate or dependency changed")
    args = run.read(base / "launch.args").splitlines()
    check("-Dabsmod.midranksField=absmod-midranks-" + base.name in args, "Wrong launch directory")
    offset, = (int(arg.split("=")[1]) for arg in args if arg.startswith("-Dabsmod.midranksOffset="))
    fox_reload = "-Dabsmod.midranksFoxReload=true" in args
    owner, results = parse(run.read(base / "qa.log").splitlines(), offset, fox_reload)
    world = base / "saves" / ("absmod-midranks-" + base.name)
    player, level = world / "playerdata" / f"{owner}.dat", world / "level.dat"
    saved(read_player(player), owner, results)
    saved(read_player(level, limit=64 << 20)["Data"]["Player"], owner, results)
    progress, tasks = world / "advancements" / f"{owner}.json", world / "ftbquests" / f"{owner}.snbt"
    personal, team = read_table(progress), read_table(tasks)
    check(UUID(team["uuid"]) == owner, "Wrong FTB team")
    for suffix, goal in (("20", "spring_fox_victory"), ("1A", "moonveil_call"), ("1B", "moonveil_phase"),
                         ("1C", "moonveil_victory")):
        if fox_reload and suffix != "20":
            continue
        task, quest = ("56D0715C" + group + "0000" + suffix for group in ("22", "11"))
        check(personal["absmod:progression/" + goal]["done"] and team["task_progress"][task] == 1
              and team["completed"][task] > 0 and team["completed"][quest] > 0, "Missing advancement " + goal)
    files = [player, level, progress, tasks, base / "profile.json", base / "qa.log", base / "launch.args"]
    for index in range(1, len(results) + 1):
        frame = base / "screenshots" / f"midranks-{index}.png"
        with Image.open(frame) as image:
            check(image.size == (960, 720), "Wrong frame size")
            image.verify()
        files.append(frame)
    report = dict(candidate=profile[jar.name], owner=str(owner), results=results,
                  sha256={p.relative_to(base).as_posix(): run.digest(p) for p in files})
    output = base / "midranks-result.json"
    if output.exists():
        check(json.loads(run.read(output)) == report, "Previous evidence changed")
    else:
        run.write(output, json.dumps(report, indent=2) + "\n")
    print("MIDRANKS_PASS", base.name, report["candidate"], f"rounds={len(results)} snapshots=2")
    return report
