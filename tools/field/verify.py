"""Recheck saved wins and paired trial results after all test processes have exited."""

from argparse import ArgumentParser
from collections import Counter
from hashlib import sha256
from itertools import combinations_with_replacement
import json
from pathlib import Path
import re
import sys
from zipfile import ZipFile

sys.path.insert(0, str(Path(__file__).resolve().parents[1]))
from quests.prepare_update import read_table


ROOT = Path(__file__).resolve().parents[2]
RUNS = ROOT / "build/field17"
# Expedition ID, health, external advancement, site discovery if required.
ROUTES = [
    ("naga", 120, "progress_naga", None),
    ("lich", 100, "progress_lich", None),
    ("minoshroom", 120, "progress_labyrinth", None),
    ("hydra", 360, "progress_hydra", None),
    ("netherite_monstrosity", 600, "kill_monstrosity", "find_soul_black_smith"),
    ("ignis", 450, "kill_ignis", "find_burning_arena"),
    ("the_leviathan", 400, "kill_leviathan", "find_sunken_city"),
    ("ender_guardian", 333, "kill_ender_guardian", "find_ruined_citadel"),
]


def check(ok, message):
    if not ok:
        raise ValueError(message)


def build_release(jar):
    match = re.match(r"absmod-neoforge-(\d+)\.(\d+)\.", jar.name)
    check(match, "Unrecognized test build " + jar.name)
    return tuple(map(int, match.groups()))


def home_pack(jar):
    """Several quest layouts share the final Home tab. Use the sealed JAR to distinguish them."""
    release = build_release(jar)
    check(release >= (0, 45), "Home chapter predates " + jar.name)
    if release >= (0, 53):
        return (365, 831)
    if release >= (0, 52):
        return (359, 819)
    if release >= (0, 51):
        return (353, 807)
    if release >= (0, 50):
        return (347, 795)
    if release >= (0, 49):
        return (341, 783)
    if release >= (0, 48):
        return (335, 771)
    return (329, 759) if release >= (0, 47) else (325, 751)


def check_translations(jar, locale, keys, log):
    if build_release(jar) >= (0, 45):
        expected = (home_pack(jar)[1],)
    else:
        expected = (499, 529, 547, 571, 583, 595, 607, 619, 631, 643, 655, 667, 679, 691, 703, 715, 727, 739)
    check(keys in expected and f"received translation table {locale} (with {keys} entries)" in log,
          f"Missing or wrong {locale} translation table in {jar.name}")


def records(lines, prefix):
    return [dict(re.findall(r"(\w+)=([^\s]+)", line))
            for line in lines if line.startswith(prefix + " ")]


def folder(group, stamp):
    check(stamp.isdecimal(), f"Expected a numeric {group} session ID")
    return RUNS / group / stamp


def code(jar):
    """Content fingerprint for identifying builds differing only in localized strings."""
    with ZipFile(jar) as archive:
        return {p: sha256(archive.read(p)).digest() for p in archive.namelist()
                if not p.endswith("/") and not re.fullmatch(r"assets/absmod/lang/(zh_cn|en_us)\.json", p)}


def profile(base, expected):
    files = read_table(base / "profile.json")
    jar, = (base / "mods" / n for n in files if n.startswith("absmod-neoforge-"))
    release = read_table(ROOT / "docs/RELEASE_1211.json")
    deps = read_table(ROOT / "1.21.1NeoForge/runtime-mods.json") + release["local_dependencies"]
    pinned = {d["file"]: d["sha256"] for d in deps}
    check(files == {**pinned, jar.name: sha256(jar.read_bytes()).hexdigest()}, f"Wrong profile {base}")
    if expected:
        check(code(jar) == expected, f"Different gameplay or resources in {base}")
    return files[jar.name][:12]


def expedition(group, stamp, expected):
    base = folder(group, stamp)
    build = profile(base, expected)
    world = base / "saves" / f"absmod-{group}-{stamp}"
    stats, = (world / "stats").glob("*.json")
    kills = read_table(stats)["stats"]["minecraft:killed"]
    progress = read_table(world / "advancements" / stats.name)
    team, = (world / "ftbquests").glob("*.snbt")
    completed = read_table(team)["completed"]
    lines = (base / "qa.log").read_text(encoding="utf-8-sig", errors="replace").splitlines()
    check(records(lines, "FIELD_PASS") and not records(lines, "FIELD_FAIL"), f"No success in {stamp}")
    rows = records(lines, "FIELD_RESULT")
    if "-Dabsmod.fieldMastery=true" in (base / "launch.args").read_text(encoding="utf-8-sig").splitlines():
        mastery = records(lines, "FIELD_MASTERY")
        check(len(mastery) == len(rows), f"Missing mastery record for {stamp}")
        for credit, result in zip(mastery, rows):
            check(credit["boss"] == result["boss"] and credit["role"] == result["role"], credit)
            check(int(credit["points"]) == int(credit["kills"]) + 4 and int(credit["kills"]) > 0, credit)
            check(credit["counted"] == credit["first"] == credit["champion"] == "true", credit)
        for step, suffix in (("first", "45"), ("champion", "4B")):
            check(progress.get("absmod:progression/tempering/" + step, {}).get("done"), step)
            check(all(completed.get("56D0715C" + target + "0000" + suffix, 0) > 0 for target in ("11", "22")), step)
        print(f"FIELD_MASTERY_PASS {stamp} boss_credits={len(mastery)}")
    twilight = group == "twilight"
    starts = records(lines, "FIELD_START" if twilight else "CAT_START")
    check(len(starts) == len(rows) == (4 if twilight else 1), f"Unexpected encounter count in {stamp}")
    if twilight:
        gates = [row["gate"] for row in records(lines, "FIELD_CHAIN")
                 if row.get("source") == "previous-fight"]
        check(gates == [r[2] for r in ROUTES[:3]], "Expected continuous Twilight Forest progression")
    seen = []
    for start, row in zip(starts, rows):
        index = int(row["tier"]) - 2
        check(0 <= index < 8 and twilight == (index < 4), f"Unexpected tier in {stamp}")
        key, health, native, site = ROUTES[index]
        check(key == row["boss"] or key == "netherite_" + row["boss"] or key == "the_" + row["boss"], row)
        check(float(start["hp"].split("/")[0]) == health and start["ai"] in ("1", "true"), start)
        namespace = "twilightforest:" if twilight else "cataclysm:"
        check(kills.get(namespace + key) == 1, f"Missing kill stat for {key}")
        for entry in (namespace + native, "absmod:expeditions/" + key, namespace + site if site else None):
            if entry:
                check(progress.get(entry, {}).get("done"), f"Missing advancement {entry}")
        quest = f"56D0715C11{58 + index:06X}"
        check(completed.get(quest, 0) > 0 and completed.get(f"56D0715C22{58 + index:06X}", 0) > 0, quest)
        check(float(row["bossHp" if twilight else "remainingBossHP"]) == 0
              and float(row["player" if twilight else "end"]) > 0, row)
        cost = int(row["spent" if twilight else "units"])
        check(cost > 0 and int(row["hits" if twilight else "playerHits"]) > 0, row)
        if twilight:
            check(row["duplicateBlade"] == "0" and row["unpaired"] == "0", row)
        print(f"{stamp} {build} {index + 1:02} {key} {row['role']} {row['ticks']}t cost={cost} quest={quest}")
        seen.append(index)
    return seen


def saved_party(server, stamp, rounds, separate):
    """Compare the final server save against every killing blow, including spectators."""
    world = server / f"absmod-party-{stamp}"
    players = {p["name"]: p["uuid"] for p in read_table(server / "usercache.json")}
    check(len(players) == 2 and all(set(r["players"]) == set(players) for r in rounds), "Wrong players")
    winners = Counter(r["killer"] for r in rounds)
    parties = list((world / "ftbteams/party").glob("*.snbt"))
    check(len(parties) == (0 if separate else 1), "Wrong number of FTB parties")
    earned = {players[name] for name in winners} if separate else {parties[0].stem}
    for name, uuid in players.items():
        stats = read_table(world / "stats" / f"{uuid}.json")["stats"]
        kills = stats.get("minecraft:killed", {}).get("twilightforest:minoshroom", 0)
        check(kills == winners[name], f"Kill stat mismatch for {name} in {stamp}")
        advancements = read_table(world / "advancements" / f"{uuid}.json")
        recorded = advancements.get("absmod:expeditions/minoshroom", {}).get("done", False)
        check(recorded == (name in winners), f"Personal expedition mismatch for {name} in {stamp}")
    teams = {p.stem: read_table(p)["completed"] for p in (world / "ftbquests").glob("*.snbt")}
    for entry in ("56D0715C1100003C", "56D0715C2200003C"):
        check({key for key, data in teams.items() if data.get(entry, 0) > 0} == earned,
              f"Wrong owners of FTB entry {entry} in {stamp}")


def party(stamp, expected):
    base = folder("party", stamp)
    build = profile(base, expected)
    plan = read_table(base / "plan.json")
    rounds = read_table(base / "rounds.json")
    log = (base / "server/session.log").read_text(encoding="utf-8-sig", errors="replace").splitlines()
    check(records(log, "PARTY_PASS") and not records(log, "PARTY_FAIL"), f"Failed series {stamp}")
    check([r["match"] for r in rounds] == plan["matrix"].split(","), "Missing or reordered fight")
    sync = plan.get("sync", "off")
    check(sync in {"resend", "replace", "off"}, "Unknown menu synchronization trial")
    # party.py adds client-side hold evidence only after all three processes have stopped.
    for row in rounds:
        for fighter in row["fighters"]:
            if fighter["role"] in ("blade", "unbound"):
                hold = fighter.pop("hold")
                # A real server-side replacement deliberately releases the attack key for two ticks.
                key_up_ticks = 2 if sync == "replace" else 0
                check(hold["ticks"] > 0 and hold["keyUpTicks"] == key_up_ticks, "Unexpected release count")
                if sync != "off":
                    check(fighter["syncMode"] == sync and hold["duplicateObserved"], "Missing menu packet")
                    resumed = sync == "resend"
                    check((hold["sixthHitEpoch"] == hold["fifthHitEpoch"]) == resumed, "Unexpected input epoch")
                    check((hold["guardedActions"] > 0) == resumed
                          and (fighter["guardedHits"] > 0) == resumed, "Invalid actions after menu update")
                if fighter["role"] == "unbound":
                    check(hold["syncedStacks"] > 0 and hold["bound"] is False, "Invalid unbound sample")
    check([json.loads(l[13:]) for l in log if l.startswith("PARTY_RESULT ")] == rounds, "Log and JSON differ")
    won = set()
    pairs = set()
    for row in rounds:
        members = row["fighters"]
        credited = row["killer"]
        check(credited in {f["name"] for f in members} and row["shared"] != plan["separate"], row["match"])
        won.add(credited)
        check(row["personal"] == [name in won for name in row["players"]], "Personal win leaked")
        check(row["ftb"] == [row["shared"] or name in won for name in row["players"]], "FTB credit mismatch")
        check(all(f["survived"] and f["damage"] > 0 and f["spent"] > 0 for f in members), row["match"])
        check(abs(sum(f["damage"] for f in members) - 120) < 0.05, "Missing or duplicated damage")
        check(not any(f["rejectedInWindow"] for f in members), f"Rejected overlapping hit in {row['match']}")
        for fighter in members:
            hits = fighter["impacts"]
            check(abs(sum(e["loss"] for e in hits) - fighter["damage"]) < 0.05,
                  f"Per-hit loss does not match contribution in {row['match']}")
            if fighter["role"] == "bow":
                dark = plan.get("profile") == "dark4"
                for hit in hits:
                    check(hit["fullDraw"] and hit["darkDraw"] == dark, f"Unexpected draw in {row['match']}")
                    check(abs(hit["incoming"] - hit["raw"] * (1.12 if dark else 1.0)) < 0.001,
                          f"Unexpected full-draw damage in {row['match']}")
        if len(members) == 2:
            pairs.add(tuple(sorted(f["role"] for f in members)))
    saved_party(base / "server", stamp, rounds, plan["separate"])
    if {r["match"] for r in rounds} == {"unbound"}:
        if sync != "off":
            check(len(rounds) == 1, "Use a fresh session for each packet control")
            print(f"SYNC_SAVED {stamp} {build} trial={sync}")
            return
        check(len(rounds) >= 3, "Repeat the recipe test")
        print(f"UNBOUND_SAVED {stamp} {build} rounds={len(rounds)}")
        return
    roles = ["blade", "bow", "gun", "staff"]
    check(set(roles) <= {r["match"] for r in rounds}, "Incomplete solo sample")
    if plan.get("profile", "ordinary4") == "ordinary4":
        check(pairs == set(combinations_with_replacement(roles, 2)), "Incomplete ordinary pairs")
    else:
        check({("bow", "bow"), ("staff", "staff"), ("bow", "staff"), ("blade", "gun")} <= pairs,
              "Incomplete dark pairs")
    print(f"PARTY_SAVED {stamp} {build} rounds={len(rounds)} unique_pairs={len(pairs)}")


def tempering(stamp, jar):
    """Confirm personal, team and child task flags in the closed GUI test world."""
    check(stamp.isdecimal(), "Expected a numeric tempering session ID")
    base = ROOT / "build/forge18/tempering" / stamp
    build = profile(base, None)
    file, = (base / "mods").glob("absmod-neoforge-*.jar")
    if jar:
        check(sha256(file.read_bytes()).digest() == sha256(jar.read_bytes()).digest(), "Tempering JAR mismatch")
    world = base / "saves" / f"absmod-tempering-{stamp}"
    personal, = (world / "advancements").glob("*.json")
    team, = (world / "ftbquests").glob("*.snbt")
    flags, data = read_table(personal), read_table(team)
    for index, name in enumerate(("open", "first", "rank_1", "awaken", "change", "rank_2", "rank_3", "champion"), 0x44):
        check(flags.get("absmod:progression/tempering/" + name, {}).get("done") is True, name)
        quest = f"56D0715C110000{index:02X}"
        target = f"56D0715C220000{index:02X}"
        check(data["task_progress"].get(target) == 1, target)
        for entry in (quest, target):
            started = data["started"].get(entry, 0)
            check(0 < started <= data["completed"].get(entry, 0), f"Missing team completion {entry}")
    options = (base / "options.txt").read_text(encoding="utf-8-sig").splitlines()
    locale, = (line[5:] for line in options if line.startswith("lang:"))
    log = (base / "qa.log").read_text(encoding="utf-8-sig", errors="replace")
    lines = log.splitlines()
    check(locale in ("zh_cn", "en_us"), f"Unsupported locale {locale}")
    keys = len(read_table(base / f"config/ftbquests/quests/lang/{locale}.snbt"))
    check_translations(file, locale, keys, log)
    check("FIELD_PASS tempering" in log and not records(lines, "FIELD_FAIL"), f"Unfinished GUI test {stamp}")
    # Earlier test worlds predate the explicit graphics profile.
    if (base / "renderer.txt").is_file():
        import shader_profile
        shader_profile.verify_tempering(base, read_table(base / "profile.json"), log)
    results = records(lines, "FIELD_RESULT")
    masks = [(int(row["vanilla"]), int(row["ftb"])) for row in results if "vanilla" in row]
    check(masks == [(n, n) for n in (0, 130, 135, 159, 191, 255)], f"Unexpected unlock order {masks}")
    pages = [(int(row["page"]), int(row["lines"])) for row in results if "page" in row]
    check([p for p, _ in pages] == list(range(107, 113)) and all(1 <= n <= 14 for _, n in pages), pages)
    check("FIELD_RESULT Progress[kills=7, points=31, rank=3, art=3] xp=6" in lines, "Wrong workbench totals")
    print(f"TEMPERING_SAVED {stamp} {build} {locale} personal=8 quests=8 targets=8 pages=6")


def main():
    cli = ArgumentParser(description=__doc__)
    cli.add_argument("--twilight", help="One continuous 01–04 session")
    cli.add_argument("--cataclysm", nargs=4, help="Four sessions in order from 05 to 08")
    cli.add_argument("--party", nargs="+", help="One or more complete four-role matrices")
    cli.add_argument("--tempering", nargs="+", help="Closed tempering GUI test worlds")
    cli.add_argument("--jar", type=Path, help="Exact JAR for GUI tests, matching non-locale files for earlier suites")
    args = cli.parse_args()
    if not (args.twilight or args.cataclysm or args.party or args.tempering):
        cli.error("Pick at least one completed suite")
    expected = code(args.jar) if args.jar else None
    for stamp in args.tempering or []:
        tempering(stamp, args.jar)
    if args.twilight:
        check(expedition("twilight", args.twilight, expected) == list(range(4)), "Unexpected order")
    for index, stamp in enumerate(args.cataclysm or [], 4):
        check(expedition("cataclysm", stamp, expected) == [index], "Unexpected Cataclysm boss")
    for stamp in args.party or []:
        party(stamp, expected)
    print("FIELD_RECHECK_PASS")


if __name__ == "__main__":
    main()
