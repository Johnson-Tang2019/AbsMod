"""Exercise the ordinary handbook's next steps and all offhand links in a fresh solo client."""

import re

from guide_recipe import saved_recipes
from reading_routes import execute
from verify import check, read_table


CASES = (
    ("fresh", [2, 13, 113], False),
    ("shards", [2, 13, 113], True),
    ("mixed", [2, 13, 113, 117], True),
    ("stocked", [2, 13, 113, 117], True),
    ("revoked", [2, 13, 113], False),
    ("blade", [108, 141, 13, 113], False),
    ("plan", [159, 108, 141, 13], False),
    ("pin", [129, 159, 108, 141], False),
)
OFFHANDS = (
    ("empty", 1), ("paper", 113), ("amethyst", 159), ("feather", 161), ("compass", 101),
    ("spyglass", 191), ("crystal", 147), ("map", 104), ("flint", 209), ("lantern", 158),
    ("lens", 167), ("file", 173), ("geode", 160), ("opal", 227), ("cherries", 72), ("rose_gold", 109),
)


def audit(base, log, save, owner):
    def records(kind):
        return re.findall(rf"(?m)^READ_NEXT_{kind} (.+)$", log)

    check(records("ROWS") == [f"{tag} {pages} learned={str(learned).lower()}" for tag, pages, learned in CASES],
          "Missing or stale suggestions on reopening")
    package, = (base / "mods").glob("absmod-neoforge-*.jar")
    release = re.fullmatch(r"absmod-neoforge-0\.(\d+)\.\d+\+1\.21\.1\.jar", package.name)
    check(release is not None, "Unknown companion package")
    minor = int(release[1])
    required = 13 if minor < 45 else 14 if minor < 50 else len(OFFHANDS)
    check(records("HAND") == [f"{name} {page}" for name, page in OFFHANDS[:required]],
          "An offhand link opened the wrong page")
    check(records("LINK") == ["2", "141", "159", "129"], "Suggestion links did not return to the original book")
    check(records("CARD") == ["absmod:resonance_heart missing=1", "absmod:resonance_heart missing=0"],
          "Pattern did not use current synchronized stock")
    check(records("BLADE") == ["workbench=1 inputs=7 output=1"]
          and records("READONLY") == ["supplies=3 pin=24 inventory=true xp=true"],
          "Missing real workbench result or changed inventory")
    entries = read_table(save / f"advancements/{owner}.json")
    discovery = entries.get("absmod:recipes/resonance_heart", {})
    known = saved_recipes(save / f"playerdata/{owner}.dat")
    check(discovery.get("done") is True and "found_material" in discovery.get("criteria", {})
          and "absmod:resonance_heart" not in known, "Control pattern did not unlock and stay revoked")
    for path in ("normal_stage_1", "tempering/open", "tempering/plan", "commissions/open"):
        check(entries.get("absmod:progression/" + path, {}).get("done") is True, "Missing setup event " + path)
    for path in ("normal_stage_2", "tempering/rank_1", "survey/signal", "practice/draw", "geology/first",
                 "cat_observe", "treasure/riddle"):
        check(not entries.get("absmod:progression/" + path, {}).get("done"), "Reading granted " + path)
    frames = []
    for tag, _, _ in CASES:
        frames.append("rows-" + tag)
        if tag == "fresh":
            frames.extend(f"hands-{page + 1}" for page in range((required + 4) // 5))
        if tag in ("mixed", "stocked"):
            frames.append("recipe-1" if tag == "mixed" else "recipe-0")
    return f"snapshots=8 offhands={required} recipes=2 workbench=1", frames


if __name__ == "__main__":
    execute("companion", "companion", audit, __doc__)
