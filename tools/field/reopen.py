"""Reopen only a completed guardian test save copy and compare actual FTB translations, links and team progress."""

import argparse
import json
from pathlib import Path
import re
import shutil
import subprocess
import time

import run
from verify import check, read_table
from quests.prepare_update import comparable

QUESTS = Path("config/ftbquests/quests")
EXPORT = run.ROOT / "quest-packs/ftb-1.21.1" / QUESTS
BASE = run.ROOT / "build/forge18/reopen"


def snapshot(folder):
    paths = [p for p in folder.rglob("*") if p.name != "session.lock" and p.is_file()]
    check(all(p.resolve() == p for p in paths), f"Linked source in {folder}")
    return {p.relative_to(folder).as_posix(): run.digest(p) for p in paths}


def closed_copy(path):
    src = path.resolve()
    check(src.is_dir() and src.parent.name == "saves" and (src / "level.dat").is_file()
          and re.fullmatch("absmod-guardians-[0-9]+", src.name)
          and (run.ROOT / "build").resolve() in src.parents,
          "Use a closed guardian verification world under the repository build folder")
    return src


def reference(base, revision):
    """Materialize only the prior release descriptor and six tracked quest files, never checkout code."""
    if not revision:
        return EXPORT, read_table(run.ROOT / "docs/RELEASE_1211.json")
    check(re.fullmatch(r"[a-f0-9]{7,40}", revision), "Specify a prior commit by ID")
    destination = base / "reference"
    for path in [Path("docs/RELEASE_1211.json"), *(p.relative_to(run.ROOT) for p in EXPORT.rglob("*.snbt"))]:
        output = destination / path
        recorded = subprocess.check_output(["git", "show", revision + ":" + path.as_posix()], cwd=run.ROOT)
        if not output.exists():
            output.parent.mkdir(exist_ok=True, parents=True)
            output.write_bytes(recorded)
        check(output.read_bytes() == recorded, f"Baseline changed at {path}")
    return destination / EXPORT.relative_to(run.ROOT), read_table(destination / "docs/RELEASE_1211.json")


def quest_data(export):
    chapters, victories, links = [], {}, {}
    for path in sorted((export / "chapters").glob("*.snbt")):
        chapter = read_table(path)
        chapters.append(chapter["id"])
        for quest in chapter["quests"]:
            key = quest["id"]
            check(key not in links, f"Duplicate quest {key}")
            links[key] = quest
            for task in quest["tasks"]:
                name = task.get("advancement", "")
                if name.startswith("absmod:progression/"):
                    victories[name.split("/")[-1]] = key
    return chapters, victories, links


def check_pack(pack, export):
    for path in export.rglob("*.snbt"):
        actual = pack / path.relative_to(export)
        check(comparable(read_table(actual)) == comparable(read_table(path)), f"Different FTB content in {actual}")


def team(world):
    return {p.name: read_table(p) for p in (world / "ftbquests").glob("*.snbt")}


def profile_source(instance):
    if not instance:
        return "export"
    return "rehearsal" if (run.ROOT / "build").resolve() in instance.resolve().parents else "instance"


def verify(base, instance=None):
    manifest = read_table(base / "reopen.json")
    locale = manifest["locale"]
    export, release = reference(base, manifest.get("baseline"))
    check(release["sha256"] == manifest["sha256"], "Different reference JAR")
    actual = {p.name: run.digest(p) for p in (base / "mods").glob("*.jar")}
    check(actual == read_table(base / "profile.json") and
          actual.get(manifest["file"]) == manifest["sha256"], "Test dependency changed")
    if instance:
        compared = {p.name: run.digest(p) for p in (instance / "mods").glob("*.jar")}
        check(compared == actual, f"Profile differs from the completed test in {base}")
        check_pack(instance / QUESTS, export)
        print("PROFILE_MATCH", profile_source(instance), f"mods={len(compared)}", instance.name)
    saved = base / "saves" / manifest["name"]
    before = read_table(base / "team-before.json")
    after = team(saved)
    mode = manifest.get("claim", "off")
    if mode == "claim":
        check(len(before) == 1 and before.keys() == after.keys(), "Missing original team")
        key, = before
        claims = after[key]["claimed_rewards"]
        check(not before[key]["claimed_rewards"] and len(claims) == 1, "Expected exactly one new claim")
        before[key]["claimed_rewards"] = claims
    check(before and after == before, "Saved FTB team data changed")
    check_pack(base / QUESTS, export)
    fields = read_table(base / "rendered-quests.json")
    check(fields == read_table(export / "lang" / (locale + ".snbt")), "Localized client text mismatch")
    entries = read_table(base / "rendered-links.json")
    _, _, links = quest_data(export)
    check(entries.keys() == links.keys(), "Client quests differ from the export")
    counts = deps = 0
    for key, quest in links.items():
        data = entries[key]
        check(data["optional"] == quest.get("optional", False), f"Optional flag on {key}")
        check(data["dependencies"] == sorted(quest.get("dependencies", [])), f"Dependencies of {key}")
        deps += len(data["dependencies"])
        for section in ("tasks", "rewards"):
            check(data[section] == sorted(t["id"] for t in quest.get(section, [])), f"{section} of {key}")
        for task in quest["tasks"]:
            if task["type"] == "item":
                count = task.get("count", 1)
                check(data["limits"][task["id"]] == count, f"Quantity of {key}")
                counts += int(count > 1)
    log = (base / "qa.log").read_text(encoding="utf-8-sig", errors="replace")
    if mode != "off":
        match = receipt(log, mode)
        if mode == "replay":
            check(match == manifest["receipt"], "Receipt timestamp or level changed across upgrade")
    check("GUARDIAN_REOPEN 9/9 + finale" in log and "FIELD_PASS reopen" in log and "FIELD_FAIL" not in log,
          "Preparation is not a passed field check")
    check((base / "screenshots/temper.png").is_file(), "Missing client screenshot")
    print("REOPEN_PASS", base.name, locale, manifest["sha256"][:12],
          "source=" + manifest.get("source", "unrecorded"), f"quests={len(links)}",
          f"fields={len(fields)} links={deps} multi={counts} teams={len(before)} saved={saved}")


def receipt(log, mode):
    paid, = re.findall(fr"FIELD_RESULT claim={mode} before=(\d+) paid=(\d+) replay=(\d+) timestamp=(\d+)", log)
    start, end, repeat, stamp = map(int, paid)
    check(end == repeat == start + int(mode == "claim") and stamp > 0, "Invalid one-time payment")
    return {"level": end, "timestamp": stamp}


def verify_pair(first_id, second_id, instance, *, rehearsal=False):
    """Verify either an isolated rehearsal or a live profile without mixing their evidence."""
    expected = "rehearsal" if rehearsal else "instance"
    check(instance is not None and profile_source(instance) == expected,
          "Expected an isolated build profile" if rehearsal else "Expected a live installation")
    check(first_id != second_id and all(re.fullmatch(r"[0-9]{13}", key) for key in (first_id, second_id)),
          "Expected two different numeric session IDs")
    first, second = BASE / first_id, BASE / second_id
    start, end = (read_table(folder / "reopen.json") for folder in (first, second))
    check(start["source"] == expected and end["source"] == "resaved", "Wrong source for initial run or resave")
    check(start.get("baseline") is None and end.get("baseline") is None,
          "Both passes must use the current release")
    check(start["sha256"] == end["sha256"] and start["file"] == end["file"], "Release changed during replay")
    check({start["locale"], end["locale"]} == {"zh_cn", "en_us"}, "Expected both languages")
    check(start["name"] == "absmod-guardians-" + first_id and end["name"] == "absmod-guardians-" + second_id
          and end["copiedFrom"] == start["name"], "Replays are not consecutive")
    check(start["claim"] == end["claim"] == "replay" and start["receipt"] == end["receipt"],
          "Missing or changed reward receipt")
    source = re.fullmatch(r"absmod-guardians-([0-9]{13})", start["copiedFrom"])
    check(source and source[1] not in (first_id, second_id), "Missing original guardian fixture")
    original = BASE / source[1]
    prior = read_table(original / "reopen.json")
    check(prior["name"] == start["copiedFrom"] and prior["claim"] in ("claim", "replay"),
          "Original fixture has no payment history")
    prior_log = (original / "qa.log").read_text(encoding="utf-8-sig", errors="replace")
    check(receipt(prior_log, prior["claim"]) == start["receipt"], "Original receipt differs")
    before = team(closed_copy(original / "saves" / prior["name"]))
    for folder in (first, second):
        check(read_table(folder / "team-before.json") == before, "Different team or quest progress at entry")
        verify(folder, instance)
    check(read_table(first / "rendered-links.json") == read_table(second / "rendered-links.json"),
          "Quest links changed after resaving")
    label = "REOPEN_REHEARSAL_PAIR_PASS" if rehearsal else "REOPEN_PAIR_PASS"
    print(label, source[1], first_id, second_id, "teams=" + str(len(before)),
          "level=" + str(start["receipt"]["level"]), "timestamp=" + str(start["receipt"]["timestamp"]))


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("source", nargs="?", type=Path, help="Closed world produced by the guardian test")
    cli.add_argument("--lang", choices=["zh_cn", "en_us"], default="zh_cn")
    options = cli.add_mutually_exclusive_group()
    options.add_argument("--instance", type=Path, help="Copy the exact recorded installation, including its FTB export")
    options.add_argument("--quests", type=Path, help="Read a previous game's reserialized test chapters")
    options.add_argument("--claim-on", metavar="COMMIT",
                         help="Claim the test XP on a copy, using the source test's matching older JAR and chapter")
    cli.add_argument("--compile-only", action="store_true")
    cli.add_argument("--verify", help="Read a completed numeric test ID without starting another client")
    pairs = cli.add_mutually_exclusive_group()
    pairs.add_argument("--verify-pair", nargs=2, metavar=("INSTALLED", "RESAVED"),
                       help="Require a pair recorded against a live installation and the original team")
    pairs.add_argument("--verify-rehearsal", nargs=2, metavar=("PREPARED", "RESAVED"),
                       help="Check a prepared profile under build/ and its bilingual replay, never a live installation")
    cli.add_argument("--timeout", type=int, default=420)
    args = cli.parse_args()
    if args.verify_pair or args.verify_rehearsal:
        if not args.instance or args.verify or args.source or args.compile_only:
            cli.error("Supply one pair of session IDs with --instance only")
        verify_pair(*(args.verify_pair or args.verify_rehearsal), args.instance,
                    rehearsal=args.verify_rehearsal is not None)
        return
    if args.verify:
        check(re.fullmatch("[0-9]{13}", args.verify), "Invalid ID")
        if args.claim_on or args.quests or args.source or args.compile_only:
            cli.error("Recheck saved evidence with --verify and, optionally, --instance")
        verify(BASE / args.verify, args.instance)
        return
    if not args.source and not args.compile_only:
        cli.error("Supply a completed test world")
    source = closed_copy(args.source) if args.source else None
    stamp = str(time.time_ns() // 1_000_000)
    run.TESTS = BASE
    base = BASE / stamp
    export, release = reference(base, args.claim_on)
    mode, paid = "off", None
    origin = "commit" if args.claim_on else "resaved" if args.quests else profile_source(args.instance)
    if args.claim_on:
        check(source is not None, "The claim test requires a source")
        mode = "claim"
        args.instance = source.parents[1]
    elif source is not None and (source.parents[1] / "reopen.json").is_file():
        previous = source.parents[1]
        prior = read_table(previous / "reopen.json")
        if prior.get("claim", "off") != "off":
            mode = "replay"
            paid = receipt((previous / "qa.log").read_text(encoding="utf8", errors="replace"), prior["claim"])
    pack = (args.instance / QUESTS if args.instance else args.quests or export).resolve()
    check_pack(pack, export)
    mods = (args.instance / "mods").resolve() if args.instance else None
    jar = mods / release["file"] if mods else None
    if jar:
        check(run.digest(jar) == release["sha256"], f"Unrecognized release {jar}")
    libs, classes, cfg = run.prepare("reopen", base, jar, mods_from=mods, quests_from=pack, private_window=True)
    if mods:
        check({p.name: run.digest(p) for p in mods.glob("*.jar")} == read_table(base / "profile.json"),
              "Test does not match every installed JAR")
    if args.compile_only:
        return
    name = "absmod-guardians-" + stamp
    folder = base / "saves" / name
    original = snapshot(source)
    shutil.copytree(source, folder, ignore=shutil.ignore_patterns("session.lock"))
    check(snapshot(folder) == original, "Test copy incomplete")
    chapters, victories, _ = quest_data(export)
    text = read_table(export / "lang" / (args.lang + ".snbt"))
    run.write(base / "expected.json", json.dumps({"chapters": chapters, "victories": victories,
              "titles": {k: True for k in text if k.startswith("task.")}}))
    run.write(base / "reopen.json", json.dumps({"name": name, "locale": args.lang, "file": release["file"],
              "sha256": release["sha256"], "copiedFrom": source.name, "source": origin,
              "baseline": args.claim_on, "claim": mode, "receipt": paid}))
    run.write(base / "team-before.json", json.dumps(team(source)))
    settings = run.read(base / "options.txt").replace("lang:zh_cn", "lang:" + args.lang)
    run.write(base / "options.txt", settings + "guiScale:3\n")
    flags = [f"-Dabsmod.reopenField={name}", f"-Dabsmod.testLocale={args.lang}"]
    flags += [f"-Dabsmod.testClaim={mode}"]
    if paid:
        flags.append(f"-Dabsmod.testXp={paid['level']}")
    code, log = run.launch_client(base, libs, classes, cfg, flags, args.timeout)
    check(snapshot(source) == original, "Source changed during the test")
    for entry in log.splitlines():
        if entry.startswith(("GUARDIAN_REOPEN", "FIELD_")):
            print(entry)
    check(code == 0, f"Game exited with {code}, see {base / 'qa.log'}")
    verify(base, args.instance if not args.claim_on else None)


if __name__ == "__main__":
    main()
