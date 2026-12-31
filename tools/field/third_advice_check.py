"""Verify the live resonance hints against two closed saves and the tested mod's own locales."""
import json
from pathlib import Path
import re
import struct
from uuid import UUID
from zipfile import ZipFile

from PIL import Image
from field_nbt import read_player
import run
from verify import check, records


CASES = {"blockThird": (2, 2, 24), "buyThird": (2, 3, 25), "reloadThird": (3, 3, 25)}
SOUL = UUID("5a3d361f-ec26-4c61-bc99-74fe3a622687")
PREFIX = "screen.absmod.resonance.advice."
LAYOUTS = [(lang, w, h) for lang in ("zh_cn", "en_us") for w, h in ((320, 240), (460, 278))]
SHOTS = {f"advice-{lang}-{w}.png": (2*w, 2*h) for lang, w, h in LAYOUTS}
RESTORED = "THIRD_ADVICE_RESTORED zh_cn 1080x720 debug=false"
MENU = re.compile(r"THIRD_ADVICE_MENU (\w+) step=([A-Z_]+) bond=(\d+\.0) walk=(\d+) hits=(\d+) flags=(\d+) left=(\d+)")
HOVER = re.compile(
    r"THIRD_ADVICE_HOVER locale=(\w+) size=(\d+)x(\d+) anchor=(top|bottom) step=([A-Z_]+)"
    r" walk=(\d+) hits=(\d+) flags=(\d+) left=(\d+) box=(\d+),(\d+),(\d+),(\d+)"
    r" raw=(\d+) rows=(\d+) max=(\d+) frames=(\d+) text=(.+)")


def _save(home, stage, bond):
    world, = (home / "saves").glob("absmod-supply-*")
    check(world.resolve() == world and re.fullmatch(r"absmod-supply-[0-9]{13}", world.name), "Unexpected world")
    data = read_player(world / "level.dat", 64 << 20)["Data"]
    player = data["Player"]
    soul, = read_player(world / "data/absmod_blade_souls.dat")["data"]["records"]
    day, = read_player(world / "data/absmod_blade_growth.dat")["data"]["days"]
    blade, = [row for row in player["Inventory"] if row["id"].startswith(("absmod:meow_blade", "absmod:spectral_"))]
    check(data["LevelName"] == world.name and data["Time"] == data["DayTime"]
          and data["Difficulty"] == 0 and data["GameRules"]["doDaylightCycle"] == "true"
          and data["WorldGenSettings"]["seed"] == 18744 and player["playerGameType"] == 0,
          "Advice requires the survival campaign's normal Peaceful calendar")
    check(soul["route"] == "normal" and soul["form"] == "sword" and soul["stage"] == stage
          and soul["owner_id"] == player["UUID"] and struct.unpack(">d", soul["affection"])[0] == bond
          and blade["id"] == f"absmod:meow_blade_stage_{stage}" and blade["count"] == 1
          and "minecraft:lore" not in blade["components"]
          and blade["components"]["absmod:blade_soul"]["soul_id"] == soul["soul_id"] == day["soul"] == SOUL.bytes,
          "Expected the sole original blade without temporary advice")
    check(0 <= day["day"] <= data["DayTime"] // 24000 and not day["targets"]
          and day["hits"] == day["combat"] == 0 and 0 <= day["follow"] <= 4
          and 0 <= day["walking"] < 6000 and day["walking"] % 10 == 0, "Invalid campaign day")
    cod = sum(r["count"] for r in player["Inventory"] if r["id"] == "minecraft:cod" and 0 <= r["Slot"] < 36)
    return world.name, UUID(bytes=player["UUID"]), day, cod, data["DayTime"]


def _view(day, cod, tick):
    """Recompute the menu's Peaceful branch. A calendar reset does not mutate the prior saved row."""
    d = {} if tick // 24000 > day["day"] else day
    left = 24000 - tick % 24000
    talked, gifted, bathed = (bool(d.get(k)) for k in ("talked", "gifted", "bathed"))
    walk, follow = d.get("walking", 0), d.get("follow", 0)
    fish = bool(cod and not gifted)
    late, too_short = left < 6010 - walk, left < 100
    flags = 33 + 2*talked + 4*gifted + 8*bathed + 16*fish + 64*late + 128*too_short
    if not talked:
        step = "TALK"
    elif not gifted and fish:
        step = "GIFT"
    elif not bathed and not too_short:
        step = "BATH"
    elif not gifted:
        step = "GIFT"
    elif follow < 4 and not late:
        step = "WALK"
    elif follow < 4 or not bathed:
        step = "PREPARE"
    else:
        step = "REST"
    return step, follow * 6000 + walk, 0, flags, (left + 19) // 20


def _align(view, day, cod, start, end):
    """Only accept an exact server snapshot within a nondecreasing sequence of time windows."""
    seconds = view[-1]
    check(1 <= seconds <= 1200 and 0 <= end - start <= 24000, "Invalid workshop clock")
    for date in range(start // 24000, end // 24000 + 1):
        first = (date + 1)*24000 - seconds*20
        for tick in range(max(start, first), min(first + 20, end + 1)):
            if _view(day, cod, tick) == view:
                return tick
    raise ValueError(f"Advice does not match original day, inventory or clock: {view}")


def _text(table, view):
    step, walked, _, flags, seconds = view
    key = step.lower()
    def t(name, *args):
        val = table[PREFIX + name]
        return val % args if args else val
    result = [t(key)]
    if step == "BATH":
        result.append(t("bath.how"))
    if step in ("TALK", "GIFT", "BATH", "WALK"):
        result.append(t("manifest.how"))
    remaining = (6019 - walked % 6000) // 20
    result.append(t("pool") if step == "BATH" else t("walk.how", remaining) if step == "WALK" else t(key + ".how"))
    result += [t("claims", (flags >> 1) & 1, (flags >> 2) & 1, (flags >> 3) & 1),
               t("counts", walked // 6000, 4, 0, 4)]
    if flags & 64 and walked < 24000:
        result.append(t("short", remaining))
    if flags & 128 and not flags & 8:
        result.append(t("short_bath"))
    return result + [t("clock", seconds), t("reset")]


def _trace(lines, part, day, cod, start, end, translations):
    rows = [line for line in lines if line.startswith("THIRD_ADVICE_")]
    blocked = part == "blockThird"
    check(len(rows) == (11 if blocked else 1), "Missing, duplicated or extra advice record")
    tick, menus, hovers = start, [], []
    for i, line in enumerate(rows):
        if i == 0 or (blocked and i == 9):
            match = MENU.fullmatch(line)
            check(match and match[1] == part and float(match[3]) == CASES[part][2], "Wrong workshop case or bond")
            view = (match[2], *map(int, match.groups()[3:]))
            if part == "buyThird":
                check(view == ("HIDDEN", 0, 0, 0, 0), "Fully paid gate must not retain advice")
            else:
                tick = _align(view, day, cod, tick, end)
            menus.append(view)
        elif i == 10:
            check(line == RESTORED, "Did not restore the original client")
        else:
            match = HOVER.fullmatch(line)
            locale, w, h = LAYOUTS[(i-1)//2]
            top = i % 2 == 1
            check(match and match[1] == locale and (int(match[2]), int(match[3])) == (w, h)
                  and match[4] == ("top" if top else "bottom"), "Wrong locale, dimensions, anchor or order")
            view = (match[5], *map(int, match.groups()[5:9]))
            tick = _align(view, day, cod, tick, end)
            x, y, width, height, raw, count, longest, frames = map(int, match.groups()[9:17])
            actual = match[18].split(" | ")
            check(_text(translations[locale], view) == actual and raw == len(actual), "Incorrect translated advice")
            check(frames > 0 and 0 < width <= longest and 0 < raw <= count and height == 10*count
                  and (longest == width or count > raw), "Missing tooltip, clipped row or missing wrap")
            mx = (w-216)//2 + (127 if top else 122)
            my = (h-226)//2 + (34 if top else 103)
            tx = mx+12 if mx+12+width <= w else max(4, mx-12-width)
            ty = min(my-12, h-3-height)
            check((x, y) == (tx, ty) and 4 <= x and 4 <= y and x+width <= w-3 and y+height <= h-3,
                  "Tooltip clipped or at the wrong hover point")
            hovers.append(dict(locale=locale, size=[w, h], anchor=match[4], step=view[0], box=[x, y, width, height],
                               lines=raw, wrapped=count, longest=longest, frames=frames, left=view[-1]))
    if blocked:
        check(menus[0][-1] != menus[-1][-1], "Advice remained frozen across all four layouts")
    return dict(menus=menus, hovers=hovers, restored=blocked)


def _photos(home, part):
    allowed = SHOTS if part == "blockThird" else {}
    paths = sorted((home / "screenshots").glob("advice-*"))
    check({p.name for p in paths} == set(allowed), "Missing or unexpected advice screenshot")
    hashes = {}
    for p in paths:
        check(p.is_file() and p.resolve() == p, "Linked advice screenshot")
        with Image.open(p) as image:
            check(image.format == "PNG" and image.size == allowed[p.name], "Unexpected advice image or dimensions")
            image.verify()
        hashes[p.name] = run.digest(p)
    check(len(set(hashes.values())) == len(paths), "Reused bilingual screenshots")
    return hashes


def verify_advice(home, parent, part):
    """Cross-check only the three workshop phases. The caller separately verifies actual payment."""
    home, parent = Path(home).resolve(), Path(parent).resolve()
    check(part in CASES and home != parent, "Bad advice phase or parent")
    before, after, bond = CASES[part]
    world, owner, day, cod, previous = _save(parent, before, bond)
    final_world, final_owner, final_day, final_cod, clock = _save(home, after, bond)
    check((world, owner, day, cod) == (final_world, final_owner, final_day, final_cod), "Preview changed daily data")
    lines = run.read(home / "qa.log").splitlines()
    start, = records(lines, "PATH_START")
    end, = records(lines, "PATH_END")
    first, last = int(start["tick"]), int(end["tick"])
    check(start["phase"] == part and UUID(start["player"]) == owner and previous < first == int(start["day"])
          < last == int(end["day"]) <= clock and not records(lines, "FIELD_FAIL")
          and [s for s in lines if s.startswith("FIELD_PASS ")] == [f"FIELD_PASS {part} seed=18744"]
          and any("All dimensions are saved" in s for s in lines), "Missing exit or invalid original owner and time")
    jar, = (home / "mods").glob("absmod-neoforge-*.jar")
    with ZipFile(jar) as archive:
        tables = {lang: json.loads(archive.read(f"assets/absmod/lang/{lang}.json")) for lang in ("zh_cn", "en_us")}
    keys = [{k for k in table if k.startswith(PREFIX)} for table in tables.values()]
    check(keys[0] == keys[1] and all(table.get(PREFIX+"hover") == label for table, label in
          zip(tables.values(), ("好感 · 悬停查看", "Bond · hover"))), "Missing bilingual advice in tested jar")
    result = _trace(lines, part, day, cod, first, last, tables)
    return dict(part=part, soul=str(SOUL), owner=str(owner), bond=bond, screens=_photos(home, part), **result)
