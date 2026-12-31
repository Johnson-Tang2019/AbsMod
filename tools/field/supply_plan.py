"""Observe an opt-in personal shopping list in two isolated Minecraft processes."""

import argparse
import gzip
from itertools import permutations
import json
from pathlib import Path
import re
import shutil
import time
from zipfile import ZipFile

import run
from ore_mining import java_tools
from verify import check, read_table


BASE = run.ROOT / "build/season25/supply-plan"
GOAL = "absmod:progression/tempering/plan"
QUEST, TASK = "56D0715C1100004C", "56D0715C2200004C"
FRAMES = {
    "first": ("01-empty 02-step 03-kept 04-missing 05-split 06-filter 07-ready 08-ready 09-pin 10-return "
              "11-nine 12-last 13-gun 14-dark 15-bow").split(),
    "reopen": ["16-restored", "17-restored", "18-cleared", "19-final"],
}
HUD = {
    "first": {"04-missing": "amethyst_shard=1", "08-ready": "ready", "09-pin": "survey/signal",
              "10-return": "amethyst_shard=1", "15-bow": "echo_shard=1"},
    "reopen": {"16-restored": "echo_shard=1", "19-final": "-"},
}
REJECTIONS = ["unopened conversion", "range substituted invalidated", "repeated oldSave", "incorrect missingShard",
              "staleClear closedMenu", "changedWeapon staleVersion"]
STATES = {
    "first": {"old": "NONE", "preview": "NONE", "kept": "BLADE", "ready": "BLADE", "upgraded": "BLADE",
              "pinned": "BLADE", "unpinned": "BLADE", "beforeSum": "BLADE", "summed": "BLADE", "nine": "NINE",
              "staff": "STAFF", "gun": "GUN", "removed": "NONE", "bow": "BOW", "saved": "BOW"},
    "reopen": {"restored": "BOW", "cleared": "NONE"},
}
LINES = {"NONE": (0, 0, 0), "BLADE": (4, 2, 25), "NINE": (13, 12, 250),
         "STAFF": (3, 2, 0), "GUN": (4, 1, 0), "BOW": (4, 1, 0)}
VIEWS = {
    "first": [
        ("empty", "NONE", 0, False, "1/1"), ("split", "ACTIVE", 4, False, "1/1"),
        ("filtered", "ACTIVE", 2, True, "1/1"), ("ready", "READY", 4, False, "1/1"),
        ("depleted", "ACTIVE", 4, False, "1/1"), ("first", "ACTIVE", 13, False, "1/3"),
        ("next", "ACTIVE", 13, False, "2/3"), ("last", "ACTIVE", 13, False, "3/3"),
        ("wheel", "ACTIVE", 13, False, "2/3"), ("back", "ACTIVE", 13, False, "1/3"),
        ("dark", "ACTIVE", 4, False, "1/1"),
    ],
    "reopen": [("restored", "ACTIVE", 4, False, "1/1"), ("cleared", "NONE", 0, False, "1/1")],
}
MENUS = {"S": "SupplyPlanScreen", "T": "TemperingScreen", "C": "CommissionScreen"}


def profile(base, jar, *, saved_list=True):
    """Check the selected planning feature. Version 0.19 predates saved shopping lists."""
    manifest = read_table(base / "profile.json")
    check(manifest == {p.name: run.digest(p) for p in (base / "mods").glob("*.jar")}, "Different test profile")
    chapter = read_table(base / "config/ftbquests/quests/chapters/absmod_progression.snbt")
    quest, = (q for q in chapter["quests"] if q["id"] == QUEST)
    task, = quest["tasks"]
    check(task["id"] == TASK and task["advancement"] == GOAL, "Wrong planning quest")
    packaged, = (base / "mods").glob("absmod-neoforge-*.jar")
    check(not jar or manifest[packaged.name] == run.digest(jar), "Different Ab's Mod release")
    with ZipFile(packaged) as archive:
        for lang in ("zh_cn", "en_us"):
            data = json.loads(archive.read(f"assets/absmod/lang/{lang}.json"))
            for key in ("open", "step", "sum", "counts", "source.amethyst_shard", "source.echo_shard"):
                check(data.get("mastery.absmod.plan." + key), f"Missing {lang} plan.{key}")
            if not saved_list:
                continue
            for key in ("hud.missing", "hud.ready", "hud.title", "hud.tag", "filter", "clear", "keep", "kept"):
                check(data.get("supply.absmod." + key), f"Missing {lang} {key}")


def records(path):
    lines = []
    for raw in path.read_bytes().splitlines():
        if raw.startswith(b"SUP_LIST_"):
            try:
                lines.append(raw.decode("utf-8"))
            except UnicodeDecodeError:
                lines.append(raw.decode("gb18030"))
    return lines


def flag(value):
    return str(value).lower()


def audit(phase, lines):
    first = phase == "first"

    def events(key):
        prefix = "SUP_LIST_" + key + " "
        return [line.removeprefix(prefix) for line in lines if line.startswith(prefix)]

    check(not events("FAIL") and lines[-1:] == ["SUP_LIST_CLOSED"]
          and events("PASS") == [f"reopen={flag(not first)}"], f"Incomplete {phase}")
    owner, = events("OWNER")
    check(re.fullmatch(r"[a-f0-9-]{36}", owner), "Expected one owner")
    check(events("OPEN") == [MENUS[k] for k in ("STSS CCTSTS".replace(" ", "") if first else "S")],
          "Wrong sequence of workshop, overview or journey menus")
    check(events("REJECT") == (REJECTIONS if first else []), "Missing stale button checks")
    check(events("KEPT") == (["BLADE", "NINE", "STAFF", "GUN", "BOW"] if first else []), "Wrong saved selections")
    check(events("TRANSFER") == (["filled=true", "filled=false"] if first else []), "Wrong container control")
    check(events("SUBSTITUTE") == (["tier=2", "tier=1"] if first else []), "Wrong weapon control")
    observed = []
    seen = not first
    for label, bill in STATES[phase].items():
        seen |= label == "summed"
        count, missing, bond = LINES[bill]
        if label == "ready":
            missing = 0
        status = "NONE" if not count else "ACTIVE" if missing else "READY"
        observed.append(f"{label} bill={bill} status={status} lines={count} missing={missing} bond={bond} "
                        f"mirror={flag(bill == 'NINE')} viewed={flag(seen)} pinned={flag(label == 'pinned')} "
                        "level=12 ammo=13 ids=0")
    check(events("STATE") == observed, "Unexpected materials, costs or quest state")
    check(events("VIEW") == [f"{name} status={state} rows={rows} filter={flag(filtered)} page={page}"
                             for name, state, rows, filtered, page in VIEWS[phase]], "Unexpected visible list")
    check(events("HUD") == [f"{label} prompt={prompt}" for label, prompt in HUD[phase].items()], "Unexpected priority")
    check(events("FRAME") == FRAMES[phase], "Missing original frames")
    return owner


def frames(base, phase, lines, *, compact=False):
    pictures = {}
    for name in FRAMES[phase]:
        pic = base / "screenshots" / f"{name}.png"
        with pic.open("rb") as stream:
            header = stream.read(24)
        check(header.startswith(b"\x89PNG\r\n\x1a\n") and pic.stat().st_size > 5000
              and int.from_bytes(header[16:20], "big") >= 960 and int.from_bytes(header[20:24], "big") >= 720,
              f"Truncated frame {name}")
        if compact:
            check(int.from_bytes(header[16:20], "big") == 960 and int.from_bytes(header[20:24], "big") == 720,
                  f"Expected a compact frame {name}")
        pictures[name] = run.digest(pic)
    rows = [s for s in lines if s.startswith("SUP_LIST_PIXELS ")]
    for name, row in zip(HUD[phase], rows, strict=True):
        match = re.fullmatch(r"SUP_LIST_PIXELS (\S+) visible=(true|false) stripe=(\d+) title=(\d+) hint=(\d+) sha256=([0-9a-f]{64})", row)
        visible = name != "19-final"
        check(match and name == match[1] and match[2] == flag(visible) and pictures[name] == match[6],
              f"Wrong HUD image {name}")
        stripe, title, hint = map(int, match.group(3, 4, 5))
        check((320 <= stripe <= 378 and min(title, hint) > 10) if visible else stripe < 40, f"HUD mismatch {name}")
    return pictures


def saved(folder, owner, first):
    def string(value):
        return len(value).to_bytes(2, "big") + value.encode("ascii")

    # NBT compound members have no fixed serialization order. Require exactly these five tags.
    key = "absmod:supply_plan"
    header = b"\x0a" + string(key)
    fields = [b"\x08" + string("role") + string("bow"), b"\x08" + string("route") + string("normal"),
              b"\x03" + string("stage") + (1).to_bytes(4, "big"), b"\x03" + string("target") + (2).to_bytes(4, "big"),
              b"\x01" + string("convert") + b"\x01"]
    candidates = {header + b"".join(order) + b"\x00" for order in permutations(fields)}
    size = len(next(iter(candidates)))
    for path in (folder / "level.dat", folder / "playerdata" / (owner + ".dat")):
        data = gzip.decompress(path.read_bytes())
        offset = data.find(header)
        check(b"PlayerPersisted" in data and data.count(key.encode()) == int(first)
              and (not first or data[offset:offset+size] in candidates), f"Unexpected plan in {path.name}")
    sheet, = (folder / "advancements").glob("*.json")
    scores, = (folder / "ftbquests").glob("*.snbt")
    flags, team = read_table(sheet), read_table(scores)
    check(sheet.stem == owner and flags[GOAL]["done"] and team["task_progress"][TASK] == 1
          and all(team["completed"][code] > 0 for code in (QUEST, TASK)), "Wrong personal or team credit")
    return scores.name, team["completed"][QUEST], flags[GOAL]


def verify(session, jar, *, locale=None, compact=False):
    check(re.fullmatch(r"\d{13}", session), "Expected a numeric field session")
    base = BASE / session
    check(base.resolve() == base, "Linked test directory")
    profile(base, jar)
    launch = run.read(base / "launch.args").splitlines()
    check(f"-Dabsmod.supplyPlanField=absmod-supply-plan-{session}" in launch
          and "-Dabsmod.supplyPlanReopen=true" in launch, "Wrong world or missing second launch")
    prop = "-Dabsmod.supplyPlanLanguage="
    recorded, = [line.removeprefix(prop) for line in launch if line.startswith(prop)]
    check(recorded in ("zh_cn", "en_us") and (not locale or locale == recorded)
          and f"lang:{recorded}" in run.read(base / "options.txt").splitlines(), "Wrong supply-plan language")
    narrow = "-Dabsfield.compact=true" in launch
    check(not compact or narrow, "Expected a compact supply-plan run")
    owners, hashes = set(), {}
    for phase in STATES:
        lines = records(base / f"{phase}.log")
        owners.add(audit(phase, lines))
        hashes.update(frames(base, phase, lines, compact=narrow))
    owner, = owners
    check(hashes == read_table(base / "frames.json"), "Changed screenshots")
    before = saved(base / "first-save", owner, True)
    after = saved(base / "saves" / f"absmod-supply-plan-{session}", owner, False)
    check(before == after, "The existing achievement was reissued")
    print("SUP_LIST_CHECKED", session, f"owner={owner} roles=4 states=17 screens=13 HUD=7 frames=19 two launches")


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path)
    parser.add_argument("--lang", choices=["zh_cn", "en_us"], help="New run or expected archive language")
    parser.add_argument("--private-window", action="store_true", help="Launch in a hidden desktop window")
    parser.add_argument("--compact", action="store_true", help="Run at 960 by 720 with 3x menus")
    parser.add_argument("--timeout", type=int, default=600, help="Seconds per client process")
    action = parser.add_mutually_exclusive_group()
    action.add_argument("--compile-only", action="store_true")
    action.add_argument("--verify", metavar="SESSION")
    args = parser.parse_args()
    if args.verify:
        if args.private_window:
            parser.error("--private-window applies to launches only")
        verify(args.verify, args.jar, locale=args.lang, compact=args.compact)
        return
    args.lang = args.lang or "zh_cn"
    java_tools()
    run.TESTS = BASE
    base = BASE / str(time.time_ns() // 1_000_000)
    check(base.resolve() == base, "Linked test directory")
    libs, classes, cfg = run.prepare("supplyplan", base, args.jar, private_window=args.private_window)
    if args.compile_only:
        return
    profile(base, args.jar)
    config = run.read(base / "options.txt").replace("lang:zh_cn", f"lang:{args.lang}")
    run.write(base / "options.txt", config + "guiScale:3\n")
    hashes = {}
    world = f"absmod-supply-plan-{base.name}"
    save = base / "saves" / world
    for phase in STATES:
        props = ["-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8", f"-Dabsmod.supplyPlanField={world}",
                 f"-Dabsmod.supplyPlanLanguage={args.lang}", f"-Dabsmod.supplyPlanReopen={flag(phase == 'reopen')}",
                 f"-Dabsfield.compact={flag(args.compact)}"]
        code, _ = run.launch_client(base, libs, classes, cfg, props, args.timeout)
        path = base / f"{phase}.log"
        shutil.copy2(base / "qa.log", path)
        lines = records(path)
        for line in lines:
            print(line, flush=True)
        check(code == 0, f"See {path}")
        owner = audit(phase, lines)
        hashes.update(frames(base, phase, lines))
        saved(save, owner, phase == "first")
        if phase == "first":
            checkpoint = base / "first-save"
            checkpoint.mkdir()
            shutil.copy2(save / "level.dat", checkpoint / "level.dat")
            for folder in ("advancements", "playerdata", "ftbquests"):
                shutil.copytree(save / folder, checkpoint / folder)
    run.write(base / "frames.json", json.dumps(hashes, indent=2) + "\n")
    verify(base.name, args.jar, locale=args.lang, compact=args.compact)


if __name__ == "__main__":
    main()
