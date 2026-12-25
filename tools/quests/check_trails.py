"""Check the shipped 1.21.1 journal, optional encounters and FTB links against an actual release JAR."""

from argparse import ArgumentParser
from hashlib import sha256
import json
from pathlib import Path
import re
from zipfile import ZipFile


ROOT = Path(__file__).resolve().parents[2]
QUESTS = ROOT / "quest-packs/ftb-1.21.1/config/ftbquests/quests"
PORT = ROOT / "1.21.1NeoForge"
LOCALES = ("zh_cn", "en_us")


def check(ok, context):
    if not ok:
        raise ValueError(context)


def read(path):
    return json.loads(path.read_bytes())


def image_map(archive):
    return {name: sha256(archive.read(name)).hexdigest()
            for name in archive.namelist() if name.lower().endswith((".png", ".jpg", ".jpeg", ".webp", ".tga"))}


def verify(jar, baseline=None, previous=None):
    chapter = read(QUESTS / "chapters/absmod_progression.snbt")
    entries = chapter["quests"]
    check(len(entries) == 191, "Unexpected chapter size")
    if previous:
        old = read(previous)
        check(old["id"] == chapter["id"] and len(old["quests"]) == 175, "Not a 0.15.0 chapter")
        for old_row, row in zip(old["quests"], entries):
            for field in ("id", "tasks", "rewards", "dependencies", "x", "y"):
                check(row.get(field) == old_row.get(field), (field, row["id"]))
    translations = {lang: read(QUESTS / "lang" / (lang + ".snbt")) for lang in LOCALES}
    overlay = {lang: read(PORT / "src/main/language" / (lang + ".json")) for lang in LOCALES}
    check(overlay["zh_cn"].keys() == overlay["en_us"].keys(), "Unpaired language keys")
    all_ids, positions = set(), set()
    group = set()
    for path in (QUESTS / "chapters").glob("*.snbt"):
        # DaoMod chapters use SNBT with unquoted keys and numeric suffixes.
        ids = re.findall(r'(?<![\w:])"?id"?\s*:\s*"([A-Fa-f0-9]{16})"', path.read_text("utf-8"))
        check(ids, "No chapter IDs in " + path.name)
        for key in ids:
            check(key not in all_ids, "Colliding quest object " + key)
            all_ids.add(key)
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
            for i in range(1, 107):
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
                    if locale == "zh_cn":
                        check(entry["title"] == text[key + ".title"] and entry["description"] == rows, uid)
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
        check(len(required) == 16 and len(group) == 10, "Missing trails or expeditions")
        check(len([k for k in files if k.startswith("data/absmod/enchantment/") and k.endswith(".json")]) >= 2,
              "Missing enchantments")
        check(not any("Verification" in n or "TrailChecks" in n or "LandmarkClient.class" in n for n in files),
              "Development-only tests in release")
        print(f"TRAILS_PACK_PASS quests={len(entries)} new={len(required)} optional={len(group)} "
              f"journal=106 overlay={len(overlay['zh_cn'])} unchanged_images={len(image_map(archive)) if baseline else 'not compared'}")


if __name__ == "__main__":
    parser = ArgumentParser(description=__doc__)
    parser.add_argument("--jar", required=True, type=Path)
    parser.add_argument("--baseline", type=Path, help="Previous installed 0.15.0 JAR for image and content checks")
    parser.add_argument("--previous", type=Path, help="Previous 0.15.0 absmod_progression.snbt for ID checks")
    args = parser.parse_args()
    verify(args.jar, args.baseline, args.previous)
