"""Check the released 1.21.1 guide, compiled page destinations and matching FTB pack without starting Minecraft."""

import argparse
from hashlib import sha256
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
from zipfile import ZipFile

PACKAGE = "com.abyssredemption.absmod."
DEFAULT_QUESTS = Path("quest-packs/ftb-1.21.1/config/ftbquests/quests")
LANGUAGES = ("zh_cn", "en_us")
# Retain the deliberately shared pages and out-of-order entries of the early journal.
LEGACY = (
    "commissions/open:113:58 commissions/kitchen:114:59 commissions/workshop:114:5A commissions/hunt:115:5B "
    "commissions/round:116:5C commissions/veteran:116:5D echoes/brook_wheel:119:51 echoes/dew_observatory:119:52 "
    "echoes/tide_arch:119:55 echoes/bloom_tea_house:120:50 echoes/snow_bell_lodge:120:53 echoes/sun_dial_ruins:119:54 "
    "tempering/plan:117:4C feedback/relay:118:4D technique/blade:125:64 technique/bow:126:65 technique/staff:127:66 "
    "technique/gun:128:67 keepsakes/four_flavors:121:60 keepsakes/tea_game:122:61 outings/first:123:62 "
    "outings/album:124:63 echoes/complete:120:56 technique/complete:125:68"
)
GROUPS = (
    "survey signal opal mark silver smelt hone tide return dawn ember star aurora",
    "practice draw chain step", "trek opal silver tide", "review clear again clean overworld nether end",
    "patrol overworld nether end focus relay complete", "technique_encore start repeat blade bow staff relay",
    "field_temper sample defeat complete overworld nether end", "mineral_step first dawn ember tide complete follow_up",
    "listening_guard ready deflect answer night sidestep steadfast", "picnic share wish pair camp moon album",
    "treasure riddle trace attune clear volumes all", "ranged middle close_in all_ranges left right reverse",
    "gun_practice tempo switch loop reload follow reserve", "geology first echo layers span methods worlds",
    "reserve fit trigger refill dawn ember tide",
    "ore_charms bind trace gather silk duet bloom",
    "homecoming sample victory picnic deep wish encore",
)
ROUTES = (
    "guide:1 materials:2 crystal:77 orders:113 estimate:117 list:159 "
    "forge:2 drill:141 spirit:10 resonance:3 mirror:60 palette:160 "
    "bow:63 staff:64 smith:65 dusk:66 gun:89 gun_upgrade:92 "
    "temper:107 spirit_points:108 art:110 record:161 relay:166 hare:147 "
    "lens:129 opal:130 camp:131 silver:132 tide:135 patrol:153 "
    "tame:13 pair:15 collection:25 bell:28 nest:27 outing:123 "
    "harvest:70 cordial:71 sweets:72 table:55 tea:56 spring:73 "
    "track:101 listen:102 echo:119 optional:104 close:105 ranged:106"
)
SHORTCUTS = (
    "empty:1 paper:113 amethyst:159 feather:161 compass:101 spyglass:191 crystal:147 "
    "map:104 flint:209 lantern:158 lens:167 file:173 geode:160 opal:227"
)


def require(condition, message):
    if not condition:
        raise ValueError(message)


def expected_entries():
    entries = [(key, int(page), suffix) for key, page, suffix in (part.split(":") for part in LEGACY.split())]
    page, suffix = 129, 0x69
    for spec in GROUPS:
        group, *items = spec.split()
        for key in items:
            if page == 159:
                page = 161  # Supply list and slash palette are not personal stamps.
            entries.append((group + "/" + key, page, f"{suffix:02X}"))
            page += 1
            suffix += 1
    # The FTB map follows the two harvest branches. The book groups setup and brush controls first.
    for number, (name, suffix) in enumerate((("seed", "DF"), ("tint", "E2"), ("chime", "E0"),
                                             ("harvest", "E1"), ("blossom", "E3"), ("harmony", "E4")), 233):
        entries.append(("spring_tray/" + name, number, suffix))
    for index, name in enumerate("signal closer chord cradle cluster sow".split()):
        entries.append(("sounding/" + name, 239 + index, f"{0xE5 + index:02X}"))
    for index, name in enumerate("cast catch lantern pair steam gift".split()):
        entries.append(("spring_fishing/" + name, 245 + index, f"{0xEB + index:02X}"))
    for index, name in enumerate("meal tea cordial lantern cat menu".split()):
        entries.append(("spring_supper/" + name, 251 + index, f"{0xF1 + index:02X}"))
    return entries


def inspect(jar, has_cards, has_extended_pins, executable):
    name = "javap.exe" if os.name == "nt" else "javap"
    paths = [Path(os.environ[key]) / "bin" / name for key in ("FIELD_JAVA", "JAVA_HOME") if key in os.environ]
    if "FIELD_JAVA" in os.environ:
        paths.insert(0, Path(os.environ["FIELD_JAVA"]).with_name(name))
    exe = executable or next((p for p in paths if p.is_file()), None) or shutil.which("javap")
    require(exe, "Pass --javap or set JAVA_HOME to a JDK 21 installation")
    classes = ["commission.JourneyLog", "commission.JourneyPins", "client.GuideRoutes", "client.GuideRouteScreen",
               "client.GuideIndexScreen", "item.FieldGuideItem"]
    if has_cards:
        classes.append("client.GuideCompanionCards")
    if has_extended_pins:
        classes.append("commission.JourneyPinAction")
    result = subprocess.run([exe, "-p", "-c", "-constants", "-classpath", jar.resolve(),
                             *(PACKAGE + cls for cls in classes)], capture_output=True, check=False)
    require(result.returncode == 0, result.stderr.decode(errors="replace"))
    return result.stdout.decode(errors="replace")


def calls(code, method):
    """Decode only the three literal arguments used in the author's row, step and shortcut factories."""
    stack = []
    found = []
    for op, operand in re.findall(r"(?m)^\s*\d+:\s+(\w+)[ \t]*(.*)$", code):
        if op in ("ldc", "ldc_w") and "// String " in operand:
            stack.append(operand.split("// String ", 1)[1].strip())
        elif op in ("bipush", "sipush"):
            stack.append(int(operand.strip()))
        elif re.fullmatch("iconst_[0-5]", op):
            stack.append(int(op[-1]))
        else:
            if op == "invokestatic" and "// Method " + method + ":(" in operand:
                require(len(stack) >= 3, "Nonliteral " + method + " arguments, review javap output")
                a, b, c = stack[-3:]
                found.append((a, b) if method == "step" else (b, c) if method == "shortcut" else (a, c))
            stack.clear()
    return found


def labels(spec):
    return [(key, int(page)) for key, page in (pair.split(":") for pair in spec.split())]


def audit(jar, quests, javap):
    with ZipFile(jar) as data:
        names = set(data.namelist())
        books = {lang: json.loads(data.read("assets/absmod/lang/" + lang + ".json")) for lang in LANGUAGES}
    has_cards = PACKAGE.replace(".", "/") + "client/GuideCompanionCards.class" in names
    has_extended_pins = PACKAGE.replace(".", "/") + "commission/JourneyPinAction.class" in names
    code = inspect(jar, has_cards, has_extended_pins, javap)
    rows = calls(code, "row")
    steps = calls(code, "step")
    hands = calls(code, "shortcut")
    require("JourneyLog.LAST_GUIDE_PAGE:I" in code, "Field guide no longer uses the last journal page")
    require("int FIELD_TRIAL_PAGE = 167;" in code, "Field trial shortcut no longer points to 167")
    require(steps == labels(ROUTES), f"Route step targets changed: {steps}")
    supplies = PACKAGE.replace(".", "/") + "client/MaterialGuideScreen.class" in names
    shortcuts = SHORTCUTS + (" cherries:72 rose_gold:109" if supplies else "")
    if PACKAGE.replace(".", "/") + "cat/SupperJournal.class" in names:
        shortcuts += " bowl:251"
    require(not has_cards or hands == labels(shortcuts), f"Check offhand links (lantern must explain the guide): {hands}")
    indexed = "GuideSearch.titles:" in code and "GuideSearch$Titles.add:" in code
    require(not has_cards or indexed, "Post-companion guide is missing the localized name or route index")
    expected = expected_entries()
    require(96 <= len(rows) <= len(expected) and len(rows) % 6 == 0, f"Review journal inventory: {len(rows)}")
    for i, actual in enumerate(rows):
        require(actual == expected[i][:2], f"Journal row {i}: {actual} instead of {expected[i][:2]}")
    last = max(page for key, page in rows)
    buttons = dict(re.findall(r"\bint (SET|CLEAR|EXTENDED|ROWS) = (\d+);", code))
    require(buttons.get("SET") == "128" and buttons.get("CLEAR") == "256" and buttons.get("ROWS") == "6",
            "Legacy pin or row numbering changed")
    capacity = 128
    if has_extended_pins:
        require(buttons.get("EXTENDED") == "384" and "JourneyPinAction.encode:" in code
                and "JourneyPinAction.decode:" in code, "Extended pin codec was not connected")
        capacity = 32767  # Signed short holds the ordinal plus one in the container.
    require(len(rows) <= capacity, "Too many pin entries for this release")
    chapter = json.loads((quests / "chapters/absmod_progression.snbt").read_text(encoding="utf-8"))["quests"]
    ids = {entry["id"]: entry for entry in chapter}
    require(len(ids) == len(chapter), "Duplicate FTB quest ID")
    if len(rows) < len(expected):
        require("56D0715C110000" + expected[len(rows)][2] not in ids,
                "FTB chapter has more entries than this JAR, use matching releases")
    results = {}
    for locale, table in books.items():
        ftb = json.loads((quests / "lang" / (locale + ".snbt")).read_text(encoding="utf-8"))
        pages = {int(k.split(".")[-1]): v for k, v in table.items() if re.fullmatch(r"guide\.absmod\.page\.\d+", k)}
        require(set(pages) == set(range(1, last + 1)) and all(v.strip() for v in pages.values()),
                f"{locale} expected exactly pages 1..{last}")
        keys = [f"journey.absmod.{kind}.{i}" for i in range(len(rows) // 6) for kind in ("chapter", "tabs.title")]
        keys += [f"guide.absmod.routes.step.{key}.{part}" for key, _ in steps for part in ("name", "hint")]
        keys += [f"guide.absmod.companion.{part}.{key}" for key, _ in hands for part in ("use", "hand")]
        keys += [f"journey.absmod.{item.replace('/', '.')}.{part}" for item, _ in rows for part in ("name", "action")]
        missing = [key for key in keys if not table.get(key, "").strip()]
        require(not missing, f"{locale} missing or blank labels: {missing}")
        misses = []
        for path, page, suffix in expected[:len(rows)]:
            advancement = "absmod:progression/" + path
            quest = "56D0715C110000" + suffix
            task = "56D0715C220000" + suffix
            require("data/absmod/advancement/progression/" + path + ".json" in names, "Missing " + advancement)
            tasks = ids.get(quest, {}).get("tasks", [])
            require(any(t.get("id") == task and t.get("type") == "advancement" and t.get("advancement") == advancement
                        for t in tasks), f"{quest} missing task {task} for {advancement}")
            key = path.replace("/", ".")
            entry = table["journey.absmod." + key + ".name"]
            if page < 191:
                continue
            title = ftb["quest." + quest + ".title"]
            desc = " ".join(ftb["quest." + quest + ".quest_desc"])
            require(title == table.get(f"advancement.absmod.{key}.title") and entry.casefold() in title.casefold(),
                    f"{locale} {quest} quest, advancement and journal title differ: {title} / {entry}")
            pattern = (rf"(?<!\d){page}\s*页" if locale == "zh_cn" else
                       rf"\b(?:pp?\.?|pages?)\s*(?:\d+\s*(?:and|[-–,])\s*)*{page}\b")
            require(re.search(pattern, desc, flags=re.I), f"{locale} {quest} needs a direct link to p. {page}")
            if not indexed and not all(t in pages[page].casefold() for t in entry.casefold().split()):
                misses.append(f"{entry} #{page}")
        results[locale] = {"checked_labels": len(keys), "pre_alias_body_misses": misses}
    return {"jar_sha256": sha256(jar.read_bytes()).hexdigest(), "quests": str(quests), "pages": last,
            "journal": len(rows), "pin_capacity": capacity, "route_steps": len(steps), "shortcuts": len(hands),
            "title_index_wired": indexed, "locales": results, "mode": "static-jar-and-quests"}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path, required=True)
    parser.add_argument("--quests", type=Path, default=DEFAULT_QUESTS)
    parser.add_argument("--javap", type=Path)
    args = parser.parse_args()
    print(json.dumps(audit(args.jar, args.quests, args.javap), ensure_ascii=False, indent=2))


if __name__ == "__main__":
    main()
