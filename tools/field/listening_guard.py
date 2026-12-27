"""Exercise real use, frontal mitigation and same-blade answers in a disposable 1.21.1 world."""
import argparse
import gzip
import json
from pathlib import Path
import re
import shutil
import time
from uuid import UUID

from PIL import Image

import run
from ore_mining import java_tools
from verify import check, read_table


BASE = run.ROOT / "build/season32/listening-guard"
GOALS = ("ready", "deflect", "answer", "night", "sidestep", "steadfast")
CASES = ("HOLD", "SIDE", "REAR", "PROJECTILE", "LATE", "SWITCH", "DECOY", "NIGHT", "AGAIN")
STATES = [("fresh", 0, 0), ("invalid", 0, 1), ("held", 1, 1), ("side", 1, 1), ("rear", 1, 1),
          ("arrow", 1, 1), ("late", 1, 1), ("switched", 3, 2), ("decoy", 3, 3),
          ("linked", 27, 3), ("answer", 31, 4), ("steady", 63, 4), ("final", 63, 4)]
FRAMES = [
    ("01-first-idle", "FIRST_PERSON", "idle"), ("02-first-guard", "FIRST_PERSON", "raised"),
    ("03-back-idle", "THIRD_PERSON_BACK", "idle"), ("04-back-guard", "THIRD_PERSON_BACK", "raised"),
    ("05-front-idle", "THIRD_PERSON_FRONT", "idle"), ("06-front-guard", "THIRD_PERSON_FRONT", "raised"),
    ("07-first-deflect", "FIRST_PERSON", "impact"), ("08-linked-guard", "FIRST_PERSON", "raised"),
    ("09-linked-deflect", "FIRST_PERSON", "impact"), ("10-answer", "FIRST_PERSON", "done"),
    ("11-back-deflect", "THIRD_PERSON_BACK", "impact"),
]


def evidence(lines, name):
    key = "GUARD_" + name + " "
    return [line[len(key):] for line in lines if line.startswith(key)]


def windows(lines):
    raised = evidence(lines, "RAISE")
    resolved = evidence(lines, "END")
    check(len(raised) == len(resolved) == len(CASES), "Unexpected number of accepted uses")
    deadline, starts = 0, {}
    for i, case in enumerate(CASES):
        row = re.fullmatch(fr"{case} vanilla=(\d+) start=(\d+) deadline=(\d+) previous=(\d+)", raised[i])
        check(row, "Missing accepted " + case)
        observed, tick, ready, previous = map(int, row.groups())
        check(deadline == previous <= tick and 0 <= tick - observed <= 3 and ready == tick + 40,
              "Wrong item-use observation, repeated hold or cooldown " + case)
        starts[case], deadline = tick, ready
        row = re.fullmatch(fr"{case} vanilla=(\d+) age=(\d+) hits=(\d+) answer=(\d+)", resolved[i])
        check(row, "Missing verdict " + case)
        count, age, hits, answer = map(int, row.groups())
        if case == "HOLD":
            check(count >= 2 and age > 40 and hits == answer == 0, "Held use not tested past cooldown")
        else:
            check(count == hits == 1 and age >= 6 and ((0 < answer <= 60) if i >= 5 else answer == 0),
                  "Wrong impact window " + case)

    impacts = evidence(lines, "DAMAGE")
    check(len(impacts) == 8, "Expected exactly eight damaging contacts")
    tick, = evidence(lines, "STEP")
    step = int(tick.removeprefix("tick="))
    times = {}
    for i, (contact, age) in enumerate(zip(impacts, (3, 3, None, 6, 5, 4, 5, 4)), 1):
        case = CASES[i]
        row = re.fullmatch(fr"{case} age=(\d+) raw=([\d.]+) dealt=([\d.]+) health=([\d.]+) absorption=([\d.]+) "
                           r"stepAge=(-?\d+) now=(\d+) kind=(arrow|melee)", contact)
        check(row, "Wrong contact " + contact)
        actual, now = int(row[1]), int(row[7])
        check(now == starts[case] + actual and ((2 <= actual <= 5 and row[8] == "arrow") if age is None
                                                else actual == age and row[8] == "melee"), "Wrong hit tick " + case)
        raw, dealt, health, absorption = map(float, row.groups()[1:5])
        expected = raw * (.55 if i >= 5 else 1)
        check(raw > 0 and health >= 0 and absorption >= 0 and abs(expected - dealt) < .0002
              and abs(health + absorption - dealt) < .0002, "Wrong damage or payment " + case)
        if case == "SWITCH":
            check(health == 0 and absorption > 0, "Expected real golden-heart deflection")
        if case == "NIGHT":
            check(6 <= int(row[6]) == now - step <= 59, "Deflection outside the mineral step link")
        times[case] = now
    check(1 <= times["AGAIN"] - times["NIGHT"] <= 200, "Invalid successive deflection")
    return deadline


def progression(lines, extended):
    check(evidence(lines, "REJECT") == ["offhand", "untempered", "dark", "duplicate"], "Invalid gear checks missing")
    check(evidence(lines, "TRIAL") == [f"OPAL {state}" for state in ("SEARCH", "DEFEAT", "RETURN")],
          "Incomplete Overworld trial")
    mined, = evidence(lines, "MINE")
    check(re.fullmatch(r"dawn_opal_ore natural=true ticks=[1-9]\d*", mined), "Missing ore break")
    check(sorted(row.split()[0] for row in evidence(lines, "GRANT")) == sorted(GOALS), "Missing or repeated stamp")
    snapshots = evidence(lines, "STATE")
    stages = STATES + ([("saved", 63, 4)] if extended else [])
    check(len(snapshots) == len(stages), "Missing personal checks")
    for (label, mask, kills), line in zip(stages, snapshots):
        check(re.fullmatch(fr"{label} personal={mask} ftb={mask} kills={kills} points={kills} ready=\d+ answer=\d+", line),
              "Unexpected grants or mastery " + line)
    kills = evidence(lines, "KILL")
    check(len(kills) == 4, "Expected exactly four real kill credits")
    for index, name in enumerate(("trial", "switched", "decoy", "answer")):
        source = "true" if index % 2 else "false"
        row = re.fullmatch(fr"{name} original={source} before={index} after={index + 1} answer=(\d+)", kills[index])
        check(row and ((0 < int(row[1]) <= 60) if name == "decoy" else int(row[1]) == 0), "Invalid kill " + name)


def frames(base, lines, prior):
    rows = evidence(lines, "FRAME")
    check(len(rows) == len(FRAMES), "Expected first-person, rear, front and defense photos")
    hashes = {}
    for (name, camera, event), line in zip(FRAMES, rows):
        row = re.fullmatch(fr"{name} camera={camera} stance=(\d+) answer=(\d+) remaining=(\d+) step=(\d+) visual=(true|false)", line)
        check(row, "Wrong camera or photo " + line)
        active, answer, cooldown, step = map(int, row.groups()[:4])
        if event == "raised":
            check(0 < active <= 6 and cooldown >= 35 and row[5] == "true", "Missing guard pose " + name)
        if event == "impact":
            check(active == 0 and answer > 0 and row[5] == "true", "Missing deflection " + name)
        if event in ("idle", "done"):
            check(active == answer == 0 and row[5] == "false", "Leaked pose " + name)
        if name.startswith(("08-", "09-", "10-")):
            check(step > 0, "Step timer lost while guarding " + name)
        path = base / "screenshots" / (name + ".png")
        with Image.open(path) as source:
            check(source.size == (960, 720), "Unexpected window size")
            image = source.convert("RGB")
            if event != "idle":
                # Read the rendered border on the same row as the real step timer.
                def edge(x, color):
                    for y in (211, 236):
                        n = sum(image.getpixel((i * 3 + 1, y * 3 + 1)) == color for i in range(x + 1, x + 34))
                        check(n >= 30, f"Missing HUD edge in {name}, {x}/{y} ({n}/33)")
                edge(4 if step else 281, (255, 175, 209) if event == "raised" else (145, 226, 216))
                if step:
                    edge(281, (237, 141, 171))
        hashes[name] = run.digest(path)
    record = base / "guard-frames.json"
    if prior:
        check(read_table(record) == hashes, "Changed combat screenshots")
    else:
        run.write(record, json.dumps(hashes, indent=2) + "\n")


def approach(lines, previous):
    ai, = evidence(lines, "AI")
    check(ai == "spawned=6.00 speed=0.230 hp=20.0 knockback=0.0", "Unexpected husk or player attributes " + ai)
    tap, = evidence(lines, "APPROACH")
    near = re.fullmatch(r"tap=(\d+) range=([\d.]+)", tap)
    check(near and 0 < float(near[2]) <= 1.58, "No natural approach")
    samples = [re.fullmatch(r"tick=(\d+) distance=([\d.]+)", line) for line in evidence(lines, "RANGE")]
    check(len(samples) >= 4 and all(samples), "Missing AI approach samples")
    path = [(int(sample[1]), float(sample[2])) for sample in samples]
    check(path[0][1] >= 2.5 and path[-1] == (int(near[1]), float(near[2]))
          and all(t1 >= t0 and 0 <= d0 - d1 <= .25 * (t1 - t0) + .001
                  for (t0, d0), (t1, d1) in zip(path, path[1:])), "Discontinuous AI approach")
    contact, = evidence(lines, "CONTACT")
    row = re.fullmatch(r"tap=(\d+) observed=(\d+) deadline=(\d+) tick=(\d+) raw=([\d.]+) lost=([\d.]+) direct=true", contact)
    check(row, "No real melee attack from the approaching husk")
    start, observed, deadline, tick = map(int, row.groups()[:4])
    raised = deadline - 40
    check(previous <= start == int(near[1]) <= observed <= raised <= observed + 3
          and 0 <= tick - raised <= 5 and float(row[5]) > 0 and abs(.55 * float(row[5]) - float(row[6])) < .0002,
          "Late or different attack")
    saved, = evidence(lines, "SAVE")
    row = re.fullmatch(r"time=(\d+) deadline=(\d+) cd=(\d+) answer=(\d+)", saved)
    check(row and tick <= int(row[1]) < deadline == int(row[2]) and int(row[3]) + int(row[1]) == deadline
          and int(row[4]) + int(row[1]) == tick + 60, "No active answer and cooldown at save")
    return deadline, int(row[1])


def restored(lines, original, legacy_clock):
    identity, deadline, saved = original
    check(evidence(lines, "OWNER") == [identity] and not any(evidence(lines, name)
          for name in ("GRANT", "RAISE", "KILL", "FRAME", "DAMAGE", "CONTACT")), "Replayed state on login")
    check(evidence(lines, "STATE") == [f"restored personal=63 ftb=63 kills=4 points=4 ready={deadline} answer=0"] * 2,
          "Lost personal state")
    login, = evidence(lines, "LOGIN")
    row = re.fullmatch(r"time=(\d+) deadline=(\d+) cd=(\d+) answer=0 stance=0", login)
    check(row and saved <= int(row[1]) < deadline == int(row[2]) and int(row[3]) + int(row[1]) == deadline,
          "Inconsistent logged-in cooldown")
    thaw, = evidence(lines, "THAW")
    state = re.fullmatch(r"time=(\d+) cd=(\d+) hud=(\d+)", thaw)
    check(state and int(state[1]) >= int(row[1]) and int(state[1]) + int(state[2]) == deadline
          and int(state[3]) <= int(row[3]), "Incorrect thaw")
    if not legacy_clock:
        check(state[2] == state[3], "HUD counted player ticks while the server was frozen")
    cooled, = evidence(lines, "COOLED")
    end = re.fullmatch(r"time=(\d+) deadline=(\d+)", cooled)
    check(end and int(end[1]) >= deadline == int(end[2]), "Shortened cooldown")
    return deadline


def verify(base, jar, prior, extended, first=None):
    manifest = read_table(base / "profile.json")
    check(manifest == {p.name: run.digest(p) for p in (base / "mods").glob("*.jar")}
          and manifest.get(jar.name) == run.digest(jar), "Different test JAR or dependencies")
    log = run.read(base / ("first.log" if extended and first is None else "qa.log"))
    lines = log.splitlines()
    check("GUARD_FAIL" not in log and lines.count("GUARD_PASS") == 1, "Incomplete combat run")
    if first is not None:
        deadline = restored(lines, first, prior and jar.name.startswith("absmod-neoforge-0.32."))
    else:
        deadline = windows(lines)
        progression(lines, extended)
        frames(base, lines, prior)
        if extended:
            deadline, saved = approach(lines, deadline)
    identity, = evidence(lines, "OWNER")
    owner, team, original, spare = [UUID(s.split("=")[-1]) for s in identity.split()]
    check(original != spare, "Two distinct blades required")
    save = base / "saves" / ("absmod-guard-" + base.name)
    if extended and first is None:
        save = base / "initial"
    progress = read_table(save / "advancements" / f"{owner}.json")
    book = read_table(save / "ftbquests" / f"{team}.snbt")
    check(UUID(book["uuid"]) == team, "Wrong quest team")
    for suffix, name in enumerate(GOALS, 0x99):
        goal = progress.get("absmod:progression/listening_guard/" + name, {})
        task, quest = f"56D0715C220000{suffix:02X}", f"56D0715C110000{suffix:02X}"
        check(goal.get("done") and "complete" in goal.get("criteria", {}) and book["task_progress"].get(task) == 1
              and all(book["completed"].get(key, 0) > 0 for key in (task, quest)), "Missing durable mark " + name)
    for route in ("field_temper/overworld", "mineral_step/dawn", "mineral_step/follow_up"):
        check(progress["absmod:progression/" + route]["done"], "Missing real calibration or step " + route)
    player = gzip.decompress((save / "playerdata" / f"{owner}.dat").read_bytes())
    check(b"absmod:listening_guard_ready" + deadline.to_bytes(8, "big") in player, "Missing cooldown deadline")
    if first is not None:
        print("LISTENING_GUARD_RESTORE_PASS", base.name, f"deadline={deadline} goals=6 mastery=4")
    else:
        print("LISTENING_GUARD_PASS", base.name, "goals=6 attacks=8 raises=9 photos=11 mastery=4", f"natural={extended}")
        if extended:
            return identity, deadline, saved


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", required=True, type=Path)
    parser.add_argument("--lang", choices=("zh_cn", "en_us"), default="zh_cn")
    parser.add_argument("--timeout", type=int, default=360)
    parser.add_argument("--reopen", action="store_true", help="Also face an unassisted AI approach and reload during cooldown")
    actions = parser.add_mutually_exclusive_group()
    actions.add_argument("--compile-only", action="store_true")
    actions.add_argument("--verify")
    args = parser.parse_args()
    settings = {"lang": args.lang}
    if args.reopen:
        settings["reopen"] = True
    if args.verify:
        check(re.fullmatch(r"\d{13}", args.verify), "Unexpected run ID")
        base = BASE / args.verify
        check(base.resolve() == base and read_table(base / "guard-test.json") == settings, "Different test options")
    else:
        java_tools()
        run.TESTS = BASE
        base = BASE / str(time.time_ns() // 1_000_000)
        check(base.resolve() == base, "Linked test profile")
        libs, classes, cfg = run.prepare("listeningguard", base, args.jar)
        if args.compile_only:
            return
        options = run.read(base / "options.txt").replace("lang:zh_cn", "lang:" + args.lang)
        run.write(base / "options.txt", options + "guiScale:3\n")
        run.write(base / "guard-test.json", json.dumps(settings, indent=2) + "\n")
    first = None
    for reload in ([False, True] if args.reopen else [False]):
        if not args.verify:
            name = "absmod-guard-" + base.name
            props = ["-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8", "-Dabsmod.guardField=" + name,
                     "-Dabsmod.guardLanguage=" + args.lang, "-Dabsmod.guardRestore=" + str(reload).lower(),
                     "-Dabsmod.guardApproach=" + str(args.reopen).lower()]
            code, log = run.launch_client(base, libs, classes, cfg, props, args.timeout)
            for line in log.splitlines():
                if line.startswith("GUARD_"):
                    print(line, flush=True)
            check(code == 0 and "GUARD_FAIL" not in log and "GUARD_PASS" in log, f"See {base / 'qa.log'}")
            if args.reopen and not reload:
                shutil.copy2(base / "qa.log", base / "first.log")
                for folder in ("playerdata", "advancements", "ftbquests"):
                    shutil.copytree(base / "saves" / name / folder, base / "initial" / folder)
        first = verify(base, args.jar, bool(args.verify), args.reopen, first)


if __name__ == "__main__":
    main()
