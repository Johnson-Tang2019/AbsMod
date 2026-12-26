"""Check the shipped 1.21.1 journal, optional encounters and FTB links against an actual release JAR."""

from argparse import ArgumentParser
from graphlib import TopologicalSorter
from hashlib import sha256
import json
from pathlib import Path
import re
from zipfile import ZipFile

if __package__:
    from .prepare_update import ALIASES, comparable, read_table, remap
else:
    from prepare_update import ALIASES, comparable, read_table, remap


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
    for part in ("growth/WeaponMastery", "growth/MasteryCombat", "growth/TemperingMenu", "client/TemperingScreen",
                 "client/animation/BladeMotionPlayer", "client/MasteryVisuals", "network/BladeWindupPayload",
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
    check(len(entries) == 199, "Unexpected chapter size")
    if previous:
        old = remap(read_table(previous), ALIASES)
        check(old["id"] == chapter["id"], "Unexpected chapter ID")
        if len(old["quests"]) == len(entries):
            check(comparable(old) == comparable(chapter), "Existing quest structure changed")
        else:
            check(len(old["quests"]) in (175, 191), "Unknown previous chapter size")
            # FTB omits empty rewards, dependencies and count=1 when serializing an existing world.
            if len(old["quests"]) == 191:
                prefix = {**chapter, "quests": entries[:191]}
                check(comparable(old) == comparable(prefix), "Existing 0.17.0 quest structure changed")
            else:
                for old_row, row in zip(comparable(old)["quests"], comparable(entries)):
                    for field in ("id", "tasks", "rewards", "dependencies", "x", "y"):
                        check(row.get(field) == old_row.get(field), (field, row["id"]))
    translations = {lang: read(QUESTS / "lang" / (lang + ".snbt")) for lang in LOCALES}
    verify_locales(chapter, translations)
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
    check(len(graph) == 230 and len(list(TopologicalSorter(graph).static_order())) == len(graph),
          "Missing FTB prerequisite or unexpected quest count")
    check(sum(len(row.get("dependencies", [])) for row in entries) == 164, "Changed main quest links")
    check(set(ALIASES.values()) <= all_ids, "Missing stable replacement ID")
    check(sorted(item_limits) == [3] * 9 + [4, 8, 8, 8, 16, 64], "Unexpected collection targets")
    with ZipFile(jar) as archive:
        files = set(archive.namelist())
        if baseline:
            with ZipFile(baseline) as before:
                check(image_map(before) == image_map(archive), "Unexpected image addition or change")
                check(not {p for p in before.namelist() if p.startswith(("assets/absmod/", "data/absmod/"))
                           and not p.endswith("/") and p not in files}, "Removed a legacy resource")
        for lang in LOCALES:
            table = json.loads(archive.read("assets/absmod/lang/" + lang + ".json"))
            for key, value in overlay[lang].items():
                check(table.get(key) == value and value.strip(), (lang, key))
            for i in range(1, 113):
                check(table.get(f"guide.absmod.page.{i}"), (lang, i))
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
        for suffix, (entry, (name, parent)) in enumerate(zip(entries[191:], expected, strict=True), 0x44):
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
        check(len(required) == 24 and len(group) == 10, "Missing trails or expeditions")
        check(len([k for k in files if k.startswith("data/absmod/enchantment/") and k.endswith(".json")]) >= 2,
              "Missing enchantments")
        verify_release_classes(files)
        print(f"TRAILS_PACK_PASS quests={len(entries)} since_015={len(required)} expeditions={len(group)} tempering={len(expected)} "
              f"journal=112 overlay={len(overlay['zh_cn'])} ftb_keys={len(translations['zh_cn'])} "
              f"unchanged_images={len(image_map(archive)) if baseline else 'not compared'}")


if __name__ == "__main__":
    parser = ArgumentParser(description=__doc__)
    parser.add_argument("--jar", required=True, type=Path)
    parser.add_argument("--baseline", type=Path, help="Previous installed JAR for image and content checks")
    parser.add_argument("--previous", type=Path, help="Previous 0.15.0 through 0.17.0 absmod_progression.snbt for ID checks")
    args = parser.parse_args()
    verify(args.jar, args.baseline, args.previous)
