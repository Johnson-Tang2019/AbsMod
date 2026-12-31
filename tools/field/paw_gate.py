"""Compare dark-only Paw Crystal engraving with later ordinary-blade acquisition in the same session."""

import argparse
import json
from pathlib import Path
import re
import shutil
import time
from uuid import UUID
from zipfile import ZipFile

from field_nbt import read_player
from ore_mining import java_tools
import reopen
import run
from verify import check, read_table


BASE = Path(__file__).resolve().parents[2] / "build/season50/paw-gate"
PAW, TASK = "0D575533E7E4BE32", "7EBCDA2AD3FDFD82"
DARK, NORMAL = "1956B7BEEE9F4513", "10D294E7E7DE7BAA"
GOAL = "absmod:progression/paw_crystal"


def log_text(base):
    """On Windows the JVM console can use the system code page while Log4j already uses UTF-8."""
    lines = (base / "qa.log").read_bytes().splitlines()
    localized = (b"PAW_TITLE ", b"PAW_TEXT ")
    try:
        for row in lines:
            if row.startswith(localized):
                row.decode("utf-8")
        encoding = "utf-8"
    except UnicodeDecodeError:
        encoding = "gb18030"
    return "\n".join(row.decode(encoding) if row.startswith(localized) else row.decode("utf-8", "replace")
                     for row in lines) + "\n"


def definitions(pack):
    rows = reopen.quest_data(pack)[2]
    q = rows[PAW]
    check(q.get("dependencies") == [NORMAL] and not q.get("rewards")
          and q["tasks"] == [{"advancement": GOAL, "criterion": "", "id": TASK, "type": "advancement"}],
          "Wrong paw gate, task or rewards")
    for key, path in [(DARK, "dark_stage_1"), (NORMAL, "normal_stage_1")]:
        check(rows[key]["tasks"][0]["advancement"] == "absmod:progression/" + path, "Wrong sword trigger")


def archive(session):
    check(re.fullmatch("[0-9]{13}", session), "Use a numeric paw gate ID")
    root = run.ROOT / "build/season50"
    candidates = {BASE / session, root / "paw-gate" / session,
                  root / "party-qa/build/season50/paw-gate" / session}
    dirs = [p for p in candidates if (p / "paw-gate.json").is_file()]
    check(len(dirs) == 1 and dirs[0].resolve() == dirs[0], "Missing, ambiguous or linked session")
    return dirs[0]


def observations(log, info):
    check(f"FIELD_PASS paw_gate world={info['world']} photos=6" in log and "FIELD_FAIL" not in log
          and "All dimensions are saved" in log, "Missing complete client run")
    owner, = re.findall(r"^PAW_SETUP owner=([a-f0-9-]{36}) ", log, re.M)
    crafted = re.findall(r"^PAW_CRAFT tick=(\d+) item=absmod:(\w+)$", log, re.M)
    check([item for _, item in crafted] == ["dark_meow_blade", "meow_blade"], "Expected two real crafts")
    engraved, = re.findall(r"^PAW_ENGRAVE tick=(\d+) accepted=true offhand=0 paw=1$", log, re.M)
    confirms = [dict(token.split("=") for token in line.split()) for line in re.findall(r"^PAW_CONFIRM (.+)$", log, re.M)]
    check([c["phase"] for c in confirms] == ["04-dark-only", "06-both", "final"], "Missing client comparisons")
    dark, both, end = confirms
    check(int(crafted[0][0]) < int(engraved) <= int(dark["tick"]) - 140
          and int(dark["tick"]) < int(crafted[1][0]) <= int(both["tick"]) - 180
          and int(both["tick"]) < int(end["tick"]), "Checks too early or out of order")
    for index, state in enumerate(confirms):
        check(state["personal"] == ("3" if index == 0 else "7") and state["clicks"] == "1"
              and state["recipes"] == ("1" if index == 0 else "2") and state["pickups"] == "0",
              "Wrong item or personal history")
        flags = int(state["server"])
        check(state["client"] == state["server"] and flags == (1 if index == 0 else 7)
              and int(state["progress"]) == int(bool(flags & 2)) and bool(flags & 2) == (int(state["timestamp"]) > 0),
              "FTB task, server or client differ")
    check(both["timestamp"] == end["timestamp"], "Unstable completion")
    states = [dict(token.split("=") for token in line.split()) for line in re.findall(r"^PAW_STATE (.+)$", log, re.M)]
    samples = [(int(row["tick"]), int(row["personal"]), int(row["ftb"])) for row in states]
    check(samples and samples[0][1:] == (0, 0) and samples[-1][1:] == (7, 7), "Incomplete state history")
    for i, (tick, personal, flags) in enumerate(samples):
        if i:
            previous, personal_before, flags_before = samples[i - 1]
            check(tick > previous and personal_before | personal == personal and flags_before | flags == flags,
                  "Reversed evidence")
        row = states[i]
        check(int(row["progress"]) == int(bool(flags & 2)), "Mismatch between task and quest")
        check(int(row["dark"]) == int(tick >= int(crafted[0][0]))
              and int(row["normal"]) == int(tick >= int(crafted[1][0]))
              and int(row["paw"]) == int(tick >= int(engraved))
              and int(row["offhand"]) == int(tick < int(engraved)), "Bad payment or craft state")
        if tick < int(crafted[1][0]):
            check(not flags & 6 and not personal & 4, "Unlocked before ordinary blade")
    check(any(int(engraved) <= tick < int(dark["tick"]) and p == 3 and f == 1 for tick, p, f in samples),
          "No dark-only sample")
    return owner, confirms, int(engraved)


def saved(owner, player, embedded, adv, team, stamp):
    check(player["UUID"] == embedded["UUID"] == UUID(owner).bytes, "Unexpected player")
    check(player["Inventory"] == embedded["Inventory"] and player["playerGameType"] == embedded["playerGameType"] == 0,
          "Survival inventory or game mode differs")
    items = sorted((item["Slot"], item["id"], item["count"]) for item in player["Inventory"])
    check(items == [(0, "absmod:dark_meow_blade", 1), (1, "absmod:paw_crystal", 1), (8, "absmod:meow_blade", 1)],
          "Unexpected inventory")
    times = []
    for key, criterion in (("dark_stage_1", "complete"), ("paw_crystal", "acquire"), ("normal_stage_1", "complete")):
        entry = adv.get("absmod:progression/" + key, {})
        check(entry.get("done") and entry.get("criteria", {}).get(criterion), "Missing " + key)
        times.append(entry["criteria"][criterion])
    check(times == sorted(times) and times[1] < times[2], "Ordinary sword awarded too early")
    check(team["uuid"] == owner.replace("-", "") and not team["claimed_rewards"]
          and 0 < team["completed"].get(DARK, 0) < team["completed"].get(NORMAL, 0) <= stamp
          and team["completed"].get(PAW, 0) == stamp and TASK in team["completed"]
          and team["task_progress"].get(TASK, 0) == 1, "Unexpected saved FTB state")


def verify(base, seal=False):
    info = read_table(base / "paw-gate.json")
    check(info["session"] == base.name and info["world"] == "absmod-paw-gate-" + base.name, "Wrong world")
    mods = {p.name: run.digest(p) for p in (base / "mods").glob("*.jar")}
    packaged, = (base / "mods").glob("absmod-neoforge-*.jar")
    check(mods == read_table(base / "profile.json") and mods[packaged.name] == info["sha256"], "Profile changed")
    source = base / "quest-input"
    check(reopen.snapshot(source) == info["quests"], "Changed input chapter or translation")
    definitions(source)
    definitions(base / reopen.QUESTS)
    with ZipFile(packaged) as jar:
        definition = json.loads(jar.read("data/absmod/advancement/progression/paw_crystal.json"))
    check(definition["criteria"] == {"acquire": {"trigger": "minecraft:inventory_changed",
          "conditions": {"items": [{"items": "absmod:paw_crystal"}]}}}, "Wrong criterion")
    log = log_text(base)
    for lang in ("zh_cn", "en_us"):
        path = Path("lang") / (lang + ".snbt")
        original = read_table(source / path)
        live = read_table(base / reopen.QUESTS / path)
        check(len(live) == 795 and live == original, "Language table changed")
        if lang == info.get("language"):
            for phase in ("04-dark-only", "06-both"):
                check(re.findall("^PAW_TITLE " + phase + " (.+)$", log, re.M) == [live["quest." + PAW + ".title"]]
                      and re.findall("^PAW_TEXT " + phase + " (.*)$", log, re.M) == live["quest." + PAW + ".quest_desc"],
                      "Unexpected client text")
    owner, confirms, engraved = observations(log, info)
    dark, both, end = confirms
    stamp = int(end["timestamp"])
    world = base / "saves" / info["world"]
    player = read_player(world / "playerdata" / (owner + ".dat"))
    embedded = read_player(world / "level.dat", 32 << 20)["Data"]["Player"]
    adv = read_table(world / "advancements" / (owner + ".json"))
    team, = reopen.team(world).values()
    saved(owner, player, embedded, adv, team, stamp)
    frames = sorted((base / "screenshots").glob("*.png"))
    check([p.stem for p in frames] == ["01-dark-recipe", "02-before-engraving", "03-engraved", "04-dark-only",
                                       "05-normal-recipe", "06-both"] and all(p.stat().st_size > 1000 for p in frames),
          "Missing or empty photo")
    evidence = [*frames, *(base / f for f in ("qa.log", "profile.json", "launch.args", "paw-gate.json")),
                *(p for p in world.rglob("*") if p.is_file() and p.name != "session.lock")]
    result = {"session": base.name, "owner": owner, "sha256": info["sha256"], "checks": confirms,
              "dark_only": bool(int(dark["timestamp"])), "both": bool(stamp), "engraved": int(engraved),
              "files": {p.relative_to(base).as_posix(): run.digest(p) for p in evidence}}
    path = base / "paw-result.json"
    if seal:
        check(not path.exists(), "Already sealed")
        run.write(path, json.dumps(result, indent=2, sort_keys=True) + "\n")
    check(read_table(path) == result, "Sealed report differs")
    print("PAW_VERIFIED", base.name, "dark_only=" + str(result["dark_only"]), "both=" + str(result["both"]),
          "photos=6", "hash=" + run.digest(path), flush=True)
    return result


def compare(first, second):
    """Compare byte-for-byte inputs before FTB rewrites the copy in its own game folder."""
    a, b = verify(first), verify(second)
    check(a["sha256"] == b["sha256"] and a["owner"] == b["owner"]
          and read_table(first / "profile.json") == read_table(second / "profile.json"), "Different profiles")
    old, new = first / "quest-input", second / "quest-input"
    before, after = reopen.snapshot(old), reopen.snapshot(new)
    check(before.keys() == after.keys() and {key for key in before if before[key] != after[key]}
          == {"lang/zh_cn.snbt", "lang/en_us.snbt"}, "Chapter or language inputs differ")
    for locale in ("zh_cn", "en_us"):
        file = Path("lang") / (locale + ".snbt")
        left, right = read_table(old / file), read_table(new / file)
        check(left.keys() == right.keys() and {key for key in left if left[key] != right[key]}
              == {f"quest.{PAW}.quest_desc"}, "Unexpected changed translation")
    print("PAW_COMPARE", first.name, second.name, "chapters=4 unchanged=4 locales=2 edits=2", flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path)
    parser.add_argument("--lang", choices=("zh_cn", "en_us"),
                        help="Expected language (default: zh_cn for a new run, recorded language for --verify)")
    parser.add_argument("--quests", type=Path, help="FTB input for a new run or expected snapshot for --verify")
    parser.add_argument("--compile-only", action="store_true")
    parser.add_argument("--verify", nargs="+")
    parser.add_argument("--compare", nargs=2, metavar=("OLD", "NEW"))
    args = parser.parse_args()
    if args.compare:
        if args.compile_only or args.jar or args.verify or args.lang or args.quests:
            parser.error("Use --compare by itself")
        compare(*(archive(session) for session in args.compare))
        return
    if args.verify:
        if args.compile_only:
            parser.error("--verify cannot be combined with --compile-only")
        if args.quests:
            if not args.quests.is_dir():
                parser.error("Missing expected quest input directory")
            definitions(args.quests)
            expected_quests = reopen.snapshot(args.quests.absolute())
        for session in args.verify:
            base = archive(session)
            info = read_table(base / "paw-gate.json")
            if args.jar:
                check(run.digest(args.jar) == info["sha256"], "Unexpected paw candidate")
            if args.lang:
                # The first archived client predates the language field in paw-gate.json.
                check(info.get("language", "zh_cn") == args.lang
                      and f"lang:{args.lang}" in run.read(base / "options.txt").splitlines(),
                      "Unexpected paw language")
            if args.quests:
                check(expected_quests == info["quests"], "Unexpected paw quest input")
            verify(base)
        return
    if not args.jar:
        parser.error("Supply a packaged NeoForge candidate with --jar")
    args.quests = args.quests or reopen.EXPORT
    args.lang = args.lang or "zh_cn"
    java_tools()
    run.TESTS = BASE
    base = BASE / str(time.time_ns() // 1_000_000)
    base.mkdir(parents=True, exist_ok=False)
    definitions(args.quests)
    lib, classes, cfg = run.prepare("pawgate", base, args.jar, quests_from=args.quests, private_window=True)
    if args.compile_only:
        return
    world = "absmod-paw-gate-" + base.name
    options = run.read(base / "options.txt").replace("lang:zh_cn", "lang:" + args.lang)
    run.write(base / "options.txt", options + "guiScale:3\n")
    shutil.copytree(base / reopen.QUESTS, base / "quest-input")
    info = {"session": base.name, "world": world, "sha256": run.digest(args.jar),
            "quests": reopen.snapshot(base / "quest-input"), "language": args.lang}
    run.write(base / "paw-gate.json", json.dumps(info, indent=2) + "\n")
    code, log = run.launch_client(base, lib, classes, cfg,
                                  [f"-Dabsmod.pawGate={world}", "-Dabsmod.pawLanguage=" + args.lang], 340)
    for line in log_text(base).splitlines():
        if line.startswith(("PAW_", "FIELD_")):
            print(line, flush=True)
    check(code == 0 and "FIELD_PASS paw_gate" in log and "FIELD_FAIL" not in log, f"Client failed at {base}")
    verify(base, seal=True)


if __name__ == "__main__":
    main()
