"""Open the two personal journals in new, isolated 1.21.1 clients. Run both locales in sequence."""

import argparse
import json
from pathlib import Path
import re
import time

import run
from journey_layout import GUARDIAN_PAGES, ROLE_PAGE_END, guardian_argument, guardian_pages

BASE = run.ROOT / "build/season22/preflight"
SCENES = "DAY SAME NIGHT READY FULL PEACE ADVENTURE TRIPS REOPEN KIT BACK".split()
TRIPS = {"TRIPS", "REOPEN", "KIT"}
ALTARS = [
    ("DAY", 12999, "night"), ("MISSING", 13000, "blossom"), ("BLOCKED", 22999, "space"),
    ("LATE", 23000, "night"), ("PEACE", 13000, "difficulty"), ("ADVENTURE", 13000, "world"),
]
VIEWS = [
    ("guardian-index", 1), ("guardian-plan", 14), ("day", 18), ("other-realm", 19), ("same-drake", 23),
    ("night", 18), ("ready", 18), ("full", 18), ("peace", 18), ("adventure", 18),
    ("trips-index", 1), ("trips-plan", 12), ("lich", 14), ("hydra", 16), ("optional", 22),
    ("missing-ashes", 18), ("missing-offering", 19), ("packed-meal", 16), ("packed-ashes", 18),
    ("packed-offering", 19), ("back", 15),
]
HISTORY = [("battle-log", 24), ("first-empty", 25), ("last-empty", 33)]
LANGUAGES = ("zh_cn", "en_us")


def check(valid, message):
    if not valid:
        raise AssertionError(message)


def observations(path):
    records = []
    for line in path.read_bytes().splitlines():
        if not line.startswith(b"PREFLIGHT_"):
            continue
        try:
            records.append(line.decode("utf-8"))
        except UnicodeDecodeError:
            records.append(line.decode("gb18030"))
    return records


def audit(lines, locale, guardians=GUARDIAN_PAGES):
    def fields(name):
        prefix = "PREFLIGHT_" + name + " "
        return [line[len(prefix):] for line in lines if line.startswith(prefix)]

    check(not fields("FAIL") and lines[-2:] == ["PREFLIGHT_PASS books=11 rewards=0 bookSummons=0 ritualSummons=1",
                                               "PREFLIGHT_CLOSED"],
          f"Incomplete preflight run {fields('FAIL')}")
    check(not fields("OVERFLOW"), f"Clipped book text {fields('OVERFLOW')}")
    players = fields("OWNER")
    check(len(players) == 1 and re.fullmatch(r"[0-9a-f-]{36}", players[0]), "Expected one player")
    check(fields("USE") == [f"{name} sameSlot=true predictedWrite=false" for name in SCENES],
          "Missing client book use or a client-side overwrite")
    pages = fields("PAGES")
    check(len(pages) == len(SCENES), "Missing page checks")
    counts = {}
    for scene, row in zip(SCENES, pages, strict=True):
        m = re.fullmatch(r"(\w+) total=(\d+) maxLines=(\d+) history=(true|false) lang=(\w+)", row)
        check(m and m[1] == scene and m[5] == locale, f"Wrong view or locale {row}")
        n = int(m[2])
        expedition = scene in TRIPS
        check(n == (22 if expedition else guardians) and counts.setdefault(expedition, n) == n
              and 1 <= int(m[3]) <= 14 and (m[4] == "true") == (not expedition and n >= 33),
              f"Wrong journal or clipped text {row}")
    check(fields("READ") == [f"{s} pages={counts[s in TRIPS]} server=true slot=0 paid=0" for s in SCENES],
          "Server and client page check failed")
    check(fields("ARROW") == ["18 19", "19 18", "13 14", "14 13"], "Missing page turns")
    check(fields("ALTAR") == [f"{s} time={t} expected={k} paid=0" for s, t, k in ALTARS],
          "Unexpected altar attempt")
    hints = fields("HINT")
    check(fields("SUMMON") == ["bell_hare crystal=1 carrot=1 discarded=true rewards=0"], "Wrong ritual cost")
    keys = [f"moonveil.absmod.{key}" for _, _, key in ALTARS] + ["guardian.absmod.summon"]
    check(len(hints) == len(keys), "Missing altar feedback")
    for key, row in zip(keys, hints, strict=True):
        name, text = row.split(" ", 1)
        check(name == key and text and ".absmod." not in text and "\ufffd" not in text
              and bool(re.search(r"[\u4e00-\u9fff]", text)) == (locale == "zh_cn"), f"Wrong feedback {row}")
    history = HISTORY.copy() if counts[False] >= 33 else []
    if guardians >= ROLE_PAGE_END:
        history.insert(2, ("first-roles", 34))
        history.append(("last-roles", 42))
    views = VIEWS[:5] + history + VIEWS[5:]
    check(fields("VIEW") == [f"{name} page={page}" for name, page in views], "Wrong screenshot sequence")
    return players[0], counts, views


def verify(session, jar, requested=None):
    check(re.fullmatch(r"\d{13}", session), "Expected a local preflight session ID")
    base = BASE / session
    locale = run.read(base / "locale.txt").strip()
    check(locale in LANGUAGES and (not requested or requested == locale), "Wrong locale")
    profile = json.loads(run.read(base / "profile.json"))
    check(profile == {p.name: run.digest(p) for p in (base / "mods").glob("*.jar")}, "Profile changed")
    check(not jar or profile.get(jar.name) == run.digest(jar), "Wrong mod build")
    package, = (base / "mods").glob("absmod-neoforge-*.jar")
    owner, counts, views = audit(observations(base / "qa.log"), locale, guardian_pages(package))
    for name, _ in views:
        check((base / "screenshots" / f"{name}.png").stat().st_size > 5000, f"No image for {name}")
    save = base / "saves" / f"absmod-preflight-{session}"
    record, = (save / "advancements").glob("*.json")
    check(record.stem == owner, "Different player in save")
    for name, progress in json.loads(run.read(record)).items():
        if not isinstance(progress, dict) or not progress.get("done"):
            continue
        check(not name.startswith(("absmod:expeditions/", "cataclysm:kill_", "twilightforest:progress_"))
              and not re.fullmatch(r"absmod:progression/(?:\w+_victory|nine_guardians|moonveil_call)", name),
              f"Unexpected victory or summon {name}")
    print("PREFLIGHT_CHECKED", session, locale, f"guardians={counts[False]} trips={counts[True]}",
          f"books=11 views={len(views)} arrow_turns=4 rejected_rituals=6 summons=1 rewards=0")
    return locale, profile, counts


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path)
    parser.add_argument("--lang", choices=LANGUAGES, help="Limit to one locale. By default run both.")
    parser.add_argument("--timeout", type=int, default=480)
    task = parser.add_mutually_exclusive_group()
    task.add_argument("--verify", metavar="SESSION", nargs="+")
    task.add_argument("--compile-only", action="store_true")
    args = parser.parse_args()
    results = []
    if args.verify:
        results.extend(verify(session, args.jar, args.lang) for session in args.verify)
    else:
        run.TESTS = BASE
        for locale in ([args.lang] if args.lang else LANGUAGES):
            base = BASE / str(time.time_ns() // 1_000_000)
            lib, classes, cfg = run.prepare("preflight", base, args.jar)
            if args.compile_only:
                return
            run.write(base / "locale.txt", locale + "\n")
            options = run.read(base / "options.txt").replace("lang:zh_cn", "lang:" + locale)
            run.write(base / "options.txt", options + "guiScale:3\n")
            props = ["-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8", guardian_argument(base),
                     f"-Dabsmod.preflightField=absmod-preflight-{base.name}", f"-Dabsmod.preflightLocale={locale}"]
            code, _ = run.launch_client(base, lib, classes, cfg, props, args.timeout)
            for line in observations(base / "qa.log"):
                print(line, flush=True)
            check(code == 0, f"See {base / 'qa.log'}")
            results.append(verify(base.name, args.jar, locale))
    if len(results) > 1:
        check(len(results) == 2 and {r[0] for r in results} == set(LANGUAGES)
              and results[0][1:] == results[1][1:], "Locale mismatch in builds or page counts")
        print("PREFLIGHT_BILINGUAL", "two independent single-player saves, no direct advancement grants")


if __name__ == "__main__":
    main()
