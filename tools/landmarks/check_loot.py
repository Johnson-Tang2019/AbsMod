#!/usr/bin/env python3
"""Verify the 1.21.1 landmark chests offline with exact, per-chest probabilities."""

import json
from collections import Counter
from fractions import Fraction
from itertools import product
from math import prod
from pathlib import Path
from typing import NamedTuple

ROOT = Path(__file__).resolve().parents[2]
TABLES = ROOT / "1.21.1NeoForge/src/main/resources/data/absmod/loot_table/chests/landmarks"
CRYSTAL = "absmod:cherry_crystal"

# Independent balance contract. Each tuple lists the altar, offering and food,
# the three mutually exclusive supplies in descending probability, then the scent.
PLANS = {
    "bloom_tea_house": (
        ("cherry_log", 1, 2), ("absmod:fragrant_cherry_blossom", 1, 1), ("absmod:dew_cherries", 3, 5),
        ("pink_petals", 2, 4), ("pink_dye", 1, 2), ("amethyst_shard", 2, 3), "cherry",
    ),
    "brook_wheel": (
        ("cherry_planks", 2, 4), ("carrot", 2, 3), ("bread", 2, 3),
        ("string", 2, 4), ("arrow", 5, 9), ("iron_ingot", 1, 2), "meadow",
    ),
    "dew_observatory": (
        ("birch_log", 1, 2), ("feather", 2, 4), ("glow_berries", 3, 6),
        ("amethyst_shard", 2, 4), ("pink_petals", 2, 4), ("copper_ingot", 1, 2), "twilight",
    ),
    "snow_bell_lodge": (
        ("cherry_log", 1, 1), ("absmod:fragrant_cherry_blossom", 1, 1), ("cooked_salmon", 1, 2),
        ("arrow", 6, 10), ("string", 2, 4), ("iron_ingot", 1, 2), "rose",
    ),
    "sun_dial_ruins": (
        ("cherry_planks", 2, 4), ("carrot", 1, 2), ("melon_slice", 3, 6),
        ("copper_ingot", 2, 3), ("iron_ingot", 1, 3), ("amethyst_shard", 1, 2), "sun",
    ),
    "tide_arch": (
        ("moss_block", 1, 1), ("glow_ink_sac", 1, 1), ("dried_kelp", 5, 9),
        ("cod", 1, 3), ("pink_dye", 1, 2), ("amethyst_shard", 1, 3), "tide",
    ),
}


class Choice(NamedTuple):
    name: str
    low: int
    high: int
    weight: int


def require(condition, message):
    if not condition:
        raise ValueError(message)


def unique_keys(pairs):
    obj = dict(pairs)
    require(len(obj) == len(pairs), "duplicate JSON key")
    return obj


def read_entry(entry):
    """Reject unmodelled modifiers instead of silently assuming their probabilities."""
    weight = entry.get("weight", 1)
    require(type(weight) is int and weight > 0, f"invalid weight {weight}")
    keys = entry.keys() - {"weight"}
    if entry["type"] == "minecraft:empty":
        require(keys == {"type"}, f"unexpected empty entry {entry}")
        return Choice("", 0, 0, weight)
    require(entry["type"] == "minecraft:item" and keys - {"functions"} == {"type", "name"}
            and isinstance(entry["name"], str) and entry["name"],
            f"unexpected item entry {entry}")
    low = high = 1
    if "functions" in entry:
        function, = entry["functions"]
        require(function.keys() == {"function", "count"} and function["function"] == "minecraft:set_count",
                f"unexpected function {function}")
        count = function["count"]
        require(count.keys() == {"type", "min", "max"} and count["type"] == "minecraft:uniform",
                f"unexpected count provider {count}")
        low, high = count["min"], count["max"]
        require(type(low) is int and type(high) is int and 1 <= low <= high <= 27, f"invalid count {count}")
    return Choice(entry["name"], low, high, weight)


def verify(landmark, table):
    require(table.keys() == {"type", "pools", "random_sequence"} and table["type"] == "minecraft:chest",
            "expected a vanilla chest table")
    require(table["random_sequence"] == f"absmod:chests/landmarks/{landmark}", "wrong random sequence")
    pools = []
    for pool in table["pools"]:
        require(pool.keys() == {"rolls", "entries"} and type(pool["rolls"]) is int and pool["rolls"] == 1,
                "each pool must have one unconditional roll")
        pools.append([read_entry(entry) for entry in pool["entries"]])
    require([len(p) for p in pools] == [1, 1, 1, 1, 3, 2, 2], "incorrect pool layout")

    *supplies, scent = PLANS[landmark]
    incense = f"absmod:{scent}_incense"
    keepsake = f"absmod:{landmark}_keepsake"
    expected = [(CRYSTAL, 1, 1)]
    expected.extend((name if ":" in name else "minecraft:" + name, low, high) for name, low, high in supplies)
    expected.extend([(incense, 1, 1), (keepsake, 1, 1)])
    items = [entry[:3] for pool in pools for entry in pool if entry.name]
    require(items == expected, f"wrong ID, quantity or item order {items}")
    require(all(any(not entry.name for entry in pool) for pool in pools[-2:]), "missing optional empty choice")

    # Exhaust all weighted paths. Uniform counts are positive, so they affect
    # the bounds but never the chance of seeing an item at least once.
    hits = Counter()
    outcomes = Counter()
    total = prod(sum(e.weight for e in pool) for pool in pools)
    low, high = 28, 0
    for path in product(*pools):
        names = {e.name for e in path if e.name}
        require(len(names) == sum(bool(e.name) for e in path), "an item appears twice in one chest")
        ways = prod(e.weight for e in path)
        for name in names:
            hits[name] += ways
        outcomes[incense in names, keepsake in names] += ways
        low = min(low, sum(e.low for e in path))
        high = max(high, sum(e.high for e in path))
    require(5 <= low <= high <= 27, f"unsafe chest size {low}..{high}")
    for (name, _, _), percent in zip(expected, (100, 100, 100, 100, 50, 30, 20, 10, 35), strict=True):
        chance = Fraction(hits[name], total)
        require(chance == Fraction(percent, 100), f"{name} chance is {chance}, expected {percent}%")
    joint = {event: Fraction(n, total) for event, n in outcomes.items()}
    require(joint == {(False, False): Fraction(117, 200), (True, False): Fraction(13, 200),
                      (False, True): Fraction(63, 200), (True, True): Fraction(7, 200)},
            f"incorrect joint probabilities {joint}")
    return low, high, total


def main():
    require({p.stem for p in TABLES.glob("*.json")} == PLANS.keys(), "expected exactly the six landmark tables")
    for landmark in PLANS:
        try:
            table = json.loads((TABLES / f"{landmark}.json").read_text(encoding="utf-8"), object_pairs_hook=unique_keys)
            low, high, total = verify(landmark, table)
        except (KeyError, TypeError, ValueError) as error:
            raise SystemExit(f"{landmark}: {error}") from error
        print(f"{landmark}: {low}..{high} items, {total} weighted outcomes, incense 10%, keepsake 35%, both 3.5%")
    print("PASS: 6 tables, 54 item chances and quantity ranges, 6 joint distributions")


if __name__ == "__main__":
    main()
