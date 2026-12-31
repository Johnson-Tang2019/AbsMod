"""Check the shipped 1.21.1 journal, optional encounters and FTB links against an actual release JAR."""

from argparse import ArgumentParser
from graphlib import TopologicalSorter
from hashlib import sha256
from itertools import combinations
import json
from pathlib import Path
import re
from zipfile import ZipFile

if __package__:
    from .prepare_update import ALIASES, comparable, read_table, remap, retire_alloy_gate
else:
    from prepare_update import ALIASES, comparable, read_table, remap, retire_alloy_gate


ROOT = Path(__file__).resolve().parents[2]
QUESTS = ROOT / "quest-packs/ftb-1.21.1/config/ftbquests/quests"
PORT = ROOT / "1.21.1NeoForge"
LOCALES = ("zh_cn", "en_us")


def check(ok, context):
    if not ok:
        raise ValueError(context)


def read(path):
    return json.loads(path.read_bytes())


def verify_release_classes(files):
    classes = {name[:-6] for name in files if name.endswith(".class")}
    prefix = "com/abyssredemption/absmod/"
    for part in ("spirit/TeaKeepsakes", "cat/CatOutings", "combat/TechniqueTrials",
                 "growth/UpgradePlan", "commission/CommissionLedger", "commission/CommissionMenu",
                 "commission/JourneyLog", "client/JourneyPages",
                 "client/CommissionScreen", "client/GuideIndexScreen", "client/RelayFeedback",
                 "client/GuideControlsScreen", "client/WeaponKeyPress",
                 "boss/DuelChallenge", "boss/DuelWindow", "boss/DuelRanged", "boss/DuelRecords",
                 "block/CherryPollination", "block/PollinationRules", "block/HangingCherriesBlock",
                 "cat/OrchardJournal", "garden/OrchardSeason", "garden/OrchardServing", "neoforge/orchard/OrchardPollinationEvents",
                 "boss/NetherEchoes", "boss/NetherEchoRoute", "cat/NetherEchoJournal",
                 "boss/DuelJournal", "network/DuelHintPayload", "client/DuelHintHud", "neoforge/combat/DuelHintBridge",
                 "landmark/LandmarkEchoes", "neoforge/client/GuideIndexEvents", "growth/WeaponMastery", "growth/MasteryCombat", "growth/TemperingMenu", "client/TemperingScreen",
                 "client/animation/BladeMotionPlayer", "client/MasteryVisuals", "network/BladeWindupPayload",
                 "growth/MineralSteps", "growth/MineralStepMenu", "growth/StepPursuit",
                 "client/MineralStepHud", "client/MineralStepInput", "client/MineralStepScreen",
                 "neoforge/growth/MineralStepBridge", "neoforge/client/MineralStepEvents",
                 "network/MineralStepIntent", "network/MineralStepPayload",
                 "growth/ListeningGuard", "client/ListeningGuardView", "client/GuideJournalScreen",
                 "neoforge/growth/ListeningGuardBridge", "neoforge/client/ListeningGuardClient",
                 "network/GuardIntent", "network/GuardPayload", "mixin/GuardDamageAccessor",
                 "spirit/Picnic", "spirit/PicnicLedger", "neoforge/spirit/PicnicEvents",
                 "cat/PicnicJournal", "commission/PicnicHints",
                 "landmark/TreasureHunt", "landmark/TreasureRules", "landmark/TreasureLedger",
                 "landmark/TreasureLeaf", "cat/TreasureJournal", "commission/TreasureHints",
                 "client/TreasureJournalPanel", "client/PicnicJournalPanel", "client/BladeCalibration",
                 "combat/RangedPractice", "combat/RangedRules", "commission/RangedHints", "client/RangedPracticeHud",
                 "network/RangedPracticePayload", "mixin/RangedTeleportAccessor",
                 "combat/GunPractice", "combat/GunRules", "commission/GunPracticeHints",
                 "survey/Geology", "survey/GeologyLedger", "survey/GeologyNotes", "cat/GeologyJournal", "client/GeologyJournalPanel",
                 "growth/ReserveArts", "client/ReservePage", "commission/ReserveHints",
                 "enchantment/OreCharms", "enchantment/OreEcho", "commission/OreCharmHints",
                 "mixin/client/BladeWristMixin", "neoforge/growth/TemperingEvents"):
        check(prefix + part in classes, f"Missing player-facing class {part}")
    # Gradle can add a verification source set directly to main. Catch its inner classes as well.
    fixtures = set()
    for source in (PORT / "src").glob("*/java/**/*.java"):
        relative = source.relative_to(PORT / "src")
        if relative.parts[0] != "main":
            fixtures.add(Path(*relative.parts[2:]).with_suffix("").as_posix())
    extra = sorted(name for name in classes if name.startswith("test/") or name.split("$", 1)[0] in fixtures)
    check(not extra, f"Development tests packaged in release {extra[:4]}")


def image_map(archive):
    return {name: sha256(archive.read(name)).hexdigest()
            for name in archive.namelist() if name.lower().endswith((".png", ".jpg", ".jpeg", ".webp", ".tga"))}


def verify_locales(chapter, translations):
    # FTB 2101.1.37 migrates inline text into en_us, replacing explicit translations on first load.
    check("title" not in chapter, "Use a language key for the chapter title")
    check(translations["zh_cn"].keys() == translations["en_us"].keys(), "Unpaired FTB language keys")
    required = {"chapter." + chapter["id"] + ".title"}
    for quest in chapter["quests"]:
        check(not {"title", "subtitle", "description"}.intersection(quest), "Inline FTB text: " + quest["id"])
        prefix = "quest." + quest["id"]
        required.update((prefix + ".title", prefix + ".quest_desc"))
    for locale, table in translations.items():
        check(required <= table.keys(), (locale, "Missing FTB text", sorted(required - table.keys())))
        # FTB treats an ampersand followed by whitespace as a broken formatting code.
        for key, value in table.items():
            check(not re.search(r"(?<!\\)&\s", str(value)), (locale, key, "Unescaped FTB formatting"))
        for key, value in table.items():
            if key.endswith(".quest_desc"):
                check(isinstance(value, list) and all(isinstance(line, str) for line in value)
                      and any(line.strip() for line in value), (locale, key))
            else:
                check(isinstance(value, str) and value.strip(), (locale, key))
            if locale == "en_us":
                check(not re.search(r"[\u4e00-\u9fff]", str(value)), "Chinese text in en_us: " + key)


def verify(jar, baseline=None, previous=None):
    check(len(ALIASES) == 29 and all(int(old, 16) - int(new, 16) == 1 << 63
                                     for old, new in ALIASES.items()), "Unexpected legacy ID mapping")
    chapter = read(QUESTS / "chapters/absmod_progression.snbt")
    entries = chapter["quests"]
    check(len(entries) == 365, "Unexpected chapter size")
    if previous:
        old = retire_alloy_gate(remap(read_table(previous), ALIASES))
        check(old["id"] == chapter["id"], "Unexpected chapter ID")
        if len(old["quests"]) == len(entries):
            check(comparable(old) == comparable(chapter), "Existing quest structure changed")
        else:
            check(len(old["quests"]) in (175, 191, 199, 223, 235, 241, 247, 253, 259, 265, 271, 277, 283, 289, 295, 301, 307, 313, 319, 325, 329, 335, 341, 347, 353, 359), "Unknown previous chapter size")
            # FTB omits empty rewards, dependencies and count=1 when serializing an existing world.
            if len(old["quests"]) >= 191:
                prefix = {**chapter, "quests": entries[:len(old["quests"])]}
                check(comparable(old) == comparable(prefix), "Existing quest structure changed")
            else:
                for old_row, row in zip(comparable(old)["quests"], comparable(entries)):
                    for field in ("id", "tasks", "rewards", "dependencies", "x", "y"):
                        check(row.get(field) == old_row.get(field), (field, row["id"]))
    translations = {lang: read(QUESTS / "lang" / (lang + ".snbt")) for lang in LOCALES}
    verify_locales(chapter, translations)
    check(len(translations["zh_cn"]) == 831, "Unexpected FTB language size")
    overlay = {lang: read(PORT / "src/main/language" / (lang + ".json")) for lang in LOCALES}
    check(overlay["zh_cn"].keys() == overlay["en_us"].keys(), "Unpaired language keys")
    all_ids, positions = set(), set()
    graph = {}
    item_limits = []
    group = set()
    for path in (QUESTS / "chapters").glob("*.snbt"):
        data = read_table(path)
        ids = [data["id"]]
        for quest in data["quests"]:
            ids.append(quest["id"])
            graph[quest["id"]] = quest.get("dependencies", [])
            prefix = "quest." + quest["id"]
            check(prefix + ".title" in translations["zh_cn"] and prefix + ".quest_desc" in translations["zh_cn"],
                  "Missing translation: " + prefix)
            for obj in quest.get("rewards", []) + quest["tasks"]:
                ids.append(obj["id"])
            for task in quest["tasks"]:
                if task["type"] == "item":
                    check(task["item"].get("count", 1) == 1, "Set the target on the task, not its icon")
                    if task.get("count", 1) > 1:
                        item_limits.append(task["count"])
        for key in ids:
            check(re.fullmatch("[0-7][0-9A-F]{15}", key) and int(key, 16) > 1, "Invalid FTB ID: " + key)
            check(key not in all_ids, "Colliding quest object " + key)
            all_ids.add(key)
    check(len(graph) == 396 and len(list(TopologicalSorter(graph).static_order())) == len(graph),
          "Missing FTB prerequisite or unexpected quest count")
    check(sum(len(row.get("dependencies", [])) for row in entries) == 180, "Changed main quest links")
    check(sum(map(len, graph.values())) == 218, "Changed combined quest links")
    check(set(ALIASES.values()) <= all_ids, "Missing stable replacement ID")
    check(sorted(item_limits) == [3] * 9 + [4, 8, 8, 8, 16, 64], "Unexpected collection targets")
    with ZipFile(jar) as archive:
        files = set(archive.namelist())
        alloy = json.loads(archive.read("data/absmod/advancement/progression/rose_alloy.json"))
        check(graph["79667ABB4706871A"] == [] and alloy["parent"] == "absmod:progression/root",
              "Rose gold smelting must remain independent of the blade route")
        acquire = alloy["criteria"]["acquire"]
        check(acquire["trigger"] == "minecraft:inventory_changed" and
              acquire["conditions"]["items"] == [{"items": "absmod:rose_gold_ingot"}],
              "Both smelting and crafting must award the same rose gold advancement")
        if baseline:
            with ZipFile(baseline) as before:
                baseline_images, packaged = image_map(before), image_map(archive)
                faces = {"dawn_opal_ore", "deepslate_dawn_opal_ore", "ember_silver_ore", "star_tide_ore"}
                kit = {"dawn_opal", "raw_ember_silver", "ember_silver_ingot", "star_tide_crystal",
                       "vein_lens", "rose_wayfinder", "ember_honing_file", "star_tide_shuttle", "aurora_geode"}
                intended = {f"assets/absmod/textures/{kind}/{name}.png"
                            for kind, names in (("item", kit), ("block", faces)) for name in names}
                check(packaged.keys() == baseline_images.keys() | intended, "Unexpected image addition or removal")
                check(all(packaged.get(key) == value for key, value in baseline_images.items()),
                      "Changed a pre-existing image")
                check(not {p for p in before.namelist() if p.startswith(("assets/absmod/", "data/absmod/"))
                           and not p.endswith("/") and p not in files}, "Removed a legacy resource")
        for lang in LOCALES:
            table = json.loads(archive.read("assets/absmod/lang/" + lang + ".json"))
            for key, value in overlay[lang].items():
                check(table.get(key) == value and value.strip(), (lang, key))
            for i in range(1, 257):
                check(table.get(f"guide.absmod.page.{i}"), (lang, i))
                # The journal prints each forced break even in its wider nine-line excerpt.
                if 167 <= i <= 256:
                    check(table[f"guide.absmod.page.{i}"].count("\n") < 9,
                          f"{lang} field trial page {i} exceeds the journal before wrapping")
        for key in overlay["zh_cn"]:
            def parameters(lang):
                return sorted(re.findall(r"%(?:\d+\$)?[sd]", overlay[lang][key]))
            check(parameters("zh_cn") == parameters("en_us"), "Translation argument mismatch " + key)

        required = set()
        for entry in entries:
            uid = entry["id"]
            check(uid not in entry.get("dependencies", []), uid)
            check(set(entry.get("dependencies", [])) <= {q["id"] for q in entries}, "Missing prerequisite " + uid)
            point = (entry["x"], entry["y"])
            if entry in entries[175:]:
                check(point not in positions, "Overlapping quest " + str(point))
                for locale, text in translations.items():
                    key = "quest." + uid
                    rows = text[key + ".quest_desc"]
                    check(text[key + ".title"].strip() and len(rows) >= 2, (locale, key))
                icon = entry["icon"]["id"]
                if icon.startswith("absmod:"):
                    check("assets/absmod/models/item/" + icon[7:] + ".json" in files, icon)
                check(entry["tasks"][0]["icon"] == entry["icon"], "Missing task icon " + uid)
            positions.add(point)
            for task in entry["tasks"]:
                if task["type"] != "advancement":
                    continue
                key = task["advancement"]
                namespace, path = key.split(":")
                filename = f"data/{namespace}/advancement/{path}.json"
                check(filename in files, "Missing " + filename)
                if path.startswith("expeditions/"):
                    group.add(path)
                    check(entry.get("optional") and not entry.get("dependencies"), uid)
                    check(json.loads(archive.read(filename))["criteria"]["complete"]["trigger"] == "minecraft:impossible", key)
                    for locale in LOCALES:
                        check("guide.absmod.expeditions." + path.split("/")[-1] + ".route" in overlay[locale], key)
                if entry in entries[175:]:
                    check(key not in required, key)
                    required.add(key)
        expected = (("open", None), ("first", None), ("rank_1", 0x44), ("awaken", 0x46),
                    ("change", 0x46), ("rank_2", 0x46), ("rank_3", 0x49), ("champion", 0x45))
        for suffix, (entry, (name, parent)) in enumerate(zip(entries[191:199], expected, strict=True), 0x44):
            key = "absmod:progression/tempering/" + name
            check(entry["id"] == f"56D0715C110000{suffix:02X}" and entry.get("optional")
                  and not entry.get("rewards"), key)
            check(entry.get("dependencies", []) == ([] if parent is None else [f"56D0715C110000{parent:02X}"]),
                  "Changed prerequisite " + key)
            check(len(entry["tasks"]) == 1 and entry["tasks"][0]["id"] == f"56D0715C220000{suffix:02X}"
                  and entry["tasks"][0]["advancement"] == key, key)
            obj = json.loads(archive.read("data/absmod/advancement/" + key.split(":")[1] + ".json"))
            check(obj["criteria"]["complete"]["trigger"] == "minecraft:impossible", key)
            for text in ("title", "description"):
                translation = obj["display"][text]["translate"]
                check(all(translation in table for table in overlay.values()), translation)
        additions = {
            0x4C: ("tempering/plan", ()), 0x4D: ("feedback/relay", ()),
            0x50: ("echoes/bloom_tea_house", ()), 0x51: ("echoes/brook_wheel", ()),
            0x52: ("echoes/dew_observatory", ()), 0x53: ("echoes/snow_bell_lodge", ()),
            0x54: ("echoes/sun_dial_ruins", ()), 0x55: ("echoes/tide_arch", ()),
            0x56: ("echoes/complete", range(0x50, 0x56)),
            0x58: ("commissions/open", ()), 0x59: ("commissions/kitchen", (0x58,)),
            0x5A: ("commissions/workshop", (0x58,)), 0x5B: ("commissions/hunt", (0x58,)),
            0x5C: ("commissions/round", (0x59, 0x5A, 0x5B)), 0x5D: ("commissions/veteran", (0x5C,)),
            0x60: ("keepsakes/four_flavors", ()), 0x61: ("keepsakes/tea_game", ()),
            0x62: ("outings/first", ()), 0x63: ("outings/album", (0x62,)),
            0x64: ("technique/blade", ()), 0x65: ("technique/bow", ()),
            0x66: ("technique/staff", ()), 0x67: ("technique/gun", ()), 0x68: ("technique/complete", ())
        }
        surveys = ("signal", "opal", "mark", "silver", "smelt", "hone",
                   "tide", "return", "dawn", "ember", "star", "aurora")
        additions.update({suffix: ("survey/" + name, ()) for suffix, name in enumerate(surveys, 0x69)})
        additions.update({
            0x75: ("practice/draw", ()), 0x76: ("practice/chain", (0x75,)), 0x77: ("practice/step", (0x76,)),
            0x78: ("trek/opal", ()), 0x79: ("trek/silver", ()), 0x7A: ("trek/tide", ()),
        })
        additions.update({
            0x7B: ("review/clear", ()), 0x7C: ("review/again", (0x7B,)), 0x7D: ("review/clean", ()),
            0x7E: ("review/overworld", ()), 0x7F: ("review/nether", ()), 0x80: ("review/end", ()),
        })
        patrol = ("overworld", "nether", "end", "focus", "relay", "complete")
        additions.update({suffix: ("patrol/" + name, ()) for suffix, name in enumerate(patrol, 0x81)})
        encore = ("start", "repeat", "blade", "bow", "staff", "relay")
        additions.update({suffix: ("technique_encore/" + name, ()) for suffix, name in enumerate(encore, 0x87)})
        temper = ("sample", "defeat", "complete", "overworld", "nether", "end")
        additions.update({suffix: ("field_temper/" + name, ()) for suffix, name in enumerate(temper, 0x8D)})
        steps = ("first", "dawn", "ember", "tide", "complete", "follow_up")
        additions.update({suffix: ("mineral_step/" + name, ()) for suffix, name in enumerate(steps, 0x93)})
        guards = ("ready", "deflect", "answer", "night", "sidestep", "steadfast")
        additions.update({suffix: ("listening_guard/" + name, ()) for suffix, name in enumerate(guards, 0x99)})
        picnic = ("share", "wish", "pair", "camp", "moon", "album")
        additions.update({suffix: ("picnic/" + name, ()) for suffix, name in enumerate(picnic, 0x9F)})
        treasure = ("riddle", "trace", "attune", "clear", "volumes", "all")
        additions.update({suffix: ("treasure/" + name, ()) for suffix, name in enumerate(treasure, 0xA5)})
        ranged = ("middle", "close_in", "all_ranges", "left", "right", "reverse")
        additions.update({suffix: ("ranged/" + name, ()) for suffix, name in enumerate(ranged, 0xAB)})
        gun_practice = ("tempo", "switch", "loop", "reload", "follow", "reserve")
        additions.update({suffix: ("gun_practice/" + name, ()) for suffix, name in enumerate(gun_practice, 0xB1)})
        geology = ("first", "echo", "layers", "span", "methods", "worlds")
        additions.update({suffix: ("geology/" + name, ()) for suffix, name in enumerate(geology, 0xB7)})
        reserve = ("fit", "trigger", "refill", "dawn", "ember", "tide")
        additions.update({suffix: ("reserve/" + name, ()) for suffix, name in enumerate(reserve, 0xBD)})
        ore_charms = ("bind", "trace", "gather", "silk", "duet", "bloom")
        additions.update({suffix: ("ore_charms/" + name, ()) for suffix, name in enumerate(ore_charms, 0xC3)})
        homecoming = ("sample", "victory", "picnic", "deep", "wish", "encore")
        additions.update({suffix: ("homecoming/" + name, ()) for suffix, name in enumerate(homecoming, 0xC9)})
        duels = ("hart_return", "fox_reload", "hare_draw", "wing_cast")
        additions.update({suffix: ("duel/" + name, ()) for suffix, name in enumerate(duels, 0xCF)})
        orchard = ("gather", "pair", "pick", "cordial", "tart", "spring")
        additions.update({suffix: ("orchard/" + name, ()) for suffix, name in enumerate(orchard, 0xD3)})
        nether = ("lion", "scorpion", "phoenix", "trio", "exchange", "repeat")
        additions.update({suffix: ("nether_echoes/" + name, ()) for suffix, name in enumerate(nether, 0xD9)})
        tray = ("seed", "chime", "harvest", "tint", "blossom", "harmony")
        additions.update({suffix: ("spring_tray/" + name, ()) for suffix, name in enumerate(tray, 0xDF)})
        sounding = ("signal", "closer", "chord", "cradle", "cluster", "sow")
        additions.update({suffix: ("sounding/" + name, ()) for suffix, name in enumerate(sounding, 0xE5)})
        fishing = ("cast", "catch", "lantern", "pair", "steam", "gift")
        additions.update({suffix: ("spring_fishing/" + name, ()) for suffix, name in enumerate(fishing, 0xEB)})
        supper = ("meal", "tea", "cordial", "lantern", "cat", "menu")
        additions.update({suffix: ("spring_supper/" + name, ()) for suffix, name in enumerate(supper, 0xF1)})
        for entry, (suffix, (name, parents)) in zip(entries[199:], additions.items(), strict=True):
            key = "absmod:progression/" + name
            check(entry["id"] == f"56D0715C110000{suffix:02X}" and entry.get("optional")
                  and not entry.get("rewards") and len(entry["tasks"]) == 1, key)
            check(entry.get("dependencies", []) == [f"56D0715C110000{x:02X}" for x in parents], key)
            task = entry["tasks"][0]
            check(task["id"] == f"56D0715C220000{suffix:02X}" and task["type"] == "advancement"
                  and task["advancement"] == key and not task.get("criterion"), key)
            obj = json.loads(archive.read(f"data/absmod/advancement/progression/{name}.json"))
            criteria = obj["criteria"]
            check(all(c["trigger"] == "minecraft:impossible" for c in criteria.values()), key)
            if suffix == 0x4D:
                check(set(criteria) == {"blade", "bow", "staff", "gun"}, key)
                for count in range(5):
                    for choices in combinations(criteria, count):
                        satisfied = all(set(group).intersection(choices) for group in obj["requirements"])
                        check(satisfied == (count >= 3), (key, choices))
            elif suffix == 0xF6:
                check(set(criteria) == {"cod_tea", "cod_cordial", "salmon_tea", "salmon_cordial"}, key)
                for count in range(5):
                    for chosen in combinations(criteria, count):
                        satisfied = all(set(row).intersection(chosen) for row in obj["requirements"])
                        check(satisfied == (count == 4), (key, chosen))
            else:
                check(set(criteria) == {"complete"}, key)
            if "display" in obj:
                for field in ("title", "description"):
                    check(all(obj["display"][field]["translate"] in table for table in overlay.values()), key)
        check(len(required) == len(entries) - 175 and len(group) == 10, "Missing trails or expeditions")
        check(len([k for k in files if k.startswith("data/absmod/enchantment/") and k.endswith(".json")]) >= 2,
              "Missing enchantments")
        verify_release_classes(files)
        print(f"TRAILS_PACK_PASS quests={len(entries)} since_015={len(required)} expeditions={len(group)} tempering={len(expected)} "
              f"journal=256 overlay={len(overlay['zh_cn'])} ftb_keys={len(translations['zh_cn'])} "
              f"unchanged_images={len(baseline_images) if baseline else 'not compared'}")


if __name__ == "__main__":
    parser = ArgumentParser(description=__doc__)
    parser.add_argument("--jar", required=True, type=Path)
    parser.add_argument("--baseline", type=Path, help="Previous installed JAR for image and content checks")
    parser.add_argument("--previous", type=Path, help="Existing 0.15.0 or later absmod_progression.snbt for ID checks")
    args = parser.parse_args()
    verify(args.jar, args.baseline, args.previous)
