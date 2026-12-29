"""Reproduce first tempering or all three ranks with survival combat and XP orbs."""

import argparse
import os
from pathlib import Path
import re
import subprocess
import tempfile
import time

import run
from verify import check, profile, read_table, records


BASE = run.ROOT / "build/forge18/first-steps"
TASKS = ("open", "first", "rank_1", "awaken", "change", "rank_2", "rank_3", "champion")
CRAFTS = ["minecraft:diamond_sword", "absmod:meow_blade", "absmod:resonance_heart"]
CAPTURES = {"01-diamond-sword", "02-meow-blade", "03-resonance-heart", "04-approach",
            *(f"05-kill-{i}" for i in range(1, 6)), "06-ready", "07-tempered", "08-tasks", "09-awaken"}
FULL_CAPTURES = CAPTURES - {"09-awaken"} | {
    *(f"05-kill-{i}" for i in range(6, 34)), "06-ready-2", "07-tempered-2",
    "06-ready-3", "07-tempered-3", "09-rank-three"}
PRICES = {
    4: {"level": 1, "petals": 2, "shards": 4},
    12: {"level": 2, "crystals": 2, "ingots": 1},
    30: {"level": 3, "crystals": 4, "ingots": 2, "echoes": 1},
}


def verify_payments(lines, kills, full):
    charges = list(PRICES) if full else [4]
    before, after = records(lines, "STEPS_READY"), records(lines, "STEPS_PAID")
    check(len(charges) == len(before) == len(after), "Unexpected bills")
    for rank, (threshold, ready, paid) in enumerate(zip(charges, before, after), 1):
        check(ready["id"] == paid["id"] == kills[0]["id"]
              and ready["points"] == paid["points"] == str(threshold), paid)
        keys = ("level", "petals", "shards", "crystals", "ingots", "echoes") if full else ("level", "petals", "shards")
        for key in keys:
            check(int(ready[key]) - int(paid[key]) == PRICES[threshold].get(key, 0), key)
        check(paid["rank"] == paid["charges"] == str(rank) and paid["art"] == "2", paid)
        check(int(kills[threshold - 1]["elapsed"]) < int(paid["elapsed"]) < int(kills[threshold]["elapsed"]), paid)


def verify_arts(lines, kills, full):
    activations = records(lines, "STEPS_ART")
    if not full:
        activation, = activations
        check(activation["procs"] == "1" and activation["speedTicks"] == "60" and activation["amplifier"] == "0"
              and int(activation["elapsed"]) + int(activation["cooldown"]) == 200, activation)
        # Original five-kill sessions predate the absolute deadline log.
        final = records(lines, "STEPS_FINAL")
        return final[0]["deadline"] if final else "-1"
    by_round = {int(a["round"]): a for a in activations}
    check(len(by_round) == len(activations), "More than one trigger on a kill")
    totals = [0, 0, 0]
    deadline = 0
    for n, row in enumerate(kills, 1):
        rank = sum(n > threshold for threshold in PRICES)
        tick = int(row["defeat"])
        check(int(row["rank"]) == rank and int(row["before"]) == max(0, deadline - tick), row)
        if n in by_round:
            activation = by_round[n]
            trigger = int(activation["tick"])
            check(rank > 0 and int(activation["rank"]) == rank and trigger >= max(deadline, tick), activation)
            check(int(activation["speedTicks"]) == (60, 100, 140)[rank - 1] and activation["amplifier"] == "0"
                  and int(activation["elapsed"]) + int(activation["cooldown"]) == 200, activation)
            totals[rank - 1] += 1
            check(int(activation["procs"]) == sum(totals), activation)
            deadline = trigger + 200
        else:
            check(rank == 0 or tick < deadline, f"Missing activation after ready {n}")
        check(int(row["triggers"]) == sum(totals), row)
    final, = records(lines, "STEPS_FINAL")
    check(all(totals) and totals == [int(final[k]) for k in ("first", "second", "third")], final)
    check(0 < int(final["blocked"]) == 29 - len(activations) and int(final["deadline"]) == deadline, final)
    check([int(final[k]) for k in ("costs", "level", "shards", "petals", "crystals", "ingots", "echoes")]
          == [6, 5, 4, 2, 4, 2, 1], final)
    print(f"STEPS_TIMING triggers={totals} blocked={final['blocked']} elapsed={final['elapsed']} ticks")
    return str(deadline)


def verify_save(base, world, player, last, deadline):
    reader = run.MOD / "src/firststepsfield/checks/FirstStepsSaveCheck.java"
    libraries = run.read(run.MD / "clientLegacyClasspath.txt").splitlines()
    libraries.append(str(run.MD / "artifacts/neoforge-21.1.265.jar"))
    # The standalone Minecraft logger rotates latest.log on startup. Keep that away from the captured session.
    with tempfile.TemporaryDirectory(prefix="read-", dir=base.parent) as scratch:
        subprocess.run([str(run.JAVA), "-Xmx192m", "-XX:ActiveProcessorCount=2", "-cp", os.pathsep.join(libraries),
                        str(reader), str(world), player, last["id"], last["points"], last["wear"], last["level"],
                        deadline], cwd=scratch, check=True, timeout=60)


def verify(stamp, jar=None, require_full=False):
    check(re.fullmatch("[0-9]+", stamp), "Invalid first-steps ID")
    base = BASE / stamp
    build = profile(base, None)
    release, = (base / "mods").glob("absmod-neoforge-*.jar")
    if jar:
        check(run.digest(release) == run.digest(jar), "Different JAR")
    world = base / "saves" / f"absmod-first-steps-{stamp}"
    full = "-Dabsmod.firstStepsFull=true" in run.read(base / "launch.args").splitlines()
    check(full or not require_full, "Expected a full run")
    count = 33 if full else 5
    personal, = (world / "advancements").glob("*.json")
    team, = (world / "ftbquests").glob("*.snbt")
    stats = read_table(world / "stats" / personal.name)["stats"]
    check(stats["minecraft:killed"] == {"minecraft:husk": count}, "Wrong mob count")
    check(all(stats["minecraft:crafted"].get(item) == 1 for item in CRAFTS), "Saved crafting mismatch")
    custom = stats["minecraft:custom"]
    check(custom.get("minecraft:interact_with_crafting_table") == 1 and custom.get("minecraft:sneak_time", 0) > 0
          and custom.get("minecraft:deaths", 0) == 0, "Expected one crafting session, crouch and no deaths")
    flags, data = read_table(personal), read_table(team)
    for i, name in enumerate(TASKS):
        quest = f"56D0715C110000{0x44 + i:02X}"
        child = f"56D0715C220000{0x44 + i:02X}"
        done = i < 4 or full and i in (5, 6)
        check(flags.get("absmod:progression/tempering/" + name, {}).get("done", False) == done, name)
        check(data["task_progress"].get(child, 0) == int(done), child)
        for key in (quest, child):
            completed = data["completed"].get(key, 0)
            check((0 < data["started"].get(key, 0) <= completed) if done else completed == 0, key)
    log = (base / "qa.log").read_text(encoding="utf-8-sig", errors="replace")
    lines = log.splitlines()
    check("FIELD_PASS first_steps" in log and not records(lines, "FIELD_FAIL"), "No successful run")
    keys = len(read_table(base / "config/ftbquests/quests/lang/zh_cn.snbt"))
    check(keys in (499, 529, 547, 571, 583, 595, 607, 619, 631, 643, 655, 667, 679, 691, 703, 715, 727, 739, 751) and f"received translation table zh_cn (with {keys} entries)" in log, "Wrong FTB locale")
    check([r["item"] for r in records(lines, "STEPS_CRAFT")] == CRAFTS, "Crafting mismatch")
    check("STEPS_START levels=0 xp=0 survival=true easy=true mobLoot=true" in lines
          and "STEPS_FRESH kills=0 points=0 level=0 rank=0" in lines, "Missing clean start")
    masks = records(lines, "STEPS_TASKS")
    expected = [0, 0, 2, 2, 2, 2, 3, 7, 15]
    if full:
        expected.extend([15] * 7 + [15, 47] + [47] * 18 + [47, 111] + [111] * 3)
    check([int(r["expected"]) for r in masks] == expected
          and all(r["expected"] == r["personal"] == r["ftb"] for r in masks), "Task order")
    kills = records(lines, "STEPS_KILL")
    targets = records(lines, "STEPS_SPAWN")
    hits = records(lines, "STEPS_HIT")
    check(len(targets) == len({r["entity"] for r in targets}) == count
          and all(float(r["hp"]) == 20 and r["ai"] == "true" for r in targets), "Expected full-health husks")
    check(len(kills) == count and len({r["id"] for r in kills}) == 1, "Wrong kill or weapon count")
    for n, row in enumerate(kills, 1):
        attacks = [h for h in hits if h["entity"] == targets[n - 1]["entity"]]
        check(len(attacks) == int(row["hits"]) and float(attacks[-1]["hp"]) == 0, attacks)
        check(int(row["points"]) == int(row["round"]) == n and int(row["hits"]) >= 2, row)
        check(int(row["pickup"]) == int(row["drops"]) == n * 5 and float(row["hp"]) > 0, row)
    check(len(hits) == stats["minecraft:used"]["absmod:meow_blade"] == int(kills[-1]["wear"]),
          "Attack, durability and saved use counts disagree")
    verify_payments(lines, kills, full)
    deadline = verify_arts(lines, kills, full)
    verify_save(base, world, personal.stem, kills[-1], deadline)
    shots = sorted((base / "screenshots").glob("*.png"))
    check({p.stem for p in shots} == (FULL_CAPTURES if full else CAPTURES), "Missing capture")
    for shot in shots:
        raw = shot.read_bytes()
        check(raw.startswith(b"\x89PNG\r\n\x1a\n") and raw.endswith(b"IEND\xae\x42\x60\x82"), shot)
    tasks = 6 if full else 4
    print(f"FIRST_STEPS_SAVED {stamp} jar={build} kills={count} xp={count*5} ftb={tasks} tasks={tasks} "
          f"rank={3 if full else 1} shots={len(shots)}")


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("--jar", type=Path)
    cli.add_argument("--full", action="store_true", help="Continue to 33 husks with real rank II and III payments")
    cli.add_argument("--timeout", type=int, default=660)
    mode = cli.add_mutually_exclusive_group()
    mode.add_argument("--compile-only", action="store_true")
    mode.add_argument("--verify", metavar="ID")
    opts = cli.parse_args()
    if opts.verify:
        verify(opts.verify, opts.jar, opts.full)
        return
    stamp = str(time.time_ns() // 1_000_000)
    run.TESTS = BASE
    base = BASE / stamp
    libs, classes, cfg = run.prepare("firststeps", base, opts.jar)
    if opts.compile_only:
        return
    run.write(base / "options.txt", run.read(base / "options.txt") + "guiScale:3\n")
    properties = [f"-Dabsmod.firstStepsField=absmod-first-steps-{stamp}"]
    if opts.full:
        properties.append("-Dabsmod.firstStepsFull=true")
    code, log = run.launch_client(base, libs, classes, cfg, properties, opts.timeout)
    for line in log.splitlines():
        if line.startswith(("STEPS_", "FIELD_PASS", "FIELD_FAIL")):
            print(line, flush=True)
    if code or "FIELD_PASS first_steps" not in log:
        raise SystemExit(f"First steps failed, inspect {base / 'qa.log'}")
    verify(stamp, opts.jar, opts.full)


if __name__ == "__main__":
    main()
