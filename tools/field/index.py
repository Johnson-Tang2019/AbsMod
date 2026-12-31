"""Test handbook search, local page notes and unaffected journal links in a new client profile."""

import argparse
import json
from pathlib import Path
import re
import time
from zipfile import ZipFile

import run as field
from journey_layout import GUARDIAN_PAGES, ROLE_PAGE_END, guardian_argument, guardian_pages, layout, viewport
from verify import check, read_table


def verify(base, supplied, *, archived=False, compact=False, controls=False, minimal=False, locale=None):
    jar, = (base / "mods").glob("absmod-neoforge-*.jar")
    profile = read_table(base / "profile.json")
    check({path.name: field.digest(path) for path in (base / "mods").glob("*.jar")} == profile, "Profile changed")
    if supplied:
        check(field.digest(supplied) == profile[jar.name], "Different candidate")
    last, _ = layout(jar, archived=archived)
    guardians = guardian_pages(jar) if last >= 152 else 0
    log = field.read(base / "qa.log")
    check(f"FIELD_PASS index pages={last} search=2 saved=117 last={last} links=4 board=1" in log
          and "FIELD_FAIL" not in log, "Incomplete index check")
    pages = re.findall(r"(?m)^FIELD_RESULT page=(\d+) lines=(\d+)$", log)
    first = 1 if last >= 152 else 113
    check([int(page) for page, _ in pages] == list(range(first, last+1))
          and all(1 <= int(n) <= 14 for _, n in pages), "Missing or overflowing pages")
    check([name for name, _ in re.findall(r"(?m)^FIELD_RESULT book=(\S+) link=(\d+)$", log)]
          == ["09-compass", "10-map", "11-crystal", "12-vanilla"], "Missing book navigation")
    pictures = sorted((base / "screenshots").glob("*.png"))
    expected_pictures = 18 if last >= 152 else 14 if last == 146 else 13
    if not archived or not re.match(r"absmod-neoforge-0\.(?:[0-9]|[12][0-9]|3[0-8])\.", jar.name):
        check(("INDEX_TITLES_PASS 203 209" + (" 220" if last >= 220 else "")) in log, "Missing title search")
        check((base / "screenshots/19-alias.png").is_file(), "Missing alias search")
        expected_pictures += 1
    with ZipFile(jar) as package:
        shortcuts = "com/abyssredemption/absmod/client/GuideShortcut.class" in package.namelist()
    if shortcuts:
        check(log.count("INDEX_SHORTCUT_PASS chords=FRJK external=4 conflict=1 action=238") == 1
              and (base / "screenshots/23-operation.png").is_file(), "Missing Ctrl+F/R/J/K or localized action check")
        expected_pictures += 1
    if guardians >= ROLE_PAGE_END:
        check((base / "screenshots/20-role-end.png").is_file(), "Missing last guardian role report")
        expected_pictures += 1
    if guardians == GUARDIAN_PAGES:
        for shot in ("21-duels", "22-duel-end"):
            check((base / "screenshots" / f"{shot}.png").is_file(), "Missing guardian challenge page " + shot)
        expected_pictures += 2
    tested = "CONTROL_ROWS_PASS" in log
    if controls or tested:
        check(tested, "Control panel check did not finish")
        expected = ("overview", "weapons", "petalweaver", "settings", "rebound", "unbound")
        check(all((base / "screenshots" / f"keys-{name}.png").is_file() for name in expected),
              "Missing key reference captures")
        expected_pictures += len(expected)
        guns = any(name.startswith("tacz-") for name in profile)
        check(not minimal or not guns and not any(name.startswith("curios-") for name in profile),
              "Optional keys still installed")
        check(f"CONTROL_ROWS_PASS pages=18 optional={str(guns).lower()}" in log
              and log.count("CONTROL_EXCLUDED") == 4 + len(re.findall(r"(?m)^INDEX_LINK book=", log)),
              "Key reference coverage for books and deep links")
    check(len(pictures) == expected_pictures and all(p.stat().st_size for p in pictures),
          "Missing handbook photographs")
    if last >= 146:
        check((base / "screenshots/14-last.png").is_file(), "Missing last page")
    if last < 152 and locale:
        check(f"lang:{locale}" in field.read(base / "options.txt").splitlines(), "Unexpected index language")
    if last >= 152:
        viewport(log, locale=locale, compact=compact)
        for name, count in (("landmarks", 15), ("trips", 22), ("guardians", guardians)):
            details = re.findall(rf"(?m)^INDEX_BOOK {name} page=(\d+) lines=(\d+)$", log)
            check([int(page) for page, _ in details] == list(range(1, count + 1))
                  and all(1 <= int(lines) <= 14 for _, lines in details), "Missing or overflowing " + name)
        links = [("trips", "12"), ("guardians", "14"), ("guardians", "24"), ("guardians", "33")]
        if guardians >= ROLE_PAGE_END:
            links.extend([("guardians", "42"), ("guardians", "33")])
        if guardians == GUARDIAN_PAGES:
            links.extend(("guardians", str(n)) for n in (24, 1, 43, 47, 43, 1))
        check(re.findall(r"(?m)^INDEX_LINK book=(\w+) link=(\d+)$", log) == links,
              "Wrong preflight or review links")
        check({p.stem for p in pictures} >= {"15-trip-check", "16-guardian-check", "17-review", "18-review-end"},
              "Missing compact journal photographs")
    notes = json.loads(field.read(base / "config/absmod-guide.json"))
    check(notes == {"last": last, "stars": [117]}, "Unexpected page notes")
    print("INDEX_NOTES_PASS", base.name, f"last={last} stars=117", flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path)
    parser.add_argument("--lang", choices=["zh_cn", "en_us"],
                        help="Expected language (default: zh_cn for a new run, recorded language for --verify)")
    parser.add_argument("--compact", action="store_true", help="Use a 320 by 240 viewport at GUI scale 3")
    parser.add_argument("--compile-only", action="store_true")
    parser.add_argument("--controls", action="store_true", help="Exercise live bindings and the vanilla key editor")
    parser.add_argument("--minimal", action="store_true", help="Omit TaCZ and Curios in this private profile")
    parser.add_argument("--verify", help="Recheck handbook page notes, screenshots and links in a closed run")
    parser.add_argument("--timeout", type=int, default=420)
    options = parser.parse_args()
    if options.minimal and not options.controls:
        parser.error("--minimal requires --controls")
    field.TESTS = field.ROOT / "build/season19"
    if options.verify:
        if options.compile_only:
            parser.error("--verify cannot be combined with --compile-only")
        check(re.fullmatch(r"[0-9]{13}", options.verify), "Expected a numeric index session")
        verify(field.TESTS / "index" / options.verify, options.jar, archived=True, compact=options.compact,
               controls=options.controls, minimal=options.minimal, locale=options.lang)
        return
    options.lang = options.lang or "zh_cn"
    base = launch(options.jar, options.lang, options.compact, options.timeout, compile_only=options.compile_only,
                  controls=options.controls, minimal=options.minimal)
    if not options.compile_only:
        verify(base, options.jar, compact=options.compact, controls=options.controls, minimal=options.minimal,
               locale=options.lang)


def launch(jar, locale, compact, timeout, *, compile_only=False, controls=False, minimal=False):
    """Create a new profile for one client. The fit audit reuses this exact run."""
    field.TESTS = field.ROOT / "build/season19"
    base = field.TESTS / "index" / str(time.time_ns() // 1_000_000)
    libs, classes, resources = field.prepare("index", base, jar, private_window=True)
    if compile_only:
        return base
    package, = (base / "mods").glob("absmod-neoforge-*.jar")
    layout(package)
    settings = field.read(base / "options.txt").replace("lang:zh_cn", "lang:" + locale)
    field.write(base / "options.txt", settings + "guiScale:3\n")
    props = ["-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8", guardian_argument(base),
             f"-Dabsmod.indexField=absmod-index-{base.name}", f"-Dabsmod.testLocale={locale}"]
    if compact:
        props.append("-Dabsfield.compact=true")
    if controls:
        props += ["-Dabsfield.controls=true", f"-Dabsfield.optional={str(not minimal).lower()}"]
    if minimal:
        profile = read_table(base / "profile.json")
        # DaoMod and Cataclysm require Curios. Keep them in all normal runs.
        for mask in ("tacz-*.jar", "curios-*.jar", "abyssredemptiondaomod-*.jar",
                     "L_Ender*s Cataclysm*.jar", "lionfishapi-*.jar"):
            optional, = (base / "mods").glob(mask)
            check(optional.resolve() == optional and profile.pop(optional.name) == field.digest(optional),
                  "Unexpected optional mod copy")
            optional.rename(base / (optional.name + ".disabled"))
        field.write(base / "profile.json", json.dumps(profile, indent=2) + "\n")
    code, log = field.launch_client(base, libs, classes, resources, props, timeout)
    for line in log.splitlines():
        if re.match(r"FIELD_(PASS|FAIL|RESULT|LAYOUT)\b", line):
            print(line, flush=True)
        if line.startswith("INDEX_FIT "):
            row = json.loads(line.removeprefix("INDEX_FIT "))
            if row["errors"]:
                print("GUIDE_FIT_FAIL", locale, row["book"], row["page"], row["errors"],
                      f"lines={row['lines']} width={row['width']}", flush=True)
    if code or "FIELD_FAIL" in log:
        print(log[-1600:])
        raise SystemExit(f"Handbook checks failed. Inspect {base / 'qa.log'}")
    return base


if __name__ == "__main__":
    main()
