"""Inspect recipe cards, real material discoveries and the saved personal recipe book in one new world."""

import gzip
import re

from reading_routes import execute
from verify import check, read_table


DISCOVERIES = (
    "field_guide", "resonance_heart", "cherry_crystal", "cherry_axe", "incense_diffuser", "incense_base",
    "cherry_incense", "rose_incense", "sun_incense", "meadow_incense", "twilight_incense", "tide_incense",
    "cherry_ore_smelting", "cherry_ore_blasting", "raw_rose_gold_smelting", "raw_rose_gold_blasting",
    "rose_gold_ore_smelting", "rose_gold_ore_blasting",
)
ALL = (1 << len(DISCOVERIES)) - 1
ENTRIES = {
    "0-0": "field_guide", "0-2": "cherry_crystal", "0-4": "resonance_heart",
    "1-3": "resonance_heart", "1-4": "heart_mirror", "1-5": "aurora_geode",
    "2-0": "blossom_bow", "2-1": "blossom_staff", "3-0": "resonance_heart",
    "4-0": "vein_lens", "4-2": "rose_wayfinder", "4-5": "cherry_blossom_lantern",
    "5-2": "field_guide", "5-3": "bond_bell", "5-4": "cat_nest", "5-5": "gentle_brush",
    "6-1": "dew_cherry_cordial", "6-2": "cherry_tart", "6-3": "cherry_tea_table",
    "6-4": "milkshake_tray", "6-5": "blossom_spring_stone",
}
SHAPED = {
    "heart_mirror": "13457", "cherry_blossom_lantern": "13457", "bond_bell": "0123457",
    "cat_nest": "02345678", "gentle_brush": "0147", "cherry_tea_table": "012345",
    "milkshake_tray": "02345678", "blossom_spring_stone": "13457",
}
LOOSE = {
    "field_guide": 2, "cherry_crystal": 4, "resonance_heart": 6, "aurora_geode": 6, "blossom_bow": 4,
    "blossom_staff": 4, "vein_lens": 4, "rose_wayfinder": 3, "dew_cherry_cordial": 4, "cherry_tart": 5,
    "blossom_dumplings": 4,
}
PHOTOS = [
    "01-locked", "02-tart", "03-unknown", "00-grid", "05-bow", "04-buttons", "06-lens", "07-camp", "08-nest",
    "09-brush", "10-dumplings", "11-table", "12-spring", "13-page", "14-short", "15-enough", "16-removed",
]


def found_rows(chinese):
    yield "old-guide", 0
    yield "book" if chinese else "cod", 1
    yield from (("shard", 3), ("fruit", 3), ("removed-fruit", 3), ("flower", 7), ("crystal", 31), ("honey", 63),
                ("six-flowers", 63), ("base", 63))
    for i in range(6):
        yield f"incense-{i}", (1 << (7 + i)) - 1
    yield from (("cherry-ore", (1 << 14) - 1), ("raw", (1 << 16) - 1))
    for name in ("rose-ore", "more", "removed", "untouched", "removed-nest", "final"):
        yield name, ALL


def card(name, path, gap=None):
    shaped = path in SHAPED
    slots = SHAPED[path] if shaped else "012345678"[:LOOSE[path]]
    amount = len(slots) if gap is None else gap
    return (f"{name} {path} slots={slots} gap={amount} shape={str(shaped).lower()} "
            f"bow={str(path == 'blossom_bow').lower()}")


def card_rows():
    yield "initial vein_lens locked"
    yield card("partial", "cherry_tart")
    yield "unknown blossom_dumplings locked"
    for tile, path in ENTRIES.items():
        yield card("tile-" + tile, path)
        if path == "cherry_tart":
            yield card("next", "blossom_dumplings")
            yield card("previous", "cherry_tart")
    yield card("partial-nest", "cat_nest", 2)
    yield card("full-nest", "cat_nest", 0)
    yield card("control", "blossom_dumplings")
    yield "removed blossom_dumplings locked"
    yield card("remaining", "cherry_tart")


def saved_recipes(path):
    """Read the player's NBT TAG_List of recipe strings, excluding the separate notification queue."""
    raw = gzip.decompress(path.read_bytes())
    book = b"\x0a\x00\x0arecipeBook"
    recipes = b"\x09\x00\x07recipes\x08"
    check(raw.count(book) == 1 and raw.count(recipes) == 1, "Missing or ambiguous recipe book")
    start = raw.index(recipes, raw.index(book) + len(book)) + len(recipes)
    count = int.from_bytes(raw[start:start + 4], "big")
    check(1 <= count <= 100000, "Malformed recipe count")
    known = []
    start += 4
    for _ in range(count):
        size = int.from_bytes(raw[start:start + 2], "big")
        start += 2
        check(size > 0 and start + size <= len(raw), "Truncated recipe ID")
        known.append(raw[start:start + size].decode("ascii"))
        start += size
    check(len(known) == len(set(known)), "Repeated saved recipe")
    return set(known)


def check_recipes(base, log, save, owner):
    expected = [f"{phase} known={mask} personal={mask}" for phase, mask in found_rows("FIELD_LAYOUT zh_cn " in log)]
    check(re.findall(r"(?m)^READ_FOUND (.+)$", log) == expected, "Discovery sequence, omission or client-server drift")
    check(re.findall(r"(?m)^READ_CARD (.+)$", log) == list(card_rows()), "Missing, extra or incorrect active frame")
    known = saved_recipes(save / f"playerdata/{owner}.dat")
    check("absmod:blossom_dumplings" not in known and "absmod:cherry_tart" in known, "Control was not removed")
    records = read_table(save / f"advancements/{owner}.json")
    for key in DISCOVERIES:
        entry = records.get("absmod:recipes/" + key, {})
        check("absmod:" + key in known and entry.get("done") is True and "found_material" in entry.get("criteria", {}),
              f"No actual discovery persisted for {key}")
    check(all("absmod:" + key in known for key in ENTRIES.values()), "A working card lost its recipe")
    check(read_table(base / "config/absmod-guide.json") == {"last": 1, "stars": []}, "The control changed page notes")
    return "discoveries=18 entries=21 recipes=19", PHOTOS


if __name__ == "__main__":
    execute("guide-recipe", "guiderecipe", check_recipes, __doc__)
