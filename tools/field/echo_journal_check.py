"""Independently compare menu navigation, receipts, exact debits and two saved player copies."""
from itertools import product
import json
from uuid import UUID
from zipfile import ZipFile

from PIL import Image

from echo_journal_save import controlled, ECHO, GEM, GOALS, KEY, origin, retained, state
from review import closed_files
import run
from verify import check, read_table, records, profile


PREFIX = "nether_echo.absmod."
TABS = ("overview", "lion", "scorpion", "phoenix", "supplies", "preview")
CASES = {
    "ABSENT": (0, 0, "incomplete"),
    "CORRUPT": (0, 0, "invalid"),
    "SATURATED": (7, 2147483647, "stale"),
    "PARTIAL": (3, 0, "incomplete"),
    "ADVENTURE": (7, 0, "unavailable"),
    "NAMED_INGOT": (7, 0, "hands"),
    "MISSING": (7, 0, "materials"),
    "RENAMED_AMETHYST": (7, 0, "materials"),
    "MODIFIED_AMETHYST": (7, 0, "materials"),
    "NO_SPACE": (7, 0, "full"),
    "NAMED_ECHO": (7, 0, "full"),
    "STACK_LIMIT": (7, 0, "full"),
    "CANCEL": (7, 0, "success"),
    "BOOK_REPLACED": (7, 0, "success"),
    "GOLD_REPLACED": (7, 0, "success"),
    "SLOT_MOVED": (7, 0, "success"),
    "AMETHYST_REMOVED": (7, 0, "success"),
    "BAG_FILLED": (7, 0, "success"),
    "NEW_ROUND": (7, 0, "success"),
    "MERGE": (7, 0, "success"),
    "SECOND": (7, 1, "success"),
    "SPENT": (0, 2, "incomplete"),
    "LEGACY": (0, 0, "incomplete"),
    "RELAY": (7, 0, "success"),
    "REOPEN": (0, 1, "incomplete"),
}
EARNED = {"LEGACY": 0, "RELAY": 31, "REOPEN": 31, "boundary": 48}
CHANGES = {"AMETHYST_REMOVED": "materials", "BAG_FILLED": "full", "NEW_ROUND": "stale"}
SWAPS = {"GOLD_REPLACED", "BOOK_REPLACED", "SLOT_MOVED"}
TRADES = {"MERGE", "SECOND", "RELAY"}


def suite(mode):
    check(mode in EARNED, "Unknown mode")
    return [key for key in CASES if key not in EARNED] if mode == "boundary" else [mode]


def bags(samples, before):
    """Expected plain stack totals and exact transaction deltas, including the synthetic hand changes."""
    for name in samples:
        mask, rounds, _ = CASES[name]
        row = dict(sample=name, point="begin", mask=7 if name == "CORRUPT" else mask, rounds=rounds, credits=0,
                   slot=0, offhand=1, amethyst=4, echo=0, empty=34, merges=0, payments=0, xp=0)
        if name in EARNED:
            inventory = before["inventory"]
            empty = sum(i not in inventory for i in range(36))
            plain = [s for i, s in inventory.items() if 0 <= i < 36 and not s.get("components")]
            gems = sum(s["count"] for s in plain if s["id"] == GEM)
            echoes = sum(s["count"] for s in plain if s["id"] == ECHO)
            row.update(xp=before["xp"][2], echo=echoes, merges=int(echoes > 0))
            if name == "LEGACY":
                row.update(slot=2, empty=empty - 1, amethyst=gems + 4)
            elif name == "RELAY":
                row.update(slot=5, empty=empty + 1, credits=15, offhand=2, amethyst=gems)
            else:
                row.update(slot=5, empty=empty, credits=31, amethyst=gems)
        elif name in ("NO_SPACE", "NAMED_ECHO", "STACK_LIMIT", "MERGE"):
            row.update(empty=0, echo=63 if name == "MERGE" else 64 if name == "STACK_LIMIT" else 0,
                       merges=int(name == "MERGE"))
        elif name in ("MISSING", "RENAMED_AMETHYST", "MODIFIED_AMETHYST"):
            row.update(amethyst=3, empty=34 if name == "MISSING" else 33)
        elif name == "NAMED_INGOT":
            row.update(offhand=0)
        elif name == "SECOND":
            row.update(empty=31, payments=1, credits=16, offhand=2, amethyst=8)
        elif name == "SPENT":
            row.update(empty=31, payments=2, credits=48, echo=1, merges=1)
        yield row.copy()
        if name in SWAPS or name in CHANGES:
            if name == "SLOT_MOVED":
                row.update(slot=3)
            elif name == "NEW_ROUND":
                row.update(rounds=1)
            elif name == "BAG_FILLED":
                row.update(empty=0)
            elif name == "AMETHYST_REMOVED":
                row.update(amethyst=3)
            yield dict(row, point="changed")
        if name in TRADES:
            row.update(mask=0, rounds=rounds + 1, payments=row["payments"] + 1,
                       credits=row["credits"] | (48 if rounds else 16), offhand=row["offhand"] - 1,
                       amethyst=row["amethyst"] - 4, echo=row["echo"] + 1, merges=int(name != "MERGE"))
            if name == "MERGE":
                row.update(empty=2)
            if name == "RELAY":
                row.update(empty=row["empty"] - 1)
        yield dict(row, point="end")


def parse(lines, name):
    marker = "ECHO_" + name + " "
    return [json.loads(s[len(marker):]) for s in lines if s.startswith(marker)]


def replay(lines, mode, lang, before):
    samples = suite(mode)
    actual = parse(lines, "BAG")
    for observed, expected in zip(actual, bags(samples, before), strict=True):
        check(observed == expected, f"Unexpected bag or ledger {observed}, wanted {expected}")
    pages = parse(lines, "PAGE")
    notices, duplicates, images = [], [], []
    menus, keys = set(), set()

    def text(key, *arguments):
        keys.add(key)
        return lang[PREFIX + key] % arguments

    start = 0
    for name in samples:
        mask, rounds, initial = CASES[name]
        views = [v for v in pages if v["sample"] == name]
        check(views == pages[start:start+len(views)], "Reordered pages")
        start += len(views)
        path = [v["page"] for v in views]
        if name == "CANCEL":
            links = {(i, j) for i, j in product(range(6), repeat=2) if not i or i != j}
            check(len(path) == 39 and path[0] == path[-1] == 0 and set(zip(path, path[1:])) == links,
                  "Incomplete tab coverage or wrong return")
        elif name in EARNED or name in ("MERGE", "SPENT"):
            check(path == [0, 0, 1, 2, 3, 4, 0, 5], "Missing guardian or supply tour")
        else:
            check(path == ([0, 5, 5] if name in CHANGES else [0, 5]), "Wrong preview path")
        seen = set()
        for i, v in enumerate(views):
            page = v["page"]
            tab = TABS[page]
            changed = name in CHANGES and i == 2
            status = CHANGES[name] if changed and name != "NEW_ROUND" else initial
            total = rounds + int(changed and name == "NEW_ROUND")
            check(v["seq"] == i and 1 <= v["menu"] <= 100 and v["menu"] not in menus, "Stale menu")
            menus.add(v["menu"])
            check((v["width"], v["height"]) == ((480, 360) if mode == "REOPEN" else (320, 240)), "Unknown viewport")
            if i+1 < len(path):
                action = path[i+1] - 1 if path[i+1] else 5
            else:
                action = 4 if name in TRADES or name in SWAPS else -1
            check(v["action"] == action, "Wrong click")
            buttons = [text("tab." + k) for k in TABS[1:5]]
            buttons.extend([text("confirm" if page == 5 else "tab.preview"),
                            text("refresh" if page == 0 else "tab.overview")])
            enabled = 63 if not page or page == 5 and status == "success" else 63 ^ (1 << (page-1))
            check(v["controls"] == buttons and v["enabled"] == enabled and (action < 0 or enabled & (1 << action))
                  and len(v["widths"]) == 6 and all(0 < w <= 85 for w in v["widths"]), "Wrong or clipped buttons")
            summary = text("invalid") if name == "CORRUPT" else text("summary", mask.bit_count(), total)
            check(v["title"] == text("title", text("tab." + tab)) and v["summary"] == summary
                  and 0 < v["heading"] <= 288 and 0 < v["status"] <= 288, "Wrong heading")
            check(len(v["rows"]) == 5, "Expected five read-only rows")
            for j, row in enumerate(v["rows"]):
                if page == 0 and j < 3:
                    a = "guardian." + str(j)
                    b = "unknown" if name == "CORRUPT" else "earned" if mask & (1 << j) else "open"
                elif page in (0, 5) and j == 4:
                    a, b = "condition", "status." + status
                else:
                    a = tab + "." + str(j)
                    b = a + ".detail"
                check(row["label"] == text(a) and row["value"] == text(b), "Wrong page text")
                check(0 < row["left"] <= 112 and 0 < row["right"] <= 164 and 1 <= row["lines"] <= 2,
                      f"Clipped row {tab}/{j} {row}")
            image = ""
            if page not in seen or changed:
                image = name.lower() + "-" + tab + ("-changed" if changed else "") + ".png"
                images.append(image)
            check(v["image"] == image, "Unexpected capture")
            seen.add(page)
        if name in CHANGES:
            key = "status." + CHANGES[name]
            notices.append(dict(sample=name, key=key, value=text(key), overlay=False))
        if name in TRADES:
            duplicates.append(dict(sample=name, menu=str(views[-1]["menu"])))
            notices.append(dict(sample=name, key="received", value=text("received", rounds+1), overlay=False))
    check(records(lines, "ECHO_DUPLICATE") == duplicates, "Missing repeated submit")
    check(parse(lines, "NOTICE") == notices, "Wrong receipt")
    check(len(pages) == start and (mode != "boundary" or len(keys) == 77), "Missing page or phrase")
    return images, dict(cases=len(samples), pages=len(pages), clicks=sum(v["action"] != -1 for v in pages),
                        exchanges=len(duplicates), messages=len(notices), frames=len(images), phrases=len(keys),
                        left=max(r["left"] for v in pages for r in v["rows"]),
                        right=max(r["right"] for v in pages for r in v["rows"]),
                        lines=max(r["lines"] for v in pages for r in v["rows"]),
                        button=max(max(v["widths"]) for v in pages),
                        header=max(max(v["status"], v["heading"]) for v in pages))


def controls(lines, mode, lang, before):
    """Corrupt only in-memory evidence and check why the independent verifier rejects each case."""
    page = [i for i, s in enumerate(lines) if s.startswith("ECHO_PAGE ")]
    bag = [i for i, s in enumerate(lines) if s.startswith("ECHO_BAG ")]
    notice = [i for i, s in enumerate(lines) if s.startswith("ECHO_NOTICE ")]
    probes = [
        (page[0], ("action",), 3, "Wrong click"),
        (page[1], ("menu",), parse(lines, "PAGE")[0]["menu"], "Stale menu"),
        (page[0], ("summary",), "", "Wrong heading"),
        (page[0], ("rows", 0, "label"), "", "Wrong page text"),
        (page[0], ("rows", 0, "left"), 113, "Clipped row"),
        (page[1], ("rows", 1, "right"), 165, "Clipped row"),
        (page[1], ("rows", 1, "lines"), 3, "Clipped row"),
        (page[1], ("enabled",), 0, "Wrong or clipped"),
        (page[1], ("widths", 2), 86, "Wrong or clipped"),
        (page[0], ("image",), "wrong.png", "Unexpected capture"),
    ]
    for key in ("mask", "rounds", "credits", "offhand", "amethyst", "echo", "payments", "xp"):
        probes.append((bag[-1], (key,), parse(lines, "BAG")[-1][key]+1, "Unexpected bag"))
    if notice:
        probes.append((notice[-1], ("value",), "", "Wrong receipt"))
    for index, keys, altered, expected in probes:
        modified = lines.copy()
        prefix, value = modified[index].split(" ", 1)
        item = row = json.loads(value)
        for key in keys[:-1]:
            item = item[key]
        item[keys[-1]] = altered
        modified[index] = prefix + " " + json.dumps(row)
        try:
            replay(modified, mode, lang, before)
        except ValueError as exc:
            check(str(exc).startswith(expected), f"Unexpected rejection {keys} {exc}")
        else:
            raise AssertionError(f"Accepted modified evidence {keys}")
    count = len(probes)
    for i, line in enumerate(lines):
        if line.startswith("ECHO_DUPLICATE "):
            try:
                replay(lines[:i]+lines[i+1:], mode, lang, before)
            except ValueError as exc:
                check(str(exc) == "Missing repeated submit", "Unexpected rejection")
                count += 1
            else:
                raise AssertionError("Accepted missing duplicate")
    return count


def archive_images(base, frames, mode):
    shots = base / "screenshots"
    check({p.name for p in shots.glob("*.png")} == set(frames), "Missing or unexpected screenshots")
    scale = 2 if mode == "REOPEN" else 3
    x, y = (960 - 308 * scale) // 2, (720 - 214 * scale) // 2
    for frame in frames:
        path = shots / frame
        with Image.open(path) as image:
            check(image.size == (960, 720), "Wrong physical size")
            image.verify()
        with Image.open(path) as image:
            check(image.getpixel((x, y + 80))[:3] == (173, 102, 141)
                  and image.getpixel((x + 4 * scale, y + 14 * scale))[:3] == (241, 188, 215)
                  and image.getpixel((x + 5 * scale, y + 47 * scale))[:3] == (255, 244, 250),
                  "Missing centered journal in " + frame)
        yield path


def quest_files(base):
    pack = base / "config/ftbquests/quests"
    chapter = pack / "chapters/absmod_progression.snbt"
    translations = [pack / ("lang/" + key + ".snbt") for key in ("zh_cn", "en_us")]
    quests = read_table(chapter)["quests"]
    languages = [read_table(path) for path in translations]
    for i, key in enumerate(GOALS):
        task, quest = (f"56D0715C{group}0000{0xD9+i:02X}" for group in ("22", "11"))
        entry, = [q for q in quests if q["id"] == quest]
        trigger, = entry["tasks"]
        # FTB omits empty reward arrays when it rewrites a chapter at shutdown.
        check(entry["optional"] and not entry.get("dependencies") and entry.get("rewards", []) == []
              and trigger["id"] == task and trigger["type"] == "advancement"
              and trigger["advancement"] == "absmod:progression/nether_echoes/" + key and not trigger["criterion"],
              "Unexpected quest " + key)
        check(all(t.get(f"quest.{quest}.{part}") for t in languages for part in ("title", "quest_desc")),
              "Missing quest text " + key)
    return [chapter, *translations]


def verify(base, jar, *, archive=False):
    profile(base, None)
    proof = base / "echo-journal-result.json"
    profile_path, launch, log = (base / name for name in ("profile.json", "launch.args", "qa.log"))
    manifest = read_table(profile_path)
    check(manifest.get(jar.name) == run.digest(jar)
          and manifest == {p.name: run.digest(p) for p in (base / "mods").glob("*.jar")}, "Changed mod or dependency")
    name = "absmod-echo-journal-" + base.name
    world = base / "saves" / name
    lines = run.read(log).splitlines()
    result, = records(lines, "ECHO_PASS")
    mode, locale, owner = result["mode"], result["locale"], result["owner"]
    check(str(UUID(owner)) == owner and locale in ("zh_cn", "en_us") and len(suite(mode)) == int(result["cases"])
          and not records(lines, "ECHO_FAIL") and not records(lines, "ECHO_CLIPPED")
          and any("All dimensions are saved" in line for line in lines), "Missing, unclosed or failed test")
    args = run.read(launch).splitlines()
    check("-Dabsmod.echoJournal=" + name in args and "-Dabsmod.testLocale=" + locale in args
          and "-Dabsmod.echoMode=" + mode in args, "Unexpected launch parameters")
    check(not (base / "config/absmod-guide.json").exists(), "Ordinary guide bookmarks changed")
    paths = [profile_path, launch, log, *closed_files(world)]
    paths.extend(quest_files(base))
    with ZipFile(jar) as bundle:
        lang = json.loads(bundle.read(f"assets/absmod/lang/{locale}.json"))
    source, before = None, None
    saved = state(world, owner, EARNED[mode])
    if mode == "boundary":
        check(not (base / "source.json").exists(), "Unexpected external data")
        controlled(saved)
    else:
        paths.append(base / "source.json")
        source = read_table(paths[-1])
        _, before, witness = origin(mode, source["session"])
        check(witness == source and owner == source["owner"], "Source or owner changed")
        retained(mode, before, saved)
    frames, metrics = replay(lines, mode, lang, before)
    rejected = controls(lines, mode, lang, before)
    paths.extend(archive_images(base, frames, mode))
    report = dict(owner=owner, mode=mode, locale=locale, world=name, candidate=manifest[jar.name],
                  source=source and source["session"], ledger=saved["data"].get(KEY), credits=EARNED[mode],
                  measurements=metrics, sha256={p.relative_to(base).as_posix(): run.digest(p) for p in paths})
    if archive and not proof.exists():
        run.write(proof, json.dumps(report, indent=2) + "\n")
    else:
        check(proof.is_file() and read_table(proof) == report, "Missing or changed evidence")
    print("ECHO_JOURNAL_PASS", base.name, mode, locale, metrics, f"rejected={rejected} playerCopies=2")
    return report
