"""Check the 0.31–0.53 field journal entries against the guide, personal journal and pin dispatch.

Run at the repository root. Add --jar PATH to check packaged resources and JourneyLog
bytecode with the JDK's javap. All negative controls modify in-memory copies only.
"""

from argparse import ArgumentParser
from collections import Counter
from contextlib import nullcontext
from copy import deepcopy
import json
import os
from pathlib import Path
import re
import subprocess
from zipfile import ZipFile


# FTB_1211.md assigns 93-CE and DF-F6 to pages 173-256, six rows per tab starting at tab 12.
# Reviewed headings are independent of the Java page numbers. A swapped translation
# still uses a valid key and a valid page, so key existence alone cannot catch it.
# CF-DE are independent paths. The six tray quests split into two crops,
# while the journal shows tinting immediately after planting.
QUEST_IDS = (*range(0x93, 0xCF), 0xDF, 0xE2, 0xE0, 0xE1, 0xE3, 0xE4, *range(0xE5, 0xF7))
TOPICS = [
    ("StepHints", "矿辉步法 · 选式|矿辉步法 · 晨辉冲步|矿辉步法 · 焰银回步|矿辉步法 · 星潮轻跃|三境留痕|一步回锋",
     "Mineral Steps|Dawn Dash|Ember Sidestep|Tide Leap|Across Three Realms|Step and Strike"),
    ("GuardHints", "听锋 · 起势|听锋 · 卸力|听锋 · 答锋|听锋 · 月下|听锋 · 移步|听锋 · 双响",
     "Listening Guard|Parry|Riposte|Moonrise|Step In|Twice"),
    ("PicnicHints", "花下野餐|今日心愿|对角双杯|归针小憩|月色入席|五味成册",
     "Picnic|Her Wish|Two Corners|By the Camp|Moonlit Table|Five Flavors"),
    ("TreasureHints", "六境藏卷|箱角拓文|环读矿铭|揭开一页|三卷合读|六境留灯",
     "Six Lost Leaves|Trace the seal|Mineral cipher|Reveal a page|Three Books|Epilogue"),
    ("RangedHints", "弓手 · 观风|远风入怀|三距成诗|术士 · 折枝|向右折枝|双折归枝",
     "Wind Reading|Closing In|All Three Ranges|Leftward Fold|Rightward Fold|There and Back"),
    ("GunPracticeHints", "织霞节拍|移火|花间回环|留弹换匣|复鸣|惜弹",
     "Two Taps|Changing Focus|Back to A|Tactical Reload|Fresh Round|Last Few"),
    ("GeologyHints", "矿脉手记|循声取样|一矿两岩|沿脉高差|两种采法|三界矿样",
     "Field Geology|Follow the Echo|Two Host Rocks|Depth Profile|Two Techniques|Three Realms"),
    ("ReserveHints", "给原件装一门备技|主技优先|续充与换门|晨辉欧泊 · 归露|焰银锭 · 护樱|星潮晶 · 逐风",
     "Reserve arts|Primary first|Refill|Dawn Opal|Ember Silver|Star Tide Crystal"),
    ("OreCharmHints", "矿脉附魔 · 制书|循脉 · 露出矿面|拾辉 · 脚边取矿|拾辉 · 完整取回|一镐双响|樱纹生辉",
     "Ore charms|Vein Echo|Glimmer Gathering|Intact ore|Two signs|Rose glow"),
    ("HomecomingHints", "归营纪行|原件独胜|花下归营|深岩启程|心愿归营|再度归营",
     "Homecoming|Solo Win|Tea at Home|Deep Start|Best Picnic|Return Trip"),
    ("SpringTrayHints", "泉边下种|一朵染樱|三声清响|收一盘紫晶|收一盘樱晶|满盘春响",
     "Warm Start|Petal Tint|Three Chimes|Amethyst Crop|Cherry Crop|Full Bloom"),
    ("SoundingHints", "初闻晶声|步步近响|洞壁三重奏|留一面春|只取成熟簇|带回一声春",
     "First Echo|Closing In|Cavern Trio|Room to Grow|Pick the Ripe|Echo at Home"),
    ("FishingHints", "静水落漂|樱泉初钓|灯下收线|双鱼同游|一碗泉鲜|留给你的鱼",
     "Settle the float|Spring catch|Lantern catch|Two fish, one pool|Spring supper|A fish for you"),
    ("SupperHints", "趁热开席|蜜茶暖身|果饮逐浪|一灯一席|猫来作伴|四味食单",
     "While it is hot|Honey and flame|Cherry currents|One night|Purring guest|Four pairings"),
]

# Some quests point to prerequisites. Lists and ranges are deliberately distinct.
LINKS = {
    173: "167-172,173", 182: "180,182", 183: "167-173,183",
    185: "71,72,185", 188: "131,188", 190: "70-72,190", 193: "130-135,193",
    203: "90,203", 204: "91,204", 206: "95,206", 207: "206,207", 208: "207,208",
    210: "129,210", 215: "109,215", 216: "215,216", 221: "129,221", 222: "221,222",
    223: "221,223", 224: "223,46,224", 225: "221,225", 226: "38,226",
    227: "2,63,64,89-90,107-109,227", 228: "69,77,228", 229: "185,229", 231: "69-72,231", 233: "73,233",
    244: "243,233,244", 245: "73,245", 246: "245,2,246", 248: "246,248", 249: "250,249", 250: "2,249,250",
    251: "249,251", 252: "251,252", 253: "251,253", 254: "251,254", 255: "251,255", 256: "251,256",
}
EN_LINKS = {**LINKS, 246: "245,2,246", 248: "248", 249: "249", 250: "250", 183: "173,183", 185: "55-56,71-72,185", 188: "131,185,188",
            207: "206-207", 208: "208", 210: "210", 216: "216", 224: "223,46-47,224",
            227: "2,63,64,89-90,107,227", 228: "228"}
ACTION_HINT = {179: ("Ctrl+J", "Ctrl+J"), 180: ("45%", "45%"), 184: ("连续两次", "in a row"),
               227: ("精准采集的矿先烧成欧泊", "Smelt Silk Touch ore"),
               231: ("主手结缘铃点剑灵", "bell in your main hand on her")}


def check(actual, expected, where):
    if actual != expected:
        raise ValueError(f"{where}: expected {expected!r}, got {actual!r}")


def references(text, locale):
    if locale == "zh_cn":
        parts = re.findall(r"(\d+(?:[至、]\d+)*)页", text.replace("第九十页", "90页"))
        return ",".join(parts).replace("至", "-").replace("、", ",")
    # The four class entry points share the first page prefix in the packing list.
    text = re.sub(r", (bow|staff|gun) (?=\d)", r", \1 p. ", text)
    parts = re.findall(r"\bpp?\.\s*(\d+(?:(?:[-–]| and )\d+)*)", text, re.I)
    return ",".join(parts).replace("–", "-").replace(" and ", ",")


def documented_rows(root):
    text = (root / "docs/FTB_1211.md").read_text(encoding="utf8")
    rows = {}
    for suffix, page, objective in re.findall(r"^\|\s*([A-F0-9]{2})\s*\|\s*(\d+)\s*\|\s*([^|\n]+)\|", text, re.M):
        if int(suffix, 16) in QUEST_IDS:
            check(suffix in rows, False, "duplicate documented quest " + suffix)
            rows[suffix] = (int(page), objective.strip())
    check(len(rows), len(QUEST_IDS), "FTB_1211.md quest rows 93-CE and DF-F6")
    return rows


def java_rows(base):
    source = (base / "JourneyLog.java").read_text(encoding="utf8")
    source = re.sub(r"//[^\n]*|/\*.*?\*/", "", source, flags=re.S)
    tabs = re.findall(r"List\.of\(\s*(row\(.*?\))\s*\)", source, re.S)
    rows = [re.findall(r'row\("([^"]+)",\s*"([^"]+)",\s*(\d+)\)', tab) for tab in tabs]
    check([len(tab) for tab in rows], [6] * 25, "JourneyLog tab sizes")
    hints = (base / "JourneyHints.java").read_text(encoding="utf8")
    hints = re.sub(r"//[^\n]*|/\*.*?\*/", "", hints, flags=re.S)
    routes = {}
    for labels, handler in re.findall(r'case\s+("[\w.",\s]+")\s*->\s*(\w+Hints)\.hint\(player,\s*entry\.key\(\)\)', hints):
        for key in re.findall(r'"([\w.]+)"', labels):
            routes.setdefault(key, []).append(handler)
    return [row for tab in rows for row in tab], routes


def packaged_rows(jar):
    home = os.environ.get("JAVA_HOME")
    tool = str(Path(home) / "bin/javap") if home else "javap"
    output = subprocess.check_output([tool, "-c", "-p", "-classpath", str(jar),
                                      "com.abyssredemption.absmod.commission.JourneyLog"])
    return re.findall(r"// String ([\w/]+)\s+\d+: ldc(?:_w)?\s+#\d+\s+// String ([\w:]+)"
                      r"\s+\d+: [bs]ipush\s+(\d+)\s+\d+: invokestatic\s+#\d+\s+// Method row:",
                      output.decode("utf8", errors="replace"))


def validate(record):
    page, locale = record["page"], record["locale"]
    group, row = divmod(page - 173, 6)
    handler, zh, en = TOPICS[group]
    uid = f"56D0715C110000{QUEST_IDS[page - 173]:02X}"
    pos = f"{locale} {uid} p.{page}"
    path, icon, number = record["entry"]
    key = path.replace("/", ".")
    display = record["display"]
    check(number, str(page), pos + " journal page")
    check(record["advancement"], "absmod:progression/" + path, pos + " personal ID")
    check(record["routes"], [handler], pos + " pin dispatch")
    check(display["icon"]["id"], icon, pos + " advancement icon")
    check(record["icon"], icon, pos + " FTB icon")
    lang, ftb = record["lang"], record["ftb"]
    for field in ("title", "description"):
        translation = display[field]["translate"]
        check(translation, f"advancement.absmod.{key}.{field}", pos + " translation")
        check(bool(lang[translation].strip()), True, pos + " " + translation)
    title = lang[display["title"]["translate"]]
    check(ftb[f"quest.{uid}.title"], title, pos + " title")
    short = title.split(" · ")[-1]
    if locale == "en_us" and key == "mineral_step.complete":
        short = short.removeprefix("Across ")
    check(lang[f"journey.absmod.{key}.name"], short, pos + " journal name")
    for translation in (f"journey.absmod.{key}.action", f"journey.absmod.tabs.title.{group + 11}"):
        check(bool(lang[translation].strip()), True, pos + " " + translation)
    english = locale == "en_us"
    body = lang[f"guide.absmod.page.{page}"]
    heading, _, instructions = body.partition("\n")
    check(heading, (en if english else zh).split("|")[row], pos + " heading")
    check(bool(instructions.strip()), True, pos + " guide instructions")
    description = "\n".join(ftb[f"quest.{uid}.quest_desc"])
    links = references(description, locale)
    check(links, (EN_LINKS if english else LINKS).get(page, str(page)), pos + " FTB links")
    if page in ACTION_HINT:
        check(ACTION_HINT[page][english] in description, True, pos + " instruction")
    return "direct" if str(page) in re.findall(r"\d+", links) else "prerequisite" if links else "unlinked"


def verify(root, jar):
    quests = root / "quest-packs/ftb-1.21.1/config/ftbquests/quests"
    port = root / "1.21.1NeoForge/src/main"
    chapter = json.loads((quests / "chapters/absmod_progression.snbt").read_bytes())["quests"]
    documented = documented_rows(root)
    rows, routes = java_rows(root / "common/src/minecraft1211/java/com/abyssredemption/absmod/commission")
    if jar:
        packaged = packaged_rows(jar)
        check(len(packaged), len(rows), "packaged JourneyLog row count")
        for index, row in enumerate(rows[66:], 66):
            check(packaged[index], row, f"packaged JourneyLog row {index}")
    totals = Counter()
    rejected = 0
    with ZipFile(jar) if jar else nullcontext() as archive:
        for locale in ("zh_cn", "en_us"):
            ftb = json.loads((quests / f"lang/{locale}.snbt").read_bytes())
            lang = json.loads((port / f"language/{locale}.json").read_bytes())
            if archive:
                released = json.loads(archive.read(f"assets/absmod/lang/{locale}.json"))
                for key, value in lang.items():
                    if key.startswith(("guide.absmod.page.", "journey.absmod.", "advancement.absmod.")):
                        check(released[key], value, locale + " packaged " + key)
            for offset, suffix in enumerate(QUEST_IDS):
                uid = f"56D0715C110000{suffix:02X}"
                matches = [q for q in chapter if q["id"] == uid]
                check(len(matches), 1, uid + " chapter occurrences")
                quest = matches[0]
                check(len(quest["tasks"]), 1, uid + " personal task count")
                task = quest["tasks"][0]
                check(task["id"], "56D0715C220000" + uid[-2:], uid + " task ID")
                check(task["type"], "advancement", uid + " personal task type")
                entry = rows[66 + offset]
                page, objective = documented[uid[-2:]]
                check(page, 173 + offset, uid + " documented page")
                # The first three tables describe actions. Later ones give the path or its last segment.
                if page >= 191:
                    check(objective, entry[0] if "/" in objective else entry[0].split("/")[-1],
                          uid + " documented objective")
                check(sum(item[0] == entry[0] for item in rows), 1, uid + " personal entries")
                filename = f"data/absmod/advancement/progression/{entry[0]}.json"
                advancement = json.loads((port / "resources" / filename).read_bytes())
                if archive:
                    check(json.loads(archive.read(filename)), advancement, uid + " packaged advancement")
                record = dict(uid=uid, page=page, locale=locale, entry=entry, ftb=ftb, lang=lang,
                              routes=routes.get(entry[0].replace("/", ".")), icon=quest["icon"]["id"],
                              display=advancement["display"], advancement=task["advancement"])
                totals[validate(record)] += 1
                if uid.endswith(("C4", "E2")):
                    rejected += negative_controls(record)
    check(rejected, 16, "negative controls")
    check(totals["direct"], 2 * len(QUEST_IDS), "Expected every new description to include its target page")
    print(f"JOURNEY_INTEGRITY_PASS quests={len(QUEST_IDS)} documented={len(documented)} locales=2 journal=173-256 pin_routes={len(QUEST_IDS)} "
          f"direct={totals['direct']} prerequisite={totals['prerequisite']} "
          f"unlinked={totals['unlinked']} rejected={rejected} jar={bool(jar)}")


def negative_controls(original):
    # Change a valid reference to a different, valid objective. Test both ID orders.
    page, uid = original["page"], original["uid"]
    other = "ore_charms/gather" if page == 222 else "spring_tray/chime"
    rejected = 0
    for kind in ("FTB links", "personal ID", "heading", "pin dispatch"):
        record = deepcopy(original)
        if kind == "FTB links":
            lines = record["ftb"][f"quest.{uid}.quest_desc"]
            lines[:] = [line.replace(str(page), str(page + 1)) for line in lines]
        elif kind == "personal ID":
            record["advancement"] = "absmod:progression/" + other
        elif kind == "heading":
            record["lang"][f"guide.absmod.page.{page}"] = record["lang"][f"guide.absmod.page.{page + 1}"]
        else:
            record["routes"] = ["ReserveHints"]
        try:
            validate(record)
        except ValueError as error:
            if f"p.{page} " + kind + ":" not in str(error):
                raise
            rejected += 1
        else:
            raise ValueError(f"{record['locale']} {uid} accepted wrong {kind}")
    return rejected


if __name__ == "__main__":
    parser = ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=Path.cwd())
    parser.add_argument("--jar", type=Path)
    args = parser.parse_args()
    verify(args.root.resolve(), args.jar)
