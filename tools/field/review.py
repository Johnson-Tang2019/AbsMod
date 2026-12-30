"""Verify solo Bell Hare records on a clean survival world and a second launch of that same save."""

import argparse
import base64
from collections import Counter
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import tempfile
import time

import run
from journey_layout import ROLE_PAGE_END, guardian_argument, guardian_pages
from verify import check, profile, read_table, records


BASE = run.ROOT / "build/season22/review"
PHASES = ("initial", "reopen")
GOALS = {0x1E: "bell_hare_victory", **{0x7B + i: "review/" + name for i, name in enumerate(
    ("clear", "again", "clean", "overworld", "nether", "end"))}}
FIELDS = ("wins", "best", "last", "hits", "losses", "clean")
VIEWS = {"empty": 0, "first": 1, "again": 2, "reopen": 2}
STEPS = {"initial": [("empty", 0, 0), ("withdraw", 1, 0), ("first", 2, 1), ("again", 3, 2), ("finish", 3, 2)],
         "reopen": [("reopen", 3, 2), ("finish", 3, 2)]}


def world(base):
    return base / "saves" / ("absmod-review-" + base.name)


def closed_files(save):
    player, = (save / "playerdata").glob("*.dat")
    team, = (save / "ftbquests").glob("*.snbt")
    return [save / "level.dat", player, team, save / "advancements" / (player.stem + ".json"),
            save / "stats" / (player.stem + ".json")]


def backup(base):
    """Keep the first close separately before the integrated server reopens this world."""
    original = world(base)
    archived = base / "initial-save"
    archived.mkdir()
    for src in closed_files(original):
        dest = archived / src.relative_to(original)
        dest.parent.mkdir(exist_ok=True)
        shutil.copy2(src, dest)
        check(run.digest(src) == run.digest(dest), "Failed to archive " + src.name)


def progression(base, save):
    _, player, team_file, adv_file, stats = closed_files(save)
    chapter = read_table(base / "config/ftbquests/quests/chapters/absmod_progression.snbt")
    quests = {entry["id"]: entry for entry in chapter["quests"]}
    team, adv = read_table(team_file), read_table(adv_file)
    data = read_table(stats)["stats"]
    check(data.get("minecraft:killed", {}).get("absmod:bell_hare") == 2
          and data.get("minecraft:used", {}).get("minecraft:golden_apple") == 1
          and not data["minecraft:custom"].get("minecraft:deaths", 0), "Wrong survival stats")
    result = {}
    for suffix, key in GOALS.items():
        quest, task = (f"56D0715C{part}0000{suffix:02X}" for part in ("11", "22"))
        path = "absmod:progression/" + key
        expected = suffix <= 0x7D
        entry, = quests[quest]["tasks"]
        check(entry["id"] == task and entry["type"] == "advancement" and entry["advancement"] == path
              and not entry.get("criterion") and not quests[quest].get("rewards"), "Wrong quest " + key)
        done = adv.get(path, {})
        check(bool(done.get("done")) == expected and bool(done.get("criteria", {}).get("complete")) == expected,
              "Wrong individual advancement " + key)
        completed = [team["completed"].get(k, 0) for k in (quest, task)]
        check(team["task_progress"].get(task, 0) == int(expected)
              and all((stamp > 0) == expected for stamp in completed), "Wrong quest credit " + key)
        result[key] = (done, completed)
    return player.stem, team_file.stem, result, team["claimed_rewards"]


def disk(base, owner, final):
    reader = run.MOD / "src/reviewfield/checks/ReviewSaveCheck.java"
    cp = run.read(run.MD / "clientLegacyClasspath.txt").splitlines() + [str(run.MD / "artifacts/neoforge-21.1.265.jar")]
    with tempfile.TemporaryDirectory(prefix="read-", dir=BASE) as scratch:
        command = [str(run.JAVA), "-Xmx192m", "-XX:ActiveProcessorCount=2", "-cp", os.pathsep.join(cp),
                   str(reader), str(base / "initial-save"), str(world(base)), owner, *map(str, final)]
        result = subprocess.run(command, cwd=scratch, check=True, timeout=60, stdout=subprocess.PIPE)
    row, = records(result.stdout.decode("utf8", "replace").splitlines(), "REVIEW_DISK")
    check(row == dict(player=owner, copies="4", wins="2", clean="1", crests="2", pending="0"), "Missing disk result")
    print("REVIEW_DISK", owner, "copies=4 wins=2 clean=1 crests=2 pending=0", flush=True)


def named(lines, tag):
    names = [line.split()[1] for line in lines if line.startswith(tag + " ")]
    return list(zip(names, records(lines, tag), strict=True))


def combat(lines, owner):
    """Derive both records from damage and death events, not the game's record counters."""
    summons = records(lines, "REVIEW_SPAWN")
    check([r["round"] for r in summons] == ["1", "2", "3"] and len({r["id"] for r in summons}) == 3
          and all(float(r["hp"]) == 96 and r["ai"] == "true" for r in summons), "Wrong initial guardians")
    swings = records(lines, "REVIEW_SWING")
    check(len({s["id"] for s in swings}) == len(swings) and all(int(a["seq"]) < int(b["seq"])
          for a, b in zip(swings, swings[1:])), "Duplicate or out-of-order attack")
    apple, = records(lines, "REVIEW_APPLE")
    shield = float(apple["absorption"])
    impacts = records(lines, "REVIEW_LOSS")
    check(shield == 4 and impacts, "No golden apple control")
    for number, impact in enumerate(impacts, 1):
        shield -= float(impact["absorbed"])
        check(impact["round"] == "2" and int(impact["n"]) == number and float(impact["hpLoss"]) == 0
              and float(impact["absorbed"]) > 0 and abs(float(impact["remaining"]) - shield) < 1e-4
              and shield > 0, "Not a fully absorbed strike")
    deaths = records(lines, "REVIEW_DEATH")
    check([d["round"] for d in deaths] == ["2", "3"], "Unexpected victory after withdrawal")
    hits = records(lines, "REVIEW_HIT")
    rows = [[0] * 6]
    for group in (swings, hits):
        check(all(r["round"] in ("1", "2", "3") for r in group)
              and [r["round"] for r in group] == sorted(r["round"] for r in group), "Out-of-round combat")
    for attempt in ("1", "2", "3"):
        cuts = [s for s in swings if s["round"] == attempt]
        net = [h for h in hits if h["round"] == attempt]
        check(len(cuts) >= len(net) > 0 and all(s["style"] == ("DARK" if attempt == "3" else "NORMAL")
              for s in cuts), "Wrong style or lack of authorized swings " + attempt)
        previous, last = 96.0, 0
        for n, hit in enumerate(net, 1):
            check(int(hit["n"]) == n and int(hit["tick"]) > last and float(hit["from"]) == previous
                  and 0 <= float(hit["to"]) < previous and (hit["awake"] == "true") == (previous <= 48),
                  "Discontinuous health changes " + attempt)
            previous, last = float(hit["to"]), int(hit["tick"])
        if attempt == "1":
            check(len(net) == 1 and previous > 48, "Withdrawal did not follow one opening cut")
            continue
        death = deaths[int(attempt) - 2]
        losses = len(impacts) if attempt == "2" else 0
        check(previous == 0 and sum(float(h["to"]) == 48 for h in net) == 1
              and int(death["tick"]) == last and int(death["hits"]) == len(net)
              and int(death["losses"]) == losses, "Missing half-health gate or mismatched death")
        if losses:
            check(int(net[0]["tick"]) < int(impacts[0]["tick"]) < int(net[1]["tick"]), "Strike not between cuts")
        rows.append([len(rows), min(rows[-1][1] or last, last), last, len(net), losses, int(not losses)])
    earned = Counter((name, event["owner"], event["round"]) for name, event in named(lines, "REVIEW_EARN"))
    expected = Counter(("absmod:progression/" + GOALS[key], owner, attempt) for key, attempt in
                       ((0x1E, "2"), (0x7B, "2"), (0x7C, "3"), (0x7D, "3")))
    check(earned == expected, "Missing, duplicated or early awards " + str(earned))
    return rows


def validate(base, owner):
    package, = (base / "mods").glob("absmod-neoforge-*.jar")
    guardians = guardian_pages(package)
    books = {}
    rows = []
    for phase in PHASES:
        lines = (base / (phase + ".log")).read_text(encoding="utf-8-sig", errors="replace").splitlines()
        reopen = str(phase == "reopen").lower()
        check(records(lines, "REVIEW_PROFILE") == [dict(locale="zh_cn", player=owner, reopen=reopen)],
              "Wrong client session " + phase)
        acks = len(records(lines, "REVIEW_SWING"))
        check(not records(lines, "FIELD_FAIL") and [line for line in lines if line.startswith("FIELD_PASS ")]
              == [f"FIELD_PASS review reopen={reopen} acks={acks} wins=2 clean=1 crests=2 goals=3"],
              "Incomplete " + phase)
        if phase == "initial":
            rows = combat(lines, owner)
        else:
            for event in ("SPAWN", "HIT", "SWING", "DEATH", "EARN", "LOSS", "APPLE"):
                check(not records(lines, "REVIEW_" + event), "Repeated combat on reload " + event)
        snapshots = named(lines, "REVIEW_ROW")
        for (tag, result), (label, attempts, wins) in zip(snapshots, STEPS[phase], strict=True):
            check(tag == label and result["owner"] == owner and [int(result[key]) for key in FIELDS] == rows[wins]
                  and int(result["crests"]) == wins and int(result["crystal"]) == 4 - attempts
                  and int(result["carrot"]) == 3 - attempts and int(result["flags"]) == (0, 1, 7)[wins],
                  "Record or inventory mismatch " + phase + "/" + label)
        pages = named(lines, "REVIEW_BOOK")
        check([name for name, _ in pages] == (["empty", "first", "again"] if phase == "initial" else ["reopen"]),
              "Missing book " + phase)
        for name, view in pages:
            text = base64.b64decode(view["text64"], validate=True).decode("utf-8")
            wins = VIEWS[name]
            check(view["pages"] == str(guardians) and view["links"] == "9" and int(view["wins"]) == wins and text
                  and (not wins or all(f"{n / 20:.2f}" in text for n in rows[wins][1:3])), "Wrong book " + name)
            books[name] = text
        expected = [f"REVIEW_ROLES {name} page=34 return=25" for name, _ in pages] if guardians >= ROLE_PAGE_END else []
        check([line for line in lines if line.startswith("REVIEW_ROLES ")] == expected, "Missing role links " + phase)
    check(books["reopen"] == books["again"] and len(set(books.values())) == 3, "Wrong reopened journal")
    return rows, books


def verify(base, jar):
    from PIL import Image

    build = profile(base, None)
    manifest = read_table(base / "profile.json")
    check(manifest == {p.name: run.digest(p) for p in (base / "mods").glob("*.jar")}, "Changed test mod profile")
    if jar:
        check(manifest.get(jar.name) == run.digest(jar), "Different candidate")
    original = progression(base, base / "initial-save")
    check(original == progression(base, world(base)), "Changed player, credits or rewards after restart")
    owner = original[0]
    rows, books = validate(base, owner)
    disk(base, owner, rows[2])
    expected = {name + "-" + part for name in VIEWS for part in ("index", "hare", "back")}
    expected.update(("withdraw", "apple", "absorbed", "summon-1", "summon-2", "summon-3",
                     "phase-2", "phase-3", "victory-2", "victory-3"))
    images = {path.stem: path for path in (base / "screenshots").glob("*.png")}
    check(set(images) == expected, "Unexpected screenshot set " + str(set(images) ^ expected))
    for path in images.values():
        with Image.open(path) as image:
            check(image.width >= 900 and image.height >= 600, "Unexpected image size " + path.name)
            image.verify()
    files = [*images.values(), *(base / (phase + ".log") for phase in PHASES), *closed_files(base / "initial-save"),
             *closed_files(world(base)), base / "config/ftbquests/quests/chapters/absmod_progression.snbt"]
    summary = {"player": owner, "build": build, "books": books,
               "records": [dict(zip(FIELDS, row)) for row in rows[1:]],
               "sha256": {path.relative_to(base).as_posix(): run.digest(path) for path in files}}
    report = base / "review.json"
    if report.exists():
        check(read_table(report) == summary, "Changed archival evidence")
    else:
        run.write(report, json.dumps(summary, indent=2, sort_keys=True, ensure_ascii=False) + "\n")
    print("REVIEW_VERIFIED", base.name, build, "summons=3 withdrawal=1 wins=2 clean=1 crests=2 new=3 "
          "reopen=1 copies=4 screenshots=22", summary["records"], flush=True)


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--jar", type=Path)
    cli.add_argument("--timeout", type=int, default=480)
    action = cli.add_mutually_exclusive_group()
    action.add_argument("--compile-only", action="store_true")
    action.add_argument("--verify", help="Read a completed pair of launches without starting Minecraft")
    args = cli.parse_args()
    if args.verify:
        check(re.fullmatch("[0-9]{13}", args.verify), "Expected a session number")
        verify(BASE / args.verify, args.jar)
        return
    run.TESTS = BASE
    stamp = str(time.time_ns() // 1_000_000)
    base = BASE / stamp
    libs, classes, resources = run.prepare("review", base, args.jar)
    if args.compile_only:
        return
    run.write(base / "options.txt", run.read(base / "options.txt") + "guiScale:2\n")
    for phase in PHASES:
        reopen = str(phase == "reopen").lower()
        props = [f"-Dabsmod.reviewField=absmod-review-{stamp}", f"-Dabsmod.reviewReopen={reopen}", guardian_argument(base)]
        code, log = run.launch_client(base, libs, classes, resources, props, args.timeout)
        for src, suffix in (("qa.log", ".log"), ("launch.args", ".args")):
            (base / src).rename(base / (phase + suffix))
        for line in log.splitlines():
            if re.match(r"^(FIELD_(FAIL|PASS)|REVIEW_(ROW|SPAWN|APPLE|DEATH|LOSS|EARN|BOOK)) ", line):
                print(line, flush=True)
        if code or "FIELD_FAIL" in log or "FIELD_PASS review reopen=" + reopen not in log:
            raise SystemExit(f"Failed {phase} run. See {base / (phase + '.log')}")
        if phase == "initial":
            backup(base)
    verify(base, args.jar)


if __name__ == "__main__":
    main()
