"""Compare the delivered translation table, compact page widths, clicks, captures and untouched test records."""
from collections import defaultdict
import json
from uuid import UUID
from zipfile import ZipFile

from PIL import Image

from duel_field_pack import check_credits, check_pack
from field_nbt import read_player
import run
from verify import check, profile, read_table, records

IDS = ("hare_draw", "wing_cast", "fox_reload", "hart_return")
SAMPLES = {"EMPTY": "----", "ZERO": "++++", "MAXIMUM": "++++", "MIXED": "+-?+", "BROKEN": "????"}
NAMES = {
    "zh_cn": (("铃芽灵兔", "弓"), ("露羽鹤", "杖"), ("琉泉狐", "铳"), ("月绮灵鹿", "刀")),
    "en_us": (("Bell Hare", "Bow"), ("Dew Crane", "Staff"), ("Spring Fox", "Gun"), ("Moonveil Hart", "Blade")),
}


def check_book(sample, pages, clicks, lang, locale):
    check([row["page"] for row in pages] == list(range(1, 48)), f"Incomplete book in {sample}")
    for row in pages:
        check(1 <= row["lines"] <= 14 and 1 <= row["width"] <= 114 and 1 <= row["header"] <= 112,
              f"Overflow {sample} page {row['page']}")
        check(".absmod." not in row["text"] and "\ufffd" not in row["text"], "Untranslated text")
    targets = [1, 43]
    for offset in range(4):
        n = 44 + offset
        targets.extend((n, 43, n, 3+offset, 1, 43, n, 15+offset, 3+offset, 1, 43))
    targets.extend((1, 43, 24, 1, 14, 24, 33, 42, 33, 24, 1))
    check([(int(r["from"]), int(r["to"])) for r in clicks] == list(zip(targets, targets[1:])), "Changed link route")
    check(all(100 <= int(r["x"]) < 214 and 34 <= int(r["y"]) < 158 for r in clicks), "Link outside text area")
    overview = pages[42]["text"]
    check(lang["open"] in pages[0]["text"] and lang["title"] in overview and lang["rules"] in overview
          and lang["legend"] in overview, "Missing entry or overview")
    for i, key in enumerate(IDS):
        title = lang["title." + key]
        guardian, role = NAMES[locale][i]
        check(guardian in title and role in title, f"Missing guardian or profession {title}")
        detail = pages[43+i]["text"]
        status = SAMPLES[sample][i]
        check(status + " " + title in overview and detail.startswith(title) and lang["solo"] in detail
              and lang["tips." + key] in detail, "Unexpected details for " + key)
        check((status == "?") == (lang["unreadable"] in detail)
              and (status == "-") == (lang["empty"] in detail), "Incorrect missing or damaged row")
        if status == "+":
            nums = (1, 0, 0) if sample == "ZERO" or sample == "MIXED" and i == 3 else (2147483647, 5999, 6000)
            expected = "\n".join(lang[field] % num for field, num in zip(("wins", "best", "last"), nums))
            check(expected in detail, f"Unexpected number format in {sample} {key}")
    return dict(rows=max(r["lines"] for r in pages[42:]), width=max(r["width"] for r in pages[42:]),
                details=[(r["page"], r["lines"], r["width"]) for r in pages[42:]])


def verify(base, jar, locale):
    profile(base, None)
    digest = run.digest(jar)
    check(read_table(base / "profile.json").get(jar.name) == digest and run.digest(base / "mods" / jar.name) == digest,
          "Different candidate")
    with ZipFile(jar) as archive:
        table = json.loads(archive.read(f"assets/absmod/lang/{locale}.json"))
    prefix = "guide.absmod.duel."
    lang = {k.removeprefix(prefix): v for k, v in table.items() if k.startswith(prefix)}
    log = run.read(base / "qa.log")
    lines = log.splitlines()
    success, = records(lines, "JOURNAL_PASS")
    owner = UUID(success["owner"])
    check(success["locale"] == locale and int(success["cases"]) == len(SAMPLES) and not records(lines, "JOURNAL_FAIL")
          and not records(lines, "JOURNAL_ERROR") and any("All dimensions are saved" in line for line in lines),
          "Failed or incomplete client")
    seen = records(lines, "JOURNAL_CASE")
    check([r["sample"] for r in seen] == list(SAMPLES)
          and all((r["pages"], r["images"], r["links"]) == ("47", "6", "56") for r in seen), "Incomplete visits")
    groups = defaultdict(list)
    for line in lines:
        if line.startswith("JOURNAL_FIT "):
            row = json.loads(line.split(" ", 1)[1])
            groups[row["sample"]].append(row)
    clicks = records(lines, "JOURNAL_LINK")
    check(set(groups) == set(SAMPLES) and len(clicks) == 56*len(SAMPLES), "Missing or duplicate pages")
    captures = {}
    sizes = {}
    for sample in SAMPLES:
        sizes[sample] = check_book(sample, groups[sample], [r for r in clicks if r["sample"] == sample], lang, locale)
        for number in (1, 43, 44, 45, 46, 47):
            shot = base / "screenshots" / f"{sample.lower()}-{number}.png"
            with Image.open(shot) as image:
                check(image.size == (960, 720), "Incorrect frame size")
                image.verify()
            captures[shot.name] = run.digest(shot)
    world = base / "saves" / ("absmod-duel-journal-" + base.name)
    team = read_table(world / "ftbquests" / f"{owner}.snbt")
    personal = read_table(world / "advancements" / f"{owner}.json")
    check(UUID(team["uuid"]) == owner, "Wrong team")
    check_credits(personal, team, set())
    for player in (read_player(world / "playerdata" / f"{owner}.dat"), read_player(world / "level.dat", 64 << 20)["Data"]["Player"]):
        check(player["UUID"] == owner.bytes and player["playerGameType"] == 0, "Wrong test reader")
        final = player["NeoForgeData"]["PlayerPersisted"]["absmod:duel_techniques"]
        check(final == dict(schema=2, unknown="unchanged", **{
            key: dict(wins=2147483647, best=5999, last=6000, extra="preserve") for key in IDS}),
              "Reading changed the protected schema")
        items = {stack["Slot"]: stack for stack in player["Inventory"]}
        check(items[-106]["id"] == "absmod:cherry_crystal" and items[-106]["count"] == 1
              and items[0]["id"] == "absmod:field_guide" and items[0]["count"] == 1, "Missing book or crystal")
    check(not (base / "config/absmod-guide.json").exists(), "Ordinary guide bookmarks changed")
    report = dict(sha256=digest, lang=locale, sizes=sizes, links=len(clicks), screenshots=captures,
                  chapter=check_pack(base, log, locale))
    output = base / "journal-results.json"
    data = json.dumps(report, indent=2) + "\n"
    if output.exists():
        check(run.read(output) == data, "Prior evidence changed")
    else:
        run.write(output, data)
    print("DUEL_JOURNAL_VERIFIED", base.name, locale, "pages=235", f"links={len(clicks)}",
          f"images={len(captures)}", "maximum=" + str(sizes["MAXIMUM"]["details"]))
    return report
