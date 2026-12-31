"""Run a single-player ore-to-tools path in Chinese, then reopen the same world in English."""

import argparse
from collections import Counter
import json
from pathlib import Path
import re
import time
from zipfile import ZipFile

import run as field
from journey_layout import LAST_PAGE, TAB_COUNT, layout, viewport
from verify import check, read_table


ROOT = field.ROOT / "build/season20/vein-route"
MARKS = "signal opal mark silver smelt hone tide return dawn ember star aurora".split()
GOALS = {f"56D0715C110000{suffix:02X}": (f"56D0715C220000{suffix:02X}", "absmod:progression/survey/" + mark)
         for suffix, mark in enumerate(MARKS, 0x69)}
TOOLS = "vein_lens rose_wayfinder ember_honing_file star_tide_shuttle aurora_geode".split()
FEED = ["dawn_opal_ore", "deepslate_dawn_opal_ore", "raw_ember_silver", "ember_silver_ore", "star_tide_ore"]
PRODUCT = ["dawn_opal", "dawn_opal", "ember_silver_ingot", "ember_silver_ingot", "star_tide_crystal"]
SHOTS = ["marks-5", "marks-6", "guide-129", "guide-140", "ftb"]
STATIONS = ["craft", "smelt", "blast", "shuttle"]


def write(path, data):
    field.write(path, json.dumps(data, ensure_ascii=False, indent=2) + "\n")


def language(base, jar, last=LAST_PAGE):
    """Read the exact imported pack and JAR before the first launch and after FTB rewrites them."""
    pack = base / "config/ftbquests/quests"
    chapter = read_table(pack / "chapters/absmod_progression.snbt")
    entries = {q["id"]: q for q in chapter["quests"]}
    pages = [f"guide.absmod.page.{n}" for n in range(129, last + 1)]
    with ZipFile(jar) as archive:
        for qid, (task, mark) in GOALS.items():
            q = entries[qid]
            check(q.get("optional") and not q.get("rewards") and not q.get("dependencies"), f"Non-optional quest {qid}")
            t, = q["tasks"]
            check(t["type"] == "advancement" and t["id"] == task and t["advancement"] == mark, f"Bad binding {qid}")
            entry = json.loads(archive.read("data/absmod/advancement/" + mark.split(":")[1] + ".json"))
            check(not entry.get("rewards") and set(entry["criteria"]) == {"complete"}, f"Unexpected award {mark}")
        expected = {}
        for locale in ("zh_cn", "en_us"):
            ftb = read_table(pack / f"lang/{locale}.snbt")
            guide = json.loads(archive.read(f"assets/absmod/lang/{locale}.json"))
            keys = [f"quest.{qid}.{suffix}" for qid in GOALS for suffix in ("title", "quest_desc")]
            expected[locale] = {"ftb": {k: ftb[k] for k in keys}, "pages": {k: guide[k] for k in pages}}
            check(all(ftb[k] for k in keys) and all(guide[k] for k in pages), f"Empty guidance in {locale}")
    return expected


def snapshot(base):
    """Read only the newly created profile. Preserve completion timestamps, not just check marks."""
    world = base / "saves" / ("absmod-veinroute-" + base.name)
    players = list((world / "advancements").glob("*.json"))
    teams = list((world / "ftbquests").glob("*.snbt"))
    check(len(players) == len(teams) == 1, "Expected one real player and one team")
    advances = read_table(players[0])
    team = read_table(teams[0])
    result = {"player": players[0].stem, "team": teams[0].stem, "claims": team["claimed_rewards"], "records": {}}
    for qid, (tid, path) in GOALS.items():
        entry = advances[path]
        check(entry["done"] and entry["criteria"]["complete"], f"Personal progress missing {path}")
        check(team["task_progress"][tid] == 1, f"Wrong FTB count {tid}")
        result["records"][path] = [entry["criteria"]["complete"], team["completed"][qid], team["completed"][tid]]
    # Keep archives from before the illustrated geology chapter readable.
    if any(k.startswith("absmod:progression/geology/") for k in advances):
        geology = {k.rsplit("/", 1)[-1]: v["criteria"]["complete"] for k, v in advances.items()
                   if k.startswith("absmod:progression/geology/") and v["done"]}
        check(set(geology) == {"first", "echo", "worlds"}, f"Unexpected geology milestones {geology}")
        result["geology"] = geology
    return result


def review(base, supplied=None, *, compact=False):
    jar, = (base / "mods").glob("absmod-neoforge-*.jar")
    profile = read_table(base / "profile.json")
    check({p.name: field.digest(p) for p in (base / "mods").glob("*.jar")} == profile, "Profile changed")
    if supplied is not None:
        check(field.digest(supplied) == profile[jar.name], "The chosen JAR is not the tested one")
    last, tabs = layout(jar, archived=True)
    check((last, tabs) in ((140, 6), (146, 7), (152, 8), (158, 9), (159, 9), (160, 9), (166, 10),
                           (172, 11), (178, 12), (184, 13), (190, 14), (196, 15), (202, 16), (208, 17),
                           (214, 18), (220, 19), (226, 20), (232, 21), (238, 22), (244, 23), (250, 24),
                           (LAST_PAGE, TAB_COUNT)), "Unknown route layout")
    shots = SHOTS + (["marks-7", "guide-146"] if tabs >= 7 else [])
    if tabs >= 8:
        shots += ["marks-8", "guide-152"]
    if tabs >= 9:
        shots += ["marks-9", "guide-158"]
    if tabs >= 10:
        shots += ["marks-10", "guide-166"]
    if tabs >= 11:
        shots += ["marks-11", "guide-172"]
    if tabs >= 12:
        shots += ["marks-12", "guide-178"]
    if tabs >= 13:
        shots += ["marks-13", "guide-184"]
    if tabs >= 14:
        shots += ["marks-14", "guide-190"]
    if tabs >= 15:
        shots += ["marks-15", "guide-196"]
    if tabs >= 16:
        shots += ["marks-16", "guide-202"]
    if tabs >= 17:
        shots += ["marks-17", "guide-208"]
    if tabs >= 18:
        shots += ["marks-18", "guide-214"]
    if tabs >= 19:
        shots += ["marks-19", "guide-220"]
    if tabs >= 20:
        shots += ["marks-20", "guide-226"]
    if tabs >= 21:
        shots += ["marks-21", "guide-232"]
    if tabs >= 22:
        shots += ["marks-22", "guide-238"]
    if tabs >= 23:
        shots += ["marks-23", "guide-244"]
    if tabs >= 24:
        shots += ["marks-24", "guide-250"]
    if tabs >= 25:
        shots += ["marks-25", "guide-256", *(f"extract-{n}" for n in range(251, 257))]
    expected = read_table(base / "route-expected.json")
    check(expected == language(base, jar, last), "Quest pack changed after reload")
    current = snapshot(base)
    if tabs >= 18:
        check("geology" in current, "Missing all geology milestones")
    check(current == read_table(base / "route-before.json"), "Original completion time, player or team changed")
    logs = [field.read(base / (phase + ".log")) for phase in ("initial", "reopen")]
    for locale, phase, log, count in zip(("zh_cn", "en_us"), ("initial", "reopen"), logs, (12, 0)):
        check(f"FIELD_PASS veinroute={phase} personal=12 ftb=12 forced=0 locale={locale}" in log and "FIELD_FAIL" not in log,
              f"Missing successful stage {phase}")
        check(f"ROUTE_JOURNEY_EVENTS emitted={count} native={count} entries={tabs * 6} reopen={str(count == 0).lower()}" in log,
              f"Unexpected milestone count in {phase}")
        check(re.findall(r"(?m)^ROUTE_STAMPS group=(\d+) earned=(\d+)$", log)
              == [("5", "6"), ("6", "6")] + [(str(i), "3" if i == 18 else "0") for i in range(7, tabs + 1)], "Wrong personal stamps")
        if tabs >= 25:
            check(re.findall(r"(?m)^ROUTE_EXTRACT page=([0-9]+) row=([0-9]+)$", log)
                  == [(str(i + 251), str(i)) for i in range(6)], "Missing supper excerpt or return")
        if tabs >= 8:
            viewport(log, locale=locale, compact=compact)
            pages = re.findall(r"(?m)^ROUTE_PAGE number=(\d+) lines=(\d+) extract=(\d+)$", log)
            check([int(n) for n, _, _ in pages] == list(range(129, last + 1))
                  and all(1 <= int(full) <= 14 and 1 <= int(short) <= 9 for _, full, short in pages),
                  f"Incomplete or overflowing handbook pages in {phase}")
        observed = read_table(base / f"route-{locale}.json")
        for section, want in expected[locale].items():
            for key, value in want.items():
                got = observed[section].get(key)
                check(got == value, f"Rendered {locale} {key} differs: {got!r} vs {value!r}")
        for suffix in shots + (STATIONS if phase == "initial" else []):
            path = base / "screenshots" / f"route-{locale}-{suffix}.png"
            check(path.stat().st_size > 0, f"Missing {path.name}")
    first, second = logs
    check("ROUTE_TAGS matches=20" in first and "ROUTE_SHUTTLE returned=1 pearls=1" in first
          and "ROUTE_REPEAT fuel=unchanged" in first, "Missing tags, return or repeat result")
    check(re.findall(r"(?m)^ROUTE_CRAFT device=(\w+)", first) == TOOLS, "Crafting order")
    mines = re.findall(r"(?m)^ROUTE_MINE assisted=true output=(\w+)", first)
    check(mines == ["dawn_opal", "raw_ember_silver", "raw_ember_silver", "star_tide_crystal"], "Survival drops")
    smelts = re.findall(r"(?m)^ROUTE_SMELT station=(\d+) input=(\w+) output=(\w+) count=(\d+)", first)
    exact = [(str(i), FEED[i % 5], PRODUCT[i % 5], "2" if i % 5 == 2 else "1") for i in range(10)]
    check(Counter(smelts) == Counter(exact), "Furnace slots or quantities")
    check(not re.search(r"(?m)^ROUTE_(MINE|SUPPLY|CRAFT|SMELT|NOTICE) ", second), "Repeated world setup or award")
    balances = [json.loads(re.search(r"(?m)^ROUTE_BALANCE (.+)$", log)[1]) for log in logs]
    check(balances[0] == balances[1] == read_table(base / "route-balance.json"), "Reopen inventory or XP changed")
    print("VEIN_ROUTE_PASS", base.name, profile[jar.name][:12],
          "players=1 specimens=4 crafts=5 furnaces=10 personal=12 ftb=12 locales=2",
          f"screenshots={len(shots)*2 + len(STATIONS)} repeats=0 stamps={tabs * 6} last={last}", flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path)
    parser.add_argument("--compact", action="store_true", help="Use a 320 by 240 viewport at GUI scale 3")
    parser.add_argument("--compile-only", action="store_true")
    parser.add_argument("--verify", help="Recheck an existing closed run by its numeric ID without starting Minecraft")
    parser.add_argument("--timeout", type=int, default=480, help="Maximum seconds per process")
    options = parser.parse_args()
    if options.verify:
        check(re.fullmatch(r"[0-9]+", options.verify), "Expected a numeric route run ID")
        review(ROOT / options.verify, options.jar, compact=options.compact)
        return
    stamp = str(time.time_ns() // 1_000_000)
    base = ROOT / stamp
    field.TESTS = ROOT
    libs, classes, resources = field.prepare("veinroute", base, options.jar, private_window=True)
    if options.compile_only:
        return
    jar, = (base / "mods").glob("absmod-neoforge-*.jar")
    layout(jar)
    write(base / "route-expected.json", language(base, jar))
    settings = field.read(base / "options.txt") + "guiScale:3\n"
    for phase, locale in (("initial", "zh_cn"), ("reopen", "en_us")):
        field.write(base / "options.txt", settings.replace("lang:zh_cn", "lang:" + locale))
        props = [f"-Dabsmod.veinrouteField=absmod-veinroute-{stamp}", f"-Dabsmod.testLocale={locale}",
                 f"-Dabsmod.veinrouteReopen={str(phase == 'reopen').lower()}",
                 f"-Dabsfield.compact={str(options.compact).lower()}"]
        try:
            code, log = field.launch_client(base, libs, classes, resources, props, options.timeout)
        finally:
            for before, after in (("qa.log", phase + ".log"), ("launch.args", phase + ".args")):
                if (base / before).exists():
                    (base / before).rename(base / after)
        for line in log.splitlines():
            if re.match(r"(FIELD_(PASS|FAIL)|ROUTE_(?!STEP|USE))", line):
                print(line, flush=True)
        if code or "FIELD_FAIL" in log or f"FIELD_PASS veinroute={phase} " not in log:
            print(log[-1700:])
            raise SystemExit(f"Inspect {base / (phase + '.log')}")
        if phase == "initial":
            write(base / "route-before.json", snapshot(base))
    review(base, options.jar, compact=options.compact)


if __name__ == "__main__":
    main()
