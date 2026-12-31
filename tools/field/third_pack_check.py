"""Match each isolated chapter with its actual closed parent before accepting another copy."""
from math import isfinite
from pathlib import Path
import re
import struct
import tomllib
from uuid import UUID
from zipfile import ZipFile

from PIL import Image
from echo_journal_save import folder
from empty_backup import extract_checked, verify_empty, version
from empty_upgrade import CURRENT, check_chapters
from field_nbt import read_player
from reopen import snapshot
from review import closed_files
import run
from third_cave_check import DIAMOND, LAPIS, preflight_cave, stock, verify_cave, WORLD, SOUL
from third_workshop_check import stamps
from verify import check, read_table, records

BASE = run.ROOT / "build/season54/third"
SOURCE = "1798734970016"
SOURCE_SEAL = "1abef63062ee78cc72c7c9203500e5022ecf2e988d8e6daee14dd4fcce899d96"
RELEASE = "0.54.0+1.21.1"
JAR = f"absmod-neoforge-{RELEASE}.jar"
ACTIONS = {"bondWalk", "bondDay"}
NEXT = {"recheck53": {"cave"}, "cave": {"coast"}, "coast": {"shore"}, "shore": {"bondBath"},
        "bondBath": {"book"}, "book": {"plan"}, "plan": ACTIONS,
        "bondDay": ACTIONS | {"blockThird"}, "bondWalk": ACTIONS | {"blockThird", "buyThird"},
        "blockThird": {"bondWalk"}, "buyThird": {"reloadThird"}, "reloadThird": set()}
PACK = Path("config/ftbquests/quests")


def origin(identifier):
    return folder(CURRENT if identifier == SOURCE else BASE, identifier)


def require_next(source, before, part):
    """Reject an impossible payment or a missing refusal before launching the game."""
    check(part in NEXT[before["part"]], "Complete the previous chapter first")
    if part in ("blockThird", "buyThird"):
        if part == "buyThird":
            prior = read_table(origin(before["source"]) / "seal.json")
            check(prior["part"] == "blockThird", "Show a refused purchase before the last walk")
        record, = read_player(source / "saves" / WORLD / "data/absmod_blade_souls.dat")["data"]["records"]
        expected = 24 if part == "blockThird" else 25
        check(record["soul_id"] == UUID(SOUL).bytes and record["stage"] == 2
              and struct.unpack(">d", record["affection"])[0] == expected, "Wrong original blade or gate")


def manifest(home):
    files = [p for name in ("classes", "mods", "screenshots", "quest-input", "resources")
             for p in (home / name).rglob("*") if p.is_file()]
    files.extend((home / PACK).rglob("*.snbt"))
    files.extend((home / "saves/absmod-upgrade-backups").glob("*.zip"))
    files.extend(home / f for f in ("origin.json", "profile.json", "launch.args", "compile.args", "options.txt", "qa.log"))
    check(all(f.resolve() == f and f.is_relative_to(home) for f in files), "Linked evidence")
    return {p.relative_to(home).as_posix(): run.digest(p) for p in files}


def inputs(home, parent, part):
    installed = read_table(home / "profile.json")
    previous = read_table(parent / "profile.json")
    check({p.name: run.digest(p) for p in (home / "mods").glob("*.jar")} == installed, "Changed dependencies")
    if part == "cave":
        preflight_cave(parent)
        old = previous.copy()
        check(old.pop("absmod-neoforge-0.53.0+1.21.1.jar") ==
              "1c2f33445e8d51dde869ff3bffc5febd473c51faff9dcc52d5e471ea5dea4919", "Different opening")
        check(installed == {**old, JAR: installed[JAR]}, "Multiple changes on upgrade")
        with ZipFile(home / "mods" / JAR) as archive:
            mods = tomllib.loads(archive.read("META-INF/neoforge.mods.toml").decode("utf8"))["mods"]
            check([(mod["modId"], mod["version"]) for mod in mods] == [("absmod", RELEASE)]
                  and "com/abyssredemption/absmod/spirit/BondAdvice.class" in archive.namelist()
                  and not any(p.startswith("test/local/") for p in archive.namelist()), "Invalid build")
    else:
        check(previous == installed and JAR in installed, "Unexpected profile change")
    old, new = parent / "quest-input", home / "quest-input"
    expected = check_chapters(new)
    check(check_chapters(old) == expected and all(read_table(old / "chapters" / p.name) == read_table(p)
          for p in (new / "chapters").glob("*.snbt")), "Quest graph or options changed")
    for name in ("zh_cn", "en_us"):
        key = f"lang/{name}.snbt"
        before, after = read_table(old / key), read_table(new / key)
        check(before.keys() == after.keys(), "Changed translation keys")
        changes = {k for k in before if before[k] != after[k]}
        edits = {f"quest.{key}.quest_desc" for key in
                    ("14107493DB5542A5", "6B3C47D1AA6174D9", "3AAF35B040478285", "4565BF284D5262AF")}
        check(changes == (edits if part == "cave" else set()), "Unexpected language changes")
    return expected


def _stock(player):
    supplies = []
    for item in (DIAMOND, LAPIS):
        rows = [r for r in player["Inventory"] if r["id"] == item]
        check(len(rows) <= 1 and all(0 <= r["Slot"] < 36 and r["count"] > 0 and not r.get("components")
                                    for r in rows), "Expected one plain ore reserve per material")
        supplies.append(sum(row["count"] for row in rows))
    return tuple(supplies)


def _trace(log, info, previous, current, before, player, day, owner):
    """Match every recorded server tick to the session. Day numbers are not game ticks."""
    start, = records(log, "PATH_START")
    end, = records(log, "PATH_END")
    first, last = int(start["tick"]), int(end["tick"])
    begin, finish = int(start["wall"]), int(end["wall"])
    check(start["phase"] == info["part"] and UUID(start["player"]) == owner
          and start["empty"] == "false" and start["difficulty"] == "PEACEFUL"
          and int(start["xp"]) == before["XpTotal"] and int(end["xp"]) == player["XpTotal"]
          and previous["Time"] < first == int(start["day"]) < last == int(end["day"]) <= current["Time"],
          "Wrong start, owner, inherited XP, clock or final XP")
    check(isfinite(info["start"]) and isfinite(info["elapsed"]) and info["elapsed"] > 0
          and previous["LastPlayed"] <= info["start"]*1000 <= begin < finish <= current["LastPlayed"]
          <= (info["start"] + info["elapsed"])*1000 + 1, "Invalid campaign wall clock")
    # A successful close must follow the pass; a game-save message can also occur during play.
    pass_marker = f"FIELD_PASS {info['part']} seed=18744"
    check([s for s in log if s.startswith("FIELD_PASS")] == [pass_marker]
          and not any("FIELD_FAIL" in s for s in log)
          and any("4 chapters, 396 quests, 0 reward tables" in s for s in log), "Wrong test result")
    first_line, = [i for i, s in enumerate(log) if s.startswith("PATH_START ")]
    last_line, = [i for i, s in enumerate(log) if s.startswith("PATH_END ")]
    success = log.index(pass_marker)
    check(first_line < last_line < success and any("All dimensions are saved" in s for s in log[success+1:]),
          "Missing final shutdown after the successful path")
    bag = ["0 minecraft:air"] * 36
    for slot, stack in stock(player).items():
        check(0 <= slot < len(bag), "Unexpected equipped or off-hand item")
        bag[slot] = f"{stack['count']} {stack['id']}"
    check(log[last_line].endswith(" bag=[" + ", ".join(bag) + "]"), "Final bag disagrees with closed save")
    marks = records(log, "PATH_MARK")
    walls = [begin] + [int(m["wall"]) for m in marks] + [finish]
    check(walls == sorted(walls) and all(m["tick"] == m["day"] for m in marks), "Invalid intermediate time")
    ticks = [int(value) for row in log if row.startswith(("PATH_", "CAVE_", "COAST_", "BOOK_", "PLAN_", "THIRD_"))
             for value in re.findall(r"(?:^| )tick=([^ ]+)", row)]
    check(ticks[0] == first and ticks[-1] == last and ticks == sorted(ticks), "Out-of-session action")
    if info["part"] in ("cave", "coast", "shore"):
        a, b = records(log, "PATH_SOUL")
        for row, p in ((a, before), (b, player)):
            today = int(row["tick"]) // 24000
            budget = day if day["day"] >= today else {}
            check(row["soul"] == SOUL and row["form"] == "sword" and row["revision"] == "399"
                  and row["stage"] == "2" and row["bond"] == "10" and int(row["day"]) == today
                  and int(row["walking"]) == budget.get("walking", 0) and int(row["awards"]) == budget.get("follow", 0)
                  and row["chat"] == str(bool(budget.get("talked"))).lower()
                  and row["gift"] == str(bool(budget.get("gifted"))).lower() and int(row["xp"]) == p["XpTotal"]
                  and int(row["cod"]) == sum(r["count"] for r in p["Inventory"] if r["id"] == "minecraft:cod"),
                  "Soul trace differs from saved day or inventory")


def progress(world, old, info, log):
    level, player, team, journal, _ = closed_files(world)
    prior_level, prior_player, prior_team, prior_journal, _ = closed_files(old)
    data = read_player(level, 64 << 20)["Data"]
    previous = read_player(prior_level, 64 << 20)["Data"]
    p, before = read_player(player), read_player(prior_player)
    uid = UUID(player.stem)
    part = info["part"]
    stage = 3 if part in ("buyThird", "reloadThird") else 2
    check(player.stem == prior_player.stem == team.stem and data["WorldGenSettings"]["seed"] == 18744
          and data["LevelName"] == WORLD and uid.bytes == before["UUID"] == p["UUID"]
          and data["DayTime"] == data["Time"] and data["Difficulty"] == 0 and data["allowCommands"] == 0
          and all(data["GameRules"][k] == "true" for k in ("doDaylightCycle", "doMobSpawning", "doMobLoot"))
          and data["GameRules"]["randomTickSpeed"] == "3" and "absmod_resonance" not in p
          and "absmod_resonance" not in data["Player"]
          and p["playerGameType"] == data["GameType"] == 0 and p["Dimension"] == "minecraft:overworld"
          and all(p[k] == data["Player"][k] for k in ("UUID", "Inventory", "XpTotal")), "Player or world mismatch")
    first, last = read_table(prior_team), read_table(team)
    check(first["uuid"] == last["uuid"] and first["claimed_rewards"] == last["claimed_rewards"]
          and all(last[group].get(k) == v for group in ("task_progress", "started", "completed")
                  for k, v in first[group].items()), "Lost team progress")
    past, now = read_table(prior_journal), read_table(journal)
    stamps(last, now, stage, uid)
    check(all(now.get(k) == v for k, v in past.items() if k.startswith("absmod:") and v.get("done")),
          "Lost a personal milestone")
    soul, = read_player(world / "data/absmod_blade_souls.dat")["data"]["records"]
    day, = read_player(world / "data/absmod_blade_growth.dat")["data"]["days"]
    transfer, = (world / "data/absmod_spirit_transfers").glob("*.dat")
    blade, = [row for row in p["Inventory"] if row["id"].startswith(("absmod:meow_blade", "absmod:spectral_"))
              or "absmod:blade_soul" in row.get("components", {})]
    check(soul["soul_id"] == UUID(SOUL).bytes == day["soul"] == blade["components"]["absmod:blade_soul"]["soul_id"]
          and p["UUID"] == soul["owner_id"] and soul["form"] == "sword" and soul["route"] == "normal"
          and soul["stage"] == stage and blade["id"] == f"absmod:meow_blade_stage_{stage}" and blade["count"] == 1
          and transfer.name == SOUL + ".dat" and read_player(transfer) == soul and not soul.get("carrier"),
          "Lost blade ownership, durable record or unique form")
    diamonds, lapis = _stock(p)
    check((diamonds == 2 and 16 <= lapis <= 24) if stage == 2 else (diamonds == 0 and 0 <= lapis <= 8),
          "Incorrect stage III reserve")
    if part != "cave":
        cost = (2, 16) if part == "buyThird" else (0, 0)
        check(_stock(before) == (diamonds + cost[0], lapis + cost[1]), "Reserve changed outside payment")
    _trace(log, info, previous, data, before, p, day, uid)
    return data["Time"], p["XpTotal"], soul["stage"], soul["revision"]


def stage(home, parent, part):
    if part == "cave":
        return verify_cave(home, parent)
    if part == "coast":
        from third_coast_check import verify_coast
        return verify_coast(home, parent)
    if part == "book":
        from third_book_check import verify_book
        return verify_book(home, parent)
    if part == "plan":
        from third_plan_check import verify_plan
        return verify_plan(home, parent)
    if part == "shore" or part.startswith("bond"):
        from third_company_check import verify_company, verify_shore
        if part == "shore":
            return verify_shore(home, parent)
        if part != "bondBath":
            from third_plan_check import verify_plan_retained
            verify_plan_retained(home)
        return verify_company(home, parent, part)
    from third_advice_check import verify_advice
    from third_workshop_check import verify_workshop
    from third_plan_check import verify_plan_retained, verify_plan_review
    result = verify_workshop(home, parent, part)
    verify_advice(home, parent, part)
    if part == "buyThird":
        verify_plan_review(home, parent)
    else:
        verify_plan_retained(home)
    return result


def chain(home):
    seen = set()
    while True:
        check(home == origin(home.name) and home.name not in seen and len(seen) < 64, "Linked or cyclic chain")
        seen.add(home.name)
        info = read_table(home / "seal.json")
        check(info["world"] == WORLD and info["part"] in NEXT, "Unexpected campaign stage")
        if home.name == SOURCE:
            check(run.digest(home / "seal.json") == SOURCE_SEAL, "Source seal changed")
            yield home, info
            return
        prev = origin(info["source"])
        check(run.digest(prev / "seal.json") == info["previous"], "Source changed")
        previous = read_table(prev / "seal.json")
        check(info["part"] in NEXT.get(previous["part"], ()) and prev.name < home.name, "Wrong predecessor")
        require_next(prev, previous, info["part"])
        yield home, info
        home = prev


def verify(home, full=False):
    path = list(chain(home))
    ordered = [info["part"] for _, info in path]
    if "buyThird" in ordered:
        index = ordered.index("buyThird")
        check(ordered[index+1:index+3] == ["bondWalk", "blockThird"], "Missing refusal at 24 affection")
    for idx in reversed(range(len(path) if full else 1)):
        current, report = path[idx]
        part = report["part"]
        save = current / "saves" / WORLD
        check(save.resolve() == save and snapshot(save) == report["world_files"], "Changed world " + current.name)
        if current.name == SOURCE:
            check(version(current, report) == "0.53.0+1.21.1", "Wrong parent world")
            for name, value in report["files"].items():
                check(run.digest(current / name) == value, "Changed source " + name)
            continue
        parent, prior = path[idx+1]
        original = parent / "saves" / WORLD
        check(snapshot(original) == prior["world_files"] and read_table(current / "origin.json") ==
              dict(source=parent.name, files=prior["world_files"]), "Wrong copy")
        check(manifest(current) == report["files"] and version(current, report) == RELEASE, "Changed evidence")
        expected = inputs(current, parent, part)
        check(check_chapters(current / PACK) == expected
              and all(read_table(current / "quest-input" / "lang" / f"{locale}.snbt")
                      == read_table(current / PACK / "lang" / f"{locale}.snbt") for locale in ("zh_cn", "en_us")),
              "Wrong loaded quest graph or translations")
        launch = [s.strip('"') for s in run.read(current / "launch.args").splitlines()]
        for key, value in (("emptyField", WORLD), ("journey", part)):
            prefix = f"-Dabsmod.{key}="
            check([s for s in launch if s.startswith(prefix)] == [prefix + value], "Wrong launch flag " + key)
        if part == "cave":
            archive, = (current / "saves/absmod-upgrade-backups").glob("*.zip")
            extract_checked(archive, original, prior["world_files"])
        else:
            verify_empty(current)
        log = run.read(current / "qa.log").splitlines()
        tick, xp, tier, revision = progress(save, original, report, log)
        count = 0
        for shot in (current / "screenshots").glob("*.png"):
            expected_size = (1080, 720)
            if part == "blockThird" and shot.stem in {f"advice-{lang}-{width}" for lang in ("zh_cn","en_us")
                                                    for width in (320,460)}:
                expected_size = (640, 480) if shot.stem.endswith("-320") else (920, 556)
            with Image.open(shot) as frame:
                check(frame.size == expected_size, "Wrong screenshot dimensions")
                frame.verify()
            count += 1
        check(count > 0, "Missing screenshots")
        data = stage(current, parent, part)
        print("THIRD_CLOSED", current.name, part, "clock", tick, "xp", xp, "tier", tier, "revision", revision,
              "frames", count, str(data)[:260], flush=True)
    print("THIRD_PASS", home.name, "depth", len(path), "reviewed", len(path) if full else 1, flush=True)
    return path[0][1]
