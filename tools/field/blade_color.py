"""Replay actual geode attunement and inspect personalized attacks in two disposable client launches."""

import argparse
import gzip
import json
from pathlib import Path
import re
import shutil
import time
from zipfile import ZipFile

import run
import shader_profile as shaders
from ore_mining import java_tools
from verify import check, read_table


BASE = run.ROOT / "build/forge18/blade-color"
GOALS = {f"{n:02X}": f"absmod:progression/survey/{key}"
         for n, key in enumerate(("dawn", "ember", "star", "aurora"), 0x71)}
COLORS = ("original", "dawn", "ember", "tide", "aurora")
CYCLE = ("dawn", "ember", "tide", "ember", "dawn")
MENUS = {
    "first": [("01-locked", 0, 0, 0), ("03-dawn", 0, 1, 1), ("05-ember", 1, 2, 3),
              ("07-tide", 2, 3, 15), ("09-cycle", 3, 4, 15)],
    "reopen": [("14-previous", 4, 4, 15), ("15-restored", 4, 0, 15)],
}
COMBAT = {
    "first": [("02-base", 0), ("04-dawn", 1), ("06-ember", 2), ("08-tide", 3), ("10-cycle", 4),
              ("11-dark", 4), ("12-impact", 4)],
    "reopen": [("13-reloaded", 4), ("16-restored", 0)],
}
STATES = {
    "first": [("crafted", 0, 0), ("01-locked", 0, 0), ("tune-1", 0, 1), ("03-dawn", 1, 1),
              ("tune-2", 1, 3), ("05-ember", 2, 3), ("tune-3", 2, 15), ("07-tide", 3, 15),
              ("09-cycle", 4, 15), ("saved", 4, 15)],
    "reopen": [("reloaded", 4, 15), ("14-previous", 4, 15), ("15-restored", 0, 15), ("cleared", 0, 15)],
}


def profile(base, jar):
    manifest = read_table(base / "profile.json")
    packaged, = (base / "mods").glob("absmod-neoforge-*.jar")
    check(manifest.get(packaged.name) == run.digest(packaged)
          and (not jar or manifest.get(jar.name) == run.digest(jar)), "Different test profile")
    chapter = read_table(base / "config/ftbquests/quests/chapters/absmod_progression.snbt")
    for code, goal in GOALS.items():
        quest, = (q for q in chapter["quests"] if q["id"] == "56D0715C110000" + code)
        task, = quest["tasks"]
        check(task["id"] == "56D0715C220000" + code and task["advancement"] == goal, f"Wrong quest {code}")
    with ZipFile(packaged) as archive:
        for lang in ("zh_cn", "en_us"):
            data = json.loads(archive.read(f"assets/absmod/lang/{lang}.json"))
            for key in ["container.absmod.blade_color", *("blade_color.absmod.name." + c for c in COLORS)]:
                check(data.get(key), f"Missing {lang} {key}")


def records(path):
    return [raw.decode("utf-8") for raw in path.read_bytes().splitlines() if raw.startswith(b"COLOR_")]


def flag(value):
    return str(value).lower()


def audit(phase, lines, shader):
    first = phase == "first"
    active = flag(shaders.shaders_enabled(shader))

    def events(key):
        prefix = "COLOR_" + key + " "
        return [line[len(prefix):] for line in lines if line.startswith(prefix)]

    check(not events("FAIL") and lines[-1:] == ["COLOR_CLOSED"]
          and events("PASS") == [f"reopen={flag(not first)} frames={32 if first else 12}"], f"Incomplete {phase}")
    owner, = events("OWNER")
    check(re.fullmatch(r"[a-f0-9-]{36}", owner), "One test player expected")
    check(events("PIPELINE") == [f"shaded={active} fallback=false"], "Missing live Iris state")
    check(events("CRAFT") == (["absmod:aurora_geode inputs=6 output=1"] if first else []), "Missing geode")
    expected_uses = "palette attune palette attune palette attune palette palette" if first else "palette palette"
    check(events("USE") == expected_uses.split(), "Incorrect sequence of player actions")
    cooldown = None
    for (label, color, mask), row in zip(STATES[phase], events("STATE"), strict=True):
        match = re.fullmatch(f"{label} color={COLORS[color]} mask={mask} ftb={mask} ready=" + r"(\d+) geodes=1", row)
        check(match, f"Wrong personal or team credit for {label}")
        deadline = int(match[1])
        if cooldown is None:
            check((deadline == 0) == first, "Bad initial cooldown")
        elif label.startswith("tune-"):
            check(deadline > cooldown, "Missing new cooldown")
        else:
            check(deadline == cooldown, "Selecting a palette changed the cooldown")
        cooldown = deadline

    rows, protected, clicks = [], [], []
    for label, before, after, mask in MENUS[phase]:
        rows.extend((f"{label}-before color={COLORS[before]} mask={mask} buttons=5",
                     f"{label} color={COLORS[after]} mask={mask} buttons=5"))
        if before != after:
            clicks.append(f"250 {39 + 25 * after}")
        clicks.append("252 203")
        protected.append(f"{COLORS[after]} change={flag(before != after)} unchanged=41")
    check(events("MENU") == rows and events("PROTECTED") == protected and events("CLICK") == clicks,
          "Missing palette inspection, protected inventory or actual click")

    sequence, ids, labels, damages = 0, set(), [], []
    for scene, choice in COMBAT[phase]:
        style = {"11-dark": "DARK", "12-impact": "HEAVY_IMPACT"}.get(scene, "NORMAL")
        count = 5 if style == "NORMAL" else 1
        damages.append(f"{scene} hits={count}")
        for _ in range(count):
            row = events("STRIKE")[sequence]
            form = sequence % 5
            sequence += 1
            selected = COLORS[choice]
            shown = ("original" if style != "NORMAL" else CYCLE[form] if selected == "aurora" else selected)
            rgb = {"DARK": 4, "HEAVY_IMPACT": 5}.get(style, COLORS.index(shown))
            label = f"{scene}-form-{form + 1}"
            pattern = (label + r" id=([0-9a-f-]{36}) " + f"sequence={sequence} style={style} "
                       f"selected={selected} shown={shown} rgb={rgb} "
                       + r"vertices=(\d+) age=(\d+\.\d+) strike=(\d+\.\d+) " + f"soft={active}")
            match = re.fullmatch(pattern, row)
            check(match and match[1] not in ids, f"Missing or duplicate authorization {label}: {row}")
            vertices, age, strike = int(match[2]), float(match[3]), float(match[4])
            check(vertices > 0 and vertices % 4 == 0 and 0 < strike <= 6
                  and .89 * strike - .02 <= age < strike + 5.02, f"Invalid strike {label}")
            ids.add(match[1])
            labels.append(label)
    check(len(events("STRIKE")) == sequence and events("TARGET") == damages, "Unexpected authorization or hit")
    expected = sorted(labels + [entry[0] for entry in MENUS[phase]])
    check(sorted(events("FRAME")) == expected, f"Wrong frame list in {phase}")
    return owner, cooldown, ids, expected


def frames(base, names):
    photos = {}
    for name in names:
        path = base / "screenshots" / f"{name}.png"
        with path.open("rb") as stream:
            header = stream.read(24)
        check(header.startswith(b"\x89PNG\r\n\x1a\n") and path.stat().st_size > 5000
              and int.from_bytes(header[16:20], "big") >= 960 and int.from_bytes(header[20:24], "big") >= 720,
              f"Truncated frame {name}")
        photos[name] = run.digest(path)
    return photos


def saved(folder, owner, first):
    def string(value):
        return len(value).to_bytes(2, "big") + value.encode("ascii")

    key = "absmod:blade_color"
    expected = b"\x08" + string(key) + string("aurora")
    for path in (folder / "level.dat", folder / "playerdata" / (owner + ".dat")):
        data = gzip.decompress(path.read_bytes())
        check(b"PlayerPersisted" in data and data.count(key.encode()) == int(first)
              and (not first or expected in data), f"Unexpected preference in {path.name}")
    sheet, = (folder / "advancements").glob("*.json")
    scores, = (folder / "ftbquests").glob("*.snbt")
    flags, team = read_table(sheet), read_table(scores)
    check(sheet.stem == owner, "Different owner")
    milestones = []
    for code, goal in GOALS.items():
        quest, task = "56D0715C110000" + code, "56D0715C220000" + code
        check(flags[goal]["done"] and team["task_progress"][task] == 1
              and all(team["completed"][key] > 0 for key in (quest, task)), "Wrong milestone " + code)
        milestones.append((team["completed"][quest], team["completed"][task], flags[goal]))
    return scores.name, milestones


def phase_data(base, phase, shader):
    path = base / f"{phase}.log"
    shaders.verify(base, shader, read_table(base / "profile.json"), run.read(path))
    return audit(phase, records(path), shader)


def verify(session, jar, shader):
    check(re.fullmatch(r"\d{13}", session), "Expected a numeric field session")
    base = BASE / session
    check(base.resolve() == base, "Linked test directory")
    profile(base, jar)
    check(run.read(base / "renderer.txt").strip() == shader, "Wrong renderer")
    states, hashes, ids = set(), {}, set()
    for phase in STATES:
        owner, ready, authorizations, names = phase_data(base, phase, shader)
        states.add((owner, ready))
        ids.update(authorizations)
        hashes.update(frames(base, names))
    (owner, _), = states
    check(len(ids) == 37 and len(hashes) == 44 and hashes == read_table(base / "frames.json"),
          "Changed screenshots, missing visual or duplicate attack ID")
    before = saved(base / "first-save", owner, True)
    after = saved(base / "saves" / f"absmod-blade-color-{session}", owner, False)
    check(before == after, "Original achievements or quest credit changed")
    print("COLOR_CHECKED", session, f"owner={owner} shader={shader} unlocks=4 quests=4 choices=5 hits=37 frames=44")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path)
    parser.add_argument("--lang", choices=["zh_cn", "en_us"], default="zh_cn")
    parser.add_argument("--compact", action="store_true", help="Run at 960 by 720 with 3x menus")
    parser.add_argument("--shader", choices=tuple(shaders.PROFILES), default="plain", help="prism uses Complementary Reimagined")
    parser.add_argument("--timeout", type=int, default=600, help="Seconds per client process")
    action = parser.add_mutually_exclusive_group()
    action.add_argument("--compile-only", action="store_true")
    action.add_argument("--verify", metavar="SESSION")
    args = parser.parse_args()
    if args.verify:
        verify(args.verify, args.jar, args.shader)
        return
    java_tools()
    run.TESTS = BASE
    base = BASE / str(time.time_ns() // 1_000_000)
    check(base.resolve() == base, "Linked test directory")
    libs, classes, cfg = run.prepare("bladecolor", base, args.jar)
    if args.compile_only:
        return
    profile(base, args.jar)
    shaders.configure(base, args.shader)
    run.write(base / "renderer.txt", args.shader + "\n")
    config = run.read(base / "options.txt").replace("lang:zh_cn", f"lang:{args.lang}")
    run.write(base / "options.txt", config + "guiScale:3\n")
    hashes = {}
    world = f"absmod-blade-color-{base.name}"
    save = base / "saves" / world
    for phase in STATES:
        props = ["-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8", f"-Dabsmod.bladeColorField={world}",
                 f"-Dabsmod.bladeColorLanguage={args.lang}", f"-Dabsmod.bladeColorReopen={flag(phase == 'reopen')}",
                 f"-Dabsmod.bladeColorShaders={flag(shaders.shaders_enabled(args.shader))}",
                 f"-Dabsfield.compact={flag(args.compact)}"]
        code, _ = run.launch_client(base, libs, classes, cfg, props, args.timeout)
        path = base / f"{phase}.log"
        shutil.copy2(base / "qa.log", path)
        lines = records(path)
        for line in lines:
            print(line, flush=True)
        check(code == 0, f"See {path}")
        owner, _, _, names = phase_data(base, phase, args.shader)
        hashes.update(frames(base, names))
        saved(save, owner, phase == "first")
        if phase == "first":
            checkpoint = base / "first-save"
            checkpoint.mkdir()
            shutil.copy2(save / "level.dat", checkpoint / "level.dat")
            for folder in ("advancements", "playerdata", "ftbquests"):
                shutil.copytree(save / folder, checkpoint / folder)
    run.write(base / "frames.json", json.dumps(hashes, indent=2) + "\n")
    verify(base.name, args.jar, args.shader)


if __name__ == "__main__":
    main()
