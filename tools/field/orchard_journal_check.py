"""Replay the real menu transitions, font measurements, harvest evidence and saved personal marks."""
from collections import Counter
from itertools import product
import json
from uuid import UUID
from zipfile import ZipFile

from PIL import Image

from field_nbt import read_player
import run
from verify import check, profile, read_table, records


PAGES = ("book", "brush", "harvest", "treats", "spring")
MARKS = ("gather", "pair", "pick", "cordial", "tart", "spring")
MOMENTS = {"EMPTY": (0, False), "FIRST": (7, True), "SIP": (47, False), "SECOND": (47, True), "FULL": (63, False)}
PREFIX = "orchard.absmod.ui."


def replay(lines, lang):
    pages = [json.loads(line[10:]) for line in lines if line.startswith("PLOT_PAGE ")]
    opens = records(lines, "PLOT_OPEN")
    cases = MOMENTS | ({"NORMAL": (63, False)} if len(opens) == 6 else {})
    check([row["moment"] for row in opens] == list(cases), "Unexpected orchard states")
    pictures = []
    keys = set()

    def text(key, *args):
        keys.add(key)
        return lang[PREFIX + key] % args

    buttons = [text("tab." + tab) for tab in PAGES] + [text("refresh")]
    start = 0
    ids = set()
    for n, (moment, (mask, active)) in enumerate(cases.items()):
        initial = int(opens[n]["seconds"])
        check(int(opens[n]["mask"]) == mask and (0 < initial <= 300 if active else initial == 0),
              "Wrong server opening")
        marks = [text("done" if mask & (1 << i) else "todo", text("mark." + k)) for i, k in enumerate(MARKS)]
        views = pages[start:start + (26 if moment == "FIRST" else 7)]
        start += len(views)
        check(views and views[0]["page"] == views[-1]["page"] == 0 and views[-1]["action"] == -1, "Not a round trip")
        route = [v["page"] for v in views]
        if moment == "FIRST":
            check(Counter(zip(route, route[1:])) == Counter(product(range(5), repeat=2)), "Incomplete button coverage")
            check(views[0]["seconds"] > views[1]["seconds"], "Stale refresh")
        else:
            check(route == [0, 1, 2, 3, 4, 0, 0], "Wrong quick tour")
        seen = set()
        previous = initial
        for i, v in enumerate(views):
            page, now = v["page"], v["seconds"]
            target = v["action"]
            key = PAGES[page]
            check(v["moment"] == moment and v["index"] == i and v["id"] not in ids and v["id"] > 0,
                  "Stale menu or mismatched state")
            ids.add(v["id"])
            if i + 1 < len(views):
                dest = views[i + 1]["page"]
                check(target == (5 if page == dest else dest), "Wrong click target")
            check(v["buttons"] == buttons and len(v["widths"]) == 6 and all(0 < w <= 85 for w in v["widths"]),
                  "Wrong or clipped controls")
            check(0 < v["server"] <= now <= previous if active else now == v["server"] == 0, "Wrong countdown")
            previous = now
            summary = text("time", mask.bit_count(), now) if active else text("idle", mask.bit_count())
            check(0 < v["headingWidth"] <= 288 and 0 < v["summaryWidth"] <= 288
                  and v["title"] == text("title", buttons[page]) and v["summary"] == summary, "Wrong heading")
            check(len(v["rows"]) == 5, "Wrong number of rows")
            for j, row in enumerate(v["rows"]):
                if page:
                    stem = f"{key}.{j}"
                    label, value = text(stem), text(stem + ".hint")
                elif j < 3:
                    label, value = marks[j], marks[j+3]
                elif j == 3:
                    label, value = text("book.next"), text("book.choose" if active else "book.start")
                else:
                    label, value = text("book.timer"), text("book.refresh")
                check(row["label"] == label and row["value"] == value, "Wrong displayed text")
                check(0 < row["left"] <= 112 and 0 < row["right"] <= 164 and 1 <= row["height"] <= 2,
                      f"Clipped row {key}/{j} {row}")
            image = f"orchard-{n}-{key}.png" if page not in seen else ""
            check(v["image"] == image, "Unexpected capture")
            if image:
                pictures.append(image)
            seen.add(page)
    check(start == len(pages) == 19 + 7 * len(cases) and len(pictures) == 5 * len(cases)
          and len(keys) == 62, "Missing page, frame or phrase")
    return pictures, dict(pages=len(pages), clicks=len(pages)-len(cases),
                          left=max(r["left"] for v in pages for r in v["rows"]),
                          right=max(r["right"] for v in pages for r in v["rows"]),
                          button=max(max(v["widths"]) for v in pages), header=max(v["summaryWidth"] for v in pages))


def negative_controls(lines, lang):
    """Modify only in-memory copies and check precisely why each sample is rejected."""
    pages = [i for i, raw in enumerate(lines) if raw.startswith("PLOT_PAGE ")]
    cases = (
        (0, ("action",), 5, "Wrong click"),
        (1, ("id",), json.loads(lines[pages[0]][10:])["id"], "Stale menu"),
        (0, ("rows", 0, "label"), "missing", "Wrong displayed"),
        (0, ("rows", 1, "left"), 113, "Clipped row"),
        (1, ("rows", 1, "height"), 3, "Clipped row"),
        (3, ("rows", 1, "right"), 165, "Clipped row"),
        (4, ("widths", 5), 86, "Wrong or clipped"),
        (7, ("summaryWidth",), 289, "Wrong heading"),
        (8, ("seconds",), 300, "Stale refresh"),
        (9, ("server",), 301, "Wrong countdown"),
        (4, ("image",), "wrong.png", "Unexpected capture"),
    )
    for index, keys, altered, expected in cases:
        updated = lines.copy()
        number = pages[index]
        obj = item = json.loads(lines[number][10:])
        for key in keys[:-1]:
            item = item[key]
        item[keys[-1]] = altered
        updated[number] = "PLOT_PAGE " + json.dumps(obj)
        try:
            replay(updated, lang)
        except ValueError as problem:
            check(str(problem).startswith(expected), f"Unexpected rejection {keys}: {problem}")
        else:
            raise AssertionError(f"Accepted changed evidence {keys}")
    return len(cases)


def verify(base, jar, locale):
    profile(base, None)
    profile_path, launch, log = (base / name for name in ("profile.json", "launch.args", "qa.log"))
    manifest = read_table(profile_path)
    check(manifest.get(jar.name) == run.digest(jar)
          and manifest == {p.name: run.digest(p) for p in (base / "mods").glob("*.jar")}, "Changed mod or dependency")
    name = "absmod-orchard-journal-" + base.name
    args = run.read(launch).splitlines()
    check("-Dabsmod.orchardJournal=" + name in args and "-Dabsmod.testLocale=" + locale in args, "Wrong profile")
    lines = run.read(log).splitlines()
    result, = records(lines, "PLOT_PASS")
    owner = UUID(result["owner"])
    check(result["locale"] == locale and records(lines, "PLOT_STALE") == [{"blocked": "true"}]
          and not records(lines, "PLOT_FAIL") and not records(lines, "PLOT_OVERFLOW"), "Missing or failed journal check")
    steps = records(lines, "PLOT_STEP")
    check(len(steps) == 10 and all(int(a["tick"]) < int(b["tick"]) for a, b in zip(steps, steps[1:])),
          "Missing branch interactions")
    for n, row in enumerate(steps):
        turn, i = divmod(n, 5)
        mask = 47 if turn else (1, 3, 3, 3, 7)[i]
        expected = turn + 1, i, mask, (0, 1, 2, 3, 0)[i], turn + (i > 0), (4, 4, 3, 2, 2)[i] - 2 * turn
        check(tuple(int(row[k]) for k in ("pass", "step", "mask", "age", "wear", "meal")) == expected,
              "Wrong fruit, pollen, brush or bone meal")
    with ZipFile(jar) as bundle:
        lang = json.loads(bundle.read(f"assets/absmod/lang/{locale}.json"))
    frames, widths = replay(lines, lang)
    rejected = negative_controls(lines, lang)
    world = base / "saves" / name
    data, level = world / "playerdata" / f"{owner}.dat", world / "level.dat"
    progress, quests = world / "advancements" / f"{owner}.json", world / "ftbquests" / f"{owner}.snbt"
    players = [read_player(data), read_player(level, limit=64 << 20)["Data"]["Player"]]
    for p in players:
        check(p["UUID"] == owner.bytes and p["Inventory"] == players[0]["Inventory"], "Mismatched saved players")
        items = Counter()
        for stack in p["Inventory"]:
            items[stack["id"]] += stack["count"]
        check(items["absmod:field_guide"] == 1 and items["absmod:dew_cherries"] >= 1
              and items["minecraft:brush"] == 1 and items["minecraft:glass_bottle"] == 1
              and not any(items[k] for k in ("minecraft:bone_meal", "absmod:cherry_tart", "absmod:dew_cherry_cordial")),
              "Wrong saved inventory")
        brush, = [s for s in p["Inventory"] if s["id"] == "minecraft:brush"]
        check(brush["components"]["minecraft:damage"] == 2, "Wrong brush wear")
    personal, team = read_table(progress), read_table(quests)
    check(UUID(team["uuid"]) == owner, "Unexpected FTB team")
    for n, mark in enumerate(MARKS, 3):
        task, quest = (f"56D0715C{group}0000D{n}" for group in ("22", "11"))
        check(personal["absmod:progression/orchard/" + mark]["done"] and team["task_progress"][task] == 1
              and team["completed"][task] > 0 and team["completed"][quest] > 0, "Missing orchard mark " + mark)
    evidence = [profile_path, launch, log, data, level, progress, quests]
    for frame in frames:
        path = base / "screenshots" / frame
        with Image.open(path) as image:
            check(image.size == (960, 720), "Wrong physical size")
            image.verify()
        scale = 2 if frame.startswith("orchard-5-") else 3
        x, y = (960 - 308 * scale) // 2, (720 - 214 * scale) // 2
        with Image.open(path) as image:
            check(image.getpixel((x, y + 80))[:3] == (173, 102, 141)
                  and image.getpixel((x + 4 * scale, y + 14 * scale))[:3] == (241, 188, 215)
                  and image.getpixel((x + 5 * scale, y + 47 * scale))[:3] == (255, 244, 250),
                  "Missing centered journal at the expected scale")
        evidence.append(path)
    check(not (base / "config/absmod-guide.json").exists(), "Ordinary guide bookmarks changed")
    report = dict(owner=str(owner), locale=locale, candidate=manifest[jar.name], measurements=widths,
                  sha256={p.relative_to(base).as_posix(): run.digest(p) for p in evidence})
    output = base / "orchard-journal-result.json"
    if output.exists():
        check(json.loads(run.read(output)) == report, "Archived evidence changed")
    else:
        run.write(output, json.dumps(report, indent=2) + "\n")
    print("ORCHARD_JOURNAL_PASS", base.name, locale, widths,
          f"frames={len(frames)} snapshots=2 marks=6 rejected={rejected}")
    return report
