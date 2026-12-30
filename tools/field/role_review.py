"""Exercise guardian role attribution on an assisted survival client. Does not edit player or combat data."""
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
from uuid import UUID

from PIL import Image

import review
import run
from journey_layout import guardian_argument, guardian_pages
from ore_mining import java_tools
from verify import check, read_table, records


BASE = run.ROOT / "build/season43/roles"
SOURCES = ("blade", "bow", "staff", "gun", "other")
LANG = ("zh_cn", "en_us")
FIELDS = review.FIELDS
PLAN = ("mixed", "retreat", "bow", "staff", "gun", "blade")


def legacy_source(session):
    """Accept only a completed, hashed field run. Never point the launcher at its world."""
    check(re.fullmatch(r"[0-9]{13}", session), "Invalid prior review ID")
    root = review.BASE / session
    save = review.world(root)
    check(save.resolve() == save and save.is_dir(), "Missing legacy field profile")
    report = read_table(root / "review.json")
    profile = read_table(root / "profile.json")
    jar, = [file for file in profile if file.startswith("absmod-neoforge-")]
    check(jar.startswith("absmod-neoforge-0.22.") and report["records"][-1]["wins"] == 2
          and profile[jar] == run.digest(root / "mods" / jar), "Expected the original 0.22 review")
    for file in review.closed_files(save):
        check(run.digest(file) == report["sha256"][file.relative_to(root).as_posix()], "Changed legacy " + file.name)
    check(all(p.resolve() == p and not p.is_symlink() for p in save.rglob("*")), "Linked legacy world")
    return save, {"id": session, "jar": jar, "digest": profile[jar], "player": report["player"],
                  "row": report["records"][-1], "files": {p.relative_to(save).as_posix(): run.digest(p)
                                                         for p in review.closed_files(save)}}


def backup(base, world):
    for src in review.closed_files(world):
        dest = base / "initial-save" / src.relative_to(world)
        dest.parent.mkdir(parents=True, exist_ok=True)
        check(not dest.exists(), "Existing backup")
        shutil.copy2(src, dest)
        check(run.digest(src) == run.digest(dest), "Changed backup " + src.name)


def profile(base, jar, guns):
    files = {p.name: run.digest(p) for p in (base / "mods").glob("*.jar")}
    check(files == read_table(base / "profile.json") and files.get(jar.name) == run.digest(jar),
          "Candidate or integration dependencies changed")
    check(sum(name.startswith("tacz-") for name in files) == int(guns), "Wrong isolated TaCZ profile")
    return files[jar.name]


def combat(events, plan, player, guns):
    """Derive each expected old row and loss bucket from the field traces, without using the production snapshot."""
    summons = events("SPAWN")
    check([s["name"] for s in summons] == list(plan) and len({UUID(s["id"]) for s in summons}) == len(plan)
          and all(int(s["n"]) == i and float(s["hp"]) == 96 and s["ai"] == "true"
                  for i, s in enumerate(summons, 1)), "Not all fresh guardians")
    check([int(s["n"]) for s in events("DEATH")] == [n for n in range(1, len(plan) + 1) if n != 2],
          "Retreat did not preserve the live boss or missing kill")
    swings = events("SWING")
    check(len({s["id"] for s in swings}) == len(swings) and all(int(a["seq"]) < int(b["seq"])
          for a, b in zip(swings, swings[1:])), "Duplicate or out-of-order blade actions")
    shots = {UUID(s["id"]): s for s in events("LAUNCH")}
    check(len(shots) == len(events("LAUNCH")), "Reused projectile ID")
    for s in shots.values():
        label = plan[int(s["n"]) - 1]
        check(s["source"] in ("gun", "bow") and label in ("mixed", s["source"])
              and (s["source"] != "gun" or guns), "Unexpected ranged credit")
    parts = Counter()
    expected = {"empty": ([0] * 6, None, 40 if guns else -1)}
    wins = clean = best = 0
    for n, label in enumerate(plan, 1):
        def group(tag):
            return [row for row in events(tag) if int(row["n"]) == n]

        hits = group("HIT")
        losses = group("LOSS")
        check(hits and [int(r["seq"]) for r in losses] == list(range(1, len(losses) + 1)), "Discontinuous losses")
        prior, last = 96.0, 0
        amounts = dict.fromkeys(SOURCES, 0.0)
        for k, row in enumerate(hits, 1):
            value, tick, source = float(row["to"]), int(row["tick"]), row["source"].lower()
            check(int(row["seq"]) == k and float(row["from"]) == prior and 0 <= value < prior and tick >= last
                  and (row["awake"] == "true") == (prior <= 48), "Broken HP trail " + label)
            if source in ("bow", "gun"):
                key = UUID(row["direct"])
                shot = shots[key]
                check(shot["source"] == source and int(shot["n"]) == n, "Wrong original projectile")
                if source == "bow":
                    check((shot["full"] == "true") == (label == "bow"), "Expected a short mixed and full solo draw")
                else:
                    parts[key] += 1
            else:
                check(row["direct"] == player, "Not a direct player hit")
            amounts[source] += prior - value
            prior, last = value, tick
        blades = [h for h in hits if h["source"] == "BLADE"]
        check(bool(group("SWING")) == bool(blades) and len(group("SWING")) >= len(blades), "Wrong blade action count")
        if label == "retreat":
            check(48 < prior < 96 and len(hits) == 1 and blades, "Withdrawal before or after the control cut")
            expected[label] = expected["mixed"]
            continue
        death, = group("DEATH")
        check(prior == 0 and sum(float(hit["to"]) == 48 for hit in hits) == 1 and int(death["tick"]) == last
              and len(hits) == int(death["hits"]) and len(losses) == int(death["losses"]), "Half-health or death mismatch")
        used = {name for name, points in amounts.items() if points > 0}
        wanted = (set(SOURCES) - (set() if guns else {"gun"})) if label == "mixed" else {label}
        check(used == wanted and sum(amounts.values()) == 96, "Wrong role coverage " + str(used))
        wins += 1
        clean += int(not losses)
        best = min(best or last, last)
        ammo = 40 - sum(s["source"] == "gun" and int(s["n"]) <= n for s in shots.values()) if guns else -1
        expected[label] = ([wins, best, last, len(hits), len(losses), clean], list(amounts.values()), ammo)
    check((max(parts.values(), default=0) > 1) == guns, "No split projectile observed")
    for tag in ("HIT", "LOSS", "SWING", "LAUNCH"):
        check(all(1 <= int(r["n"]) <= len(plan) for r in events(tag)), "Unassigned " + tag)
    return expected


def disk(base, world, player, last, legacy):
    reader = run.MOD / "src/rolereviewfield/checks/RoleSaveCheck.java"
    cp = run.read(run.MD / "clientLegacyClasspath.txt").splitlines() + [str(run.MD / "artifacts/neoforge-21.1.265.jar")]
    with tempfile.TemporaryDirectory(prefix="read-", dir=BASE) as scratch:
        command = [str(run.JAVA), "-Xmx192m", "-XX:ActiveProcessorCount=2", "-cp", os.pathsep.join(cp),
                   str(reader), str(base / "initial-save"), str(world), player, "legacy" if legacy else "current",
                   *map(str, last)]
        output = subprocess.run(command, check=True, cwd=scratch, timeout=60, stdout=subprocess.PIPE)
    row, = records(output.stdout.decode("utf8", "replace").splitlines(), "ROLE_DISK")
    check(row == dict(player=player, copies="4", wins=str(last[0]), legacy=str(legacy).lower()), "Wrong disk check")


def credits(world, row):
    _, player, team, marks, stats = review.closed_files(world)
    adv = read_table(marks)
    ftb = read_table(team)
    counts = read_table(stats)["stats"]
    check(counts.get("minecraft:killed", {}).get("absmod:bell_hare") == row[0]
          and not counts["minecraft:custom"].get("minecraft:deaths", 0), "Survival stats differ")
    result = {}
    for suffix, goal in review.GOALS.items():
        expected = suffix in (0x1E, 0x7B, 0x7C) or suffix == 0x7D and row[-1] > 0
        progress = adv.get("absmod:progression/" + goal, {})
        task, quest = (f"56D0715C{part}0000{suffix:02X}" for part in ("22", "11"))
        stamps = [ftb.get("completed", {}).get(key, 0) for key in (task, quest)]
        check(bool(progress.get("done")) == expected and bool(progress.get("criteria", {}).get("complete")) == expected
              and ftb.get("task_progress", {}).get(task, 0) == int(expected)
              and all((stamp > 0) == expected for stamp in stamps), "Changed solo or FTB credit " + goal)
        result[goal] = (progress, stamps)
    return player.stem, team.stem, result

def page_shares(text, damage):
    actual = [int(x) * 10 + int(y) for x, y in re.findall(r"(\d+)\.(\d)%", text)]
    if damage is None:
        check(not actual and "96.0" not in text, "Fictitious legacy or empty report")
        return
    exact = [points * 1000 / 96 for points in damage]
    expected = list(map(int, exact))
    by_remainder = sorted(range(5), key=lambda i: expected[i] - exact[i])
    for i in by_remainder[:1000 - sum(expected)]:
        expected[i] += 1
    check(actual == expected and sum(actual) == 1000, "Displayed shares do not match observed HP " + text)


def verify(base, jar, read_only):
    config = read_table(base / "role-test.json")
    legacy = config["legacy"]
    guns = config["guns"]
    plan = tuple(name for name in PLAN if guns or name != "gun")
    name = "absmod-review-" + legacy["id"] if legacy else "absmod-rolereview-" + base.name
    world = base / "saves" / name
    check(world.resolve() == world and world.is_dir(), "Missing closed world")
    player = review.closed_files(world)[1].stem
    signature = profile(base, jar, guns)
    guardians = guardian_pages(jar)
    if legacy:
        check(player == legacy["player"] and legacy["files"] == {
            f.relative_to(base / "initial-save").as_posix(): run.digest(f) for f in review.closed_files(base / "initial-save")
        }, "Changed legacy input")
    photos, pages, final = set(), {}, None
    files = [base / "profile.json", base / "role-test.json", *review.closed_files(world),
             *review.closed_files(base / "initial-save"), base / "config/ftbquests/quests/chapters/absmod_progression.snbt"]
    for mode, lang in config["sessions"].items():
        path = base / (mode + ".log")
        files.extend((path, base / (mode + ".args")))
        lines = path.read_text(encoding="utf-8-sig", errors="replace").splitlines()

        def events(tag):
            return records(lines, "ROLE_" + tag)

        check(not events("FAIL") and events("PROFILE") == [dict(mode=mode, lang=lang, player=player, guns=str(guns).lower())],
              "Unexpected test profile or failure")
        if mode == "fresh":
            expected = combat(events, plan, player, guns)
            final = expected["blade"]
        else:
            check(not any(events(tag) for tag in ("SWING", "HIT", "LOSS", "LAUNCH", "DEATH", "SPAWN")),
                  "Unexpected battle after restart")
            if legacy:
                final = ([legacy["row"][key] for key in FIELDS], None, -1)
            expected = {mode: final}
        success, = events("PASS")
        check(success == dict(mode=mode, attempts=str(len(plan) if mode == "fresh" else 0), wins=str(final[0][0]),
                              acks=str(len(events("SWING"))), guns=str(guns).lower()), "Missing success")
        check([r["name"] for r in events("RECORD")] == [*expected, "finish"], "Missing server snapshot")
        for row in events("RECORD"):
            label = row["name"]
            summary, damage, ammo = final if label == "finish" else expected[label]
            check([int(row[key]) for key in FIELDS] == summary and int(row["crests"]) == summary[0]
                  and int(row["ammo"]) == ammo, "Base review, trophy or ammo changed " + label)
            observed = None if row["damage"] == "none" else list(map(float, row["damage"].split(",")))
            check(observed == damage, "Changed server attribution " + label)
        for tag in ("PAGE", "LINKS"):
            check([r["name"] for r in events(tag)] == list(expected), "Missing book evidence " + tag)
        needed = set()
        for row in events("LINKS"):
            label = row["name"]
            full = label in ("empty", "legacy", "cold")
            check(int(row["chains"]) == (9 if full else 1) and row["pages"] == str(guardians)
                  and row["size"] == "320x240",
                  "Incomplete book route")
            needed.update((label + "-review", label + "-roles"))
            if full:
                needed.add(label + "-last")
        if mode == "fresh":
            needed.add("retreat-away")
            for label in plan:
                choices = {"mixed": [1, 3, 4, 5] + ([6] if guns else []), "bow": [4], "staff": [5], "gun": [6]}
                needed.update(f"{label}-slot-{slot}" for slot in choices.get(label, [1]))
        for row in events("PAGE"):
            text = base64.b64decode(row["text64"], validate=True).decode()
            label = row["name"]
            check(0 < int(row["rows"]) <= 14 and "guide.absmod." not in text, "Invalid localized layout")
            page_shares(text, expected[label][1])
            pages[label] = text
        actual = [r["name"] for r in events("PHOTO")]
        check(Counter(actual) == Counter(needed), "Missing or extra screenshots")
        photos.update(needed)
    if not legacy:
        check(pages["mixed"] == pages["retreat"] and pages["mixed"] != pages["blade"], "Bad report replacement")
        check(pages["cold"] != pages["blade"], "Second language was not loaded")
    first = credits(base / "initial-save", final[0])
    check(first == credits(world, final[0]), "Changed owner, vanilla or FTB state on reopening")
    disk(base, world, player, final[0], bool(legacy))
    frames = {p.stem: p for p in (base / "screenshots").glob("*.png")}
    check(set(frames) == photos, "Unexpected screenshots " + str(set(frames) ^ photos))
    for file in frames.values():
        with Image.open(file) as image:
            check(image.size == (960, 720), "Wrong capture size " + file.name)
            image.verify()
    files.extend(frames.values())
    result = {"candidate": signature, "player": player, "team": first[1], "config": config,
              "row": dict(zip(FIELDS, final[0])), "pages": pages,
              "sha256": {f.relative_to(base).as_posix(): run.digest(f) for f in files}}
    report = base / "role-result.json"
    if read_only:
        check(read_table(report) == result, "Changed archived evidence")
    else:
        check(not report.exists(), "Existing report")
        run.write(report, json.dumps(result, ensure_ascii=False, indent=2) + "\n")
    print("ROLE_VERIFIED", base.name, "legacy=" + str(bool(legacy)), "guns=" + str(guns),
          "wins=" + str(final[0][0]), "copies=4", "frames=" + str(len(photos)), "assisted=true", flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", required=True, type=Path)
    parser.add_argument("--lang", choices=LANG, default="zh_cn", help="Initial language. A fresh world reopens in the other language.")
    parser.add_argument("--timeout", type=int, default=430, help="Seconds allowed per client startup and test")
    profile_mode = parser.add_mutually_exclusive_group()
    profile_mode.add_argument("--without-guns", action="store_true", help="Fresh independent three-weapon run, no TaCZ in either process")
    profile_mode.add_argument("--legacy", help="Open a copy of a real closed 0.22 review ID such as 1798350496900")
    action = parser.add_mutually_exclusive_group()
    action.add_argument("--compile-only", action="store_true")
    action.add_argument("--verify", help="Recheck an archived ID in its recorded language and profile, without launching Minecraft")
    args = parser.parse_args()
    java_tools()
    if args.verify:
        check(re.fullmatch(r"[0-9]{13}", args.verify), "Expected a numeric role test ID")
        base = BASE / args.verify
        check(base.resolve() == base, "Linked profile")
        verify(base, args.jar, True)
        return
    run.TESTS = BASE
    base = BASE / str(time.time_ns() // 1_000_000)
    check(base.resolve() == base, "Linked test profile")
    libs, classes, cfg = run.prepare("rolereview", base, args.jar)
    if args.compile_only:
        return
    guns = not args.without_guns
    if args.without_guns:
        tacz, = (base / "mods").glob("tacz-*.jar")
        manifest = read_table(base / "profile.json")
        check(tacz.resolve() == tacz and manifest.pop(tacz.name) == run.digest(tacz), "Unexpected TaCZ file")
        tacz.rename(base / (tacz.name + ".disabled"))
        run.write(base / "profile.json", json.dumps(manifest, indent=2) + "\n")
    legacy = None
    if args.legacy:
        source, legacy = legacy_source(args.legacy)
        world = base / "saves" / source.name
        shutil.copytree(source, world, ignore=shutil.ignore_patterns("session.lock"))
        backup(base, world)
        sessions = {"legacy": args.lang}
    else:
        world = base / "saves" / ("absmod-rolereview-" + base.name)
        sessions = {"fresh": args.lang, "cold": next(l for l in LANG if l != args.lang)}
    run.write(base / "role-test.json", json.dumps(dict(guns=guns, legacy=legacy, sessions=sessions), indent=2) + "\n")
    for mode, lang in sessions.items():
        options = run.read(base / "options.txt").splitlines()
        options = [line for line in options if not line.startswith(("guiScale:", "lang:"))]
        run.write(base / "options.txt", "\n".join([*options, "lang:" + lang, "guiScale:3", ""]))
        props = ["-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8", guardian_argument(base),
                 "-Dabsmod.roleField=" + world.name,
                 "-Dabsmod.roleMode=" + mode, "-Dabsmod.roleGuns=" + str(guns).lower()]
        code, log = run.launch_client(base, libs, classes, cfg, props, args.timeout)
        for src, suffix in (("qa.log", ".log"), ("launch.args", ".args")):
            (base / src).rename(base / (mode + suffix))
        for line in log.splitlines():
            if re.match(r"^ROLE_(PROFILE|RECORD|DEATH|LINKS|FAIL|PASS)\b", line):
                print(line, flush=True)
        check(code == 0 and "ROLE_FAIL " not in log and "ROLE_PASS mode=" + mode in log, f"See {base / (mode + '.log')}")
        if mode == "fresh":
            backup(base, world)
    if args.legacy:
        check(legacy_source(args.legacy)[1] == legacy, "Legacy source changed")
    verify(base, args.jar, False)


if __name__ == "__main__":
    main()
