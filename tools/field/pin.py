"""Select personal journey targets in two real solo client starts using the packaged guide and FTB data."""

import argparse
import gzip
import json
from pathlib import Path
import re
import shutil
import time
from zipfile import ZipFile

import run
from journey_layout import LAST_PAGE, TAB_COUNT, layout, pack_size
from ore_mining import java_tools
from verify import check, read_table


BASE = run.ROOT / "build/season23/pin"
PREFIX = "absmod:progression/"
SIGNAL, OPAL, DRAW = (PREFIX + key for key in ("survey/signal", "survey/opal", "practice/draw"))
TASKS = {0x58: "commissions/open", 0x59: "commissions/kitchen", 0x69: "survey/signal",
         0x6A: "survey/opal", 0x75: "practice/draw"}
PAGES = {SIGNAL: 129, OPAL: 130, DRAW: 141}
STATES = {
    "first": {
        "empty": "-", "board": "-", "completed": "-", "signal": SIGNAL, "03-129": SIGNAL,
        "repeated": SIGNAL, "opal": OPAL, "stale": OPAL, "draw": DRAW, "05-141": DRAW,
        "cancel": "-", "untracked": "-", "tracked": DRAW, "hidden": DRAW, "shown": DRAW,
        "nether": DRAW, "home": DRAW, "saved": SIGNAL,
    },
    "reopen": {
        "reopen": SIGNAL, "restored": SIGNAL, "ready": SIGNAL, "cleared": "-", "earned": "-", "refused": "-",
        "16-129": "-", "final": "-",
    },
}
IN_BOARD = {"board", "completed", "signal", "03-129", "repeated", "opal", "stale", "draw", "05-141",
            "cancel", "restored", "earned", "refused", "16-129"}
FINISHED = {"cleared", "earned", "refused", "16-129", "final"}
FRAMES = {
    "first": "01-idle 02-signal 03-129 04-draw 05-141 06-cancel 07-hud 08-hidden 09-shown 10-nether 11-saved".split(),
    "reopen": "12-restored 13-ready 14-cleared 15-earned 16-129".split(),
}
VISIBLE = {"07-hud", "09-shown", "10-nether", "11-saved", "12-restored", "13-ready"}


def validate_data(base, jar, *, archived=False):
    manifest = read_table(base / "profile.json")
    packaged, = (base / "mods").glob("absmod-neoforge-*.jar")
    check(manifest == {p.name: run.digest(p) for p in (base / "mods").glob("*.jar")}
          and (not jar or jar.name == packaged.name and manifest[packaged.name] == run.digest(jar)),
          "Different test profile")
    last, tabs = layout(packaged, archived=archived)
    count, fields = pack_size(tabs, packaged)
    quests = base / "config/ftbquests/quests"
    chapter = read_table(quests / "chapters/absmod_progression.snbt")
    entries = {q["id"]: q for q in chapter["quests"]}
    check(len(entries) == len(chapter["quests"]) == count, "Unexpected main chapter")
    for suffix, goal in TASKS.items():
        task, = entries[f"56D0715C110000{suffix:02X}"]["tasks"]
        check(task["id"] == f"56D0715C220000{suffix:02X}" and task["advancement"] == PREFIX + goal,
              f"Unexpected journey task {suffix:02X}")
    with ZipFile(packaged) as archive:
        for lang in ("zh_cn", "en_us"):
            check(len(read_table(quests / f"lang/{lang}.snbt")) == fields, f"Unexpected {lang} fields")
            labels = json.loads(archive.read(f"assets/absmod/lang/{lang}.json"))
            for prefix, numbers in (("guide.absmod.page.", range(1, last + 1)), ("journey.absmod.chapter.", range(tabs))):
                keys = {prefix + str(i) for i in numbers}
                check(keys == {key for key in labels if re.fullmatch(re.escape(prefix) + r"\d+", key)}
                      and all(labels[key].strip() for key in keys), f"Unexpected {lang} {prefix}")
            for key in ("journey.absmod.pin.start", "journey.absmod.pin.stop", "journey.absmod.pin.page",
                        "pin.absmod.hint.lens.hold", "pin.absmod.hint.lens.use", "pin.absmod.hint.ore.iron",
                        "pin.absmod.hint.practice.blade", "pin.absmod.hint.travel.overworld"):
                check(labels.get(key, "").strip(), f"Missing {lang} {key}")

    return last, tabs


def records(path):
    lines = []
    for raw in path.read_bytes().splitlines():
        if raw.startswith(b"PIN_"):
            try:
                lines.append(raw.decode("utf-8"))
            except UnicodeDecodeError:
                lines.append(raw.decode("gb18030"))
    return lines


def flag(value):
    return str(value).lower()


def audit(phase, lines, last=LAST_PAGE, tabs=TAB_COUNT):
    first = phase == "first"

    def events(key):
        prefix = "PIN_" + key + " "
        return [line.removeprefix(prefix) for line in lines if line.startswith(prefix)]

    check(not events("FAIL") and lines[-1:] == ["PIN_CLOSED"] and events("LAYOUT") == [f"pages={last} stamps={tabs * 6}"]
          and events("PASS") == [f"reopen={flag(not first)} signals={int(not first)}"], f"Incomplete {phase}")
    check(events("SETUP") == (["controlled=true ore=4,174,5 guide=1 lens=1 paper=2 cherries=3 bread=2"]
                              if first else []), "Unexpected supplies or sample")
    check(events("USE") == (["field_guide"] * 3 if first else ["field_guide", "vein_lens", "field_guide"])
          and events("SLOT") == ([] if first else ["1", "0"]), "Unexpected main-hand uses")
    check(events("CHAPTER") == ([f"page={i} rows=6 unique={i * 6}" for i in range(1, tabs + 1)] if first else []),
          "Expected every independent chapter")
    check(events("PREVIEW") == (["selected=false receipt=-1", "selected=true receipt=-1",
                                "selected=false receipt=-1"] if first else []), "Commission preview or receipt changed")
    extra = first and tabs >= 22
    tint, chime, harmony = (PREFIX + "spring_tray/" + goal for goal in ("tint", "chime", "harmony"))
    clicks = [f"255 {tint}", f"384 {chime}", f"385 {chime}", f"390 {harmony}", f"391 {harmony}"] if extra else []
    check(events("CLICK") == (clicks + [f"152 {SIGNAL}", f"153 {OPAL}", f"164 {DRAW}", f"292 {DRAW}",
                              f"164 {DRAW}", f"152 {SIGNAL}"] if first else []), "Wrong selection or cancellation")
    check(events("DISABLED") == ([PREFIX + "commissions/open"] if first else [SIGNAL])
          and events("REPLAY") == ((["383"] if extra else []) + ["128", "152", "280"] if first else ["152"]), "Missing replay checks")
    check(events("DETAIL") == ([f"{SIGNAL} page=129", f"{DRAW} page=141"] if first else [f"{SIGNAL} page=129"]),
          "Wrong handbook links")
    check(events("F1") == (["hidden=true", "hidden=false"] if first else []), "Wrong visibility transitions")
    check(len(events("SIGNAL")) == int(not first) and all(".absmod." not in s for s in events("SIGNAL")),
          "Expected a single actual lens signal")
    owner, = {match[1] for s in events("STATE") if (match := re.search(r" owner=([a-f0-9-]{36}) ", s))}
    expected, hints = [], []
    for label, key in STATES[phase].items():
        if extra and label == "completed":
            for name, pin in (("tint", tint), ("chime", chime), ("extended-stale", chime),
                              ("extended-clear", "-"), ("harmony", harmony), ("last-clear", "-")):
                expected.append(f"{name} owner={owner} dimension=overworld key={pin} menu=true "
                                "board=true signal=false ftb=false paid=0")
                if pin != "-":
                    page = {tint: 234, chime: 235, harmony: 238}[pin]
                    hints.append(f"{name} page={page} key=spring_tray.{pin.split('/')[-1]}")
        dim = "the_nether" if label == "nether" else "overworld"
        done = flag(label in FINISHED)
        expected.append(f"{label} owner={owner} dimension={dim} key={key} menu={flag(label in IN_BOARD)} "
                        f"board={flag(label != 'empty')} signal={done} ftb={done} paid=0")
        if key != "-":
            hint = {OPAL: "ore.iron", DRAW: "practice.blade", SIGNAL: "lens.hold"}[key]
            hint = {"nether": "travel.overworld", "ready": "lens.use"}.get(label, hint)
            hints.append(f"{label} page={PAGES[key]} key={hint}")
    check(events("STATE") == expected, f"Server or menu state mismatch in {phase}")
    prompts = [s.partition(" text=") for s in events("HINT")]
    check([key for key, _, _ in prompts] == hints and all(text and not re.search(r"\.absmod\.|\ufffd|%(\d+\$)?s", text)
                                                          for _, _, text in prompts), "Wrong live hints")
    return owner


def frames(base, phase, lines, *, compact=False):
    views = [s for s in lines if s.startswith("PIN_VIEW ")]
    check(len(views) == len(FRAMES[phase]), "Missing unmodified frames")
    for name, row in zip(FRAMES[phase], views, strict=True):
        match = re.fullmatch(r"PIN_VIEW (\S+) visible=(true|false) stripe=(\d+) title=(\d+) hint=(\d+) sha256=([0-9a-f]{64})", row)
        check(match and match[1] == name and match[2] == flag(name in VISIBLE), f"Wrong shot {name}")
        stripe, title, hint = map(int, match.group(3, 4, 5))
        check((320 <= stripe <= 378 and min(title, hint) > 10) if name in VISIBLE else stripe < 40,
              f"Unexpected card pixels in {name}")
        pic = base / "screenshots" / f"{name}.png"
        check(pic.stat().st_size > 5000 and run.digest(pic) == match[6], f"Changed image {name}")
        if compact:
            with pic.open("rb") as file:
                header = file.read(24)
            check((int.from_bytes(header[16:20], "big"), int.from_bytes(header[20:24], "big")) == (960, 720),
                  "Expected a compact 960x720 capture in " + name)

def saved(folder, owner, first):
    """Check both compressed single-player saves, the personal advancement file and the FTB team."""
    key = b"absmod:journey_pin"
    needle = b"\x08" + len(key).to_bytes(2, "big") + key + len(SIGNAL).to_bytes(2, "big") + SIGNAL.encode()
    for path in (folder / "level.dat", folder / "playerdata" / (owner + ".dat")):
        data = gzip.decompress(path.read_bytes())
        check(b"PlayerPersisted" in data and data.count(key) == data.count(needle) == int(first),
              f"Expected {'one saved target' if first else 'no remaining target'} in {path.name}")
    sheet, = (folder / "advancements").glob("*.json")
    scores, = (folder / "ftbquests").glob("*.snbt")
    check(sheet.stem == owner, "Player changed")
    flags, team = read_table(sheet), read_table(scores)
    for suffix, key in TASKS.items():
        task, quest = f"56D0715C220000{suffix:02X}", f"56D0715C110000{suffix:02X}"
        expected = suffix == 0x58 or suffix == 0x69 and not first
        check(flags.get(PREFIX + key, {}).get("done", False) == expected, f"Personal stamp {key}")
        check(team["task_progress"].get(task, 0) == int(expected), f"FTB count {key}")
        for code in (task, quest):
            check((team["completed"].get(code, 0) > 0) == expected, f"FTB completion {key}")
    return team["completed"]["56D0715C11000058"]


def verify(session, jar, *, locale=None, compact=False):
    check(re.fullmatch(r"\d{13}", session), "Expected a numeric pin session")
    base = BASE / session
    check(base.resolve() == base, "Linked test directory")
    if locale:
        check(f"lang:{locale}" in run.read(base / "options.txt").splitlines()
              and f"-Dabsmod.pinLanguage={locale}" in run.read(base / "launch.args").splitlines(),
              "Unexpected pin language")
    if compact:
        check("-Dabsfield.compact=true" in run.read(base / "launch.args").splitlines(), "Expected a compact run")
    last, tabs = validate_data(base, jar, archived=True)
    owners = set()
    for phase in STATES:
        lines = records(base / f"{phase}.log")
        owners.add(audit(phase, lines, last, tabs))
        frames(base, phase, lines, compact=compact)
    owner, = owners
    before = saved(base / "first-save", owner, True)
    after = saved(base / "saves" / f"absmod-pin-{session}", owner, False)
    check(before == after, "The board achievement was issued again")
    print("PIN_CHECKED", session, f"one player, two launches, {tabs * 6} rows, 16 frames, {32 if tabs >= 22 else 26} checks, one signal, no payments")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path)
    parser.add_argument("--lang", choices=["zh_cn", "en_us"],
                        help="Expected language (default: zh_cn for a new run, recorded language for --verify)")
    parser.add_argument("--compact", action="store_true", help="Run at 960 by 720 with 3x menus")
    parser.add_argument("--timeout", type=int, default=600, help="Seconds per client process")
    action = parser.add_mutually_exclusive_group()
    action.add_argument("--compile-only", action="store_true")
    action.add_argument("--verify", metavar="SESSION")
    args = parser.parse_args()
    if args.verify:
        verify(args.verify, args.jar, locale=args.lang, compact=args.compact)
        return
    args.lang = args.lang or "zh_cn"
    java_tools()
    run.TESTS = BASE
    base = BASE / str(time.time_ns() // 1_000_000)
    check(base.resolve() == base, "Linked test directory")
    libs, classes, cfg = run.prepare("pin", base, args.jar, private_window=True)
    if args.compile_only:
        return
    validate_data(base, args.jar)
    config = run.read(base / "options.txt").replace("lang:zh_cn", f"lang:{args.lang}")
    run.write(base / "options.txt", config + "guiScale:3\n")
    world = f"absmod-pin-{base.name}"
    save = base / "saves" / world
    for phase in STATES:
        props = ["-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8", f"-Dabsmod.pinField={world}",
                 f"-Dabsmod.pinLanguage={args.lang}", f"-Dabsmod.pinReopen={flag(phase == 'reopen')}",
                 f"-Dabsfield.compact={flag(args.compact)}"]
        code, _ = run.launch_client(base, libs, classes, cfg, props, args.timeout)
        path = base / f"{phase}.log"
        shutil.copy2(base / "qa.log", path)
        lines = records(path)
        for line in lines:
            print(line, flush=True)
        check(code == 0, f"See {path}")
        owner = audit(phase, lines)
        frames(base, phase, lines)
        saved(save, owner, phase == "first")
        if phase == "first":
            checkpoint = base / "first-save"
            checkpoint.mkdir()
            shutil.copy2(save / "level.dat", checkpoint / "level.dat")
            for folder in ("advancements", "playerdata", "ftbquests"):
                shutil.copytree(save / folder, checkpoint / folder)
    verify(base.name, args.jar, locale=args.lang, compact=args.compact)


if __name__ == "__main__":
    main()
