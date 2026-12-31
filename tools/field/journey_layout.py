"""Exact handbook and personal stamp counts for current tests and archived evidence."""

import json
import re
from zipfile import ZipFile

from verify import build_release, check, home_pack


LAST_PAGE, TAB_COUNT = 256, 25
CHAPTERS = {
    "zh_cn": "委托 六境 武艺 纪念 寻矿 归途 行记 独战 巡夜 复试 校刀 步法 听锋 野餐 藏卷 弓杖 枪手 矿记 备技 附魔 归营 晶盘 听晶 垂钓 小席".split(),
    "en_us": "Jobs Echo Trials Album Ores Tides Field Solo Watch Runs Wild Steps Guard Picnic Hunt Range Gun Rock Spare Books Home Tray Cave Fish Dine".split(),
}
REVIEWS = "clear again clean overworld nether end".split()
PATROLS = "overworld nether end focus relay complete".split()


def pack_size(tabs, package):
    """Current and archived releases with full catalogue measurements."""
    check(tabs in range(8, TAB_COUNT + 1), "No measured journey layout for this chapter")
    if tabs >= 21:
        return home_pack(package)
    return {8: (247, 595), 9: (253, 607), 10: (259, 619), 11: (265, 631), 12: (271, 643), 13: (277, 655),
            14: (283, 667),
            15: (289, 679),
            16: (295, 691),
            17: (301, 703),
            18: (307, 715),
            19: (313, 727),
            20: (319, 739)}[tabs]


def viewport(log, *, locale=None, compact=False):
    """Require an in-screen measurement, including archived checks of the new layout."""
    results = re.findall(r"(?m)^FIELD_LAYOUT (zh_cn|en_us) (\d+)x(\d+) compact=(true|false)$", log)
    check(len(results) == 1, "Missing or duplicate screen measurement")
    selected, width, height, small = results[0]
    check(not locale or selected == locale, "Unexpected language")
    check(not compact or small == "true", "Expected a compact run")
    if small == "true":
        check((width, height) == ("320", "240"), "Wrong compact viewport")
    else:
        check(int(width) >= 320 and int(height) >= 240, "Undersize viewport")
    return selected


ROLE_PAGE_END = 42
GUARDIAN_PAGES = 47
DUEL_IDS = ("hare_draw", "wing_cast", "fox_reload", "hart_return")


def guardian_pages(jar):
    """Identify archived journals by their actual packaged build, never by the length of a tested log."""
    release = build_release(jar)
    roles = release >= (0, 43)
    duels = release >= (0, 47)
    with ZipFile(jar) as archive:
        boss = "com/abyssredemption/absmod/boss/"
        history = boss + "GuardianReviews.class" in archive.namelist()
        check(history or release == (0, 22), "Missing solo history " + jar.name)
        check((boss + "GuardianRoleReviews.class" in archive.namelist()) == roles, "Wrong role build " + jar.name)
        for name in ("DuelJournal", "DuelRecords"):
            check((boss + name + ".class" in archive.namelist()) == duels, f"Wrong {name} build {jar.name}")
        for locale in ("zh_cn", "en_us"):
            keys = json.loads(archive.read(f"assets/absmod/lang/{locale}.json"))
            if history:
                check(keys.get("guide.absmod.review.title", "").strip(), "Missing review title " + locale)
            if roles:
                for key in "open title total blade bow staff gun other note empty old start back".split():
                    check(keys.get("guide.absmod.roles." + key, "").strip(), f"Missing {locale} role label {key}")
            if duels:
                labels = "open title legend rules solo empty unreadable wins best last".split()
                labels.extend(f"{field}.{name}" for name in DUEL_IDS for field in ("title", "tips"))
                for key in labels:
                    check(keys.get("guide.absmod.duel." + key, "").strip(), f"Missing {locale} duel label {key}")
    if duels:
        return GUARDIAN_PAGES
    return ROLE_PAGE_END if roles else 33 if history else 23


def guardian_argument(base):
    """Set the fixture expectation from its installed JAR before a real book is opened."""
    package, = (base / "mods").glob("absmod-neoforge-*.jar")
    return f"-Dabsfield.guardianPages={guardian_pages(package)}"


def layout(jar, *, archived=False):
    # A new release cannot pass by silently omitting the last chapter.
    pages, tabs = LAST_PAGE, TAB_COUNT
    if archived and jar.name.startswith("absmod-neoforge-0.19."):
        pages, tabs = 128, 4
    elif archived and jar.name.startswith("absmod-neoforge-0.20."):
        pages, tabs = 140, 6
    elif archived and jar.name.startswith("absmod-neoforge-0.21."):
        pages, tabs = 146, 7
    elif archived and jar.name.startswith(("absmod-neoforge-0.22.", "absmod-neoforge-0.23.")):
        pages, tabs = 152, 8
    elif archived and jar.name.startswith("absmod-neoforge-0.24."):
        pages, tabs = 158, 9
    elif archived and jar.name.startswith("absmod-neoforge-0.25."):
        pages, tabs = 159, 9
    elif archived and jar.name.startswith("absmod-neoforge-0.26."):
        pages, tabs = 160, 9
    elif archived and jar.name.startswith(("absmod-neoforge-0.27.", "absmod-neoforge-0.28.", "absmod-neoforge-0.29.")):
        pages, tabs = 166, 10
    elif archived and jar.name.startswith("absmod-neoforge-0.30."):
        pages, tabs = 172, 11
    elif archived and jar.name.startswith("absmod-neoforge-0.31."):
        pages, tabs = 178, 12
    elif archived and jar.name.startswith("absmod-neoforge-0.32."):
        pages, tabs = 184, 13
    elif archived and jar.name.startswith(("absmod-neoforge-0.33.", "absmod-neoforge-0.34.")):
        pages, tabs = 190, 14
    elif archived and jar.name.startswith("absmod-neoforge-0.35."):
        pages, tabs = 196, 15
    elif archived and jar.name.startswith("absmod-neoforge-0.36."):
        pages, tabs = 202, 16
    elif archived and jar.name.startswith("absmod-neoforge-0.37."):
        pages, tabs = 208, 17
    elif archived and jar.name.startswith(("absmod-neoforge-0.38.", "absmod-neoforge-0.39.")):
        pages, tabs = 214, 18
    elif archived and jar.name.startswith(("absmod-neoforge-0.40.", "absmod-neoforge-0.41.")):
        pages, tabs = 220, 19
    elif archived and jar.name.startswith(("absmod-neoforge-0.42.", "absmod-neoforge-0.43.", "absmod-neoforge-0.44.")):
        pages, tabs = 226, 20
    elif archived and (0, 45) <= build_release(jar) < (0, 50):
        pages, tabs = 232, 21
    elif archived and build_release(jar) == (0, 50):
        pages, tabs = 238, 22
    elif archived and build_release(jar) == (0, 51):
        pages, tabs = 244, 23
    elif archived and build_release(jar) == (0, 52):
        pages, tabs = 250, 24
    with ZipFile(jar) as archive:
        for locale in ("zh_cn", "en_us"):
            text = json.loads(archive.read(f"assets/absmod/lang/{locale}.json"))
            for prefix, numbers in (("guide.absmod.page.", range(1, pages+1)),
                                    ("journey.absmod.chapter.", range(tabs))):
                actual = {k for k in text if re.fullmatch(re.escape(prefix) + "[0-9]+", k)}
                check(actual == {prefix + str(i) for i in numbers} and all(text[k].strip() for k in actual),
                      f"Wrong {locale} {prefix} entries in {jar.name}")
            if tabs >= 8:
                expected = CHAPTERS[locale][:tabs]
                if locale == "en_us" and 9 <= tabs <= 10:
                    expected[8] = "Patrol"
                check([text[f"journey.absmod.chapter.{i}"] for i in range(tabs)] == expected,
                      f"Wrong {locale} journal labels")
                routes = {"review": REVIEWS}
                if tabs >= 9:
                    routes["patrol"] = PATROLS
                if tabs >= 10:
                    routes["technique_encore"] = "start repeat blade bow staff relay".split()
                if tabs >= 11:
                    routes["field_temper"] = "sample defeat complete overworld nether end".split()
                    check(all(text.get(f"journey.absmod.tabs.title.{i}", "").strip() for i in range(tabs))
                          and all(text.get("journey.absmod.tabs." + k, "").strip() for k in ("keys", "help")),
                          f"Missing {locale} chapter title or key guide")
                if tabs >= 12:
                    routes["mineral_step"] = "first dawn ember tide complete follow_up".split()
                if tabs >= 13:
                    routes["listening_guard"] = "ready deflect answer night sidestep steadfast".split()
                if tabs >= 14:
                    routes["picnic"] = "share wish pair camp moon album".split()
                if tabs >= 15:
                    routes["treasure"] = "riddle trace attune clear volumes all".split()
                if tabs >= 16:
                    routes["ranged"] = "middle close_in all_ranges left right reverse".split()
                if tabs >= 17:
                    routes["gun_practice"] = "tempo switch loop reload follow reserve".split()
                if tabs >= 18:
                    routes["geology"] = "first echo layers span methods worlds".split()
                if tabs >= 19:
                    routes["reserve"] = "fit trigger refill dawn ember tide".split()
                if tabs >= 20:
                    routes["ore_charms"] = "bind trace gather silk duet bloom".split()
                if tabs >= 21:
                    routes["homecoming"] = "sample victory picnic deep wish encore".split()
                if tabs >= 22:
                    routes["spring_tray"] = "seed tint chime harvest blossom harmony".split()
                if tabs >= 23:
                    routes["sounding"] = "signal closer chord cradle cluster sow".split()
                if tabs >= 24:
                    routes["spring_fishing"] = "cast catch lantern pair steam gift".split()
                if tabs >= 25:
                    routes["spring_supper"] = "meal tea cordial lantern cat menu".split()
                for group, goals in routes.items():
                    for goal in goals:
                        for label in ("name", "action"):
                            key = f"journey.absmod.{group}.{goal}.{label}"
                            check(text.get(key, "").strip(), f"Missing {locale} {key}")
                        path = f"{group}/{goal}"
                        entry = json.loads(archive.read(f"data/absmod/advancement/progression/{path}.json"))
                        expected = {"complete"}
                        if path == "spring_supper/menu":
                            expected = {"cod_tea", "cod_cordial", "salmon_tea", "salmon_cordial"}
                            check(sorted(entry["requirements"]) == sorted([name] for name in expected),
                                  "Each supper pairing must be individually required")
                        check(set(entry["criteria"]) == expected and not entry.get("rewards"),
                              f"Unexpected criterion or reward for {path}")
    return pages, tabs
