"""Verify three original combat trails, six new tasks, untouched exchange supplies and both saved player records."""
from collections import Counter, defaultdict
import json
from math import isfinite
from statistics import median
import struct
from uuid import UUID

from PIL import Image

from field_nbt import read_player
from midranks_check import rifle
import run
from verify import check, profile as verify_profile, read_table, records


NETHER = "minecraft:the_nether"
OVERWORLD = "minecraft:overworld"
ROLES = ("BLADE", "BOW", "STAFF", "GUN")
MIXED = ("BLADE", "STAFF", "BOW")
TARGETS = {"cinder_lion": (5, 420, "cinder_lion_crest"), "magma_scorpion": (6, 560, "magma_scorpion_crest"),
           "ember_phoenix": (7, 720, "ember_phoenix_crest")}
OFFERINGS = (("netherrack", "blaze_powder"), ("basalt", "magma_cream"), ("crying_obsidian", "ghast_tear"))
SUPPLY = {"absmod:field_guide": 1, "absmod:rose_gold_ingot": 2, "minecraft:amethyst_shard": 8}
REPLAY_SUPPLY = {"absmod:field_guide": 1, "absmod:rose_gold_ingot": 1, "minecraft:amethyst_shard": 4,
                 "minecraft:echo_shard": 1}


def fight(events, owner, index, role, replay=False):
    """One attack is a projectile UUID for ranged fire and a single authorized HP loss otherwise."""
    prep, = events["PREPARE"]
    start, = events["START"]
    kill, = events["KILL"]
    win, = events["WIN"]
    ritual, = events["RITUAL"]
    awake, = events["AWAKEN"]
    kind = tuple(TARGETS)[index]
    tier, full, _ = TARGETS[kind]
    altar, offering = OFFERINGS[index]
    check(prep["role"] == role and prep["kind"] == kind and int(prep["tier"]) == tier
          and prep["catalyst"] == "minecraft:" + altar and prep["offering"] == "minecraft:" + offering,
          "Different guardian, role or catalyst")
    check(ritual["dimension"] == start["dimension"] == NETHER and int(ritual["count"]) == index + 1
          and int(ritual["crystals"]) == (6 if replay else 9) - index and ritual["offerings"] == "1"
          and ritual["tick"] == start["tick"], "Unexpected ritual or dimension")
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
    check(phase is not None and phase <= int(awake["tick"]) <= phase + 1
          and int(awake["mask"]) == (1 << index) - 1 and float(awake["hp"]) == full / 2, "Half-health mismatch")
    wear = int(win["wear"])
    before, stock = int(prep["stock"]), int(win["stock"])
    magazine = int(win["magazine"])
    reloads = events["RELOAD"]
    details = {}
    if role == "GUN":
        details = rifle(events, fired, start_tick, phase, end_tick, 22 + 2 * tier)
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
    check(len(events["LOSS"]) == losses
          and all(start_tick <= int(loss["tick"]) <= end_tick and float(loss["hurt"]) > 0
                  and float(loss["hp"]) > 0 for loss in events["LOSS"])
          and abs(damage - sum(float(loss["hurt"]) for loss in events["LOSS"])) < .001, "Wrong loss accounting")
    attack_times = list(fired.values()) if fired else [int(h["tick"]) for h in events["HIT"]]
    differences = [b - a for a, b in zip(attack_times, attack_times[1:])]
    dealt = [sum(loss for _, loss in parts) for parts in paired.values()]
    return dict(role=role, kind=kind, tier=tier, mask=(2 << index) - 1, half=phase-start_tick,
                immune=int(win["immune"]), altar=altar, offering=offering, weapon=prep["weapon"], key=key, target=start["target"], ticks=ticks,
                seconds=seconds, losses=losses, received=float(win["received"]), end_hp=float(win["endHp"]),
                hits=len(events["HIT"]), shots=len(shots), connected=len(paired), total=sum(dealt),
                mean_damage=sum(dealt) / len(dealt), median_damage=median(dealt), interval=median(differences),
                wear=wear, stock_before=before, stock=stock, magazine=magazine, reloads=len(reloads) // 2,
                walk=float(win["walk"]), step=float(win["step"]), reach=int(win["reach"]), **details)


def saved(player, owner, results, prior=None):
    replay = prior is not None
    check(player["UUID"] == owner.bytes and player["playerGameType"] == 0
          and player["Dimension"] == OVERWORLD and player["SelectedItemSlot"] == (5 if replay else 0),
          "Wrong player or world")
    persisted = player["NeoForgeData"]["PlayerPersisted"]
    inventory = {piece["Slot"]: piece for piece in player["Inventory"]}
    check(len(inventory) == len(player["Inventory"]), "Duplicate slot")
    totals = Counter()
    for piece in inventory.values():
        totals[piece["id"]] += piece["count"]
        if piece["id"] == "tacz:ammo":
            check(piece["components"]["minecraft:custom_data"].get("AmmoId") == "absmod:petal_charge",
                  "Unrelated ammunition")
    check(totals["absmod:cherry_crystal"] == (6 if replay else 9) - len(results)
          and not any(totals["minecraft:" + item] for _, item in OFFERINGS), "Ritual cost")
    check(persisted["absmod:nether_echoes"] == dict(schema=1, mask=7, rounds=int(replay)), "Changed seals")
    if replay:
        replay_items(prior, inventory, persisted, player)
    else:
        check(not {4, 8, -106}.intersection(inventory) and totals["minecraft:echo_shard"] == 0, "Unexpected exchange")
    slots = (5, -106, 7, 4) if replay else (5, 6, 7)
    supply = REPLAY_SUPPLY if replay else SUPPLY
    for slot, (item, amount) in zip(slots, supply.items(), strict=True):
        check(inventory[slot]["id"] == item and totals[item] == inventory[slot]["count"] == amount
              and (slot == 5 or not inventory[slot].get("components")), "Supplies moved or consumed")
    for slot, part in enumerate(("boots", "leggings", "chestplate", "helmet"), 100):
        check(inventory[slot]["id"] == "minecraft:netherite_" + part
              and not inventory[slot].get("components", {}).get("minecraft:enchantments"), "Armor changed")
    for slot, trial in enumerate(results, 26 if replay else 1):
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
    for role, supply, count in (("BOW", "minecraft:arrow", 42 if replay else 64), ("GUN", "tacz:ammo", 512)):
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
        expected = dict(wins=1, hits=last["hits"], losses=last["losses"], last=last["ticks"],
                        best=min(r["ticks"] for r in group), clean=sum(r["losses"] == 0 for r in group))
        if replay:
            old = prior["data"]["absmod:guardian_reviews"][kind]
            expected.update(wins=old["wins"] + 1, best=min(expected["best"], old["best"]),
                            clean=old["clean"] + expected["clean"])
        check(totals["absmod:" + trophy] == 1 + replay and persisted["absmod:guardian_reviews"][kind] == expected,
              "Wrong trophy count or summary " + kind)
        damage = {role.lower(): struct.pack(">d", full if role == last["role"] else 0) for role in (*ROLES, "OTHER")}
        check(persisted["absmod:guardian_roles"][kind] == dict(v=1, **expected, **damage), "Wrong last role " + kind)


def replay_items(prior, inventory, persisted, player):
    """Check surviving equipment and trade items against the first transaction, slot for slot."""
    before = prior["inventory"]
    check(player["XpTotal"] >= prior["xp"][2], "Lost player XP")
    for slot in (-106, 1, 2, 3, 4, 5, 7, 9):
        check(inventory.get(slot) == before[slot], "Changed original in slot " + str(slot))
    check(inventory.get(0) == dict(before[0], count=3), "Missing retained crystals")
    for slot in range(100, 104):
        after = inventory.get(slot, {})
        check(after.get("id") == before[slot]["id"] and after.get("count") == 1
              and after.get("components", {}).get("minecraft:damage", 0)
              >= before[slot]["components"]["minecraft:damage"], "Armor replaced")
    for slot, stack in inventory.items():
        if stack["id"] == "tacz:ammo":
            check(10 <= slot < 18 and stack["components"] == before[slot]["components"]
                  and 0 < stack["count"] <= before[slot]["count"], "Changed ammunition")
    for key, record in prior["data"]["absmod:technique_records"].items():
        check(persisted["absmod:technique_records"].get(key) == record, "Altered prior weapon record")


def parse(lines, rifles, replay=False):
    end, = records(lines, "ECHO_PASS")
    owner = UUID(end["owner"])
    check(end["rounds"] == "3" and not records(lines, "ECHO_FAIL"), "Unfinished battle")
    supplies, = records(lines, "ECHO_SUPPLY")
    wanted = (dict(guide="1", ingots="1", amethyst="4", shards="1", selected="5", offhand="gold") if replay
              else dict(guide="1", ingots="2", amethyst="8", shards="0", selected="0", offhand="empty"))
    check(supplies == wanted, "Unusable handoff")
    expected = []
    for label, count in (("before", 0), ("after", 1), ("before", 1), ("after", 2),
                         ("before", 2), ("after", 3), ("home", 3)):
        mask = (1 << count) - 1
        credits = str(31 if replay else 15 if count == 3 else mask)
        expected.append(dict(phase=label, wins=str(count), mask=str(mask), rounds=str(int(replay)), personal=credits,
                             tasks=credits, dimension=OVERWORLD if label == "home" or not count else NETHER,
                             owner=str(owner)))
    check(records(lines, "ECHO_STATE") == expected, "Incorrect progression through the encounters")
    messages = records(lines, "ECHO_CHAT")
    check([(int(m["round"]), m["key"], m["overlay"]) for m in messages] ==
          [(n, "nether_echo.absmod." + label, "false") for n, label in ((1, "seal"), (2, "seal"), (3, "trio"))],
          "Missing or duplicated echo message")
    groups = [defaultdict(list) for _ in range(3)]
    for tag in ("PREPARE", "RITUAL", "START", "SHOT", "RELOAD", "HIT", "LOSS", "AWAKEN", "KILL", "WIN"):
        previous = 0
        for event in records(lines, "ECHO_" + tag):
            index = int(event["round"]) - 1
            check(previous <= index < 3, "Out of order encounter")
            previous = index
            groups[index][tag].append(event)
    results = [fight(group, owner, i, "GUN" if rifles else MIXED[i], replay) for i, group in enumerate(groups)]
    check(len({owner, *(UUID(r[k]) for r in results for k in ("weapon", "target"))}) == 7,
          "Reused target or weapon")
    for a, b in zip(groups, groups[1:]):
        check(int(a["KILL"][0]["tick"]) < int(b["START"][0]["tick"]), "Overlapping battles")
    return owner, results


def quests(advancements, team, owner, replay=False, rifles=False):
    check(UUID(team["uuid"]) == owner, "Other team")
    def credit(key, suffix, expected):
        task, quest = ("56D0715C" + group + "0000" + suffix for group in ("22", "11"))
        check(advancements.get("absmod:progression/" + key, {}).get("done", False) == expected
              and team["task_progress"].get(task, 0) == int(expected)
              and all((team["completed"].get(part, 0) > 0) == expected for part in (task, quest)),
              "Wrong progress " + key)
    for number, kind in enumerate(TARGETS):
        credit(kind + "_victory", f"{0x21 + number:02X}", True)
    credit("review/clear", "7B", True)
    credit("review/again", "7C", replay)
    credit("review/nether", "7F", True)
    for number, key in enumerate(("lion", "scorpion", "phoenix", "trio", "exchange", "repeat")):
        credit("nether_echoes/" + key, f"{0xD9 + number:02X}", number < (5 if replay else 4))
    if rifles:
        credit("technique/gun", "67", True)
        for key in ("petal_reload", "petal_hit", "blossom_gun_stage_5", "blossom_gun_stage_6", "blossom_gun_stage_7"):
            check(advancements.get("absmod:progression/" + key, {}).get("done"), "Missing gun credit " + key)


def verify(base):
    verify_profile(base, None)
    manifest = read_table(base / "profile.json")
    jar, = [f for f in manifest if f.startswith("absmod-neoforge-")]
    check(manifest == {f.name: run.digest(f) for f in (base / "mods").glob("*.jar")}, "Modified test profile")
    args = run.read(base / "launch.args").splitlines()
    name = "absmod-nether-echo-" + base.name
    check("-Dabsmod.netherEchoField=" + name in args, "Wrong session")
    param, = [arg for arg in args if arg.startswith("-Dabsmod.echoRifles=")]
    check(param in ("-Dabsmod.echoRifles=true", "-Dabsmod.echoRifles=false"), "Unexpected scenario")
    rifles = param.endswith("true")
    source = base / "source.json"
    replay = source.exists()
    prior = None
    saved_args = [arg for arg in args if arg.startswith("-Dabsmod.echoReplay=")]
    if replay:
        from echo_journal_save import origin, state
        parent = read_table(source)["session"]
        original, prior, witness = origin("REOPEN", parent)
        campaign = read_table(original.parents[1] / "echo-journal-result.json")["source"]
        check(rifles and witness == read_table(source) and witness["candidate"] == manifest[jar]
              and saved_args == ["-Dabsmod.echoReplay=absmod-nether-echo-" + campaign], "Different replay source")
    else:
        check(not saved_args, "Missing replay evidence")
    log = run.read(base / "qa.log")
    check("All dimensions are saved" in log, "World did not stop")
    owner, results = parse(log.splitlines(), rifles, replay)
    world = base / "saves" / name
    player, level = world / "playerdata" / f"{owner}.dat", world / "level.dat"
    saved(read_player(player), owner, results, prior)
    saved(read_player(level, limit=64 << 20)["Data"]["Player"], owner, results, prior)
    progress = world / "advancements" / f"{owner}.json"
    team = world / "ftbquests" / f"{owner}.snbt"
    quests(read_table(progress), read_table(team), owner, replay, rifles)
    files = [player, level, progress, team, base / "profile.json", base / "qa.log", base / "launch.args"]
    if replay:
        check(witness["owner"] == str(owner), "Different replay player")
        after = state(world, str(owner), 31)
        check(all(after["personal"].get(k) == v for k, v in prior["personal"].items()), "Personal credit changed")
        for group, previous in prior["team"].items():
            check(all(after["team"][group].get(k) == v for k, v in previous.items()), "Changed team " + group)
        files.append(source)
    expected = {f"echo-{i}-{phase}.png" for i in range(1,4) for phase in ("spawn", "awaken", "win")}
    expected.add("echo-3-home.png")
    check({file.name for file in (base / "screenshots").glob("echo-*.png")} == expected, "Unexpected screenshots")
    for picture in sorted(expected):
        frame = base / "screenshots" / picture
        with Image.open(frame) as image:
            check(image.size == (960, 720), "Display mode changed")
            image.verify()
        files.append(frame)
    report = dict(world=name, owner=str(owner), sha256=manifest[jar], mask=7, rounds=int(replay), rifles=rifles,
                  fights=results, supply=REPLAY_SUPPLY if replay else SUPPLY,
                  files={p.relative_to(base).as_posix(): run.digest(p) for p in files})
    if replay:
        report["parent"] = parent
    output = base / "echo-result.json"
    if output.exists():
        check(json.loads(run.read(output)) == report, "Previous evidence changed")
    else:
        run.write(output, json.dumps(report, indent=2) + "\n")
    print("ECHO_VERIFIED", base.name, manifest[jar], f"fights=3 mask=7 rounds={int(replay)} snapshots=2")
    return report
