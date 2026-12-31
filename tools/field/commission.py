"""Exercise all three commission routes and six FTB goals in an isolated packaged client."""

import argparse
import json
from pathlib import Path
import re
import time

import run as field
from journey_layout import TAB_COUNT, layout, viewport
from verify import check, read_table


def verify(base: Path, jar: Path | None, *, archived=False, compact=False, locale=None):
    manifest = read_table(base / "profile.json")
    package, = (base / "mods").glob("absmod-neoforge-*.jar")
    if jar:
        check(jar.name == package.name and manifest.get(package.name) == field.digest(jar), "Different packaged mod")
    check({f.name: field.digest(f) for f in (base / "mods").glob("*.jar")} == manifest,
          "Changed test profile")
    log = field.read(base / "qa.log")
    check("FIELD_PASS commission first=3 simulated=15 payments=18 ftb=6" in log
          and not re.search(r"(?m)^FIELD_FAIL\b", log), "Incomplete session")
    last, tabs = layout(package, archived=archived)
    screens = sorted((base / "screenshots").glob("*.png"))
    count = {7: 25, 8: 29, 9: 31, 10: 33, 11: 36, 12: 39, 13: 42, 14: 45, 15: 48, 16: 51, 17: 54, 18: 57, 19: 60, 20: 63, 21: 66, TAB_COUNT: 69}.get(tabs, 20)
    check(len(screens) == count and all(p.stat().st_size > 5000 for p in screens),
          "Missing board photographs")
    if tabs == 7:
        check(re.findall(r"(?m)^BOARD_CHAPTER index=(\d+) x=(\d+) width=36$", log)
              == [(str(i), str(10 + 40 * i)) for i in range(7)], "Missing or misplaced chapter tabs")
    if tabs < 8 and locale:
        check(f"lang:{locale}" in field.read(base / "options.txt").splitlines(), "Unexpected commission language")
    if tabs >= 8:
        locale = viewport(log, locale=locale, compact=compact)
        left, width, step = {8: (10, 31, 35), 9: (10, 29, 31), 10: (9, 27, 28), 11: (5, 25, 26)}.get(tabs, (29, 38, 40))
        inner = 36 if tabs >= 12 else 23 if tabs == 11 else 25
        widths = re.findall(rf"(?m)^BOARD_CHAPTER index=(\d+) x=(\d+) width={width} text=(\d+) inner={inner} scale=([.\d]+)$", log)
        check([(int(i), int(x)) for i, x, _, _ in widths] == [(i, left + step * (i % 6 if tabs >= 12 else i)) for i in range(tabs)],
              "Missing or misplaced chapter tabs")
        for i, _, text, scale in widths:
            pixels = int(text)
            check(0 < pixels <= 31 and 0.78 <= float(scale) <= 1
                  and abs(float(scale) - min(1, inner / pixels)) < 1e-6, f"Unexpected title scaling on tab {i}")
        print("BOARD_WIDTHS", locale, [int(v[2]) for v in widths], flush=True)
        check({s.stem for s in screens} >= {"26-solo", "27-solo-clear", "28-solo-clean", "29-solo-end"},
              "Missing solo review screens")
    if tabs >= 22:
        check({s.stem for s in screens} >= {"67-tray", "68-seed", "69-harmony"}, "Missing spring tray screens")
    if tabs >= 21:
        check({s.stem for s in screens} >= {"64-home", "65-sample", "66-encore"}, "Missing homecoming screens")
    if tabs >= 20:
        check({s.stem for s in screens} >= {"61-books", "62-bind", "63-bloom"}, "Missing ore_charms screens")
    if tabs >= 19:
        check({s.stem for s in screens} >= {"58-reserve-art", "59-fit", "60-tide"}, "Missing reserve screens")
    if tabs >= 18:
        check({s.stem for s in screens} >= {"55-geology", "56-first-ore", "57-worlds"}, "Missing geology screens")
    if tabs >= 17:
        check({s.stem for s in screens} >= {"52-rhythm", "53-tempo", "54-reserve"}, "Missing gun_practice screens")
    if tabs >= 16:
        check({s.stem for s in screens} >= {"49-ranged", "50-middle", "51-reverse"}, "Missing ranged screens")
    if tabs >= 15:
        check({s.stem for s in screens} >= {"46-treasure", "47-riddle", "48-ending"}, "Missing treasure screens")
    if tabs >= 14:
        check({s.stem for s in screens} >= {"43-picnic", "44-share", "45-album"}, "Missing picnic screens")
    if tabs >= 13:
        check({s.stem for s in screens} >= {"40-guard", "41-ready", "42-steadfast"}, "Missing guard screens")
    if tabs >= 12:
        check("BOARD_GROUPS first=0 second=6 slots=6" in log, "Missing group navigation")
        check({s.stem for s in screens} >= {"37-step", "38-first-step", "39-follow-up"}, "Missing step screens")
    if tabs >= 11:
        check({s.stem for s in screens} >= {"34-field", "35-field-end", "36-field-sample"},
              "Missing field temper chapter views")
        check("BOARD_KEYS default=true detail=true modifiers=false wrap=false" in log, "Missing tab key checks")
        rows = re.findall(r"(?m)^BOARD_EXCERPT tab=(\d+) row=(\d+) page=(\d+) lines=(\d+)$", log)
        check([(int(i), int(j)) for i, j, _, _ in rows] == [divmod(k, 6) for k in range(tabs * 6)]
              and [int(page) for _, _, page, _ in rows[54:]] == list(range(161, last + 1))
              and all(1 <= int(n) <= 9 for _, _, _, n in rows), "Bad chapter excerpt, order or width")
    if tabs >= 10:
        check({s.stem for s in screens} >= {"32-encore", "33-encore-relay"}, "Missing rematch tab or excerpt")
    if tabs >= 9:
        check({s.stem for s in screens} >= {"30-patrol", "31-patrol-complete"},
              "Missing patrol tab and its final excerpt")
    if tabs >= 7:
        check(f"BOARD_STAMPS earned=6 entries={tabs*6} last={last}" in log, "Missing personal stamp audit")
        check({s.stem for s in screens} >= {"21-prospect", "22-triad", "23-journey", "24-draw", "25-tide"},
              "Missing new page photographs")
    world = base / "saves" / ("absmod-commission-" + base.name)
    sheet, = (world / "advancements").glob("*.json")
    scores, = (world / "ftbquests").glob("*.snbt")
    flags, team = json.loads(field.read(sheet)), read_table(scores)
    for suffix, name in enumerate(("open", "kitchen", "workshop", "hunt", "round", "veteran"), 0x58):
        check(flags.get("absmod:progression/commissions/" + name, {}).get("done"), "Missing " + name)
        task = f"56D0715C220000{suffix:02X}"
        quest = f"56D0715C110000{suffix:02X}"
        check(team["task_progress"].get(task) == 1, name)
        for key in (task, quest):
            check(0 < team["started"].get(key, 0) <= team["completed"].get(key, 0), key)
    print("BOARD_SAVED", base.name, f"orders=18 ftb=6 stamps=6/{tabs*6} last={last} views={len(screens)}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path)
    parser.add_argument("--lang", choices=["zh_cn", "en_us"],
                        help="Expected language (default: zh_cn for a new run, recorded language for --verify)")
    parser.add_argument("--compact", action="store_true", help="Use a 320 by 240 viewport at GUI scale 3")
    parser.add_argument("--compile-only", action="store_true")
    parser.add_argument("--verify", help="Read a closed field session")
    parser.add_argument("--timeout", type=int, default=420)
    options = parser.parse_args()
    stamp = str(time.time_ns() // 1_000_000)
    field.TESTS = field.ROOT / "build/season19"
    if options.verify:
        if options.compile_only:
            parser.error("--verify cannot be combined with --compile-only")
        if not re.fullmatch("[0-9]{13}", options.verify):
            parser.error("Expected a local numeric session")
        verify(field.TESTS / "commission" / options.verify, options.jar, archived=True, compact=options.compact,
               locale=options.lang)
        return
    options.lang = options.lang or "zh_cn"
    base = field.TESTS / "commission" / stamp
    libs, classes, resources = field.prepare("commission", base, options.jar, private_window=True)
    if options.compile_only:
        return
    settings = field.read(base / "options.txt").replace("lang:zh_cn", "lang:" + options.lang)
    field.write(base / "options.txt", settings + "guiScale:3\n")
    props = [f"-Dabsmod.commissionField=absmod-commission-{stamp}", f"-Dabsmod.testLocale={options.lang}"]
    if options.compact:
        props.append("-Dabsfield.compact=true")
    code, log = field.launch_client(base, libs, classes, resources, props, options.timeout)
    for line in log.splitlines():
        if re.match(r"FIELD_(PASS|FAIL|RESULT)\b", line):
            print(line, flush=True)
    if code:
        raise SystemExit(f"Commission checks failed. Inspect {base / 'qa.log'}")
    verify(base, options.jar, compact=options.compact, locale=options.lang)


if __name__ == "__main__":
    main()
