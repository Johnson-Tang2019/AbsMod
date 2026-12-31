"""Read the two tray palettes, block entity deadlines, player files, FTB team and original images."""
import gzip
import io
import json
from uuid import UUID
import zlib
from zipfile import ZipFile

from PIL import Image

from field_nbt import read_player
from reopen import snapshot
from review import closed_files
import run
from spring_tray import UPGRADE, check_text_update, existing, full_hint
from spring_tray_probe import probes
from spring_tray_trace import validate
from verify import check, check_translations, home_pack, profile, read_table, records


GOALS = ("seed", "chime", "harvest", "tint", "blossom", "harmony")
TRAY = "absmod:spring_crystal_tray"
GEM = "minecraft:amethyst_shard"
FLOWER = "absmod:fragrant_cherry_blossom"
CRYSTAL = "absmod:cherry_crystal"
PRE_COMPARATOR = "16c1c00f0dcb72c9f8dc97a217762e14fbd7f1914941002b267786265df6fe2c"
LATE_RELOAD = ("1798710797000", "727980b009c078e355fc28ea909a0bec0aacf9a0fcade9c6c64ebcfc702765dd")


def normalized_chapter(path):
    chapter = read_table(path)
    chapter.setdefault("default_hide_dependency_lines", False)
    chapter.setdefault("images", [])
    chapter.setdefault("quest_links", [])
    for quest in chapter["quests"]:
        quest.setdefault("rewards", [])
        for node in [quest, *quest["tasks"]]:
            if "icon" in node:
                node["icon"].setdefault("count", 1)
    return chapter


def launch_pack(base, cfg):
    # Earlier runs used a compile-only input directly, without a per-run copy.
    expected = cfg["quests"]
    check(set(expected) == {"chapters/absmod_progression.snbt", "lang/zh_cn.snbt", "lang/en_us.snbt"},
          "Incomplete launch snapshot")
    candidates = [base / "quest-input"]
    if not candidates[0].is_dir():
        candidates.extend(folder / "config/ftbquests/quests" for folder in base.parent.iterdir()
                          if folder.name.isdecimal() and not (folder / "tray.json").exists())
    for pack in candidates:
        if all((pack / name).is_file() and run.digest(pack / name) == digest for name, digest in expected.items()):
            return pack
    raise ValueError("Missing or changed frozen quest input")


def parent(session):
    base = existing(session)
    world = base / "saves" / ("absmod-spring-tray-" + session)
    check(world.resolve() == world and all(p.resolve() == p and not p.is_symlink() for p in world.rglob("*")),
          "Need a closed local QA world")
    report = verify(base)
    check(report["mode"] == "grow", "Need a normally timed source")
    return world, dict(session=session, owner=report["owner"], sha256=report["sha256"],
                       report=run.digest(base / "tray-result.json"), files=snapshot(world))


def first_chunk(path):
    with path.open("rb") as stream:
        offset, pages = int.from_bytes(stream.read(3), "big"), stream.read(1)[0]
        check(offset >= 2 and pages > 0, "Missing chunk zero")
        stream.seek(offset * 4096)
        size = int.from_bytes(stream.read(4), "big")
        check(1 < size <= pages * 4096 - 4 and stream.read(1) == b"\x02", "Unexpected region format")
        inflater = zlib.decompressobj()
        contents = inflater.decompress(stream.read(size-1), 8 << 20)
        check(inflater.eof and not inflater.unused_data, "Unreadable chunk")
    chunk = read_player(io.BytesIO(gzip.compress(contents)), 8 << 20)
    check(chunk["xPos"] == chunk["zPos"] == 0, "Incorrect chunk")
    return chunk


def scheduled_maturity(world, prior):
    # Vanilla saves relative ticks against the chunk's own timestamp. A clean shutdown may
    # write level.dat later. Verify both clocks independently, without allowing a tolerance.
    chunk = first_chunk(world / "region/r.0.0.mca")
    scheduled, = [tick for tick in chunk["block_ticks"] if tick["i"] == TRAY
                  and (tick["x"], tick["y"], tick["z"]) == (9, 100, 8)]
    stamp, delay = chunk["LastUpdate"], scheduled["t"]
    deadline = prior["trays"]["9"]["deadline"]
    check(stamp + delay == deadline and stamp <= prior["ticks"] < deadline, "Invalid stored tray tick")
    target = prior["ticks"] + delay
    print("TRAY_SCHEDULE", prior["world"], "chunk", stamp, "world", prior["ticks"], "remaining", delay,
          "deadline", deadline, "vanilla", target)
    return target


def clock_source(world, prior, candidate):
    check(prior["sha256"] == UPGRADE[1] and candidate not in (*UPGRADE, PRE_COMPARATOR),
          "Need the late RC3 crop and a newer candidate")
    check(prior["ticks"] == 2391 and prior["trays"]["9"]["deadline"] == 3108
          and scheduled_maturity(world, prior) == 3112, "Expected the observed four-tick difference")


def inherited(world):
    _, _, team_file, progress, _ = closed_files(world)
    earned = read_table(team_file)["completed"]
    times = [earned["56D0715C" + kind + "0000" + goal] for kind in ("11", "22") for goal in ("DF", "E2")]
    goals = read_table(progress)
    return times, [goals["absmod:progression/spring_tray/" + name] for name in ("seed", "tint")]


def region(path, comparators):
    chunk = first_chunk(path)
    section, = [s["block_states"] for s in chunk["sections"] if s["Y"] == 6]
    palette, words = section["palette"], section["data"]
    width = max(4, (len(palette)-1).bit_length())
    def block_at(x):
        offset, index = divmod((100 % 16)*256 + 8*16 + x, 64//width)
        word = int.from_bytes(words[offset*8:offset*8+8], "big")
        return palette[(word >> (width*index)) & ((1 << width)-1)]
    result = {}
    for x in (7, 9):
        block = block_at(x)
        timers = [entry for entry in chunk["block_entities"] if (entry["x"], entry["y"], entry["z"]) == (x, 100, 8)]
        if block["Name"] == "minecraft:air":
            check(not timers, "Orphaned timer")
            continue
        check(block["Name"] == TRAY and len(timers) == 1 and timers[0]["id"] == "absmod:garden_timer",
              "Missing block or timer")
        result[str(x)] = dict(block["Properties"], deadline=timers[0]["Deadline"])
    if comparators:
        for x, facing, target in [(6, "east", "7"), (10, "west", "9")]:
            current = result.get(target, {"age": 0, "notes": 0})
            power = 4 * int(current["age"]) + int(current["notes"])
            sensor = block_at(x)
            check(sensor["Name"] == "minecraft:comparator" and sensor["Properties"]["facing"] == facing
                  and sensor["Properties"]["powered"] == str(power > 0).lower(), "Wrong saved comparator")
            entity, = [s for s in chunk["block_entities"] if (s["x"], s["y"], s["z"]) == (x, 100, 8)]
            check(entity["id"] == "minecraft:comparator" and entity["OutputSignal"] == power, "Wrong saved signal")
    return result


def saved(world, owner, mask, mode, tracked):
    level, player, team_file, progress, _ = closed_files(world)
    primary = read_player(player)
    data = read_player(level, 64 << 20)["Data"]
    embedded = data["Player"]
    for p in (primary, embedded):
        check(p["UUID"] == UUID(owner).bytes and p["playerGameType"] == 0
              and p["Inventory"] == primary["Inventory"], "Incorrect player identity or inventory")
        if tracked:
            state = p["NeoForgeData"]["PlayerPersisted"]
            check("absmod:journey_pin" not in state and state["absmod_commissions"] == {"Started": 1},
                  "Tracking was not cleared or changed commissions")
    team, goals = read_table(team_file), read_table(progress)
    check(UUID(team["uuid"]) == UUID(owner), "Wrong FTB team")
    for i, key in enumerate(GOALS):
        goal = "absmod:progression/spring_tray/" + key
        task, quest = (f"56D0715C{g}0000{0xDF+i:02X}" for g in ("22", "11"))
        done = bool(mask & (1 << i))
        check(goals.get(goal, {}).get("done", False) == done and team["task_progress"].get(task, 0) == int(done)
              and all((team["completed"].get(k, 0) > 0) == done for k in (task, quest)), "Unexpected credit " + key)
    bag = {s["Slot"]: s for s in primary["Inventory"]}
    check(bag[-106] == dict(Slot=-106, id=GEM, count=2 if mode in ("edges", "replant", "unload") else 1)
          and bag[4]["id"] == "minecraft:brush", "Offhand or brush")
    if mode == "edges":
        check(bag[0] == dict(Slot=0, id=TRAY, count=1), "Uncollected tray")
    if tracked:
        check(bag[12]["id"] == "absmod:field_guide" and bag[12]["count"] == 1
              and bag[13] == dict(Slot=13, id="minecraft:paper", count=1), "Lost the tracking supplies")
    for slot, kind in ((5, GEM), (6, FLOWER)):
        row = bag[slot]
        check(row["count"] == 2 and row["id"] == kind and "Protected" in row["components"]["minecraft:custom_name"],
              "Unexpected named debit")
    counts = [sum(s["count"] for slot, s in bag.items() if slot >= 0 and s["id"] == item and not s.get("components"))
              for item in (GEM, FLOWER, CRYSTAL)]
    if mode in ("replant", "unload"):
        check(0 not in bag and not any(row["id"] == TRAY for row in bag.values())
              and bag[8]["components"]["minecraft:damage"] == 1, "Expected one mined and replaced tray")
    if mode == "unload":
        check(data["GameRules"]["spawnChunkRadius"] == "0", "Spawn protection prevented chunk removal")
        check(goals["absmod:recipes/spring_crystal_tray"]["done"]
              and all(TRAY in p["recipeBook"]["recipes"] for p in (primary, embedded)), "Missing recipe unlock")
        statistics = read_table(closed_files(world)[4])["stats"]
        check([statistics["minecraft:" + k].get(TRAY, 0) for k in ("crafted", "used", "mined", "picked_up")]
              == [2, 3, 1, 1], "Wrong crafting, replacement or collection statistics")
    return data["Time"], [*counts, bag[4].get("components", {}).get("minecraft:damage", 0)]


def hud(path):
    with Image.open(path) as image:
        pixels = image.load()
        def count(x0, y0, x1, y1, colors):
            return sum(pixels[x,y][:3] in colors for x in range(x0, x1) for y in range(y0, y1))
        frame = count(14, 16, 18, 58, {(230,129,171)})
        title = count(64, 18, 408, 40, {(98,29,65),(97,29,64)})
        hint = count(64, 40, 408, 62, {(119,52,82),(118,51,81)})
    return frame, title, hint


def verify(base, archive=False):
    profile(base, None)
    cfg = read_table(base / "tray.json")
    mode, jar = cfg["mode"], base / "mods" / cfg["file"]
    check(run.digest(jar) == cfg["sha256"] and cfg["world"] == "absmod-spring-tray-" + base.name, "Wrong game")
    log = run.read(base / "qa.log")
    lines = log.splitlines()
    end, = records(lines, "TRAY_PASS")
    owner = end["owner"]
    check(end["mode"] == mode and end["locale"] == cfg["locale"] and "TRAY_FAIL " not in log
          and "All dimensions are saved" in log, "Incomplete run")
    check_translations(jar, cfg["locale"], 795, log)
    world = base / "saves" / cfg["world"]
    upgrade = cfg.get("upgrade", False)
    modern = full_hint(jar)
    mask = {"grow": 9, "resume": 59 if upgrade else 63, "edges": 63, "replant": 5, "unload": 5}[mode]
    ticks, bag = saved(world, owner, mask, mode, modern and not upgrade and mode in ("grow", "resume"))
    check(bag == {"grow": [10,7,0,2], "resume": [10,6,4,6] if upgrade else [16,7,2,6],
                  "edges": [12,6,3,6], "replant": [13,8,0,0], "unload": [13,8,0,0]}[mode],
          f"Unexpected item balances {bag}")
    chunk = world / "region/r.0.0.mca"
    comparators = cfg["sha256"] != PRE_COMPARATOR
    trays = region(chunk, comparators)
    if mode == "grow":
        check(trays["7"]["age"] == "3" and trays["7"]["tinted"] == "true" and trays["7"]["notes"] == "2"
              and trays["9"]["age"] == "2" and trays["9"]["deadline"] > ticks, "Missing timed crop or melody")
    elif mode in ("replant", "unload"):
        check(trays["7"]["age"] == "0" and trays["9"]["age"] == "2" and trays["9"]["deadline"] > ticks
              and all(t["notes"] == "0" and t["tinted"] == "false" for t in trays.values()), "Wrong replant result")
        scheduled_maturity(world, dict(world=world.name, ticks=ticks, trays=trays))
    else:
        check(set(trays) == ({"7", "9"} if mode == "resume" else {"7"})
              and all(t["age"] == t["notes"] == "0" and t["tinted"] == "false" for t in trays.values()),
              "Unexpected residual crop")
    files = [base / name for name in ("profile.json", "launch.args", "qa.log", "tray.json")]
    files.extend([*closed_files(world), chunk])
    if mode == "unload":
        from spring_tray_unload import frozen
        files.append(base / "unloaded.mca")
        frozen(files[-1], lines)
    if comparators:
        pack = base / "config/ftbquests/quests"
        chapter = pack / "chapters/absmod_progression.snbt"
        languages = [pack / "lang" / (locale + ".snbt") for locale in ("zh_cn", "en_us")]
        definitions = read_table(chapter)["quests"]
        strings = [read_table(path) for path in languages]
        original = launch_pack(base, cfg)
        check(all(run.digest(p) == cfg["quests"][p.relative_to(pack).as_posix()] for p in languages)
              and normalized_chapter(original / "chapters/absmod_progression.snbt") == normalized_chapter(chapter),
              "The loaded quest pack differs from the launch snapshot")
        check((len(definitions), len(strings[0])) == home_pack(jar) == (347, 795)
              and len(strings[1]) == 795, "Incorrect quest baseline")
        for i, key in enumerate(GOALS):
            task, quest = (f"56D0715C{g}0000{0xDF+i:02X}" for g in ("22", "11"))
            q, = [entry for entry in definitions if entry["id"] == quest]
            trigger, = q["tasks"]
            check(q["optional"] and not q.get("dependencies") and not q.get("rewards")
                  and trigger["id"] == task and trigger["type"] == "advancement"
                  and trigger["advancement"] == "absmod:progression/spring_tray/" + key and not trigger["criterion"]
                  and all(t.get(f"quest.{quest}.{part}") for t in strings for part in ("title", "quest_desc")),
                  "Wrong task or text " + key)
        files.extend([chapter, *languages])
    prior = None
    if mode == "resume":
        original_world, witness = parent(cfg["source"])
        prior = read_table(existing(cfg["source"]) / "tray-result.json")
        files.append(base / "source.json")
        check(witness == read_table(files[-1]) and witness["owner"] == owner, "Changed parent")
        check(inherited(original_world) == inherited(world), "Restart reset or redelivered prior progress")
        if cfg.get("clock_check"):
            check(not upgrade, "Only the standard harvest may be used for the clock check")
            clock_source(original_world, prior, cfg["sha256"])
            check_text_update(launch_pack(existing(cfg["source"]), prior), original)
            prior["scheduled"] = prior["trays"]["9"]["deadline"]
            prior["ticket_required"] = True
        else:
            check((prior["sha256"], cfg["sha256"]) == UPGRADE if upgrade else prior["sha256"] == cfg["sha256"],
                  "Unexpected game versions")
            check(prior.get("quests") == cfg.get("quests"), "Changed quest pack after restart")
            vanilla = scheduled_maturity(original_world, prior)
            prior["scheduled"] = vanilla if cfg["sha256"] in UPGRADE else prior["trays"]["9"]["deadline"]
    if modern:
        with ZipFile(jar) as archive:
            strings = json.loads(archive.read("assets/absmod/lang/" + cfg["locale"] + ".json"))
        for line in lines:
            if line.startswith(("TRAY_TEXT key=tint", "TRAY_PIN ")) and " key=cleared" not in line:
                prefix = "pin.absmod.hint." if line.startswith("TRAY_PIN ") else "message.absmod."
                key = line.split(" key=", 1)[1].split()[0]
                check(line.partition(" value=")[2] == strings[prefix + "spring_tray." + key], "Incorrect hint text")
    late = mode == "unload" and (base.name, cfg["sha256"]) == LATE_RELOAD
    options = dict(full_hint=modern, upgrade=upgrade, late=late)
    validate(mode, lines, trays, prior, comparators, **options)
    negatives = probes(mode, lines, trays, prior, comparators, **options)
    images = sorted((base / "screenshots").glob("*.png"))
    check(len(images) == int(end["frames"]) and {p.stem for p in images} == {s["name"] for s in records(lines, "TRAY_FRAME")},
          "Missing original screenshots")
    for path in images:
        with Image.open(path) as image:
            check(image.size == (960, 720), "Wrong client size")
            image.verify()
    if modern and mode == "grow":
        # The 2x GUI has a 4-by-42 pink stripe when the tracking HUD is on screen.
        for name, visible in (("02-tracking", False), ("03-wait", True), ("05-ripe", True), ("05-tinted", False)):
            frame, title, hint = hud(base / "screenshots" / (name + ".png"))
            check(frame >= 140 and title > 20 and hint > 20 if visible else frame < 15,
                  "Unexpected tracking overlay " + name)
    files.extend(images)
    report = dict(cfg, owner=owner, ticks=ticks, balances=bag, mask=mask, trays=trays, images=len(images),
                  states=records(lines, "TRAY_STATE"), clock=records(lines, "TRAY_CLOCK"),
                  files={p.relative_to(base).as_posix(): run.digest(p) for p in files})
    if mode == "unload":
        report["reload"] = "delayed" if late else "on_time"
        report["residency"] = {k.lower(): records(lines, "TRAY_" + k)
                               for k in ("PLAN", "TRAVEL", "CHUNK", "DISK", "ABSENT", "REJOIN")}
    proof = base / "tray-result.json"
    if archive and not proof.exists():
        run.write(proof, json.dumps(report, indent=2) + "\n")
    else:
        check(read_table(proof) == report, "Evidence changed")
    print("TRAY_DELAY_RECORDED" if late else "TRAY_VERIFIED", mode, base.name,
          "images", len(images), "states", len(report["states"]),
          "credits", mask, bag, "rejected", negatives)
    return report
