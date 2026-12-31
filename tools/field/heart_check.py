"""Audit the closed world, owner, stat book, vanilla advancements, FTB team and both crops without relaunching."""
import json
from uuid import UUID

from PIL import Image
from field_nbt import read_player
from review import closed_files
import run
import shader_profile
from spring_tray_check import GOALS, TRAY, GEM, normalized_chapter, region
from verify import check, check_translations, profile, read_table, records


def panel_pixels(frame):
    """Read the two opaque rectangles drawn by TemperingScreen.panel at GUI scale two."""
    # The four 2x2 corners show the dynamic sky. Keep every border, icon and text pixel.
    rgb = frame.convert("RGB")
    return (rgb.crop((186, 140, 774, 142)).tobytes()
            + rgb.crop((184, 142, 776, 578)).tobytes()
            + rgb.crop((186, 578, 774, 580)).tobytes())


FRAMES = (
    "00-cluster 00-drops 00-brush 01-recipe 02-shore 03-both-planted 03-book 03-sword "
    "04-buds 05-ripe 06-three-chimes 07-six 08-heart 09-four 10-blade 11-workshop "
    "12-plan 13-saved 14-supplies 15-sources 16-page-233 17-back"
).split()


def check_player(primary, data, owner):
    plan = dict(role="blade", route="normal", stage=1, target=2, convert=0)
    for row in (primary, data["Player"]):
        check(row["UUID"] == owner.bytes and row["playerGameType"] == 0 and row["Inventory"] == primary["Inventory"],
              "Unexpected player or non-survival inventory")
        check(row["NeoForgeData"]["PlayerPersisted"]["absmod:supply_plan"] == plan, "Wrong persisted shopping list")
    bag = {s["Slot"]: s for s in primary["Inventory"]}
    expected = {
        -106: (GEM, 2), 2: ("absmod:resonance_heart", 1), 3: ("absmod:meow_blade", 1),
        4: ("minecraft:brush", 1), 5: ("absmod:field_guide", 1), 8: ("minecraft:iron_pickaxe", 1),
    }
    check(len(bag) == len(primary["Inventory"]), "Duplicate slot in saved inventory")
    check({i: (stack["id"], stack["count"]) for i, stack in bag.items()} == expected, f"Unexpected bag {bag}")
    check(bag[8]["components"]["minecraft:damage"] == 1 and bag[4]["components"]["minecraft:damage"] == 3,
          "Wrong pick or brush wear")
    return plan


def check_credit(team_file, progress, owner):
    team, achievements = read_table(team_file), read_table(progress)
    check(UUID(team["uuid"]) == owner, "Different FTB owner")
    for key in ("normal_stage_1", "field_guide", "resonance"):
        check(achievements["absmod:progression/" + key]["done"], "Missing crafted item credit " + key)

    def credit(suffix, path, done):
        task, quest = ("56D0715C" + kind + "0000" + suffix for kind in ("22", "11"))
        check(achievements.get("absmod:progression/" + path, {}).get("done", False) == done
              and team["task_progress"].get(task, 0) == int(done)
              and all((team["completed"].get(k, 0) > 0) == done for k in (task, quest)), "Wrong credit " + path)

    credit("44", "tempering/open", True)
    credit("4C", "tempering/plan", False)
    for index, key in enumerate(GOALS, 0xDF):
        credit(f"{index:02X}", "spring_tray/" + key, index <= 0xE1)


def check_quests(base, files):
    pack, initial = base / "config/ftbquests/quests", base / "quest-input"
    for k, expected in {
        "chapters/absmod_progression.snbt": "66b352e9d4a9765c8f514a0731f016a8c721c56d44ccd1cf1d993e44b78e4bd1",
        "lang/zh_cn.snbt": "4a43f0746b1806fd608c8b7037e2655b093720835ba24844d271a6807ba73cba",
        "lang/en_us.snbt": "3750a41800d9b0f54de3028212f9291d632591577db478d4bdf18861d98d8ef9",
    }.items():
        check(run.digest(initial / k) == expected, "Unexpected FTB input " + k)
        check((normalized_chapter(pack / k) == normalized_chapter(initial / k) if k.startswith("chapters")
               else run.digest(pack / k) == run.digest(initial / k)), "Changed quest content")
        files.extend([pack / k, initial / k])


def ledger(stats, lines):
    """Match all crafting inputs and outputs to the game statistics and the per-step inventory."""
    books = read_table(stats)["stats"]
    outputs = {
        "minecraft:brush": 1, TRAY: 2, "minecraft:diamond_sword": 1, "absmod:resonance_heart": 1,
        "absmod:meow_blade": 1, "absmod:field_guide": 1,
    }
    check(books["minecraft:mined"] == {"minecraft:amethyst_cluster": 1}
          and books["minecraft:picked_up"].get(GEM) == 4 and books["minecraft:crafted"] == outputs
          and books["minecraft:used"].get(TRAY) == 2, "Missing mining, crafting or placement statistics")
    raw = {
        "iron_pickaxe": 1, "copper_ingot": 5, "calcite": 2, "cherry_planks": 6, "gold_ingot": 1,
        "pink_dye": 2, "book": 1, "cod": 2, "diamond": 2, "stick": 2, "feather": 1,
    }
    supplied = records(lines, "HEART_INITIAL")
    initial_items = {r["id"]: int(r["count"]) for r in supplied}
    check(len(supplied) == len(raw) and initial_items == {"minecraft:" + k: v for k, v in raw.items()},
          "Unexpected initial supplies")
    check(records(lines, "HEART_MINE") == [dict(drops="4", pickWear="1", gems="0")], "Cluster did not yield four")
    check([int(r["count"]) for r in records(lines, "TRAY_CRAFT")] == [1, 2], "Trays not crafted")
    crafts = records(lines, "HEART_CRAFT")
    check([(r["id"], int(r["gems"]), int(r["dye"]), int(r["gold"])) for r in crafts] == [
        ("minecraft:brush", 4, 2, 1), ("absmod:field_guide", 0, 2, 1), ("minecraft:diamond_sword", 0, 2, 1),
        ("absmod:resonance_heart", 1, 1, 0), ("absmod:meow_blade", 0, 0, 0)
    ], "Incorrect crafting ledger")
    states = records(lines, "HEART_STATE")
    check([(r["name"], int(r["gems"])) for r in states] == [
        ("seed-a", 3), ("seed-b", 2), ("reserve", 0), ("bud-a", 0), ("bud-b", 0), ("ripe-a", 0), ("ripe-b", 0),
        ("note-1", 0), ("note-2", 0), ("note-3", 0), ("six", 6), ("replant-a", 5), ("spare", 1), ("four", 5),
        ("replant-b", 4), ("made-both", 0), ("complete", 0)
    ] and all(r["offhand"] == "2" for r in states[2:]), "Wrong crop balance")
    check([row["missing"] for row in records(lines, "HEART_LIST")] == ["8", "8"], "Wrong supply preview")
    return initial_items, outputs, states


def harvest_times(world, lines, ticks):
    trays = region(world / "region/r.0.0.mca", True)
    check(set(trays) == {"7", "9"} and all(t["age"] == "1" and t["tinted"] == "false" and t["notes"] == "0"
          and t["deadline"] > ticks for t in trays.values()), "Both replanted trays must still be growing")
    clocks = {}
    for x in ("7", "9"):
        times = [r for r in records(lines, "TRAY_CLOCK") if r["x"] == x]
        check([r["age"] for r in times] == list("012301") and all(r["hot"] == "true" for r in times),
              f"Unexpected tray transition {x} {times}")
        start = int(times[1]["due"]) - 900
        bud, ripe = int(times[2]["tick"]), int(times[3]["tick"])
        harvested, reseeded = int(times[4]["tick"]) - 1, int(times[5]["due"]) - 900
        elapsed = round((int(times[3]["at"]) - int(times[1]["at"])) / 1e9, 3)
        check(start + 900 == bud and start + 1800 == ripe == int(times[2]["due"])
              and int(times[5]["due"]) == trays[x]["deadline"] and elapsed > 88, "Incorrect natural clock")
        clocks[x] = dict(start=start, bud=bud, ripe=ripe, elapsed=elapsed, harvested=harvested, reseeded=reseeded)
    return trays, clocks


def check_captures(base, log, count, files):
    lines = log.splitlines()
    photos = [r["name"] for r in records(lines, "TRAY_FRAME")]
    check(photos == FRAMES and count == len(FRAMES), "Unexpected captures or order")
    check({p.stem for p in (base / "screenshots").glob("*.png")} == set(FRAMES), "Unexpected PNG inventory")
    # Original crop sessions have no renderer probe. Their archive includes the launch and full client log.
    record = base / "renderer.txt"
    mode = run.read(record).strip() if record.exists() else "plain"
    check(mode in shader_profile.PROFILES, "Unknown renderer")
    shader_profile.verify(base, mode, read_table(base / "profile.json"), log)
    launch = run.read(base / "launch.args").splitlines()
    probes = records(lines, "HEART_RENDER")
    requested = [line for line in launch if line.startswith("-Dabsfield.pack=")]
    if record.exists() or probes or requested:
        pack = shader_profile.active_pack(mode)
        active = str(shader_profile.shaders_enabled(mode)).lower()
        loaded = str(mode != "plain").lower()
        check(record.is_file() and requested == ["-Dabsfield.pack=" + pack], "Missing renderer selection")
        check(probes == [dict(name=name, pack=pack, active=active, fallback="false", iris=loaded, sodium=loaded)
                         for name in photos], "Renderer changed, fell back or skipped a capture")
        files.append(record)
    menus = []
    for name in photos:
        image = base / "screenshots" / (name + ".png")
        with Image.open(image) as frame:
            frame.load()
            check(frame.size == (960, 720) and frame.convert("L").getextrema()[1] > 150, "Missing image " + name)
            if name in photos[-4:]:
                menus.append(panel_pixels(frame))
        files.append(image)
    check(menus[0] == menus[3] and len(set(menus)) == 3, "Source, article or returned supply menu is incorrect")
    return mode, len(probes)


def verify(base, sha, publish):
    check(base.resolve() == base and base.is_dir(), "Missing isolated run")
    world = base / "saves" / ("absmod-spring-tray-" + base.name)
    jar, = (base / "mods").glob("absmod-neoforge-*.jar")
    check(profile(base, None) == sha[:12] and run.digest(jar) == sha, "Not the release")
    log = run.read(base / "qa.log")
    lines = log.splitlines()
    end, = records(lines, "TRAY_PASS")
    owner = UUID(end["owner"])
    check(end["mode"] == "heart" and end["locale"] == "zh_cn" and "TRAY_FAIL " not in log
          and "All dimensions are saved" in log, "Incomplete run")
    check_translations(jar, "zh_cn", 795, log)
    level, player, team_file, progress, stats = closed_files(world)
    data = read_player(level, 64 << 20)["Data"]
    primary = read_player(player)
    plan = check_player(primary, data, owner)
    check_credit(team_file, progress, owner)
    files = [level, player, team_file, progress, stats, world / "region/r.0.0.mca", base / "launch.args",
             base / "profile.json", base / "qa.log", base / "fixture.json"]
    check_quests(base, files)
    initial_items, outputs, states = ledger(stats, lines)
    trays, clocks = harvest_times(world, lines, data["Time"])
    mode, probes = check_captures(base, log, int(end["frames"]), files)
    report = dict(session=base.name, owner=str(owner), sha256=sha, world=world.name, ticks=data["Time"],
                  inputs=initial_items, checks=states, clocks=clocks, crops=trays, crafted=outputs, plan=plan,
                  credits=["DF", "E0", "E1"], frames=FRAMES,
                  files={p.relative_to(base).as_posix(): run.digest(p) for p in files})
    if probes:
        report["renderer"] = mode
    output = base / "heart-result.json"
    if publish:
        with output.open("x", encoding="utf-8", newline="\n") as stream:
            json.dump(report, stream, ensure_ascii=False, indent=2)
            stream.write("\n")
    check(report == read_table(output), "Evidence changed after publication")
    print("HEART_VERIFIED", base.name, run.digest(output), len(FRAMES), clocks)
    print("HEART_RENDERER", mode, "probes", probes)
