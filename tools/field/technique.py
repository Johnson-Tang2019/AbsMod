"""Exercise four combat trials in a fresh 1.21.1 world with real input, damage and progress."""

import argparse
import json
from pathlib import Path
import re
import time

import run


def verify(base, jar):
    from PIL import Image
    from verify import check, read_table

    actual = {file.name: run.digest(file) for file in (base / "mods").glob("*.jar")}
    check(actual == read_table(base / "profile.json"), "Test dependencies changed")
    if jar:
        check(actual.get(jar.name) == run.digest(jar), "Incorrect candidate")
    guns = any(name.startswith("tacz-") for name in actual)
    log = (base / "qa.log").read_text(encoding="utf-8-sig", errors="replace")
    check("FIELD_FAIL" not in log and
          f"FIELD_PASS technique guns={str(guns).lower()} shots={7 if guns else 0}" in log, "Incomplete test")
    expected = {"dummy": 0, "swap": 0, "miss": 0, "blade": 1, "near": 1,
                "short": 1, "bow": 3, "still": 3, "staff": 23}
    if guns:
        expected.update(three=23, gun=31)
    extra = base / "encore.json"
    if extra.exists():
        expected["rematch"] = 31 if guns else 23
    checkpoints = re.findall(r"(?m)^TECH_RESULT (\w+) personal=(\d+) ftb=(\d+)", log)
    check(checkpoints == [(name, str(mask), str(mask)) for name, mask in expected.items()], "Progress or timing")
    frames = {image.stem for image in (base / "screenshots").glob("*.png")}
    required = set(expected)
    if extra.exists():
        required.update(f"journal-{n}" for n in range(1, 9))
    check(frames == required, f"Missing or extra screenshots {frames}")
    for name in frames:
        with Image.open(base / "screenshots" / (name + ".png")) as image:
            image.verify()
    strikes = re.findall(r"(?m)^TECH_HIT slot=(\d) tick=(\d+) x=([\d.-]+) noAi=(\w+)", log)
    cuts = [(int(slot), int(tick)) for slot, tick, _, dummy in strikes if dummy == "false" and int(slot) < 2]
    check([slot for slot, _ in cuts] == [0, 0, 1, 1, 1, 1] and cuts[-1][1] - cuts[-3][1] <= 60, "Blade sequence")
    steps = [(int(tick), float(x)) for slot, tick, x, _ in strikes if slot == "3"]
    check(len(steps) == 3 and abs(steps[0][1] - steps[1][1]) < .1 and abs(steps[1][1] - steps[2][1]) >= 3
          and 0 < steps[2][0] - steps[1][0] <= 80, f"Staff steps {steps}")
    arrows = re.findall(r"(?m)^TECH_ARROW full=(\w+) launch=([\d.]+) hit=([\d.]+) slot=(\d+)", log)
    wanted_arrows = [("true", "21.0", "29.0", "3"), ("false", "27.0", "27.0", "2"),
                     ("true", "27.0", "19.0", "3")]
    if extra.exists():
        wanted_arrows.append(("true", "34.0", "34.0", "2"))
    check(arrows == wanted_arrows, f"Shot distance or swap {arrows}")
    hits = re.findall(r"(?m)^TECH_BULLET id=([\w-]+) tick=(\d+)", log)
    if guns:
        times = [int(tick) for tick in dict(hits).values()]
        check(len(hits) > len(times) == 7 and times[3] - times[2] > 20 and times[-1] - times[3] <= 20,
              f"Shot grouping {hits}")
    else:
        check(not hits, "Unexpected gun")
    world = base / "saves" / ("absmod-technique-" + base.name)
    record, = (world / "advancements").glob("*.json")
    progress = read_table(record)
    team, = (world / "ftbquests").glob("*.snbt")
    saved = read_table(team)
    for i, name in enumerate(("blade", "bow", "staff", "gun", "complete")):
        wanted = guns or name != "gun"
        key = "absmod:progression/technique/" + name
        check(progress.get(key, {}).get("done", False) == wanted, "Missing personal " + name)
        quest = f"{0x56D0715C11000064 + i:X}"
        task = f"{0x56D0715C22000064 + i:X}"
        check(saved["task_progress"].get(task, 0) == int(wanted) and
              all((saved["completed"].get(key, 0) > 0) == wanted for key in (quest, task)), "FTB " + name)
    if extra.exists():
        lang = read_table(extra)["lang"]
        states = re.findall(r"(?m)^ENCORE_STATE replay=(\w+) personal=(\d+) ftb=(\d+) active=(\d+)", log)
        check(states == [("false", "53", "53", str(int(guns))), ("true", "63", "63", str(1+int(guns)))],
              "Extra trace " + str(states))
        check(re.findall(r"(?m)^ENCORE_SCORE bow count=(\d+) best=(\d+)", log) == [("1", "27"), ("2", "34")],
              "Replay did not improve the first score")
        journal = re.findall(r"(?m)^TECH_JOURNAL_PASS pages=8 maxLines=(\d+) links=14 shots=8 mask=63 active=\d+ locale=(\w+)", log)
        check(len(journal) == 1 and journal[0][1] == lang and 0 < int(journal[0][0]) <= 14, "Missing journal")
        for i, name in enumerate(("start", "repeat", "blade", "bow", "staff", "relay")):
            check(progress.get("absmod:progression/technique_encore/" + name, {}).get("done"), "No stamp " + name)
            quest, task = (f"{start + i:X}" for start in (0x56D0715C11000087, 0x56D0715C22000087))
            check(saved["task_progress"].get(task) == 1 and
                  all(saved["completed"].get(key, 0) > 0 for key in (task, quest)), "Additional FTB " + name)
        print("ENCORE_SAVED", base.name, states, journal, flush=True)
    print("TECHNIQUE_SAVED", base.name, f"guns={guns} frames={len(frames)} checks={len(checkpoints)}"
          f" bullet_parts={len(hits)} trials={4 if guns else 3} complete=1", flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path)
    parser.add_argument("--without-guns", action="store_true", help="Omit only the isolated TaCZ copy at runtime")
    parser.add_argument("--compile-only", action="store_true")
    parser.add_argument("--encore", action="store_true", help="Repeat the bow trial and read the personal score book")
    parser.add_argument("--lang", choices=("zh_cn", "en_us"), default="zh_cn")
    parser.add_argument("--verify", help="Recheck a closed session without starting Minecraft")
    parser.add_argument("--timeout", type=int, default=450)
    args = parser.parse_args()
    run.TESTS = run.ROOT / "build/forge18"
    root = run.TESTS / "technique"
    if args.verify:
        if not re.fullmatch(r"[0-9]{13}", args.verify):
            parser.error("Expected a numeric field session")
        verify(root / args.verify, args.jar)
        return
    stamp = str(time.time_ns() // 1_000_000)
    base = root / stamp
    libs, classes, resources = run.prepare("technique", base, args.jar)
    if args.compile_only:
        return
    if args.without_guns:
        # The shared builder compiles the optional adapter against the full local classpath.
        # Only park the new, isolated copy, never a file in the source instance.
        tacz, = (base / "mods").glob("tacz-*.jar")
        if tacz.resolve().parent != (base / "mods").resolve():
            raise ValueError("Unexpected linked dependency")
        manifest = json.loads(run.read(base / "profile.json"))
        if manifest.pop(tacz.name) != run.digest(tacz):
            raise ValueError("Unexpected TaCZ package")
        tacz.rename(base / (tacz.name + ".disabled"))
        run.write(base / "profile.json", json.dumps(manifest, indent=2) + "\n")
    if args.encore:
        run.write(base / "encore.json", json.dumps({"lang": args.lang}))
    options = run.read(base / "options.txt").replace("lang:zh_cn", "lang:" + args.lang)
    run.write(base / "options.txt", options + ("guiScale:3\n" if args.encore else "guiScale:2\n"))
    code, log = run.launch_client(base, libs, classes, resources,
                                  ["-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8",
                                   f"-Dabsmod.encore={str(args.encore).lower()}",
                                   f"-Dabsmod.techniqueField=absmod-technique-{stamp}",
                                   f"-Dabsmod.techniqueGuns={str(not args.without_guns).lower()}"], args.timeout)
    for line in log.splitlines():
        if re.match(r"FIELD_(PASS|FAIL)|TECH_|ENCORE_", line):
            print(line, flush=True)
    if code or "FIELD_FAIL" in log:
        raise SystemExit(f"Test failed, inspect {base / 'qa.log'}")
    verify(base, args.jar)


if __name__ == "__main__":
    main()
