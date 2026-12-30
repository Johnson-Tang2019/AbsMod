"""Read back a closed heavy_input.py session, including both actual player inventories and input logs."""

from collections import defaultdict
import json
import re
from uuid import UUID

from PIL import Image

import run
from field_nbt import read_player
from verify import check, read_table


def events(path):
    rows = defaultdict(lambda: defaultdict(list))
    for line in run.read(path).splitlines():
        if not line.startswith("INPUT_"):
            continue
        tag, name, *pairs = line.split()
        check(tag != "INPUT_FAIL", line)
        values = dict(pair.split("=", 1) for pair in pairs)
        check(len(values) == len(pairs), "Invalid log record " + line)
        rows[name][tag[6:]].append(values)
    return rows


FRESH = ("default-dark default-gun default-normal default-empty normal-hold cancel-swap split-gun split-menu "
         "split-old split-dark cooldown in-menu cancel-inventory mouse-gun mouse-menu mouse-dark cancel-reload "
         "unbound other-conflict shared-gun shared-menu shared-dark").split()
COLD = ["cold-gun", "cold-held-gun", "cold-menu", "cold-dark"]
MODIFIERS = ("default-ctrl-dark held-to-dark-blade block-target stock-ak47 pending-swap pending-inventory "
             "held-to-firearm default-shift-dark shift-lift-dark unbound-fire ctrl-lift-gun ctrl-lift-dark "
             "ctrl-single-menu ctrl-single-dark ctrl-all-wrong ctrl-all-gun ctrl-all-menu ctrl-all-dark").split()
EXTRA_CASES = {"pending-swap", "pending-inventory", "unbound-fire", "ctrl-lift-dark", "ctrl-lift-gun", "shift-lift-dark"}
BINDINGS = {"DEFAULT": ("g", "g", "g"), "SPLIT": ("f13", "f14", "f15"), "SHARED_KEY": ("f16",) * 3,
            "CTRL_GUN": ("g",) * 3,
            "CTRL_HEAVY": ("g",) * 3, "CTRL_ALL": ("g",) * 3, "NO_FIRE": ("g", "g", "unknown"),
            "MOUSE": ("mouse.5",) * 3, "UNBOUND": ("unknown", "f14", "f15"), "CONFLICT": ("e", "f14", "f15")}
REBOUND = {"mouse-dark", "shared-dark", "cold-dark", "ctrl-all-dark"}
LEGACY_MISSED = {"default-ctrl-dark", "default-shift-dark"}
CANCELED = {"cancel-swap", "cancel-inventory", "cancel-reload", "held-to-firearm"}
MENU = {"default-normal", "default-empty", "split-menu", "mouse-menu", "shared-menu", "cold-menu",
        "block-target", "ctrl-single-menu", "ctrl-all-menu", "unbound-fire", "stock-ak47"}
SWAPS = {"cancel-swap": "2", "held-to-firearm": "1", "held-to-dark-blade": "0", "pending-swap": "2",
         "cold-held-gun": "0"}
INVENTORY = {"other-conflict", "in-menu", "cancel-inventory", "pending-inventory"}


def state(row):
    result = {key: row[key] for key in ("health", "dark", "normal", "gun")}
    if "stock" in row:
        result["stock"] = row["stock"]
    return result


def verify_controls(name, trial, guns, baseline):
    case, = trial["CASE"]
    code = case["code"]
    pressed = [row for row in trial["INPUT"] if row["code"] == code and row["frame"] != "-1"]
    lift = case["action"] in ("RELEASE_CTRL", "RELEASE_SHIFT")
    repeats = 36 if name == "default-dark" else 3 if lift or case["action"] in ("CHANGE", "REPEAT") else 0
    check([row["action"] for row in pressed] == ["1"] + ["2"] * repeats + ["0"], "Bad press " + name)
    seen = [(r["frame"], r["code"], r["action"]) for r in trial["EVENT"]]
    # The legacy Curios screen can consume an event before the NeoForge hook runs.
    dispatch = [(r["frame"], r["code"], r["action"]) for r in trial["INPUT"]
                if not (baseline and r["screen"] == "CuriosScreen" and r["action"] == "2")]
    check(seen == dispatch, "Input path missing " + name)
    if name == "default-dark":
        check(pressed[-1]["frame"] == "185", "Short held-key test")
    if name == "in-menu":
        check(pressed[0]["screen"] == "InventoryScreen", "In-menu case ran in gameplay")
    if name == "normal-hold":
        check(pressed[-1]["frame"] == "15", "Changed left-click duration")
    if case["action"] == "TAP":
        check(all(r["frame"] == "0" for r in pressed), "Expected a tap between two tick polls " + name)
    if name.startswith("pending-"):
        extra = "51" if name == "pending-swap" else "69"
        check([(code, action) for frame, code, action in seen if frame == "0"] ==
              [("71", "1"), ("71", "0"), (extra, "1"), (extra, "0")], "Incorrect tap order " + name)
    if name == "cooldown" and not baseline:
        retry, = trial["RETRY"]
        check(0 < int(retry["cooldown"]) < 8, "Cooldown not active")
    mapping, = (row for row in trial["BIND"] if row["frame"] == "0")
    layout = case["layout"]
    if name in MODIFIERS:
        aim, = trial["AIM"]
        check(aim["target"] == ("BLOCK" if name == "block-target" else "ENTITY"), "Bad aim " + name)
        mods = {"CTRL_ALL": "CONTROL,CONTROL,CONTROL", "CTRL_HEAVY": "CONTROL,NONE,NONE", "CTRL_GUN": "NONE,NONE,CONTROL"}
        check(mapping["modifiers"] == mods.get(layout, "NONE,NONE,NONE"), "Bad chord " + name)
        flag = {"SHIFT": "1", "CTRL": "2", "RELEASE_CTRL": "2", "RELEASE_SHIFT": "1"}.get(case["action"], "0")
        check(pressed[0]["mods"] == flag and all(row["mods"] == ("0" if lift else flag) for row in pressed[1:]),
              "Incorrect modifier flags " + name)
        if flag != "0":
            code = "341" if flag == "2" else "340"
            edges = [(code, "1"), ("71", "1")] + ([] if lift else [("71", "0")]) + [(code, "0")]
            check([(r["code"], r["action"]) for r in trial["EVENT"] if r["frame"] == "0"] == edges,
                  "Wrong chord dispatch " + name)
    if case["action"] == "CHANGE":
        check(all(r["slot"] == SWAPS[name] for r in pressed[1:]), "Did not switch while held")
    for key, expected in zip(("heavy", "curio", "fire"), BINDINGS[layout]):
        value = "key." + (expected if expected.startswith("mouse.") else "keyboard." + expected)
        check(mapping[key] == ("absent" if key == "fire" and not guns else value), "Bad binding " + name + " " + key)
    if not baseline:
        if name == "stock-ak47":
            check(not any(tip["slot"] == "4" for tip in trial["TIP"]), "TaCZ gun received an Ab's Mod prompt")
        for slot in ("0", "1") if guns else ("0",):
            expected = {"heavy"} if slot == "0" else {"fire_mode"}
            if layout == "UNBOUND" and slot == "0":
                expected = {"unbound"}
            if layout == "NO_FIRE":
                expected = {"heavy", "shared_curios"} if slot == "0" else {"fire_unbound"}
            if layout == "CTRL_GUN" and slot == "0":
                expected.add("shared_curios")
            if layout in ("DEFAULT", "MOUSE", "SHARED_KEY", "CTRL_ALL") or layout == "CTRL_HEAVY" and slot == "1":
                expected.add("shared_curios")
                if slot == "0" and guns:
                    expected.add("shared_fire")
            tips = [r for r in trial["TIP"] if r["slot"] == slot]
            shown = {row["key"].removeprefix("mastery.absmod.") for row in tips}
            check(shown & {"heavy", "fire_mode", "unbound", "fire_unbound", "shared_curios", "shared_fire"} == expected
                  and all("mastery.absmod." not in row["text"] for row in tips), "Bad tooltip " + name + " " + slot)
            for tip in tips:
                if tip["key"] in {"mastery.absmod.heavy", "mastery.absmod.fire_mode"}:
                    label = mapping["heavyLabel" if slot == "0" else "fireLabel"]
                    check(label and label in tip["text"], "Stale control name " + name + " " + slot)


def verify_trial(name, trial, player, guns, baseline):
    before, = trial["BEFORE"]
    after, = trial["AFTER"]
    case, = trial["CASE"]
    check(before["slot"] == case["slot"] and after["slot"] == SWAPS.get(name, case["slot"])
          and int(after["tick"]) - int(before["tick"]) >= 25 and trial["SHOT"], "Short trial or wrong slot " + name)
    verify_controls(name, trial, guns, baseline)
    stock = name == "stock-ak47"
    mode = name.endswith("-gun") or name == "held-to-dark-blade" or stock
    changes = trial["MODE"]
    key = "stock" if stock else "gun"
    item = "tacz:ak47" if stock else "absmod:blossom_gun"
    check(sorted(row["side"] for row in changes) == (["CLIENT", "SERVER"] if mode else [])
          and all(row["owner"] == player and row["mode"] == before[key] and row["canceled"] == "false"
                  and row.get("id", "absmod:blossom_gun" if baseline else "") == item
                  for row in changes), "Unexpected TaCZ callback " + name)
    for field in ("gun", "stock") if "stock" in before else ("gun",):
        expected_gun = {"SEMI-8": "AUTO-8", "AUTO-8": "SEMI-8"}[before[field]] if mode and field == key else before[field]
        check(after[field] == expected_gun, "Mode or ammo drift " + name)
    missed = baseline and name in LEGACY_MISSED
    accidental_hit = baseline and name == "held-to-dark-blade"
    curio = name in MENU or missed or baseline and (name in REBOUND or mode and name != "split-gun")
    screens = [r["class"] for r in trial["SCREEN"]]
    expected = ["InventoryScreen"] if name in INVENTORY else ["CuriosScreen"] if curio else []
    if baseline and name in ("default-gun", "held-to-firearm"):
        check(screens and set(screens) == {"CuriosScreen"}, "No legacy mode/menu overlap")
    else:
        check(screens == expected, "Unexpected menu " + name + " " + str(screens))
    requests = [r for r in trial["REQUEST"] if r["active"] == "true"]
    releases = [r for r in trial["REQUEST"] if r["active"] == "false"]
    if not baseline and name not in CANCELED | {"in-menu"}:
        check(not releases, "Stale cancellation " + name + " " + repr(releases))
    expected_requests = int(name.endswith("-dark") or name in CANCELED or name == "cooldown")
    if baseline and name == "default-dark":
        expected_requests = 37
    if missed or accidental_hit:
        expected_requests = 3 if accidental_hit else 0
    check((len(requests) == expected_requests or name == "cooldown" and not requests)
          and all(r["slot"] == "0" and int(r["frame"]) >= 0 for r in requests), "Wrong heavy requests " + name)
    canceled = name in CANCELED or baseline and name in REBOUND
    heavy = int(accidental_hit or name.endswith("-dark") and not canceled and not missed)
    if baseline and name == "default-dark":
        heavy = 2
    normal = 4 if name == "normal-hold" else 0
    notices = [r["key"] for r in trial["NOTICE"]]
    check(notices == (["combat.absmod.heavy_cancelled.interrupted"] if canceled else ["combat.absmod.heavy_hit"] * heavy),
          "Wrong heavy result " + name)
    if name in CANCELED:
        interruption, = trial["BREAK"]
        check(0 < int(interruption["remaining"]) < 12 and interruption["cooldown"] == "8", "No live windup " + name)
    if name == "cancel-reload":
        reload, = trial["RELOADED"]
        check(int(reload["new"]) > int(reload["old"]) and int(reload["overlays"]) > 0, "Did not reload")
    windup = [int(r["windup"]) for r in trial["STATUS"] if int(r["windup"]) > 0]
    if heavy:
        check(windup == list(range(11, 0, -1)) * heavy, "Incorrect windup " + name + " " + str(windup))
    if not canceled and not heavy:
        check(not windup, "Unexpected windup " + name)
    damage, acks = trial["DAMAGE"], trial["ACK"]
    check(len(damage) == len(acks) == heavy + normal and int(after["dark"]) - int(before["dark"]) == heavy
          and int(after["normal"]) - int(before["normal"]) == normal, "Extra or missing hit or wear " + name)
    health = float(before["health"])
    for i, (hit, ack) in enumerate(zip(damage, acks)):
        amount = 90 if heavy else 22 * (1 + .03 * i)
        health -= amount
        check(hit["tick"] == ack["tick"] and hit["direct"] == "true" and hit["slot"] == ("0" if heavy else "2")
              and abs(float(hit["amount"]) - amount) < .001 and abs(float(hit["health"]) - health) < .001
              and ack["owner"] == player and ack["style"] == ("HEAVY_IMPACT" if heavy else "NORMAL"),
              "Mismatched confirmation or damage " + name)
    check(abs(float(after["health"]) - health) < .001, "Unexpected target health " + name)
    return {"name": name, "before": state(before), "after": state(after), "requests": len(requests),
            "cancels": len(releases), "mode_changes": int(mode), "screens": screens, "notices": notices, "hits": len(damage),
            "attack_ticks": [int(row["tick"]) for row in damage]}


def verify_save(folder, player, final, guns):
    data = read_player(folder / (player + ".dat"))
    check(data["UUID"] == UUID(player).bytes and data["playerGameType"] == 0 and data["SelectedItemSlot"] == 0
          and data["Dimension"] == "minecraft:overworld" and not data["EnderItems"], "Unexpected saved player")
    bag = {row["Slot"]: row for row in data["Inventory"]}
    expected_slots = {0, 1, 2, -106} if guns else {0, 2, -106}
    if "stock" in final:
        expected_slots.add(4)
        stock = bag[4]["components"]["minecraft:custom_data"]
        check(bag[4]["id"] == "tacz:modern_kinetic_gun" and stock["GunId"] == "tacz:ak47"
              and stock["GunCurrentAmmoCount"] == 8 and not stock["HasBulletInBarrel"]
              and stock["GunFireMode"] + "-8" == final["stock"], "Stock gun changed")
    check(set(bag) == expected_slots
          and len(bag) == len(data["Inventory"]) and all(r["count"] == 1 for r in bag.values()), "Changed inventory")
    for slot, item, wear in [(0, "dark_meow_blade_stage_8", int(final["dark"])), (2, "meow_blade_stage_9", int(final["normal"])),
                             (-106, "dark_meow_blade", 0)]:
        check(bag[slot]["id"] == "absmod:" + item
              and bag[slot].get("components", {}).get("minecraft:damage", 0) == wear, "Incorrect saved blade")
    if guns:
        custom = bag[1]["components"]["minecraft:custom_data"]
        check(bag[1]["id"] == "tacz:modern_kinetic_gun" and custom["GunId"] == "absmod:blossom_gun"
              and custom["GunCurrentAmmoCount"] == 8 and not custom["HasBulletInBarrel"]
              and custom["GunFireMode"] + "-8" == final["gun"], "Gun mode or ammunition changed in save")
        scope = custom["AttachmentSCOPE"]
        check(scope["id"] == "tacz:attachment" and scope["count"] == 1
              and scope["components"]["minecraft:custom_data"]["AttachmentId"] == "absmod:snowfall",
              "Default scope changed")


def analyze(base, records, guns, baseline, modifiers):
    previous = {"health": "1024.0", "dark": "0", "normal": "0", "gun": "SEMI-8" if guns else "absent"}
    include_stock = modifiers and (not baseline or records[0]["startup"]["WINDOW"])
    if include_stock:
        previous["stock"] = "SEMI-8"
    identity = None
    result = []
    attack_ids = set()
    for index, boot in enumerate(records):
        start, = boot["startup"]["START"]
        if modifiers:
            cases = [n for n in MODIFIERS if (not baseline or n not in EXTRA_CASES)
                     and (include_stock or n != "stock-ak47")]
        else:
            cases = [n for n in (COLD if index else FRESH)
                     if (guns or not n.endswith("-gun")) and not (baseline and n == "cold-held-gun")]
        player = start["player"]
        pair = (UUID(player), UUID(start["target"]))
        if identity is None:
            identity = pair
        check(identity == pair and state(start) == previous and list(boot) == ["startup", *cases]
              and start["guns"] == str(guns).lower() and start["reopen"] == str(bool(index)).lower()
              and len(boot[cases[-1]]["COMPLETE"]) == 1, "Incomplete, different or reordered session")
        warnings = [(n, r["key"]) for n, row in boot.items() for r in row["CHAT"]]
        if baseline:
            check(len(warnings) == 1 and warnings[0][1] == "mastery.absmod.conflict", "Missing legacy warning")
        else:
            check(warnings == ([] if index or modifiers else [("unbound", "mastery.absmod.unbound"),
                  ("other-conflict", "mastery.absmod.conflict")]), "Unexpected chat warnings " + repr(warnings))
        for name in cases:
            item = verify_trial(name, boot[name], player, guns, baseline)
            check(item["before"] == previous, "Changes outside the input window " + name)
            result.append(item)
            previous = item["after"]
        final_boot = index or modifiers
        text = run.read(base / ("qa.log" if final_boot else "first.log"))
        acks = [r for trial in boot.values() for r in trial["ACK"]]
        sequence = [int(r["seq"]) for trial in boot.values() for r in trial["REQUEST"]]
        check(sequence == list(range(1, len(sequence) + 1)), "Missing, duplicated or reordered request")
        server = re.findall(r"AbsMod blade attack player=(\S+) tick=\d+ attackId=(\S+) .*?primaryHit=(\w+)", text)
        check([(a["owner"], a["id"], "true") for a in acks] == server
              and [int(a["seq"]) for a in acks] == list(range(1, len(acks) + 1)), "Extra authorization or missing hit")
        for ack in acks:
            uid = UUID(ack["id"])
            check(uid not in attack_ids, "Repeated attack identity")
            attack_ids.add(uid)
        options = run.read(base / ("options.txt" if final_boot else "first-options.txt")).splitlines()
        setting = ":key.keyboard.g:CONTROL" if modifiers else ":key.keyboard.f16"
        for control in ["absmod.heavy", "curios.open.desc"] + (["tacz.fire_select.desc"] if guns else []):
            check(options.count("key_key." + control + setting) == 1, "Saved binding " + control)
        folder = base / ("saves/absmod-heavy-input-" + base.name + "/playerdata" if final_boot else "first-playerdata")
        verify_save(folder, player, previous, guns)
    return result


def verify(base, jar, guns, baseline, prior, modifiers):
    profile = {p.name: run.digest(p) for p in (base / "mods").glob("*.jar")}
    check(profile == read_table(base / "profile.json") and profile[jar.name] == run.digest(jar)
          and any(name.startswith("tacz-") for name in profile) == guns, "Changed test dependencies")
    records = [events(base / filename) for filename in (["qa.log"] if modifiers else ["first.log", "qa.log"])]
    files = ["qa.log", "profile.json", "options.txt"]
    folders = ["saves/absmod-heavy-input-" + base.name + "/playerdata"]
    mixin_config = "resources/absfield.input.json"
    if not baseline or (base / mixin_config).exists():
        files += [mixin_config, "resources/META-INF/neoforge.mods.toml", "config/fml.toml"]
        enabled = ["HiddenWindowMixin", "LocalCursorMixin"] + (["ModifierStateMixin"] if modifiers else [])
        check(read_table(base / mixin_config)["client"] == enabled, "Changed input test modifiers")
        for boot in records:
            window, = boot["startup"]["WINDOW"]
            check(window["visible"] == window["focused"] == "false", "Unexpected active window")
    elif modifiers:
        files += ["resources/absfield.modifiers.json", "resources/META-INF/neoforge.mods.toml"]
    if not modifiers:
        check(not (base / "resources/absfield.modifiers.json").exists(), "Unexpected modifier hook")
        files += ["first.log", "first-options.txt"]
        folders.append("first-playerdata")
    for boot in records:
        for trial in boot.values():
            for shot in trial["SHOT"]:
                name = shot["name"]
                check(re.fullmatch("[a-z0-9-]+", name), "Unexpected frame name")
                path = "screenshots/" + name + ".png"
                files.append(path)
                with Image.open(base / path) as image:
                    check(image.size == (960, 720), "Wrong viewport")
                    image.verify()
    for folder in folders:
        path, = (base / folder).glob("*.dat")
        files.append(path.relative_to(base).as_posix())
    hashes = {f: run.digest(base / f) for f in sorted(set(files))}
    if prior:
        check(read_table(base / "fingerprints.json") == hashes, "Evidence changed")
    else:
        run.write(base / "fingerprints.json", json.dumps(hashes, indent=2) + "\n")
    result = analyze(base, records, guns, baseline, modifiers)
    report = {"jar": profile[jar.name], "guns": guns, "baseline": baseline, "cases": result}
    if not prior:
        run.write(base / "results.json", json.dumps(report, indent=2) + "\n")
    elif not baseline or (base / "results.json").exists():
        check(read_table(base / "results.json") == report, "Altered report")
    print("INPUT_REPRODUCED" if baseline else "INPUT_VERIFIED", base.name, "guns=", guns, "cases=", len(result),
          "files=", len(hashes), "mode_changes=", sum(item["mode_changes"] for item in result),
          "hits=", sum(item["hits"] for item in result))
