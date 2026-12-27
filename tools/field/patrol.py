"""Exercise real attacks and waypoint uses in two isolated survival client processes."""

import argparse
import gzip
import json
from pathlib import Path
import re
import shutil
import time
from zipfile import ZipFile

import run
from ore_mining import java_tools
from verify import check, read_table


BASE = run.ROOT / "build/season24/patrol"
PREFIX = "absmod:progression/patrol/"
GOALS = ["overworld", "nether", "end", "focus", "relay", "complete"]
ROLES = ["BLADE", "BOW", "STAFF", "GUN"]
DIMS = ["overworld", "the_nether", "the_end"]
FRAMES = {
    "first": "01-mark 02-blade 03-duplicate 04-draw 05-bag 06-saved".split(),
    "reopen": "07-reopened 08-outside 09-relay 10-focus 11-restart 12-end 13-ready 14-complete".split(),
}
JOURNAL_FRAMES = {
    "first": [("01-mark", ["journal-idle", "journal-rules", "journal-reset"]), (None, ["journal-saved"])],
    "reopen": [("08-outside", ["journal-index", "journal-restored"]), ("09-relay", ["journal-outside"]),
               ("10-focus", ["journal-focus"]), ("14-complete", ["journal-end"]), (None, ["journal-cleared"])],
}
NOTICES = {
    "first": "start start start mark mark duplicate mark missing".split(),
    "reopen": ("mark mark ready return completed resume missing mark mark ready completed confirm restart "
               "mark mark mark ready completed").split(),
}
# Label, dimension, bearing notes (N/E/S/W per world), exact personal and FTB masks after each action.
STATES = {
    "first": [
        ("empty", 0, "..../..../....", 0), ("overworld", 0, "----/..../....", 0),
        ("nether", 1, "----/----/....", 0), ("end", 2, "----/----/----", 0),
        ("prior", 2, "----/----/S---", 0), ("dummy", 0, "----/----/S---", 0),
        ("unlit", 0, "----/----/S---", 0), ("east", 0, "-B--/----/S---", 0),
        ("duplicate", 0, "-B--/----/S---", 0), ("near", 0, "-B--/----/S---", 0),
        ("far", 0, "-B--/----/S---", 0), ("high", 0, "-B--/----/S---", 0),
        ("outside", 0, "-B--/----/S---", 0), ("bag", 1, "-B--/--S-/S---", 0),
        ("missing", 1, "-B--/--S-/S---", 0),
    ],
    "reopen": [
        ("restored", 1, "-B--/--S-/S---", 0), ("edge", 1, "-B--/--SA/S---", 0),
        ("height", 1, "-B--/B-SA/S---", 0), ("tooFar", 1, "-B--/B-SA/S---", 0),
        ("relay", 1, "-B--/..../S---", 18), ("secondUse", 1, "-B--/..../S---", 18),
        ("resume", 0, "-B--/..../S---", 18), ("tie", 0, "-B-B/..../S---", 18),
        ("south64", 0, "-BBB/..../S---", 18), ("fourth", 0, "-BBB/..../S---", 18),
        ("focus", 0, "..../..../S---", 27), ("confirm", 2, "..../..../S---", 27),
        ("restart", 2, "..../..../----", 27), ("eastEnd", 2, "..../..../-?--", 27),
        ("northEnd", 2, "..../..../A?--", 27), ("southEnd", 2, "..../..../A?S-", 27),
        ("complete", 2, "..../..../....", 63), ("again", 2, "..../..../....", 63),
    ],
}
# Name, weapon index, victim delta from camp. A negative role uses the optional gun or default blade.
FIGHTS = {
    "first": [
        ("prior", 2, 0, 0, -20), ("dummy", 2, 0, 0, 15), ("unlit", 2, 0, 0, 19),
        ("east", 0, 12, 0, 0), ("duplicate", 2, 16, 0, 0), ("near", 0, 0, 0, 11),
        ("far", 2, -65, 0, 0), ("high", 1, 0, 25, -16), ("outside", 1, -64, 0, 0),
        ("bag", 2, 0, 0, 18),
    ],
    "reopen": [
        ("edge", 1, -64, 0, 0), ("height", 0, 0, 24, -20), ("tie", 0, -16, 0, 16),
        ("south64", 0, 0, 0, 64), ("fourth", 2, 0, 0, -20), ("eastEnd", -1, 12, 0, 0),
        ("northEnd", 1, 0, 0, -18), ("southEnd", 2, 0, 0, 18),
    ],
}
USES = {
    "first": ["overworld", "nether", "end", "missing"],
    "reopen": ["tooFar", "relay", "secondUse", "resume", "focus", "confirm", "restart", "complete", "again"],
}


def validate_data(base, jar):
    manifest = read_table(base / "profile.json")
    check(manifest == {p.name: run.digest(p) for p in (base / "mods").glob("*.jar")}
          and (not jar or manifest.get(jar.name) == run.digest(jar)), "Different test profile")
    packaged, = (base / "mods").glob("absmod-neoforge-*.jar")
    chapter = read_table(base / "config/ftbquests/quests/chapters/absmod_progression.snbt")
    with ZipFile(packaged) as archive:
        for i, goal in enumerate(GOALS, 0x81):
            quest, = (q for q in chapter["quests"] if q["id"] == f"56D0715C110000{i:02X}")
            task, = quest["tasks"]
            check(task["id"] == f"56D0715C220000{i:02X}" and task["advancement"] == PREFIX + goal,
                  f"Unexpected quest target {goal}")
            data = json.loads(archive.read(f"data/absmod/advancement/progression/patrol/{goal}.json"))
            check(set(data["criteria"]) == {"complete"} and not data.get("rewards"), f"Unexpected reward {goal}")
        for lang in ("zh_cn", "en_us"):
            labels = json.loads(archive.read(f"assets/absmod/lang/{lang}.json"))
            for page in range(153, 159):
                check(labels.get("guide.absmod.page." + str(page)), f"Missing {lang} page {page}")


def records(path):
    lines = []
    for raw in path.read_bytes().splitlines():
        if raw.startswith(b"PATROL_"):
            try:
                lines.append(raw.decode("utf-8"))
            except UnicodeDecodeError:
                lines.append(raw.decode("gb18030"))
    return lines


def flag(value):
    return str(value).lower()


def fights(phase, events, gun):
    first = phase == "first"
    counts = [0, 0, 0, 0] if first else [2, 2, 5, 0]
    for (label, index, x, y, z), action, hit in zip(FIGHTS[phase], events("INPUT"), events("HIT"), strict=True):
        if index == -1:
            index = 3 if gun else 0
        source = ["attack", "draw", "use", "tacz"][index]
        key, draw = action.split(" draw=")
        check(key == f"{label} source={source}" and (int(draw) >= 20 if index == 1 else draw == "0"),
              f"Unexpected input {action}")
        shooter2 = {"outside": 81**2, "edge": 80**2}.get(label, x*x + (z - (2 if index == 0 else 6))**2)
        lamp = {"unlit": "none", "bag": "bag"}.get(label, "held")
        prefix = (f"{label} role={ROLES[index]} victim={x},{y},{z} range2={x*x + z*z} shooter2={shooter2} "
                  f"lamp={lamp} ai={flag(label != 'dummy')} deaths=1 ")
        check(hit.startswith(prefix), f"Unexpected fight {hit}")
        before = counts[index]
        counts[index] += int(label != "dummy")
        match = re.fullmatch(r"damage=([0-9.]+) parts=(\d+) shots=(\d+) mastery=(\d+)->(\d+)", hit[len(prefix):])
        check(match and float(match[1]) > 0 and int(match[2]) >= 1 and int(match[3]) == int(index in (1, 3))
              and int(match[4]) == before and int(match[5]) == counts[index], f"Missing genuine defeat {label}")
    ammo = events("AMMO")
    if gun and not first:
        row, = ammo
        pair = re.fullmatch(r"before=(\d+) after=(\d+)", row)
        check(pair and 0 < int(pair[1]) == 1 + int(pair[2]), "Expected one fired round")
    else:
        check(not ammo, "Unexpected gun action")
    check(sum(counts) == (9 if first else 17), "Missing mastery credit")
    return counts


def journals(phase, events, enabled, gun):
    if not enabled:
        check(not events("BOOK") and not events("LINK"), "Unexpected book events")
        return
    if phase == "first":
        links = [2, 5, 6, 1, 3, 1]
        snapshots = [("idle", 0, 0, "..../..../...."), ("saved", 1, 0, "-B--/--S-/S---")]
    else:
        links = [2, 1, 3, 1, 2, 1, 4, 1, 4, 1]
        snapshots = [("restored", 1, 0, "-B--/--S-/S---"), ("outside", 1, 4, "-B--/B-SA/S---"),
                     ("focus", 0, 0, "-BBB/..../S---"), ("end", 2, 0, "..../..../AGS-" if gun else "..../..../ABS-"),
                     ("cleared", 2, 0, "..../..../....")]
    check(events("LINK") == list(map(str, links)), "Missing visible journal links")
    for (label, realm, distance, notes), row in zip(snapshots, events("BOOK"), strict=True):
        prefix, height = row.split(" maxLines=")
        check(prefix == f"{label} realm={realm} distance={distance} notes={notes} pages=6" and 1 <= int(height) <= 14,
              f"Unexpected journal {row}")


def audit(phase, lines, gun, journal):
    first = phase == "first"

    def events(key):
        prefix = "PATROL_" + key + " "
        return [line.removeprefix(prefix) for line in lines if line.startswith(prefix)]

    check(not events("FAIL") and lines[-1:] == ["PATROL_CLOSED"]
          and events("PASS") == [f"reopen={flag(not first)} gun={flag(gun)} hits={len(FIGHTS[phase])}"],
          f"Incomplete {phase}")
    owner, = events("OWNER")
    check(re.fullmatch(r"[0-9a-f-]{36}", owner), "Unexpected owner")
    check(events("SETUP") == ([f"controlled=true tier=1 rank=0 hp=1 arrows=12 gun={flag(gun)}"] if first else []),
          "Unexpected controls")
    check(events("STATE") == [
        f"{label} dimension={DIMS[dim]} notes={notes.replace('?', 'G' if gun else 'B')} "
        f"personal={mask} ftb={mask} grants={mask.bit_count()}"
        for label, dim, notes, mask in STATES[phase]
    ], f"Unexpected progress in {phase}")
    check(events("GRANT") == ([] if first else [f"{PREFIX}{GOALS[i]} owner={owner}" for i in [1, 4, 0, 3, 2, 5]]),
          "Unexpected grants")
    check(events("SWAP") == (["5", "5"] if first else ["6", "6"]), "Expected offhand swaps")
    expected = []
    for label in USES[phase]:
        mark = label in {"overworld", "nether", "end", "resume", "confirm", "restart"}
        distance = {"tooFar": 16, "relay": 9, "secondUse": 9}.get(label, 0)
        expected.append(f"{label} sneak={flag(mark)} charcoal={flag(label == 'confirm')} distance2={distance}")
    check(events("USE") == expected, "Wrong waypoint use")
    messages = [s.partition(" text=") for s in events("NOTICE")]
    check([key for key, _, _ in messages] == NOTICES[phase] and all(
        text and not re.search(r"\.absmod\.|\ufffd|%(\d+\$)?s", text) for _, _, text in messages),
        f"Missing or untranslated notices in {phase}")
    journals(phase, events, journal, gun)
    final = fights(phase, events, gun)
    rows = iter(events("GEAR"))
    history = {}
    for label in (["saved"] if first else ["restored", "final"]):
        counts = [2, 2, 5, 0] if label == "restored" else final
        ids = []
        for role, count in zip(ROLES[:4 if gun else 3], counts):
            key, identity = next(rows).split(" id=")
            check(key == f"{label} role={role} kills={count}" and (not count or re.fullmatch(r"[0-9a-f-]{36}", identity)),
                  f"Unexpected weapon {label} {key}")
            ids.append(identity)
        check(len(ids) == len(set(ids)), "Shared mastery identity")
        history[label] = ids
    check(next(rows, None) is None, "Unexpected gear")
    if not first:
        check(history["restored"][:3] == history["final"][:3], "Original weapons replaced")
    return owner, history["saved" if first else "restored"]


def frames(base, phase, lines, journal):
    views = [s.removeprefix("PATROL_FRAME ") for s in lines if s.startswith("PATROL_FRAME ")]
    expected = list(FRAMES[phase])
    if journal:
        for before, inserts in JOURNAL_FRAMES[phase]:
            pos = expected.index(before) if before else len(expected)
            expected[pos:pos] = inserts
    check(views == expected, f"Missing original frames {phase}")
    hashes = {}
    for name in views:
        pic = base / "screenshots" / f"{name}.png"
        with pic.open("rb") as stream:
            header = stream.read(24)
        check(pic.stat().st_size > 5000 and header[:8] == b"\x89PNG\r\n\x1a\n"
              and int.from_bytes(header[16:20], "big") >= 960 and int.from_bytes(header[20:24], "big") >= 720,
              f"Missing full-size original {name}")
        hashes[name] = run.digest(pic)
    return hashes


def saved(folder, owner, first):
    key = b"absmod:lantern_patrols"
    for path in (folder / "level.dat", folder / "playerdata" / (owner + ".dat")):
        data = gzip.decompress(path.read_bytes())
        check(b"PlayerPersisted" in data and data.count(key) == int(first),
              f"Expected {'one patrol ledger' if first else 'no remaining patrol'} in {path.name}")
    sheet, = (folder / "advancements").glob("*.json")
    scores, = (folder / "ftbquests").glob("*.snbt")
    check(sheet.stem == owner, "Player changed")
    flags, team = read_table(sheet), read_table(scores)
    for suffix, key in enumerate(GOALS, 0x81):
        task, quest = f"56D0715C220000{suffix:02X}", f"56D0715C110000{suffix:02X}"
        check(flags.get(PREFIX + key, {}).get("done", False) == (not first), f"Personal stamp {key}")
        check(team.get("task_progress", {}).get(task, 0) == int(not first), f"FTB count {key}")
        for code in (task, quest):
            check((team.get("completed", {}).get(code, 0) > 0) == (not first), f"FTB completion {key}")
    return scores.name


def verify(session, jar, need_gun, need_journal):
    check(re.fullmatch(r"\d{13}", session), "Expected a numeric patrol session")
    base = BASE / session
    check(base.resolve() == base, "Linked test directory")
    validate_data(base, jar)
    config = read_table(base / "scenario.json")
    gun, journal = config["gun"], config["journal"]
    check(isinstance(journal, bool) and (not need_journal or journal), "Expected a journal session")
    check(isinstance(gun, bool) and (not need_gun or gun), "Expected a gun session")
    owners, hashes = [], {}
    for phase in STATES:
        lines = records(base / f"{phase}.log")
        owners.append(audit(phase, lines, gun, journal))
        hashes.update(frames(base, phase, lines, journal))
    check(owners[0] == owners[1], "Player or original weapon changed")
    check(hashes == read_table(base / "frames.json"), "Changed screenshots")
    owner = owners[0][0]
    before = saved(base / "first-save", owner, True)
    after = saved(base / "saves" / f"absmod-patrol-{session}", owner, False)
    check(before == after, "FTB team changed")
    print("PATROL_CHECKED", session, f"gun={gun} journal={journal} owner={owner} worlds=3 hits=18 credits=17 goals=6 "
          f"grants=6 ftb=6 states=33 frames={len(hashes)}")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path)
    parser.add_argument("--lang", choices=["zh_cn", "en_us"], default="zh_cn")
    parser.add_argument("--journal", action="store_true", help="Open and navigate the real six-page patrol log")
    parser.add_argument("--gun", action="store_true", help="Use a real TaCZ shot in the End")
    parser.add_argument("--timeout", type=int, default=600, help="Seconds per client process")
    action = parser.add_mutually_exclusive_group()
    action.add_argument("--compile-only", action="store_true")
    action.add_argument("--verify", metavar="SESSION")
    args = parser.parse_args()
    if args.verify:
        verify(args.verify, args.jar, args.gun, args.journal)
        return
    java_tools()
    run.TESTS = BASE
    base = BASE / str(time.time_ns() // 1_000_000)
    check(base.resolve() == base, "Linked test directory")
    libs, classes, cfg = run.prepare("patrol", base, args.jar)
    if args.compile_only:
        return
    validate_data(base, args.jar)
    config = run.read(base / "options.txt").replace("lang:zh_cn", f"lang:{args.lang}")
    run.write(base / "options.txt", config + "guiScale:3\n")
    hashes = {}
    run.write(base / "scenario.json", json.dumps({"gun": args.gun, "journal": args.journal, "lang": args.lang}) + "\n")
    world = f"absmod-patrol-{base.name}"
    save = base / "saves" / world
    for phase in STATES:
        props = ["-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8", f"-Dabsmod.patrolField={world}",
                 f"-Dabsmod.patrolLanguage={args.lang}", f"-Dabsmod.patrolReopen={flag(phase == 'reopen')}",
                 f"-Dabsmod.patrolGun={flag(args.gun)}", f"-Dabsmod.patrolJournal={flag(args.journal)}"]
        code, _ = run.launch_client(base, libs, classes, cfg, props, args.timeout)
        path = base / f"{phase}.log"
        shutil.copy2(base / "qa.log", path)
        lines = records(path)
        for line in lines:
            print(line, flush=True)
        check(code == 0, f"See {path}")
        owner, _ = audit(phase, lines, args.gun, args.journal)
        hashes.update(frames(base, phase, lines, args.journal))
        saved(save, owner, phase == "first")
        if phase == "first":
            checkpoint = base / "first-save"
            checkpoint.mkdir()
            shutil.copy2(save / "level.dat", checkpoint / "level.dat")
            for folder in ("advancements", "playerdata", "ftbquests"):
                shutil.copytree(save / folder, checkpoint / folder)
    run.write(base / "frames.json", json.dumps(hashes, indent=2) + "\n")
    verify(base.name, args.jar, args.gun, args.journal)


if __name__ == "__main__":
    main()
