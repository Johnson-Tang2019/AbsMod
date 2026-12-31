"""Read-only checks for the second upgrade of the paid survival campaign."""
import json
import tomllib
from zipfile import ZipFile

from empty_backup import version
from field_nbt import read_player
from review import closed_files
import run
from verify import check, read_table


CURRENT = run.ROOT / "build/season53/empty-pack"
STAGES = ("migrate53", "recheck53")
# The 0.52 upgrade and its separate same-version reopen are the only starting points.
SOURCES = {
    "1798731771031": "7532ca27b6a6ad25cdda82aea507443957542c91bce8a279f3bd87ff880ae886",
    "1798733054379": "6ab7e1ccc71e97bc61b70749b17828bdd2cb20d623a57766232bd41e69f8a7d8",
}
RELEASE = "0.53.0+1.21.1"
STEPS = ("meal", "tea", "cordial", "lantern", "cat", "menu")
MAIN = "absmod_progression"
CHAPTERS = {MAIN: 365, "cultivation_basics": 11, "realms": 11, "sects": 9}
ENTRY = "absmod:progression/spring_supper/"
QUESTS = [f"56D0715C110000F{i}" for i in range(1, 7)]
TASKS = [f"56D0715C220000F{i}" for i in range(1, 7)]
LOCALES = ("zh_cn", "en_us")


def check_jar(jar):
    with ZipFile(jar) as archive:
        meta = tomllib.loads(archive.read("META-INF/neoforge.mods.toml").decode("utf-8"))
        check([mod["version"] for mod in meta["mods"] if mod["modId"] == "absmod"] == [RELEASE],
              "Unexpected upgrade release")
        for step in STEPS:
            data = json.loads(archive.read(f"data/absmod/advancement/progression/spring_supper/{step}.json"))
            check(all(c.get("trigger") == "minecraft:impossible" for c in data["criteria"].values()),
                  "Automatic supper criterion on " + step)
            if step == "menu":
                pairs = {f"{fish}_{drink}" for fish in ("cod", "salmon") for drink in ("tea", "cordial")}
                check(set(data["criteria"]) == pairs and sorted(data["requirements"]) == [[p] for p in sorted(pairs)],
                      "The menu must require four distinct pairings")
            else:
                check(set(data["criteria"]) == {"complete"}, "Missing supper mark " + step)


def check_chapters(path):
    """Check both the packaged input and FTB's normalized files written on close."""
    chapters = {p.stem: read_table(p)["quests"] for p in (path / "chapters").glob("*.snbt")}
    check({key: len(rows) for key, rows in chapters.items()} == CHAPTERS, "Wrong chapter counts")
    all_quests = [q for rows in chapters.values() for q in rows]
    all_tasks = [t for q in all_quests for t in q["tasks"]]
    identifiers = {row["id"] for row in all_quests + all_tasks}
    check(len(all_tasks) == 400 and len(identifiers) == 796, "Duplicate or missing tasks")
    lookup = {q["id"]: q for q in chapters[MAIN]}
    for step, key, task_id in zip(STEPS, QUESTS, TASKS, strict=True):
        row = lookup.get(key, {})
        goals = row.get("tasks", [])
        check(row.get("optional") is True and not row.get("rewards") and not row.get("dependencies")
              and len(goals) == 1 and goals[0].get("type") == "advancement"
              and goals[0].get("id") == task_id and goals[0].get("advancement") == ENTRY + step
              and goals[0].get("criterion") == "", "Incorrect supper task " + key)
    for lang in LOCALES:
        table = read_table(path / f"lang/{lang}.snbt")
        check(len(table) == 831 and all(table.get(f"quest.{key}.{suffix}")
                                       for key in QUESTS for suffix in ("title", "quest_desc")),
              "Wrong supper translations " + lang)
    # FTB normalizes icon counts and coordinates but must preserve the existing quest graph.
    return {(chapter, q["id"]): ([(t["id"], t.get("type"), t.get("advancement"), t.get("criterion"))
                                  for t in q["tasks"]], sorted(q.get("dependencies", [])), q.get("rewards", []))
            for chapter, rows in chapters.items() for q in rows}


def check_inputs(home, part, parent, previous):
    """Reject a mislabeled candidate or changed quest graph before opening a world copy."""
    check(part in STAGES, "Unknown update stage")
    if part == "migrate53":
        check(SOURCES.get(parent.name) == run.digest(parent / "seal.json")
              and version(parent, previous) == "0.52.0+1.21.1", "Use a sealed 0.52 source")
    else:
        check(previous["part"] == "migrate53" and version(parent, previous) == RELEASE,
              "Reopen only a successful 0.53 upgrade")
    check_jar(home / "mods" / f"absmod-neoforge-{RELEASE}.jar")
    old = parent / "quest-input"
    new = home / "quest-input"
    graph = check_chapters(new)
    for name in CHAPTERS:
        key = f"chapters/{name}.snbt"
        if name == MAIN and part == "migrate53":
            before, after = read_table(old / key), read_table(new / key)
            check(before == {**after, "quests": after["quests"][:-6]}
                  and [q["id"] for q in after["quests"][-6:]] == QUESTS, "Changed old quests or rewards")
        else:
            check(run.digest(old / key) == run.digest(new / key), "Changed chapter " + name)
    for lang in LOCALES:
        key = f"lang/{lang}.snbt"
        before, after = read_table(old / key), read_table(new / key)
        check(before.keys() <= after.keys() and (part == "migrate53" or before == after),
              "Lost an old translation " + lang)
    return graph


def unchanged(world, original):
    _, player, team, journal, _ = closed_files(world)
    _, prior_player, prior_team, prior_journal, _ = closed_files(original)
    first, last = read_player(prior_player), read_player(player)
    check(all(first[k] == last[k] for k in ("UUID", "Inventory", "XpLevel", "XpP", "XpTotal", "SelectedItemSlot")),
          "Player, inventory or experience changed on reopen")
    for name in ("absmod_blade_souls.dat", "absmod_blade_growth.dat"):
        check(read_player(world / "data" / name) == read_player(original / "data" / name),
              "Changed blade ledger " + name)
    personal = read_table(journal)
    check(not any(key.startswith(ENTRY) for key in personal), "Unexpected supper criteria on disk")
    check(personal == read_table(prior_journal), "Personal completion times changed")
    ftb = read_table(team)
    for key in ("started", "completed", "task_progress", "completion_count"):
        check(not set(QUESTS + TASKS).intersection(ftb.get(key, {})), "Unexpected supper team progress")
    check(ftb == read_table(prior_team), "FTB timestamps, rewards or team membership changed")
    return last["XpTotal"], len(ftb["completed"]), len(ftb["claimed_rewards"])


def check_migration(home, info, parent, previous):
    expected = check_inputs(home, info["part"], parent, previous)
    check(version(home, info) == RELEASE, "Mismatched 0.53 world marker")
    check(check_chapters(home / "config/ftbquests/quests") == expected, "FTB changed the quest graph")
    log = run.read(home / "qa.log").splitlines()
    check(sum("4 chapters, 396 quests, 0 reward tables" in line for line in log) == 1
          and all(any(f"received translation table {lang} (with 831 entries)" in line for line in log)
                  for lang in LOCALES)
          and log.count("PATH_UPDATE fishing=0/6 supper=0/6") == 1, "Incomplete in-game update checks")
    world = info["world"]
    xp, done, claims = unchanged(home / "saves" / world, parent / "saves" / world)
    print("EMPTY_TRANSFER", home.name, "xp", xp, "completed", done, "claimed_entries", claims,
          "quests", len(expected), "supper", 0)
