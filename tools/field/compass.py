"""Exercise the in-book journey finder through the packaged Minecraft screens."""

import re

from journey_layout import layout
from reading_routes import execute
from verify import check, read_table


def audit(base, log, save, owner):
    jar, = (base / "mods").glob("absmod-neoforge-*.jar")
    last, tabs = layout(jar, archived=True)
    check(tabs >= 15 and last == 106 + tabs * 6, "Missing later journal rows")
    expected = (
        f"READ_GROUPS tabs={tabs} rows={tabs * 6}",
        f"READ_REFOCUS group={tabs} preserved=true",
        "READ_FOCUS keys=true wheel=true restored=12/2",
        f"READ_TERMS chinese=129 mixed=129 alias=191 shared=119 direct=2 last={last} empty=5",
        "READ_PRIVATE index=129 prior=117 clear=true sessionReset=true held=true",
    )
    check(re.findall(r"(?m)^READ_(?:GROUPS|REFOCUS|FOCUS|TERMS|PRIVATE) .*$", log) == list(expected),
          "Missing finder checks")
    check(re.findall(r"(?m)^READ_SHARED .*$", log) ==
          [f"READ_SHARED page=119 source=1/{index} result={row}" for row, index in enumerate((0, 1, 2, 5))],
          "Lost, reordered or duplicated a landmark entry on page 119")
    check(list(map(int, re.findall(r"(?m)^READ_LANDING (\d+)$", log))) ==
          [1, last - 3, last - 4, 129, 129, 191, 119, 2, last, 117, 117, 1, 117], "Page order changed")
    check(read_table(base / "config/absmod-guide.json") == {"last": 117, "stars": [117]},
          "Wrong bookmarks or search leakage")
    progress = read_table(save / "advancements" / f"{owner}.json")
    awards = {k for k, v in progress.items() if k.startswith("absmod:progression/") and v.get("done")}
    check(awards == {"absmod:progression/root", "absmod:progression/field_guide"},
          "Reading awarded a progression stamp")
    shots = ["01-original", "02-last-group", "03-mixed", "04-spyglass", "05-shared",
             "06-direct", "07-last-page", "08-empty", "09-book", "10-independent", "11-bookmark"]
    return "words=6 shared=4 empty=5 saved=117", shots


if __name__ == "__main__":
    execute("compass", "compass", audit, __doc__)
