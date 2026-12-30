"""Run the complete I–IX survival staff route with a packaged JAR, then reopen that same local world."""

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
from zipfile import ZipFile

import run
from journey_layout import ROLE_PAGE_END, LAST_PAGE, TAB_COUNT, guardian_argument, guardian_pages, layout, pack_size
from verify import check, profile, read_table, records


BASE = run.ROOT / "build/season22/nine"
PHASES = ("initial", "reopen")
KINDS = ("bell_hare", "dew_crane", "spring_fox", "moonveil_hart", "cinder_lion",
         "magma_scorpion", "ember_phoenix", "astral_ray", "eclipse_drake")
WORLDS = ("overworld",) * 4 + ("the_nether",) * 3 + ("the_end",) * 2
HEALTH = (96, 156, 228, 320, 420, 560, 720, 900, 1000)
DAMAGE = (8, 10, 12, 14, 17, 20, 24, 29, 35)
VICTORIES = (0x1E, 0x1F, 0x20, 0x1C, 0x21, 0x22, 0x23, 0x24, 0x25)
RANKS = list(range(1, 10))
GOALS = {suffix: ("moonveil" if i == 3 else KINDS[i]) + "_victory" for i, suffix in enumerate(VICTORIES)}
GOALS[0x26] = "nine_guardians"
GOALS.update({0x7B + i: "review/" + name for i, name in enumerate(
    ("clear", "again", "clean", "overworld", "nether", "end"))})


def world(base):
    return base / "saves" / ("absmod-nine-" + base.name)


def staff(rank):
    return "absmod:blossom_staff" + (f"_stage_{rank}" if rank > 1 else "")


def winning_rounds(clean):
    awards = {k: i for i, k in enumerate(VICTORIES, 1)}
    awards.update({0x26: 9, 0x7B: 1, 0x7E: 4, 0x7F: 7, 0x80: 9})
    if clean:
        awards[0x7D] = clean[0]
    return awards


def closed_files(save):
    player, = (save / "playerdata").glob("*.dat")
    team, = (save / "ftbquests").glob("*.snbt")
    return [save / "level.dat", player, team, save / "advancements" / (player.stem + ".json"),
            save / "stats" / (player.stem + ".json")]


def backup(base):
    original = world(base)
    archived = base / "initial-save"
    archived.mkdir()
    for src in closed_files(original):
        dest = archived / src.relative_to(original)
        dest.parent.mkdir(exist_ok=True)
        shutil.copy2(src, dest)
        check(run.digest(src) == run.digest(dest), "Incomplete initial snapshot")


def progression(save, rows):
    _, player, team_file, adv_file, stats = closed_files(save)
    team, adv = read_table(team_file), read_table(adv_file)
    data = read_table(stats)["stats"]
    check(data["minecraft:used"]["minecraft:golden_apple"] == 9
          and not data["minecraft:custom"].get("minecraft:deaths", 0), "Survival or food stats")
    for rank, row in enumerate(rows, 1):
        check(data["minecraft:killed"].get("absmod:" + KINDS[rank - 1]) == 1
              and data["minecraft:used"].get(staff(rank)) == row["casts"], "Saved combat stats " + str(rank))
    earned = winning_rounds([i for i, row in enumerate(rows, 1) if not row["losses"]])
    result = {}
    for suffix, key in GOALS.items():
        quest, task = (f"56D0715C{part}0000{suffix:02X}" for part in ("11", "22"))
        path = "absmod:progression/" + key
        expected = suffix in earned
        done = adv.get(path, {})
        check(bool(done.get("done")) == expected and bool(done.get("criteria", {}).get("complete")) == expected,
              "Wrong individual advancement " + key)
        completed = [team["completed"].get(k, 0) for k in (quest, task)]
        check(team["task_progress"].get(task, 0) == int(expected)
              and all((stamp > 0) == expected for stamp in completed), "Wrong quest credit " + key)
        result[key] = (done, completed)
    return player.stem, team_file.stem, result, team["claimed_rewards"]


def languages(base, locales, package, tabs=TAB_COUNT):
    count, field_count = pack_size(tabs, package)
    pack = base / "config/ftbquests/quests"
    chapter = read_table(pack / "chapters/absmod_progression.snbt")
    quests = {q["id"]: q for q in chapter["quests"]}
    check(len(quests) == len(chapter["quests"]) == count, "Wrong chapter")
    for suffix, key in GOALS.items():
        quest, task = (f"56D0715C{part}0000{suffix:02X}" for part in ("11", "22"))
        entry, = quests[quest]["tasks"]
        check(entry["id"] == task and entry["type"] == "advancement"
              and entry["advancement"] == "absmod:progression/" + key
              and not entry.get("criterion") and not quests[quest].get("rewards"), "Wrong quest binding " + key)
    fields = {locale: read_table(pack / "lang" / (locale + ".snbt")) for locale in ("en_us", "zh_cn")}
    check(len(fields["zh_cn"]) == field_count and fields["zh_cn"].keys() == fields["en_us"].keys(), "Wrong key set")
    keys = [f"chapter.{chapter['id']}.title"] + [f"quest.{q}.{key}" for q in quests for key in ("title", "quest_desc")]
    for phase, locale in zip(PHASES, locales, strict=True):
        rendered = read_table(base / (phase + "-ftb.json"))
        check(rendered == {key: fields[locale][key] for key in keys}, "Client chapter mismatch " + locale)


def disk(base, owner, rows, with_roles):
    reader = run.MOD / "src/ninereviewfield/checks/NineSaveCheck.java"
    cp = run.read(run.MD / "clientLegacyClasspath.txt").splitlines() + [str(run.MD / "artifacts/neoforge-21.1.265.jar")]
    expected = [str(row[key]) for row in rows for key in ("ticks", "hits", "losses", "casts")]
    with tempfile.TemporaryDirectory(prefix="read-", dir=BASE) as scratch:
        command = [str(run.JAVA), "-Xmx192m", "-XX:ActiveProcessorCount=2",
                   "-Dabsmod.nineRoles=" + str(with_roles).lower(), "-cp", os.pathsep.join(cp),
                   str(reader), str(base / "initial-save"), str(world(base)), owner, *expected]
        result = subprocess.run(command, cwd=scratch, check=True, timeout=60, stdout=subprocess.PIPE)
    row, = records(result.stdout.decode("utf8", "replace").splitlines(), "NINE_DISK")
    check(row == dict(player=owner, copies="4", records="9", prizes="9", staves="9", pending="0"), "Missing disk result")
    roles = records(result.stdout.decode("utf8", "replace").splitlines(), "NINE_ARCHIVE")
    check(roles == ([dict(copies="4", reports="9", source="staff")] if with_roles else []), "Wrong disk reports")
    print("NINE_DISK", owner, "copies=4 records=9 prizes=9 staves=9 pending=0", flush=True)


def ordered(lines, name):
    values = records(lines, "NINE_" + name)
    check([int(r["rank"]) for r in values] == RANKS, "Missing or reordered " + name)
    return values


def combat(lines, owner, with_roles=False):
    """Derive each solo result independently from the observed health deltas and death tick."""
    steps = ordered(lines, "TRAVEL")
    summons = ordered(lines, "START")
    wins = ordered(lines, "WIN")
    records_seen = ordered(lines, "ROW")
    check(len({s["id"] for s in summons}) == 9, "Repeated guardian identity")
    transitions = [(line.split()[0], int(line.split()[1].split("=")[1])) for line in lines
                   if line.startswith(("NINE_TRAVEL ", "NINE_START ", "NINE_WIN ", "NINE_ROW "))]
    check(transitions == [("NINE_" + action, rank) for rank in RANKS for action in ("TRAVEL", "START", "WIN", "ROW")],
          "Overlapping fights or a record granted before victory")
    hits, losses = records(lines, "NINE_HIT"), records(lines, "NINE_LOSS")
    for group in (hits, losses):
        ranks = [int(r["rank"]) for r in group]
        check(all(r in RANKS for r in ranks) and ranks == sorted(ranks), "Unattributed or late combat")
    result, clean = [], []
    for i in range(9):
        rank, name = i + 1, KINDS[i]
        summon, win, row = summons[i], wins[i], records_seen[i]
        check(steps[i]["world"] == summon["world"] == "minecraft:" + WORLDS[i] and steps[i]["weapon"] == staff(rank)
              and summon["key"] == name and float(summon["hp"]) == HEALTH[i] and summon["ai"] == "true",
              "Wrong guardian, tier, dimension, health or AI " + name)
        net = [h for h in hits if int(h["rank"]) == rank]
        impacts = [h for h in losses if int(h["rank"]) == rank]
        previous, last = HEALTH[i], 0
        for n, hit in enumerate(net, 1):
            now = float(hit["to"])
            if with_roles:
                check(hit["caster"] == hit["direct"] == owner and hit["weapon"] == staff(rank),
                      "Indirect or wrong-rank staff hit " + name)
            check(int(hit["n"]) == n and int(hit["tick"]) > last and float(hit["from"]) == previous
                  and 0 <= now < previous and previous - now <= DAMAGE[i] + 1e-3
                  and (hit["awake"] == "true") == (previous <= HEALTH[i] / 2), "Discontinuous health " + name)
            previous, last = now, int(hit["tick"])
        check(previous == 0 and sum(float(h["to"]) == HEALTH[i] / 2 for h in net) == 1
              and int(win["tick"]) == last and int(win["hits"]) == len(net) and int(win["losses"]) == len(impacts),
              "Wrong gate or death tick " + name)
        check(int(win["phases"]) == 7 and float(win["walk"]) >= 3 and float(win["stride"]) <= 2.5
              and 0 < float(win["minHealth"]) <= 20, "Missing movement, warnings or survival " + name)
        for n, loss in enumerate(impacts, 1):
            check(int(loss["n"]) == n and 0 < int(loss["tick"]) <= last
                  and float(loss["absorbed"]) + float(loss["health"]) > 0, "Invalid strike " + name)
        if not impacts:
            clean.append(rank)
        casts = int(row["casts"])
        check(casts >= len(net) and int(row["ticks"]) == last and int(row["hits"]) == len(net)
              and int(row["losses"]) == len(impacts) and int(row["clean"]) == int(not impacts)
              and row["crests"] == "1" and row["pending"] == "0", "Wrong review " + name)
        result.append(dict(guardian=name, ticks=last, hits=len(net), losses=len(impacts), casts=casts,
                           walk=float(win["walk"]), min_health=float(win["minHealth"])))
    awards = Counter((row["id"], int(row["rank"]), row["player"]) for row in records(lines, "NINE_AWARD"))
    expected = Counter(("absmod:progression/" + GOALS[k], rank, owner) for k, rank in winning_rounds(clean).items())
    check(awards == expected, "Early, late, repeated or missing personal awards " + str(awards - expected))
    return result


def reports(package, lines, locale, rows):
    """Compare credited losses and both book links with the independently observed solo route."""
    with ZipFile(package) as jar:
        labels = json.loads(jar.read("assets/absmod/lang/" + locale + ".json"))
    details = ordered(lines, "REPORT")
    books = ordered(lines, "ROLES")
    returns = ordered(lines, "RETURN")
    readings = [(line.split()[0], int(line.split()[1].split("=")[1])) for line in lines
                if line.startswith(("NINE_PAGE ", "NINE_ROLES ", "NINE_RETURN "))]
    check(readings == [("NINE_" + action, rank) for rank in RANKS for action in ("PAGE", "ROLES", "RETURN")],
          "Out-of-order book clicks")
    sources = ("blade", "bow", "staff", "gun", "other")
    for i, (detail, book, back) in enumerate(zip(details, books, returns, strict=True)):
        key, loss = KINDS[i], HEALTH[i]
        actual = {source: float(detail[source]) for source in sources}
        check(detail["key"] == key and actual == {source: loss if source == "staff" else 0 for source in sources}
              and detail["share"] == "1000", "Wrong role buckets for " + key)
        check(back == dict(rank=str(i + 1), review=str(25 + i), report=str(34 + i), index="24")
              and int(book["page"]) == 34 + i and 1 <= int(book["rows"]) <= 14, "Wrong role navigation " + key)
        text = base64.b64decode(book["text64"], validate=True).decode()
        expected = [labels["entity.absmod." + key], labels["guide.absmod.roles.title"],
                    labels["guide.absmod.roles.total"] % f"{loss:.1f}"]
        expected.extend(labels["guide.absmod.roles." + source]
                        % (f"{actual[source]:.1f}", "100.0%" if source == "staff" else "0.0%")
                        for source in sources)
        expected.extend([labels["guide.absmod.roles.note"], labels["guide.absmod.roles.back"],
                         labels["guide.absmod.review.back"]])
        check(text.count("%") == 5 and all(part in text for part in expected), "Bad " + locale + " report " + text)
        positions = [text.index(part) for part in expected[:-2]]
        check(positions == sorted(positions), "Wrong role order " + key)
        if "roles" in rows[i]:
            check(rows[i]["roles"] == actual, "Changed breakdown after reopen " + key)
        rows[i]["roles"] = actual


def sessions(base, owner, locales, last=LAST_PAGE, tabs=TAB_COUNT):
    package, = (base / "mods").glob("absmod-neoforge-*.jar")
    guardians = guardian_pages(package)
    count, _ = pack_size(tabs, package)
    rows = []
    snapshots = []
    for phase, locale in zip(PHASES, locales, strict=True):
        lines = (base / (phase + ".log")).read_text(encoding="utf-8-sig", errors="replace").splitlines()
        reopen = str(phase == "reopen").lower()
        check(records(lines, "NINE_PROFILE") == [dict(locale=locale, player=owner, reopen=reopen)], "Player or locale")
        check(not records(lines, "FIELD_FAIL") and [line for line in lines if line.startswith("FIELD_PASS ")]
              == [f"FIELD_PASS nine reopen={reopen} wins=9 records=9 regions=3 crests=9 handbook={last} journal={guardians} chapter={count}"],
              "Incomplete " + phase)
        if phase == "initial":
            rows = combat(lines, owner, guardians >= ROLE_PAGE_END)
            snapshots = ordered(lines, "ROW")
        else:
            for name in ("TRAVEL", "START", "WIN", "HIT", "LOSS", "AWARD"):
                check(not records(lines, "NINE_" + name), "Repeated actions on reopen " + name)
            check(ordered(lines, "ROW") == snapshots, "Changed personal records on reopen")
        for state, n in zip(records(lines, "NINE_STATE"), (range(10) if phase == "initial" else [9]), strict=True):
            clean = sum(row["losses"] == 0 for row in rows[:n])
            flags = int(n > 0) + 4 * bool(clean) + 8 * (n >= 4) + 16 * (n >= 7) + 32 * (n == 9)
            check(state["owner"] == owner and int(state["count"]) == n and state["reopen"] == reopen
                  and int(state["crystals"]) == 10 - n and int(state["clean"]) == clean
                  and int(state["personal"]) == int(state["ftb"]) == flags, "Wrong milestone at " + str(n))
        if guardians >= ROLE_PAGE_END:
            reports(package, lines, locale, rows)
        else:
            check(not any(line.startswith(("NINE_REPORT ", "NINE_ROLES ", "NINE_RETURN ")) for line in lines),
                  "Unexpected role data in legacy session")
        for i, page in enumerate(ordered(lines, "PAGE")):
            check(int(page["page"]) == 25 + i and page["seconds"] == f"{rows[i]['ticks'] / 20:.2f}"
                  and int(page["hits"]) == rows[i]["hits"] and int(page["losses"]) == rows[i]["losses"],
                  "Wrong journal row " + KINDS[i])
    return rows


def verify(base, jar):
    from PIL import Image

    build = profile(base, None)
    manifest = read_table(base / "profile.json")
    check(manifest == {p.name: run.digest(p) for p in (base / "mods").glob("*.jar")}, "Different mod profile")
    if jar:
        check(manifest.get(jar.name) == run.digest(jar), "Different candidate")
    language = run.read(base / "reopen-locale.txt").strip()
    check(language in ("zh_cn", "en_us"), "Unknown locale")
    locales = ["zh_cn", language]
    owner = closed_files(world(base))[1].stem
    package, = (base / "mods").glob("absmod-neoforge-*.jar")
    last, tabs = layout(package, archived=True)
    rows = sessions(base, owner, locales, last, tabs)
    languages(base, locales, package, tabs)
    check(progression(base / "initial-save", rows) == progression(world(base), rows), "Changed credit after reopening")
    with_roles = guardian_pages(package) >= ROLE_PAGE_END
    disk(base, owner, rows, with_roles)
    expected = {key + "-" + shot for key in KINDS for shot in ("warning", "ascend", "counter", "victory")}
    expected.update(phase + "-" + label for phase in PHASES for label in (*KINDS, "manual", "index", "back"))
    if with_roles:
        expected.update(phase + "-" + key + "-roles" for phase in PHASES for key in KINDS)
    images = {path.stem: path for path in (base / "screenshots").glob("*.png")}
    check(set(images) == expected, "Unexpected screenshots " + str(set(images) ^ expected))
    for path in images.values():
        with Image.open(path) as image:
            check(image.width >= 900 and image.height >= 600, "Bad image size " + path.name)
            image.verify()
    pack = base / "config/ftbquests/quests"
    files = [*images.values(), *(base / (phase + ext) for phase in PHASES for ext in (".log", "-ftb.json")),
             *closed_files(base / "initial-save"), *closed_files(world(base)), pack / "chapters/absmod_progression.snbt",
             pack / "lang/zh_cn.snbt", pack / "lang/en_us.snbt"]
    summary = {"player": owner, "build": build, "locales": locales, "records": rows,
               "sha256": {path.relative_to(base).as_posix(): run.digest(path) for path in files}}
    report = base / "nine.json"
    if report.exists():
        check(summary == read_table(report), "Changed evidence")
    else:
        run.write(report, json.dumps(summary, indent=2, sort_keys=True, ensure_ascii=False) + "\n")
    print("NINE_VERIFIED", base.name, build, "records=9 regions=3 crests=9 copies=4 screenshots=" + str(len(images)),
          "reports=" + str(9 if with_roles else 0),
          "clean=" + str(sum(not row["losses"] for row in rows)), "ticks=" + str(sum(row["ticks"] for row in rows)),
          "locales=" + ",".join(locales), flush=True)


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--jar", type=Path)
    cli.add_argument("--timeout", type=int, default=1000, help="Maximum seconds per launch")
    cli.add_argument("--reopen-en", action="store_true", help="Review the saved battles with the English client")
    action = cli.add_mutually_exclusive_group()
    action.add_argument("--compile-only", action="store_true")
    action.add_argument("--verify", help="Read a completed pair of launches without starting Minecraft")
    args = cli.parse_args()
    if args.verify:
        check(re.fullmatch("[0-9]{13}", args.verify), "Expected a session number")
        check((BASE / args.verify / "nine.json").is_file(), "No sealed nine-guardian report")
        verify(BASE / args.verify, args.jar)
        return
    run.TESTS = BASE
    stamp = str(time.time_ns() // 1_000_000)
    base = BASE / stamp
    libs, classes, resources = run.prepare("ninereview", base, args.jar)
    if args.compile_only:
        return
    package, = (base / "mods").glob("absmod-neoforge-*.jar")
    _, tabs = layout(package)
    chapter, _ = pack_size(tabs, package)
    language = "en_us" if args.reopen_en else "zh_cn"
    run.write(base / "reopen-locale.txt", language + "\n")
    started = time.monotonic()
    options = run.read(base / "options.txt") + "guiScale:2\n"
    for phase, locale in zip(PHASES, ("zh_cn", language)):
        run.write(base / "options.txt", options.replace("lang:zh_cn", "lang:" + locale))
        reopen = str(phase == "reopen").lower()
        props = [f"-Dabsmod.nineField=absmod-nine-{stamp}", f"-Dabsmod.nineReopen={reopen}", guardian_argument(base),
                 f"-Dabsfield.questCount={chapter}"]
        code, log = run.launch_client(base, libs, classes, resources, props, args.timeout)
        for src, suffix in (("qa.log", ".log"), ("launch.args", ".args")):
            (base / src).rename(base / (phase + suffix))
        for line in log.splitlines():
            if re.match(r"^(FIELD_(FAIL|PASS)|NINE_(ROW|WIN|STATE|START)) ", line):
                print(line, flush=True)
        if code or "FIELD_FAIL" in log or "FIELD_PASS nine reopen=" + reopen not in log:
            raise SystemExit(f"Failed {phase} launch. See {base / (phase + '.log')}")
        if phase == "initial":
            backup(base)
        print("NINE_ELAPSED", phase, round(time.monotonic() - started, 1), "seconds total", flush=True)
    verify(base, args.jar)


if __name__ == "__main__":
    main()
