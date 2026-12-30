"""Check the isolated quest definitions and both halves of an advancement-backed completion."""
import run
from verify import check, read_table

QUESTS = {"hart_return": "CF", "fox_reload": "D0", "hare_draw": "D1", "wing_cast": "D2"}


def check_pack(base, log, selected="zh_cn"):
    chapter = base / "config/ftbquests/quests/chapters/absmod_progression.snbt"
    quests = read_table(chapter)["quests"]
    for name, suffix in QUESTS.items():
        quest, = (q for q in quests if q["id"] == "56D0715C110000" + suffix)
        task, = quest["tasks"]
        check(quest["optional"] and not quest.get("dependencies") and not quest.get("rewards"),
              f"Changed optional quest {name}")
        check(task["id"] == "56D0715C220000" + suffix and task["type"] == "advancement"
              and task["advancement"] == "absmod:progression/duel/" + name and not task["criterion"],
              f"Different quest task {name}")
    check("loaded translation tables for 2 language(s)" in log, "Incomplete server translations")
    for locale in ("en_us", "zh_cn"):
        table = read_table(chapter.parents[1] / "lang" / (locale + ".snbt"))
        for suffix in QUESTS.values():
            key = "quest.56D0715C110000" + suffix
            check(table.get(key + ".title") and table.get(key + ".quest_desc"), f"Missing {locale} {key}")
        # FTB sends the English fallback and the requested locale. An English client only receives one table.
        if locale in {"en_us", selected}:
            check(f"received translation table {locale} (with {len(table)} entries)" in log,
                  f"Missing or incomplete {locale} quest translations")
    return run.digest(chapter)


def check_credits(personal, team, expected):
    for name, suffix in QUESTS.items():
        earned = name in expected
        check(bool(personal.get("absmod:progression/duel/" + name, {}).get("done")) == earned,
              f"Unexpected personal credit for {name}")
        for part in ("11", "22"):
            marker = "56D0715C" + part + "0000" + suffix
            check((team["completed"].get(marker, 0) > 0) == earned, f"Unexpected quest credit for {marker}")
        task = "56D0715C220000" + suffix
        check(team.get("task_progress", {}).get(task, 0) == int(earned), f"Unexpected task count for {task}")
