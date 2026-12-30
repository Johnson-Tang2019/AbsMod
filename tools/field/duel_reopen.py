"""Reopen a verified solo win in a new hidden client and compare credits without earning them again."""
import argparse
import json
from pathlib import Path
import re
import shutil
import time
from uuid import UUID

from PIL import Image

from duel_field_pack import QUESTS, check_credits, check_pack
from field_nbt import read_player
from ore_mining import java_tools
from reopen import snapshot
from review import closed_files
import run
from verify import check, check_translations, profile, read_table, records


BASE = run.ROOT / "build/season47/duel-reopen"
SOURCES = {
    "ranged": ("ranged-duel", "ranged-results.json"),
    "fox": ("fox-reload", "fox-reload-result.json"),
    "hart": ("hart-counter", "hart-counter-result.json"),
}
TABLE = "absmod:duel_techniques"
GOAL = "absmod:progression/duel/"
EMPTY = dict(wins=0, best=0, last=0)


def folder(parent, session):
    check(re.fullmatch(r"[0-9]{13}", session), "Expected a numeric field session")
    path = parent / session
    check(path.resolve() == path, "Unexpected linked session")
    return path


def scores(world, owner):
    level, player, team, personal, _ = closed_files(world)
    check(player.stem == owner and team.stem == owner, "Different player or team")
    saved = read_player(player)
    internal = read_player(level, 64 << 20)["Data"]["Player"]
    result = None
    for copy in (saved, internal):
        check(copy["UUID"] == UUID(owner).bytes and copy["playerGameType"] == 0, "Not a solo survival owner")
        data = copy["NeoForgeData"]["PlayerPersisted"]
        ledger = data.get(TABLE, {})
        check(isinstance(ledger, dict), "Malformed technique table")
        earned = ledger.keys() & QUESTS.keys()
        check(earned and ledger.get("schema") == 1 and ledger.keys() == earned | {"schema"},
              "Expected recorded techniques only, no saved window")
        for key in earned:
            entry = ledger[key]
            check(entry.keys() == EMPTY.keys() and entry["wins"] >= 1
                  and 0 <= entry["best"] <= entry["last"] <= 6000, "Malformed result " + key)
        state = dict(ledger=ledger, reviews=data["absmod:guardian_reviews"], roles=data["absmod:guardian_roles"],
                     inventory=sorted(copy["Inventory"], key=lambda stack: stack["Slot"]),
                     xp=tuple(copy[key] for key in ("XpLevel", "XpP", "XpTotal")))
        check(result is None or result == state, "Player data and level data disagree")
        result = state
    progress = read_table(personal)
    credits = read_table(team)
    check(UUID(credits["uuid"]) == UUID(owner), "Different FTB owner")
    check_credits(progress, credits, earned)
    result["personal"] = {k: v for k, v in progress.items() if k.startswith(GOAL)}
    result["team"] = {key: credits[key] for key in ("completed", "started", "task_progress", "claimed_rewards")}
    return result


def sealed(kind, session):
    """Only a positively verified combat session may supply the save. Never initialize a missing report."""
    suite, filename = SOURCES[kind]
    base = folder(BASE.parent / suite, session)
    proof = base / filename
    check(proof.is_file() and proof.resolve() == proof and "All dimensions are saved" in run.read(base / "qa.log"),
          "Need a closed combat world with its original report")
    jar, = (base / "mods").glob("absmod-neoforge-*.jar")
    if kind == "ranged":
        from ranged_duel_check import verify as replay
    elif kind == "hart":
        from hart_counter_check import verify as replay
    else:
        from fox_reload_check import verify as replay
    report = replay(base, jar)
    check(not report.get("baseline"), "A pre-duel control cannot supply a result")
    world, = (p for p in (base / "saves").iterdir() if p.is_dir())
    check(world.resolve() == world and world.name.endswith(session)
          and all(p.resolve() == p and not p.is_symlink() for p in world.rglob("*")), "Linked or wrong save")
    state = scores(world, report["owner"])
    witness = dict(kind=kind, session=session, owner=report["owner"], file=jar.name, source=run.digest(jar),
                   proof=run.digest(proof), files=snapshot(world))
    print("DUEL_REOPEN_SOURCE", session, witness["source"], state["ledger"], flush=True)
    return world, state, witness


def team_lines(log, owner, state, opened, saved):
    rows = records(log.splitlines(), "DUEL_REOPEN_TEAM")
    check(len(rows) == 8, "Expected both views for all four tasks")
    offsets = set()
    for side in ("server", "client"):
        for key, suffix in QUESTS.items():
            row, = (r for r in rows if r["side"] == side and r["id"] == key)
            q, t = ("56D0715C" + part + "0000" + suffix for part in ("11", "22"))
            check(row["owner"] == owner and int(row["progress"]) == int(key in state["ledger"]),
                  "Different live progress " + key)
            for name, marker in (("quest", q), ("task", t)):
                recorded = state["team"]["completed"].get(marker, 0)
                observed = int(row[name])
                if side == "server" or recorded == 0:
                    check(observed == recorded, "Timestamp changed " + side + " " + key)
                else:
                    # FTB 2101.1.37 sends elapsed milliseconds, then subtracts them from the client's
                    # receive clock. Every timestamp in the same team sync shares the transport delay.
                    check(recorded <= observed < opened and observed - recorded <= saved - opened,
                          "Client credit is new or outside the sync interval " + key)
                    offsets.add(observed - recorded)
    check(len(offsets) == 1, "Client and server completion intervals differ")
    return offsets.pop()


def verify(base, jar, witness, before, original):
    check(read_table(base / "source.json") == witness, "Original win or evidence changed")
    candidate = profile(base, None)
    check(run.digest(base / "mods" / jar.name) == run.digest(jar), "Different candidate")
    world = base / "saves" / ("absmod-duel-reopen-" + base.name)
    owner = witness["owner"]
    check(world.resolve() == world and snapshot(original) == witness["files"], "Source changed")
    after = scores(world, owner)
    for name in before:
        check(before[name] == after[name], "Changed across restart: " + name)
    log = run.read(base / "qa.log")
    lines = log.splitlines()
    check("All dimensions are saved" in log and "DUEL_REOPEN_FAIL" not in log, "Missing clean save")
    chapter = check_pack(base, log)
    for locale in ("en_us", "zh_cn"):
        fields = read_table(base / ("config/ftbquests/quests/lang/" + locale + ".snbt"))
        check_translations(jar, locale, len(fields), log)
    earned = after["ledger"].keys() & QUESTS.keys()
    success, = records(lines, "DUEL_REOPEN_PASS")
    check(success["owner"] == owner and int(success["completed"]) == len(earned)
          and int(success["observations"]) >= 65 and success["hidden"] == "true"
          and success["active"] == success["guns"] == success["hints"] == "0", "Incomplete runtime observation")
    saved = read_player(world / "level.dat", 64 << 20)["Data"]["LastPlayed"]
    delay = team_lines(log, owner, after, int(base.name), saved)
    rows = records(lines, "DUEL_REOPEN_SCORE")
    check(len(rows) == 4, "Missing scores")
    for page, key in enumerate(("hare_draw", "wing_cast", "fox_reload", "hart_return"), 44):
        row, = (r for r in rows if r["id"] == key)
        check(int(row["page"]) == page and {k: int(row[k]) for k in EMPTY} == after["ledger"].get(key, EMPTY),
              "Wrong live result " + key)
    locale = read_table(base / "config/ftbquests/quests/lang/zh_cn.snbt")
    views = [line for line in lines if line.startswith("DUEL_REOPEN_VIEW ")]
    check(len(views) == len(earned), "Missing FTB screens")
    frames = sorted((base / "screenshots").glob("*.png"))
    check({f.stem for f in frames} == earned, "Wrong screenshots")
    for frame in frames:
        key = frame.stem
        title = locale["quest.56D0715C110000" + QUESTS[key] + ".title"]
        check("DUEL_REOPEN_VIEW id=" + key + " title=" + title in views, "Wrong localized title " + key)
        with Image.open(frame) as image:
            check(image.size == (1280, 800), "Unexpected frame size")
            image.verify()
    evidence = [*closed_files(world), *frames, base / "qa.log", base / "launch.args",
                base / "source.json", base / "profile.json"]
    report = dict(candidate=run.digest(jar), source=witness["source"], episode=witness["session"],
                  owner=owner, ledger=after["ledger"], chapter=chapter, observations=int(success["observations"]),
                  client_delay_ms=delay, files={p.relative_to(base).as_posix(): run.digest(p) for p in evidence})
    path = base / "duel-reopen-result.json"
    if path.exists():
        check(read_table(path) == report, "Reopen evidence changed")
    else:
        run.write(path, json.dumps(report, indent=2) + "\n")
    print("DUEL_REOPEN_VERIFIED", base.name, candidate, "earned=" + ",".join(sorted(earned)),
          f"stores=2 server_timestamps=preserved client_delay_ms={delay} active=0 guns=0 hints=0", flush=True)


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--jar", required=True, type=Path)
    cli.add_argument("--kind", choices=SOURCES, default="ranged")
    action = cli.add_mutually_exclusive_group(required=True)
    action.add_argument("--compile-only", action="store_true")
    action.add_argument("--source", metavar="SESSION", help="Reopen a copy of a verified combat session.")
    action.add_argument("--inspect", metavar="SESSION", help="Only recheck the sealed source. Do not launch.")
    action.add_argument("--verify", metavar="SESSION", help="Only recheck this completed reopen session.")
    args = cli.parse_args()
    if args.inspect:
        sealed(args.kind, args.inspect)
        return
    base = folder(BASE, args.verify or str(time.time_ns() // 1_000_000))
    if args.verify:
        check((base / "duel-reopen-result.json").is_file(), "No sealed reopen report")
        data = read_table(base / "source.json")
        source, state, witness = sealed(data["kind"], data["session"])
    else:
        check(not base.exists(), "Session already exists")
        if args.source:
            source, state, witness = sealed(args.kind, args.source)
        java_tools()
        previous = run.TESTS
        run.TESTS = BASE
        try:
            launch = run.prepare("duelreopen", base, args.jar, private_window=True)
        finally:
            run.TESTS = previous
        if args.compile_only:
            return
        name = "absmod-duel-reopen-" + base.name
        target = base / "saves" / name
        shutil.copytree(source, target, ignore=shutil.ignore_patterns("session.lock"))
        check(snapshot(target) == witness["files"], "World copy mismatch")
        run.write(base / "source.json", json.dumps(witness, indent=2) + "\n")
        run.write(base / "options.txt", run.read(base / "options.txt") + "guiScale:2\n")
        props = ["-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8", "-Dabsmod.duelReopen=" + name]
        code, log = run.launch_client(base, *launch, props, 320)
        for line in log.splitlines():
            if line.startswith("DUEL_REOPEN_"):
                print(line, flush=True)
        check(code == 0 and "DUEL_REOPEN_PASS " in log, f"Client failed. See {base / 'qa.log'}")
    verify(base, args.jar, witness, state, source)


if __name__ == "__main__":
    main()
