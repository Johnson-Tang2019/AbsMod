"""Audit recipe discovery and guide links without launching Minecraft.

Use --jar release.jar to inspect the shipped resources and javac bytecode with JDK 21 javap.
For pre-build review, layer --overlay build/season28/ready --overlay build/season29/ready
over the 0.27 JAR. That mode checks source declarations, not the packaged classes.
"""
import argparse
from collections import Counter, defaultdict
from copy import deepcopy
from hashlib import sha256
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
from zipfile import BadZipFile, ZipFile


BASE = "com/abyssredemption/absmod/"
LANGS = ("zh_cn", "en_us")
SHAPED, LOOSE = "minecraft:crafting_shaped", "minecraft:crafting_shapeless"
BOW, TACZ = "absmod:blossom_bow_crafting", "tacz:gun_smith_table_crafting"
BLADES = {"meow_blade": "absmod:meow_blade_crafting", "dark_meow_blade": "absmod:dark_blade_crafting"}
BENCH = {"arsenal/blossom_gun": ("gun", 1), "arsenal/petal_charge": ("ammo", 64)}
TYPES = {SHAPED: 19, LOOSE: 52, BOW: 1, TACZ: 2, "minecraft:smelting": 8, "minecraft:blasting": 8,
         "absmod:rose_upgrade": 42, "minecraft:smithing_transform": 48, **dict.fromkeys(BLADES.values(), 1)}
# Each tuple is an AND across inventory predicates. A nested list is an OR within one predicate.
NEW = {
    "field_guide": (["minecraft:book", "minecraft:cod"],),
    "resonance_heart": ("minecraft:amethyst_shard",),
    "cherry_crystal": ("absmod:fragrant_cherry_blossom",),
    "cherry_axe": ("absmod:cherry_crystal",),
    "incense_base": ("minecraft:honeycomb",),
    "incense_diffuser": ("absmod:cherry_crystal",),
    **{key + "_incense": ("absmod:incense_base", flower) for key, flower in {
        "cherry": "absmod:fragrant_cherry_blossom", "rose": "minecraft:rose_bush",
        "sun": "minecraft:dandelion", "meadow": "minecraft:oxeye_daisy",
        "twilight": "minecraft:cornflower", "tide": "minecraft:blue_orchid"}.items()},
    **{ore + "_" + kind: ("absmod:" + ore,) for kind in ("smelting", "blasting")
       for ore in ("cherry_ore", "raw_rose_gold", "rose_gold_ore")},
}
# Keep the public route order and one-based book targets independent from the inspected code.
ROUTES = {
    "start": "guide:1 materials:2 crystal:77 orders:113 estimate:117 list:159",
    "blade": "forge:2 drill:141 spirit:10 resonance:3 mirror:60 palette:160",
    "arsenal": "bow:63 staff:64 smith:65 dusk:66 gun:89 gun_upgrade:92",
    "trials": "temper:107 spirit_points:108 art:110 record:161 relay:166 hare:147",
    "survey": "lens:129 opal:130 camp:131 silver:132 tide:135 patrol:153",
    "cats": "tame:13 pair:15 collection:25 bell:28 nest:27 outing:123",
    "home": "harvest:70 cordial:71 sweets:72 table:55 tea:56 spring:73",
    "expedition": "track:101 listen:102 echo:119 optional:104 close:105 ranged:106",
}
CARDS = {
    "guide": "field_guide", "crystal": "cherry_crystal", "estimate": "resonance_heart",
    "resonance": "resonance_heart", "mirror": "heart_mirror", "palette": "aurora_geode",
    "bow": "blossom_bow", "staff": "blossom_staff", "temper": "resonance_heart",
    "lens": "vein_lens", "camp": "rose_wayfinder", "patrol": "cherry_blossom_lantern",
    "collection": "field_guide", "bell": "bond_bell", "nest": "cat_nest", "outing": "gentle_brush",
    "cordial": "dew_cherry_cordial", "sweets": "cherry_tart", "table": "cherry_tea_table",
    "tea": "milkshake_tray", "spring": "blossom_spring_stone",
}
SECOND = "blossom_dumplings"
# Review the occupied cells as well as the serializer. A well-formed two-column brush
# padded to three columns can otherwise silently move materials in the guide.
CARD_SHAPES = {
    "heart_mirror": (" A ", "GPG", " O "), "cherry_blossom_lantern": (" C ", "PLP", " W "),
    "bond_bell": ("CDC", "CAC", " S "), "cat_nest": ("S S", "WWW", "PPP"),
    "gentle_brush": ("PW", " S", " T"), "cherry_tea_table": ("SSS", "FBF"),
    "milkshake_tray": ("P P", "WAW", "PPP"), "blossom_spring_stone": (" F ", "CHC", " C "),
}
CARD_SLOTS = {
    "field_guide": 2, "cherry_crystal": 4, "resonance_heart": 6, "aurora_geode": 6,
    "blossom_bow": 4, "blossom_staff": 4, "vein_lens": 4, "rose_wayfinder": 3,
    "dew_cherry_cordial": 4, "cherry_tart": 5, SECOND: 4,
}
ROUTE_UI = ("choose_topic here_saved shortcut missing page choose_step keys_topic range themes here "
            "summary open keys_step short").split()
CARD_UI = ("open shortcut prompt title back previous next return_key locked locked_hint missing missing_hint "
           "unsupported unsupported_hint expired expired_hint shaped shapeless inventory enough short filled "
           "one legend variants hover readonly bow").split()
# Vanilla item references used by these recipes and guide icons. External registry contents need a live modpack.
VANILLA = set("""amethyst_block amethyst_shard ancient_debris barrel blaze_rod blue_orchid book bow calcite
campfire chain charcoal cherry_fence cherry_leaves cherry_planks cherry_sapling cherry_slab chorus_fruit
clock cod compass copper_block copper_ingot cornflower crying_obsidian dandelion diamond diamond_axe
diamond_boots diamond_chestplate diamond_helmet diamond_hoe diamond_leggings diamond_pickaxe diamond_shovel
diamond_sword echo_shard egg enchanted_book ender_pearl feather fern glass glass_bottle glass_pane
glowstone_dust gold_block gold_ingot gold_nugget golden_carrot honey_bottle honeycomb iron_axe iron_block
iron_boots iron_chestplate iron_helmet iron_hoe iron_ingot iron_leggings iron_pickaxe iron_shovel item_frame
lantern leather light_blue_dye magenta_wool magma_cream map milk_bucket nautilus_shell nether_star
netherite_ingot obsidian oxeye_daisy paper phantom_membrane pink_dye pink_petals pink_stained_glass
pink_wool prismarine_crystals rabbit_foot rabbit_hide redstone rose_bush salmon sculk_catalyst smithing_table
snowball stick string sugar sweet_berries target torch wheat white_wool wither_skeleton_skull""".split())


def check(ok, message):
    if not ok:
        raise ValueError(message)


def parse(data, name):
    def pairs(entries):
        result = {}
        for key, value in entries:
            check(key not in result, f"duplicate JSON key {key}")
            result[key] = value
        return result

    try:
        value = json.loads(data.decode("utf-8"), object_pairs_hook=pairs,
                           parse_constant=lambda v: check(False, f"non-JSON number {v}"))
        check(type(value) is dict, "expected JSON object")
        return value
    except ValueError as exc:
        raise ValueError(f"{name}: {exc}") from exc


def load(jar, overlays):
    docs, names = {}, set()
    with ZipFile(jar) as z:
        for name in z.namelist():
            if name.endswith("/"):
                continue
            check(name not in names, f"duplicate JAR path {name}")
            names.add(name)
            if name.endswith(".json") and name.startswith(("data/absmod/recipe/", "data/absmod/advancement/",
                                                            "assets/absmod/lang/")):
                docs[name] = parse(z.read(name), name)
    sources = {}
    for root in overlays:
        main = root / "1.21.1NeoForge/src/main"
        check(main.is_dir(), f"missing overlay source root {main}")
        for locale in LANGS:
            path = main / f"language/{locale}.json"
            if path.exists():
                docs[f"assets/absmod/lang/{locale}.json"].update(parse(path.read_bytes(), path))
        for folder in ("recipe", "advancement"):
            for path in (main / "resources/data/absmod" / folder).rglob("*.json"):
                docs[path.relative_to(main / "resources").as_posix()] = parse(path.read_bytes(), path)
        for code, prefix in ((root / "common/src/minecraft1211/java", "client/"),
                             (main / "java", "neoforge/client/")):
            for path in (code / BASE / prefix).glob("Guide*.java"):
                sources[path.stem] = path.read_text(encoding="utf-8")
    def table(folder):
        prefix = "data/absmod/" + folder + "/"
        return {k[len(prefix):-5]: v for k, v in docs.items() if k.startswith(prefix)}
    return {"names": names, "recipes": table("recipe"), "adv": table("advancement"),
            "languages": {l: docs[f"assets/absmod/lang/{l}.json"] for l in LANGS}}, sources


def check_item(data, path, item, mod=None):
    check(isinstance(item, str) and re.fullmatch(r"[a-z0-9_]+:[a-z0-9_]+", item), f"{path}: invalid ID {item}")
    namespace, name = item.split(":")
    if namespace == "minecraft":
        check(name in VANILLA, f"{path}: unexpected vanilla item {name}")
    elif namespace == "absmod":
        check(f"assets/absmod/models/item/{name}.json" in data["names"], f"{path}: missing model {item}")
        for locale, lang in data["languages"].items():
            check(any(lang.get(f"{kind}.absmod.{name}", "").strip() for kind in ("item", "block")),
                  f"{path}: missing {locale} item name {item}")
    else:
        check(namespace == mod, f"{path}: unguarded item {item}")


def gate(doc):
    conditions = doc.get("neoforge:conditions")
    if conditions is None:
        return None
    check(isinstance(conditions, list) and len(conditions) == 1 and conditions[0]["type"] == "neoforge:mod_loaded",
          f"unexpected condition {conditions}")
    return conditions[0]["modid"]


def inspect_recipe(data, key, recipe):
    kind, mod = recipe["type"], gate(recipe)
    if key in BLADES:
        check(recipe == {"type": BLADES[key]}, f"{key}: special blade recipe changed")
        return set()
    if key in BENCH:
        category, count = BENCH[key]
        item = key.split("/")[-1]
        result = recipe["result"]
        check(kind == TACZ and mod == "tacz" and result["type"] == category and result["id"] == "absmod:" + item
              and result.get("count", 1) == count, f"{key}: invalid optional bench recipe")
        check(f"data/absmod/index/{'guns' if category == 'gun' else 'ammo'}/{item}.json" in data["names"],
              f"{key}: missing TaCZ index")
        check(recipe["materials"], f"{key}: no materials")
        for part in recipe["materials"]:
            check(type(part["count"]) is int and part["count"] > 0, f"{key}: invalid material count")
            check_item(data, key, part["item"]["item"])
        return set()
    if kind == "absmod:rose_upgrade":
        for field in ("base", "result"):
            check_item(data, key, recipe[field], mod)
        return set()
    if kind == SHAPED:
        pattern, symbols = recipe["pattern"], recipe["key"]
        check(type(pattern) is list and 1 <= len(pattern) <= 3 and all(type(row) is str for row in pattern)
              and 1 <= len(pattern[0]) <= 3 and len(set(map(len, pattern))) == 1, f"{key}: non-rectangular grid")
        check(set("".join(pattern)) - {" "} == set(symbols) and " " not in symbols and symbols,
              f"{key}: missing or unused pattern symbols")
        ingredients = list(symbols.values())
    elif kind in (LOOSE, BOW):
        ingredients = recipe["ingredients"]
        check(type(ingredients) is list and 1 <= len(ingredients) <= 9, f"{key}: invalid grid size")
    elif kind in ("minecraft:smelting", "minecraft:blasting"):
        check(type(recipe["cookingtime"]) is int and recipe["cookingtime"] > 0
              and type(recipe["experience"]) in (float, int) and recipe["experience"] >= 0,
              f"{key}: bad cooking values")
        ingredients = [recipe["ingredient"]]
    else:
        check(kind == "minecraft:smithing_transform", f"{key}: unexpected serializer {kind}")
        ingredients = [recipe[k] for k in ("template", "base", "addition")]
    refs = set()
    for entry in ingredients:
        if entry == {"tag": "minecraft:planks"}:
            continue
        check(type(entry) is dict and set(entry) == {"item"}, f"{key}: unexpected ingredient {entry}")
        check_item(data, key, entry["item"], mod)
        refs.add(entry["item"])
    result = recipe["result"]
    check_item(data, key, result["id"], mod)
    count = result.get("count", 1)
    check(type(count) is int and 1 <= count <= 99, f"{key}: invalid result count")
    return refs


def inspect_discovery(key, recipe, refs, adv):
    rid = "absmod:" + key
    spec = NEW[key]
    expected = {
        "parent": "minecraft:recipes/root",
        "criteria": {
            "found_material": {"trigger": "minecraft:inventory_changed",
                               "conditions": {"items": [{"items": value} for value in spec]}},
            "has_the_recipe": {"trigger": "minecraft:recipe_unlocked", "conditions": {"recipe": rid}},
        },
        "requirements": [["found_material", "has_the_recipe"]],
        "rewards": {"recipes": [rid]},
    }
    check(adv == expected, f"{key}: wrong hidden discovery, AND/OR group, material, reward or same-ID fallback")
    materials = {value for term in spec for value in ([term] if type(term) is str else term)}
    check(materials <= refs, f"{key}: discovery references absent ingredients {materials - refs}")
    result = rid
    if key.endswith(("_smelting", "_blasting")):
        kind = "minecraft:" + key.rsplit("_", 1)[1]
        result = "absmod:" + ("cherry_crystal" if key.startswith("cherry_") else "rose_gold_ingot")
    else:
        kind = SHAPED if key in ("cherry_axe", "incense_diffuser") else LOOSE
    check(recipe["type"] == kind and recipe["result"]["id"] == result
          and recipe["result"].get("count", 1) == (3 if key == "incense_base" else 1),
          f"{key}: wrong station or result")
    if key in ("field_guide", "resonance_heart"):
        amounts = Counter(x["item"] for x in recipe["ingredients"])
        wanted = ({"minecraft:book": 1, "minecraft:cod": 1} if key == "field_guide" else
                  {"minecraft:amethyst_shard": 4, "minecraft:gold_ingot": 1, "minecraft:pink_dye": 1})
        check(amounts == wanted, f"{key}: recipe disagrees with handbook materials")


def graph(data):
    recipes, advances = data["recipes"], data["adv"]
    check(Counter(r["type"] for r in recipes.values()) == TYPES, "serializer counts differ from the 182-recipe baseline")
    links = defaultdict(list)
    for path, doc in advances.items():
        rewards = doc.get("rewards", {}).get("recipes", [])
        check(type(rewards) is list, f"{path}: recipe rewards must be a list")
        for rid in rewards:
            key = rid.removeprefix("absmod:")
            check(rid.startswith("absmod:") and key in recipes, f"{path}: dangling recipe {rid}")
            check(gate(doc) == gate(recipes[key]), f"{path}: optional gate mismatch for {rid}")
            links[key].append(path)
        for criterion in doc.get("criteria", {}).values():
            if criterion["trigger"] == "minecraft:recipe_unlocked":
                target = criterion["conditions"]["recipe"]
                check(target in rewards, f"{path}: cross-unlock via {target}")
    omissions = recipes.keys() - links.keys()
    check(omissions == BLADES.keys() | BENCH.keys(), f"missing or unexpected special exceptions {sorted(omissions)}")
    duplicates = {k: sorted(v) for k, v in links.items() if len(v) != 1}
    check(duplicates == {"cherry_tart": ["recipes/orchard_flowers", "recipes/orchard_fruit"]},
          f"unexpected reward overlap {duplicates}")
    check(Counter(gate(r) for r in recipes.values()) ==
          {None: 139, "farmersdelight": 8, "kaleidoscope_cookery": 33, "tacz": 2}, "optional gate counts")
    for key, recipe in recipes.items():
        try:
            refs = inspect_recipe(data, key, recipe)
            if key in NEW:
                inspect_discovery(key, recipe, refs, advances["recipes/" + key])
        except (KeyError, TypeError) as exc:
            raise ValueError(f"{key}: invalid recipe or discovery structure {exc}") from exc
    check(NEW.keys() <= recipes.keys(), "one or more new discovery recipes missing")
    check(BASE + "item/MeowBladeRecipe.class" in data["names"] and BASE + "growth/BlossomBowRecipe.class"
          in data["names"], "missing custom blade or bow serializer implementation")
    return {"recipes": len(recipes), "discoveries": len(NEW), "rewarded_ids": len(links),
            "reward_references": sum(map(len, links.values())), "shared": duplicates, "special": sorted(omissions)}


def sources_view(sources):
    source = sources["GuideRoutes"]
    tokens = re.findall(r'\b(route|step)\("(\w+)",\s*(?:(\d+),\s*)?"([a-z_:0-9]+)"', source)
    ids = sources["GuideRecipeCards"].split("ids(GuideRoutes.Step step)", 1)[1].split("default ->", 1)[0]
    entries = re.findall(r'case\s+(.*?)\s*->\s*List\.of\((.*?)\);', ids, re.S)
    keys = []
    for quoted, expression in entries:
        branch = re.findall(r'"(\w+)"', quoted)
        check(expression == ('step.iconId(), ResourceLocation.fromNamespaceAndPath("absmod", "blossom_dumplings")'
                              if branch == ["sweets"] else "step.iconId()"), f"unexpected card rule {quoted}")
        keys.extend(branch)
    for cls, needles in {
        "GuideIndexEvents": ["GLFW_KEY_R", "session.routes(book)"],
        "GuideIndexScreen": ["new GuideRouteScreen("],
        "GuideRouteScreen": ["GuideRecipeCards.ids(", "new GuideRecipeScreen(", "GLFW_KEY_C"],
        "GuideRecipeScreen": ["getRecipeManager().byKey(", "getRecipeBook().contains(", "GuideRecipeCards.read("],
    }.items():
        for needle in needles:
            check(needle in sources[cls], f"{cls}: missing link {needle}")
    return tokens, keys


def packaged_view(jar, tool):
    """Read only bytecode, never load or execute the supplied mod. Expect the JDK 21 javac layout."""
    exe = "javap.exe" if os.name == "nt" else "javap"
    paths = []
    if os.getenv("FIELD_JAVA"):
        paths.append(Path(os.environ["FIELD_JAVA"]).with_name(exe))
    if os.getenv("JAVA_HOME"):
        paths.append(Path(os.environ["JAVA_HOME"]) / "bin" / exe)
    if os.name == "nt":
        paths.append(Path("C:/Program Files/Java/jdk-21/bin/javap.exe"))
    tool = tool or next((path for path in paths if path.is_file()), None) or shutil.which("javap")
    check(tool, "JDK javap required for --jar (pass --javap or set FIELD_JAVA or JAVA_HOME)")
    classes = ("GuideRoutes", "GuideRecipeCards", "GuideRecipeScreen", "GuideRouteScreen",
               "GuideIndexScreen$Session", "GuideIndexEvents")
    paths = [(BASE + ("neoforge/" if c == "GuideIndexEvents" else "") + "client/" + c).replace("/", ".")
             for c in classes]
    command = [str(tool), "-c", "-p", "-classpath", str(jar.resolve()), *paths]
    process = subprocess.run(command, capture_output=True, encoding="utf-8", errors="replace", timeout=40)
    check(process.returncode == 0, f"javap failed: {process.stderr.strip()}")
    sections = re.findall(r'(?ms)^.*?\bclass (com\.abyssredemption\.absmod\.[\w.$]+)[^{]*\{(.*?)^\}', process.stdout)
    code = {name.rsplit(".", 1)[-1]: body for name, body in sections}
    check(set(code) == set(classes), f"missing disassembly for {set(classes) - set(code)}")
    for cls, needles in {
        "GuideIndexEvents": ["GuideIndexScreen$Session.routes:"],
        "GuideIndexScreen$Session": ["GuideRouteScreen."],
        "GuideRouteScreen": ["GuideRecipeCards.ids:", "GuideRecipeScreen."],
        "GuideRecipeScreen": ["getRecipeManager:", ".byKey:", "getRecipeBook:", ".contains:",
                              "GuideRecipeCards.read:"],
    }.items():
        for needle in needles:
            check(needle in code[cls], f"{cls}: missing call to {needle}")
    # javac emits route keys and step keys as constant pairs, with the page number between step and icon.
    init = code["GuideRoutes"].split("static {};", 1)[1]
    pattern = r"// String (\w+)\s+(\d+:\s+(?:iconst_|[bs]ipush\s+)(\d+)\s+)?\d+:\s+ldc(?:_w)?\s+#\d+\s+// String ([a-z0-9_:]+)"
    tokens = [("step" if page else "route", key, page, icon)
              for key, _, page, icon in re.findall(pattern, init)]
    # Windows javap can leave blank lines between switch cases. Only the next
    # two-space member declaration terminates a method, not a blank line.
    ids = re.split(r"(?m)^  \S", code["GuideRecipeCards"].split(" ids(", 1)[1], maxsplit=1)[0]
    values = re.findall(r"// String (\w+)", ids)
    check(values.count("absmod") == 2 and values.count(SECOND) == 1
          and "fromNamespaceAndPath:" in ids and "List.of:(Ljava/lang/Object;Ljava/lang/Object;)" in ids,
          "missing namespace guard or second sweets card")
    return tokens, [k for k in values if k not in ("absmod", SECOND)]


def guide(data, tokens, cards):
    actual, icons = {}, {}
    for kind, key, page, icon in tokens:
        check_item(data, key, icon)
        if kind == "route":
            check(not page and key not in actual, f"invalid route {key}")
            group = actual[key] = []
        else:
            check(actual and key not in icons, f"misplaced or repeated step {key}")
            group.append(f"{key}:{page}")
            icons[key] = icon
    check(list(actual) == list(ROUTES), f"route order {list(actual)}")
    for key, rows in actual.items():
        check(rows == ROUTES[key].split(), f"{key}: step or page mismatch {rows}")
    check(Counter(cards) == Counter(CARDS.keys()), f"wrong set of recipe buttons {cards}")
    for key, expected in CARDS.items():
        check(icons[key] == "absmod:" + expected, f"{key}: icon points to wrong recipe {icons[key]}")
    for key in set(CARDS.values()) | {SECOND}:
        recipe = data["recipes"][key]
        expected_type = BOW if key == "blossom_bow" else SHAPED if key in CARD_SHAPES else LOOSE
        check(recipe["type"] == expected_type and gate(recipe) is None and recipe["result"]["id"] == "absmod:" + key
              and recipe["result"].get("count", 1) == 1,
              f"{key}: card cannot display this type, dependency or output")
        if key in CARD_SHAPES:
            check(tuple(recipe["pattern"]) == CARD_SHAPES[key], f"{key}: guide rows or empty cells changed")
        else:
            check(len(recipe["ingredients"]) == CARD_SLOTS[key], f"{key}: expected {CARD_SLOTS[key]} filled slots")
    check(data["recipes"]["cat_nest"]["key"]["P"] == {"tag": "minecraft:planks"},
          "cat_nest: lost plank alternatives")
    ui = {"routes." + key for key in ROUTE_UI} | {"recipe." + key for key in CARD_UI}
    ui.update("routes.theme." + name for name in actual)
    ui.update("routes.step." + name + "." + suffix for name in icons for suffix in ("name", "hint"))
    slots = {"routes.keys_step": 1, "routes.keys_topic": 1, "routes.range": 3, "routes.page": 1,
             "routes.summary": 2, "recipe.shortcut": 1, "recipe.title": 1, "recipe.short": 1, "recipe.filled": 2}
    for locale, lang in data["languages"].items():
        for key in ui:
            value = lang.get("guide.absmod." + key, "")
            check(value.strip() and "\ufffd" not in value and ".absmod." not in value,
                  f"{locale}: missing translation {key}")
            check(value.count("%s") == slots.get(key, 0) and "%" not in value.replace("%s", ""),
                  f"{locale}: invalid format arguments {key}")
        for page in range(1, 167):
            value = lang.get(f"guide.absmod.page.{page}", "")
            check(value.strip() and "\ufffd" not in value, f"{locale}: missing guide page {page}")
        for page, signs in {1: ("Ctrl+R",), 2: ("钻石剑", "下界合金剑") if locale == "zh_cn" else
                            ("diamond sword", "netherite sword"), 89: ("TaCZ",), 90: ("95", "64"),
                            95: ("弹药" if locale == "zh_cn" else "Ammo",)}.items():
            check(all(s in lang[f"guide.absmod.page.{page}"] for s in signs),
                  f"{locale}: missing special recipe or route instructions p{page}")
    return {"topics": len(actual), "steps": len(icons), "recipe_buttons": len(cards), "cards": len(cards) + 1,
            "unique_cards": len(set(CARDS.values()) | {SECOND}), "ui_keys_per_language": len(ui)}


def negative_checks(data, tokens, keys):
    """Corrupt independent in-memory inputs. Nothing is written into the JAR or the worktree."""
    bad_data = {
        "swapped_furnace_fallback": lambda d: d["adv"]["recipes/cherry_ore_blasting"]["criteria"]
            ["has_the_recipe"]["conditions"].update(recipe="absmod:cherry_ore_smelting"),
        "both_triggers_required": lambda d: d["adv"]["recipes/field_guide"].update(
            requirements=[["found_material"], ["has_the_recipe"]]),
        "free_incense_unlock": lambda d: d["adv"]["recipes/rose_incense"]["criteria"]["found_material"]
            ["conditions"]["items"].pop(),
        "special_recipe_reward": lambda d: d["adv"]["recipes/field_guide"]["rewards"]["recipes"].append(
            "absmod:dark_meow_blade"),
        "unknown_reward": lambda d: d["adv"]["recipes/blossom_ways"]["rewards"]["recipes"].append(
            "absmod:missing"),
        "lost_optional_gate": lambda d: d["recipes"]["arsenal/petal_charge"].pop("neoforge:conditions"),
        "ragged_pattern": lambda d: d["recipes"]["gentle_brush"]["pattern"].__setitem__(1, "  S"),
        "shifted_empty_cell": lambda d: d["recipes"]["cat_nest"]["pattern"].__setitem__(0, "SS "),
        "missing_duplicate_material": lambda d: d["recipes"]["dew_cherry_cordial"]["ingredients"].pop(0),
        "too_many_slots": lambda d: d["recipes"]["vein_lens"]["ingredients"].extend(
            [{"item": "minecraft:book"}] * 6),
        "changed_card_result": lambda d: d["recipes"][SECOND]["result"].update(id="absmod:cherry_tart"),
        "missing_translation": lambda d: d["languages"]["en_us"].pop("guide.absmod.recipe.locked"),
        "wrong_slot_labels": lambda d: d["languages"]["zh_cn"].update({"guide.absmod.recipe.filled": "%s"}),
    }
    rejected = {}
    for name in [*bad_data, "lost_card_button", "wrong_book_page", "repeated_json_key"]:
        scratch = deepcopy(data)
        if name in bad_data:
            bad_data[name](scratch)
        probe_keys, probe_tokens = keys.copy(), tokens.copy()
        if name == "lost_card_button":
            probe_keys.remove("sweets")
        if name == "wrong_book_page":
            probe_tokens[1] = ("step", "guide", "2", "absmod:field_guide")
        try:
            if name == "repeated_json_key":
                parse(b'{"parent":"a","parent":"b"}', "temporary.json")
            graph(scratch)
            guide(scratch, probe_tokens, probe_keys)
        except ValueError as exc:
            rejected[name] = str(exc)
        else:
            raise ValueError(f"negative control escaped detection: {name}")
    return rejected


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path, required=True)
    parser.add_argument("--overlay", type=Path, action="append", default=[], help="pre-build source root, repeat in order")
    parser.add_argument("--javap", help="JDK 21 javap path if not on PATH")
    parser.add_argument("--self-check", action="store_true", help="run negative cases on disposable memory copies")
    parser.add_argument("--report", type=Path, help="optional output JSON")
    args = parser.parse_args()
    try:
        data, source = load(args.jar, args.overlay)
        report = {"mode": "staged-source" if args.overlay else "packaged-jar",
                  "jar": str(args.jar), "sha256": sha256(args.jar.read_bytes()).hexdigest(),
                  "overlays": [str(path) for path in args.overlay], **graph(data)}
        tokens, keys = sources_view(source) if args.overlay else packaged_view(args.jar, args.javap)
        report.update(guide(data, tokens, keys))
        if args.self_check:
            report["negative_checks"] = negative_checks(data, tokens, keys)
        if args.report:
            check(args.report.suffix.lower() == ".json" and args.report.resolve() != args.jar.resolve(),
                  "report needs a separate .json output path")
            args.report.write_text(json.dumps(report, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    except (ValueError, TypeError, IndexError, AttributeError, KeyError, OSError, BadZipFile, subprocess.SubprocessError) as exc:
        parser.exit(1, f"RECIPE_AUDIT_FAILED {exc}\n")
    if "negative_checks" in report:
        report["negative_checks"] = len(report["negative_checks"])
    print("RECIPE_AUDIT_PASS", json.dumps(report, ensure_ascii=False, sort_keys=True))


if __name__ == "__main__":
    main()
