"""Reproduce the first tempering from raw ingredients, actual survival combat and XP orbs."""

import argparse
from pathlib import Path
import re
import time

import run
from verify import check, profile, read_table, records


BASE = run.ROOT / "build/forge18/first-steps"
TASKS = ("open", "first", "rank_1", "awaken", "change", "rank_2", "rank_3", "champion")
CRAFTS = ["minecraft:diamond_sword", "absmod:meow_blade", "absmod:resonance_heart"]
CAPTURES = {"01-diamond-sword", "02-meow-blade", "03-resonance-heart", "04-approach",
            *(f"05-kill-{i}" for i in range(1, 6)), "06-ready", "07-tempered", "08-tasks", "09-awaken"}


def verify(stamp, jar=None):
    check(re.fullmatch("[0-9]+", stamp), "Invalid first-steps ID")
    base = BASE / stamp
    build = profile(base, None)
    release, = (base / "mods").glob("absmod-neoforge-*.jar")
    if jar:
        check(run.digest(release) == run.digest(jar), "Different JAR")
    world = base / "saves" / f"absmod-first-steps-{stamp}"
    personal, = (world / "advancements").glob("*.json")
    team, = (world / "ftbquests").glob("*.snbt")
    stats = read_table(world / "stats" / personal.name)["stats"]
    check(stats["minecraft:killed"] == {"minecraft:husk": 5}, "Wrong mob count")
    check(all(stats["minecraft:crafted"].get(item) == 1 for item in CRAFTS), "Saved crafting mismatch")
    custom = stats["minecraft:custom"]
    check(custom.get("minecraft:interact_with_crafting_table") == 1 and custom.get("minecraft:sneak_time", 0) > 0
          and custom.get("minecraft:deaths", 0) == 0, "Expected one crafting session, crouch and no deaths")
    flags, data = read_table(personal), read_table(team)
    for i, name in enumerate(TASKS):
        quest = f"56D0715C110000{0x44 + i:02X}"
        child = f"56D0715C220000{0x44 + i:02X}"
        done = i < 4
        check(flags.get("absmod:progression/tempering/" + name, {}).get("done", False) == done, name)
        check(data["task_progress"].get(child, 0) == int(done), child)
        for key in (quest, child):
            completed = data["completed"].get(key, 0)
            check((0 < data["started"].get(key, 0) <= completed) if done else completed == 0, key)
    log = (base / "qa.log").read_text(encoding="utf-8-sig", errors="replace")
    lines = log.splitlines()
    check("FIELD_PASS first_steps" in log and not records(lines, "FIELD_FAIL"), "No successful run")
    check("received translation table zh_cn (with 499 entries)" in log, "Wrong FTB locale")
    check([r["item"] for r in records(lines, "STEPS_CRAFT")] == CRAFTS, "Crafting mismatch")
    check("STEPS_START levels=0 xp=0 survival=true easy=true mobLoot=true" in lines
          and "STEPS_FRESH kills=0 points=0 level=0 rank=0" in lines, "Missing clean start")
    masks = records(lines, "STEPS_TASKS")
    check([int(r["expected"]) for r in masks] == [0, 0, 2, 2, 2, 2, 3, 7, 15]
          and all(r["expected"] == r["personal"] == r["ftb"] for r in masks), "Task order")
    kills = records(lines, "STEPS_KILL")
    targets = records(lines, "STEPS_SPAWN")
    hits = records(lines, "STEPS_HIT")
    check(len(targets) == len({r["entity"] for r in targets}) == 5
          and all(float(r["hp"]) == 20 and r["ai"] == "true" for r in targets), "Expected five full-health husks")
    check(len(kills) == 5 and len({r["id"] for r in kills}) == 1, "Wrong kill or weapon count")
    for n, row in enumerate(kills, 1):
        attacks = [h for h in hits if h["entity"] == targets[n - 1]["entity"]]
        check(len(attacks) == int(row["hits"]) and float(attacks[-1]["hp"]) == 0, attacks)
        check(int(row["points"]) == int(row["round"]) == n and int(row["hits"]) >= 2, row)
        check(int(row["pickup"]) == int(row["drops"]) == n * 5 and float(row["hp"]) > 0, row)
    check(len(hits) == stats["minecraft:used"]["absmod:meow_blade"] == int(kills[-1]["wear"]),
          "Attack, durability and saved use counts disagree")
    ready, = records(lines, "STEPS_READY")
    paid, = records(lines, "STEPS_PAID")
    check(ready["id"] == paid["id"] == kills[0]["id"] and ready["points"] == paid["points"] == "4", paid)
    for key, price in (("level", 1), ("petals", 2), ("shards", 4)):
        check(int(ready[key]) - int(paid[key]) == price, key)
    check(paid["rank"] == paid["charges"] == "1" and paid["art"] == "2", paid)
    activation, = records(lines, "STEPS_ART")
    check(activation["procs"] == "1" and activation["speedTicks"] == "60" and activation["amplifier"] == "0"
          and int(activation["elapsed"]) + int(activation["cooldown"]) == 200, activation)
    shots = sorted((base / "screenshots").glob("*.png"))
    check({p.stem for p in shots} == CAPTURES, "Missing capture")
    for shot in shots:
        raw = shot.read_bytes()
        check(raw.startswith(b"\x89PNG\r\n\x1a\n") and raw.endswith(b"IEND\xae\x42\x60\x82"), shot)
    print(f"FIRST_STEPS_SAVED {stamp} jar={build} kills=5 xp=25 ftb=4 tasks=4 rank=1 shots={len(shots)}")


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--jar", type=Path)
    cli.add_argument("--timeout", type=int, default=420)
    mode = cli.add_mutually_exclusive_group()
    mode.add_argument("--compile-only", action="store_true")
    mode.add_argument("--verify", metavar="ID")
    opts = cli.parse_args()
    if opts.verify:
        verify(opts.verify, opts.jar)
        return
    stamp = str(time.time_ns() // 1_000_000)
    run.TESTS = BASE
    base = BASE / stamp
    libs, classes, cfg = run.prepare("firststeps", base, opts.jar)
    if opts.compile_only:
        return
    run.write(base / "options.txt", run.read(base / "options.txt") + "guiScale:3\n")
    code, log = run.launch_client(base, libs, classes, cfg,
                                  [f"-Dabsmod.firstStepsField=absmod-first-steps-{stamp}"], opts.timeout)
    for line in log.splitlines():
        if line.startswith(("STEPS_", "FIELD_PASS", "FIELD_FAIL")):
            print(line, flush=True)
    if code or "FIELD_PASS first_steps" not in log:
        raise SystemExit(f"First steps failed, inspect {base / 'qa.log'}")
    verify(stamp, opts.jar)


if __name__ == "__main__":
    main()
