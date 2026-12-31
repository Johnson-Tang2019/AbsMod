"""Export one offline, bilingual solo guide from the release JAR and the matching FTB pack."""

from argparse import ArgumentParser
from base64 import b64encode
from collections import Counter
from graphlib import TopologicalSorter
from hashlib import sha256
import json
from pathlib import Path
import sys
from zipfile import ZipFile


ROOT = Path(__file__).resolve().parents[2]
sys.path.insert(0, str(ROOT / "tools"))
from field.guide_links import expected_entries
from quests.prepare_update import MAIN, QUESTS, check, read_table


LANGS = ("zh_cn", "en_us")
STOPS = (1, 2, 63, 64, 89, 10, 107, 129, 167, 173, 179, 197, 203, 185, 191, 209, 215, 221,
         147, 148, 227, 239, 233, 245, 251, 256)
RELEASE = ROOT / "docs" / "RELEASE_1211.json"


# Preserve the existing external registry keys while giving the quest targets readable labels.
LABELS = {
    "minecraft:glass_bottle": ("玻璃瓶", "Glass Bottle"),
    "minecraft:honey_bottle": ("蜂蜜瓶", "Honey Bottle"),
    "minecraft:sugar": ("糖", "Sugar"),
    "minecraft:experience_bottle": ("附魔之瓶", "Bottle o' Enchanting"),
    "minecraft:firework_rocket": ("烟花火箭", "Firework Rocket"),
    "minecraft:zombie": ("僵尸", "Zombie"),
    "minecraft:golden_apple": ("金苹果", "Golden Apple"),
    "minecraft:blaze": ("烈焰人", "Blaze"),
    "minecraft:respawn_anchor": ("重生锚", "Respawn Anchor"),
    "minecraft:end_stone": ("末地石", "End Stone"),
    "minecraft:ender_pearl": ("末影珍珠", "Ender Pearl"),
    "minecraft:overworld": ("主世界", "Overworld"),
    "abyssredemptiondaomod:cultivation_guide_book": ("《道途指南》", "Cultivation Guide"),
    "abyssredemptiondaomod:putuan": ("草编蒲团", "Straw Prayer Mat"),
    "abyssredemptiondaomod:lingzhi_plant": ("灵植", "Spirit Herb"),
    "abyssredemptiondaomod:lingshi_ore": ("灵矿", "Spirit Ore"),
    "abyssredemptiondaomod:wenling_dagger": ("问灵短剑", "Spirit Dagger"),
    "abyssredemptiondaomod:dan": ("丹", "Pill"),
    "abyssredemptiondaomod:soul_sword": ("玄天灵剑", "Soul Sword"),
    "abyssredemptiondaomod:geshi_zhimen": ("隔世之门", "World-Severing Gate"),
    "abyssredemptiondaomod:lingxu": ("灵虚界", "Spirit-Void Realm"),
    "abyssredemptiondaomod:hantie_kuang": ("寒铁矿", "Cold Iron Ore"),
    "abyssredemptiondaomod:lihuo_chijin": ("离火赤金", "Flame Gold"),
    "abyssredemptiondaomod:gengjin_shenkuang": ("庚金神矿", "Divine Metal Ore"),
    "abyssredemptiondaomod:daoling_yu": ("导灵玉", "Spirit Jade"),
    "abyssredemptiondaomod:xukong_jing": ("虚空晶", "Void Crystal"),
    "abyssredemptiondaomod:ancient_bloodline_challenge": ("荒古纪元战帖", "Ancient Bloodline Challenge"),
    "abyssredemptiondaomod:diluoyuan": ("帝落渊", "Emperorfall Abyss"),
    "abyssredemptiondaomod:xianyu": ("永恒仙域", "Eternal Immortal Realm"),
    "abyssredemptiondaomod:jianyi_cao": ("剑意草", "Sword Intent Grass"),
    "abyssredemptiondaomod:zuixian_tao": ("醉仙桃", "Immortal Peach"),
    "abyssredemptiondaomod:kurong_shen": ("枯荣参", "Wither-Bloom Ginseng"),
    "abyssredemptiondaomod:qianji_yin": ("牵机引", "Thread of Fate"),
    "abyssredemptiondaomod:rakshasa_cultist": ("罗刹魔徒", "Rakshasa Cultist"),
}


def objective(task, advancements, languages):
    kind = task["type"]
    if kind == "advancement":
        key = task["advancement"]
        if key == "abyssredemptiondaomod:join_sect":
            check(task["criterion"] == "joined", "Unexpected membership condition")
            return ["正式加入一个宗门", "Join one sect"], key
        check(not task["criterion"] and key in advancements, "Unknown advancement " + key)
        entry = advancements[key]
        if key == "absmod:progression/root":
            condition = entry["criteria"]["complete"]
            check(condition["trigger"] == "minecraft:inventory_changed" and
                  entry["requirements"] == [["complete"]] and
                  condition["conditions"] == {"items": [{"items": [
                      "minecraft:amethyst_shard", "minecraft:crying_obsidian", "absmod:field_guide"
                  ]}]}, "First quest alternatives changed")
            return ["取得观察手册、紫水晶碎片或哭泣的黑曜石，任选一种。书和生鳕鱼就能合成手册。",
                    "Obtain the Field Guide, an Amethyst Shard or Crying Obsidian. A book and raw cod make the guide."], key
        if "display" not in entry:
            return ["达成下方目标，由游戏记录隐藏进度。", "Complete the objective below for a hidden advancement."], key
        title = entry["display"]["title"]["translate"]
        return ["进度 · " + languages[0][title], "Advancement · " + languages[1][title]], key
    if kind == "item":
        check(task["item"]["count"] == 1, "Unexpected display stack in " + task["id"])
        key, number, verbs = task["item"]["id"], task.get("count", 1), ("收集", "Collect")
    elif kind == "kill":
        key, number, verbs = task["entity"], task["value"], ("击杀", "Defeat")
    elif kind == "dimension":
        key = task["dimension"]
        zh, en = LABELS[key]
        return ["进入" + zh, "Enter the " + en], key
    else:
        raise ValueError("Unknown task type " + kind)
    check(type(number) is int and number > 0, "Invalid objective count in " + task["id"])
    return [f"{verb} {label} × {number}" for verb, label in zip(verbs, LABELS[key])], key


def supper_menu(archive, advancements, languages):
    """Read the per-bottle shopping list and the four independent menu entries from the release."""
    def translated(key):
        return [lang[key] for lang in languages]

    def item_name(key):
        return translated("item." + key.replace(":", ".")) if key.startswith("absmod:") else LABELS[key]

    menu = advancements["absmod:progression/spring_supper/menu"]
    pairs = {fish + "_" + drink for fish in ("cod", "salmon") for drink in ("tea", "cordial")}
    check(set(menu["criteria"]) == pairs and
          sorted(menu["requirements"]) == [[pair] for pair in sorted(pairs)], "Expected four separate supper pairings")
    drinks = []
    for drink, item, benefit in (("tea", "blossom_tea", "fire"), ("cordial", "dew_cherry_cordial", "swim")):
        recipe = json.loads(archive.read(f"data/absmod/recipe/{item}.json"))
        result = recipe["result"]
        check(recipe["type"] == "minecraft:crafting_shapeless" and result["id"] == "absmod:" + item and
              result.get("count", 1) == 1, "Expected a single shapeless drink " + item)
        counts = Counter(part["item"] for part in recipe["ingredients"])
        drinks.append(dict(name=item_name(result["id"]), effect=translated("supper.absmod.ui." + benefit),
                           materials=[(item_name(key), n) for key, n in counts.items()],
                           pairs=[translated(f"supper.absmod.ui.{fish}_{drink}") for fish in ("cod", "salmon")]))
    return drinks


def collect(jar):
    release = json.loads(RELEASE.read_bytes())
    check(sha256(jar.read_bytes()).hexdigest() == release["sha256"], "The selected JAR differs from RELEASE_1211")
    with ZipFile(jar) as archive:
        languages = [json.loads(archive.read(f"assets/absmod/lang/{locale}.json")) for locale in LANGS]
        emblem = b64encode(archive.read("assets/absmod/textures/item/dawn_opal.png")).decode("ascii")
        prefix = "data/absmod/advancement/"
        advancements = {"absmod:" + path[len(prefix):-5]: json.loads(archive.read(path))
                        for path in archive.namelist() if path.startswith(prefix) and path.endswith(".json")}
        supper = supper_menu(archive, advancements, languages)
    pages = []
    for page in range(1, 257):
        titles, paragraphs = [], []
        for lang in languages:
            title, *body = lang[f"guide.absmod.page.{page}"].splitlines()
            if not body:
                # Eighteen original pages are a single paragraph with no separate title.
                body = [title]
                title = ("手册第 " + str(page) + " 页" if not titles else "Guide page " + str(page))
            check(title and any(body), f"Incomplete page {page}")
            titles.append(title)
            paragraphs.append(body)
        pages.append(dict(id=f"p{page}", page=page, title=titles, body=paragraphs, links=[]))
    tables = [read_table(QUESTS / "lang" / f"{locale}.snbt") for locale in LANGS]
    assignments = {"56D0715C110000" + suffix: (page, "absmod:progression/" + name)
                   for name, page, suffix in expected_entries()}
    chapters = []
    records = {}
    for path in sorted((QUESTS / "chapters").glob("*.snbt"), key=lambda p: (p.name != MAIN, p.name)):
        chapter = read_table(path)
        number = len(chapters)
        chapters.append([t["chapter." + chapter["id"] + ".title"] for t in tables])
        for quest in chapter["quests"]:
            key = quest["id"]
            uid = "q" + key
            check(uid not in records, "Duplicate quest " + key)
            title = [t[f"quest.{key}.title"] for t in tables]
            body = [t[f"quest.{key}.quest_desc"] for t in tables]
            check(all(title) and all(isinstance(lines, list) and any(lines) for lines in body), "Empty text " + key)
            links = ["q" + ref for ref in quest.get("dependencies", [])]
            record = dict(id=uid, title=title, body=body, chapter=number, deps=links, following=[])
            rule = quest.get("dependency_requirement", "all_completed")
            check(rule in {"all_completed", "one_completed"}, "Unknown prerequisites " + key)
            record["chooseOne"] = rule == "one_completed"
            record["targets"] = [objective(t, advancements, languages) for t in quest["tasks"]]
            check(record["targets"], "No objective " + key)
            prizes = quest.get("rewards", [])
            check(all(t["type"] == "xp_levels" and t["xp_levels"] > 0 for t in prizes), "Unknown reward " + key)
            record["levels"] = sum(t["xp_levels"] for t in prizes)
            if key in assignments:
                page, advancement = assignments[key]
                check(quest["tasks"][0].get("advancement") == advancement, "Wrong destination " + key)
                record["guide"] = "p" + str(page)
                pages[page - 1]["links"].append(uid)
            records[uid] = record
    for record in records.values():
        for dep in record["deps"]:
            records[dep]["following"].append(record["id"])
    graph = {uid: row["deps"] for uid, row in records.items()}
    check(len(list(TopologicalSorter(graph).static_order())) == len(records) == 396, "Unexpected quest count")
    check(sum(len(links) for links in graph.values()) == 218, "Unexpected dependency count")
    check(sum(len(page["links"]) for page in pages) == len(assignments) == 150, "Missing personal stamp")
    check(sum(row["chapter"] == 0 for row in records.values()) == release["main_quests"], "Wrong main chapter")
    check(sum(len(row["targets"]) for row in records.values()) == 400, "Missing objectives")
    return dict(version=release["version"], hash=release["sha256"], chapters=chapters, pages=pages,
                stops=["p" + str(n) for n in STOPS], quests=list(records.values()), supper=supper), emblem


def render(jar):
    return render_collected(*collect(jar))


def render_collected(data, emblem):
    template = Path(__file__).with_suffix(".html").read_text(encoding="utf-8")
    text = json.dumps(data, ensure_ascii=False, separators=(",", ":")).replace("<", "\\u003c")
    check(template.count("@@DATA@@") == template.count("@@EMBLEM@@") == 1, "Unexpected template")
    return template.replace("@@EMBLEM@@", emblem).replace("@@DATA@@", text).encode("utf-8")


def main():
    parser = ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path)
    parser.add_argument("--output", type=Path)
    parser.add_argument("--verify", action="store_true", help="Compare to the existing file without updating it")
    args = parser.parse_args()
    release = json.loads(RELEASE.read_bytes())
    jar = args.jar or ROOT / "1.21.1NeoForge/build/libs" / release["file"]
    target = args.output or ROOT / "build" / f"solo-guide-{release['version']}.html"
    expected = render(jar)
    if not args.verify:
        target.parent.mkdir(exist_ok=True, parents=True)
        with target.open("xb") as stream:
            stream.write(expected)
    check(expected == target.read_bytes(), "Offline guide is out of date")
    print("SOLO_GUIDE_OK", target, "languages=2 pages=256 quests=396 targets=400 edges=218 links=150",
          sha256(expected).hexdigest())


if __name__ == "__main__":
    main()
