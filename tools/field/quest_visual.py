"""Photograph localized FTB panels without awarding progress."""

import argparse
import json
from pathlib import Path
import re
import shutil
import time

import run
from verify import check, read_table
from quests.prepare_update import comparable


ORIGINAL = "4A 8D 8E 8F 90 91 92".split()
STEPS = ORIGINAL + "93 94 95 96 97 98".split()
LISTENING_GUARD = STEPS + "99 9A 9B 9C 9D 9E".split()
ALBUM = LISTENING_GUARD + "9F A0 A1 A2 A3 A4".split()
PICNIC = ["16"] + ALBUM
TREASURE = PICNIC + "A5 A6 A7 A8 A9 AA".split()
RANGED = TREASURE + "AB AC AD AE AF B0".split()
GUN_PRACTICE = RANGED + "B1 B2 B3 B4 B5 B6".split()
ORIGINAL_GEOLOGY = GUN_PRACTICE + "B7 B8 B9 BA BB BC".split()
GEOLOGY = ["01"] + ORIGINAL_GEOLOGY
RESERVE = GEOLOGY + "BD BE BF C0 C1 C2".split()
ORIGINAL_BOOKS = RESERVE + "C3 C4 C5 C6 C7 C8".split()
REVIEW = ORIGINAL_BOOKS[:3] + ["7B", "7C"] + ORIGINAL_BOOKS[3:]
HOMECOMING = ["00"] + REVIEW + "C9 CA CB CC CD CE D01 D02 D03".split()
CONTROLS = HOMECOMING[:2] + ["03", "16", "20", "1A0", "1A1", "1A2"] + HOMECOMING[3:]
DUELS = CONTROLS[:-3] + "CF D0 D1 D2".split() + CONTROLS[-3:]
ORCHARD = DUELS[:-3] + "D3 D4 D5 D6 D7 D8".split() + DUELS[-3:]
NETHER = ORCHARD[:-3] + "D9 DA DB DC DD DE".split() + ORCHARD[-3:]
TRAY = NETHER[:-3] + "4C DF E0 E1 E2 E3 E4".split() + NETHER[-3:]
IDS = TRAY[:-3] + ["1A3"] + TRAY[-3:]
SPECIAL = {
    "00": "5093C5A19DFEFCB0", "01": "2EE6DAB584A476BC", "1A0": "2C65ACFCEBE608D6",
    "1A1": "79667ABB4706871A", "1A2": "71E0E638CC9A9003", "1A3": "0D575533E7E4BE32",
    "D01": "3CA0000000000000", "D02": "1600000000000001", "D03": "3E60000000000000",
}
BASE = run.ROOT / "build/field/quest-visual"
QUESTS = run.ROOT / "quest-packs/ftb-1.21.1/config/ftbquests/quests"


def hashes(root):
    return {p.relative_to(root).as_posix(): run.digest(p) for p in sorted(root.rglob("*.snbt"))}


def session(stamp, workspace):
    """Also locate an earlier development capture without writing to it."""
    check(re.fullmatch(r"[0-9]{13}", stamp), "Expected a numeric field session")
    path = workspace / stamp
    if path.is_dir():
        check(path.resolve() == path, "Expected an isolated, unlinked field directory")
        return path
    check(workspace == BASE, f"Missing session {stamp} in {workspace}")
    matches = list((run.ROOT / "build").glob(f"*/quest-visual-stage/instances/{stamp}"))
    check(len(matches) == 1 and matches[0].is_dir(), f"Missing or ambiguous session {stamp}")
    return matches[0]


def panel_ids(pack):
    ids = [quest["id"] for file in sorted((pack / "chapters").glob("*.snbt"))
           for quest in read_table(file)["quests"]]
    check(all(re.fullmatch("[0-9A-F]{16}", key) for key in ids)
          and len(ids) == len(set(ids)) and {quest_id(tag) for tag in IDS} <= set(ids),
          "Expected a complete export with all original panel IDs")
    return ids


def quest_id(tag):
    if re.fullmatch("[0-9A-F]{16}", tag):
        return tag
    return SPECIAL.get(tag, "56D0715C110000" + tag)


def verify_targets(log, original, ids):
    """Match live entity, item, advancement and prerequisite checks to the input pack."""
    chapters = [read_table(p) for p in sorted((original / "chapters").glob("*.snbt"))]
    quests = {q["id"]: (chapter["id"], q) for chapter in chapters for q in chapter["quests"]}
    check(len(quests) == sum(len(c["quests"]) for c in chapters), "Duplicate quest ID")
    expected = []
    for label in ids:
        chapter, quest = quests[quest_id(label)]
        targets = []
        for task in quest["tasks"]:
            if task["type"] == "item":
                targets.append(f"{task['item']['id']}*{task.get('count', 1)}")
            elif task["type"] == "dimension":
                targets.append(task["dimension"])
            elif task["type"] == "kill":
                targets.append(f"{task['entity']}*{task['value']}")
            else:
                targets.append(f"{task['advancement']}/{task.get('criterion', '')}")
        expected.append(f"QUEST_TARGET {label} {chapter} {quest['id']} {','.join(targets)} "
                        f"deps={len(quest.get('dependencies', []))} mode={quest.get('dependency_requirement', '')}")
    actual = [line for line in log.splitlines() if line.startswith("QUEST_TARGET ")]
    check(len(actual) == len(ids), "Missing or duplicate synchronized targets")
    for received, wanted in zip(actual, expected):
        check(received == wanted, f"Different synchronized goals. Received {received}, expected {wanted}")


def verify_pack(root, original, locale):
    files = root / "config/ftbquests/quests"
    snapshot = read_table(root / "quests.json")
    check(hashes(original) == snapshot, "Source quest pack differs from pre-launch capture")
    # FTB adds default groups/settings and reserializes chapter SNBT when saving.
    after = hashes(files)
    check(set(after) - set(snapshot) <= {"data.snbt", "chapter_groups.snbt"}
          and set(snapshot) <= set(after), "Unexpected quest files after saving")
    for rel, digest in snapshot.items():
        if rel.startswith("chapters/"):
            check(comparable(read_table(original / rel)) == comparable(read_table(files / rel)),
                  "Changed chapter, task, reward or prerequisite in " + rel)
        else:
            check(after[rel] == digest, "Changed quest file " + rel)
    return read_table(files / f"lang/{locale}.snbt"), snapshot[f"lang/{locale}.snbt"]


def verify_text(log, lang, locale, ids, *, exhaustive=False):
    scrolls = []
    fixed = {quest_id(tag) for tag in IDS}
    check(re.findall(r"(?m)^QUEST_VISUAL_PASS panels=(\d+)$", log) == [str(len(ids))]
          and "QUEST_VISUAL_FAIL" not in log, "Missing successful FTB exit")
    check(re.findall(r"(?m)^QUEST_PHOTO quest-(\w+)$", log) == ids, "Bad screenshot order")
    check(f"received translation table {locale} (with {len(lang)} entries)" in log, "FTB locale mismatch")
    details = re.findall(r"(?m)^QUEST_VIEW (\w+) gui=(\d+)x(\d+) box=(\d+)x(\d+) "
                         r"body=(\d+)x(\d+) content=(\d+) name=(.*)$", log)
    check([row[0] for row in details] == ids, "Incomplete or duplicate FTB panel measurements")
    for tag, *sizes, title in details:
        key = "quest." + quest_id(tag)
        check(title == lang[key + ".title"], "Different title for " + tag)
        lines = re.findall(r"(?m)^QUEST_LINE " + tag + " (.*)$", log)
        expected = lang[key + ".quest_desc"]
        if exhaustive:
            expected = [s.replace("\\", "\\\\").replace("\n", "\\n").replace("\r", "\\r") for s in expected]
        check(lines and lines == expected, "Different description for " + tag)
        gui_w, gui_h, box_w, box_h, body_w, body_h, used = map(int, sizes)
        check(0 < body_w <= box_w <= gui_w and 0 < body_h <= box_h <= gui_h and used > 0,
              "Invalid content bounds on " + tag)
        if used > body_h:
            check(exhaustive and tag not in fixed, "Content needs scrolling on " + tag)
            scrolls.append((tag, str(used - body_h)))
        print("QUEST_VISUAL_PANEL", tag, "rows", len(lines), "fits" if used <= body_h else "scrolled",
              used, "/", body_h, title)
    if exhaustive:
        check(re.findall(r"(?m)^QUEST_SCROLL quest-(\w+) start=0 end=(\d+)$", log) == scrolls,
              "Incomplete scroll measurements")
    return [tag for tag, _ in scrolls]


def verify_progress(root):
    world = root / "saves" / ("absmod-quest-visual-" + root.name)
    flags, = (world / "advancements").glob("*.json")
    check(not any(key.startswith(("absmod:progression/", "abyssredemptiondaomod:join_sect"))
                  for key in read_table(flags)), "Triggered gameplay advancement")
    team, = (world / "ftbquests").glob("*.snbt")
    data = read_table(team)
    for key in ("task_progress", "started", "completed", "claimed_rewards"):
        check(data.get(key) == {}, "Unexpected FTB progress " + key)


def verify(root, jar, original, *, reviewing, expected_locale=None, wide=False, all_panels=False):
    files = read_table(root / "profile.json")
    check({f.name: run.digest(f) for f in (root / "mods").glob("*.jar")} == files, "Changed profile")
    installed, = (root / "mods").glob("absmod-neoforge-*.jar")
    if jar is not None:
        check(run.digest(jar) == files[installed.name], "Different packaged mod")
    ids = ORIGINAL if reviewing and installed.name.startswith("absmod-neoforge-0.30.") else IDS
    if reviewing and installed.name.startswith("absmod-neoforge-0.31."):
        ids = STEPS
    if reviewing and installed.name.startswith("absmod-neoforge-0.32."):
        ids = LISTENING_GUARD
    if reviewing and installed.name.startswith("absmod-neoforge-0.33."):
        ids = ALBUM
    if reviewing and installed.name.startswith("absmod-neoforge-0.34."):
        ids = PICNIC
    if reviewing and installed.name.startswith("absmod-neoforge-0.35."):
        ids = TREASURE
    if reviewing and installed.name.startswith("absmod-neoforge-0.36."):
        ids = RANGED
    if reviewing and installed.name.startswith("absmod-neoforge-0.37."):
        ids = GUN_PRACTICE
    if reviewing and installed.name.startswith("absmod-neoforge-0.38."):
        ids = ORIGINAL_GEOLOGY
    if reviewing and installed.name.startswith("absmod-neoforge-0.39."):
        ids = GEOLOGY
    if reviewing and installed.name.startswith(("absmod-neoforge-0.40.", "absmod-neoforge-0.41.")):
        ids = RESERVE
    if reviewing and installed.name.startswith("absmod-neoforge-0.42."):
        ids = ORIGINAL_BOOKS
    if reviewing and installed.name.startswith(("absmod-neoforge-0.43.", "absmod-neoforge-0.44.")):
        ids = REVIEW
    if reviewing and installed.name.startswith("absmod-neoforge-0.45."):
        ids = HOMECOMING
    if reviewing and installed.name.startswith("absmod-neoforge-0.46."):
        ids = CONTROLS
    if reviewing and installed.name.startswith("absmod-neoforge-0.47."):
        ids = DUELS
    if reviewing and installed.name.startswith("absmod-neoforge-0.48."):
        ids = ORCHARD
    if reviewing and installed.name.startswith("absmod-neoforge-0.49."):
        ids = NETHER
    locale, = re.findall(r"(?m)^lang:(en_us|zh_cn)$", run.read(root / "options.txt"))
    check(expected_locale is None or locale == expected_locale,
          f"Expected language {expected_locale}, found {locale} in {root.name}")
    lang, sha = verify_pack(root, original, locale)
    log = run.read(root / "qa.log")
    # The first 0.50 capture had 103 panels, before the First Paw Imprint text revision.
    if reviewing and installed.name.startswith("absmod-neoforge-0.50.") and sha in {
        "668bdec0767dd1e5de04595ba0c446ac64f67b708f29f6af31e8f2329a1c5a47",
        "12d0c2dfc13f07874bf78c504591849c39cf4387e21b32f28102a1310e4016c0",
    }:
        ids = TRAY
    panel_file = root / "all-panels.txt"
    # The first complete run embedded its ordered IDs in the client test class.
    exhaustive = panel_file.is_file() or (root / "bottom.json").is_file()
    check(not all_panels or exhaustive, "Expected all panels, found a selected capture")
    if exhaustive:
        ids = panel_ids(original)
        if panel_file.is_file() or "-Dabsmod.questAll=true" in run.read(root / "launch.args"):
            check(panel_file.is_file() and run.read(panel_file).splitlines() == ids, "Changed list of panels")
    bottoms = verify_text(log, lang, locale, ids, exhaustive=exhaustive)
    if exhaustive or ids in (HOMECOMING, CONTROLS, DUELS, ORCHARD, NETHER, TRAY, IDS):
        verify_targets(log, original, ids)
    verify_progress(root)
    photos = sorted((root / "screenshots").glob("*.png"))
    # The live order is checked against QUEST_PHOTO above. Special IDs sort differently on disk.
    expected = sorted("quest-" + tag for tag in ids)
    check([p.stem for p in photos] == expected, "Missing or unexpected FTB screenshots")
    tails = sorted((root / "bottom/screenshots").glob("*.png")) if exhaustive else []
    check([p.stem for p in tails] == sorted("quest-" + tag for tag in bottoms), "Incomplete bottom images")
    for p in photos + tails:
        raw = p.read_bytes()
        if wide:
            check((int.from_bytes(raw[16:20], "big"), int.from_bytes(raw[20:24], "big")) == (1650, 1050),
                  "Expected a wide 1650x1050 screenshot in " + p.name)
        check(raw.startswith(b"\x89PNG\r\n\x1a\n") and raw.endswith(b"IEND\xae\x42\x60\x82")
              and len(raw) > 5000, "Incomplete image " + p.name)
    catalog = {p.name: run.digest(p) for p in photos}
    tail_hashes = {p.name: run.digest(p) for p in tails}
    check(len(set(catalog.values()) | set(tail_hashes.values())) == len(ids) + len(bottoms), "Repeated image")
    if exhaustive:
        if reviewing:
            check(read_table(root / "bottom.json") == tail_hashes, "Changed bottom screenshots")
        else:
            with (root / "bottom.json").open("x", encoding="utf-8") as out:
                json.dump(tail_hashes, out, indent=2)
                out.write("\n")
        print("QUEST_ALL_PANELS", root.name, "scrolls=" + str(len(bottoms)))
    if reviewing:
        check(read_table(root / "images.json") == catalog, "Changed screenshots")
    else:
        with (root / "images.json").open("x", encoding="utf-8") as out:
            json.dump(catalog, out, indent=2)
            out.write("\n")
    print("QUEST_VISUAL_VERIFIED", root.name, "jar=" + files[installed.name][:12],
          "panels=" + str(len(ids)), locale + "=" + str(len(lang)), "lang_sha=" + sha, flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path, help="Packaged candidate or expected JAR for a closed run")
    parser.add_argument("--quests", type=Path, help="Exported FTB quests directory to use or compare")
    parser.add_argument("--workspace", type=Path, default=BASE.parent,
                        help="Parent of the quest-visual directory under build/")
    parser.add_argument("--lang", choices=("zh_cn", "en_us"),
                        help="Expected language (default: zh_cn for a new run, recorded language for --verify)")
    parser.add_argument("--wide", action="store_true", help="Use 1650x1050 instead of 1320x816 at GUI scale 3")
    parser.add_argument("--all-panels", action="store_true",
                        help="Open the full export, checking scrolls on additional long panels")
    parser.add_argument("--timeout", type=int)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--compile-only", action="store_true")
    mode.add_argument("--verify", metavar="SESSION", help="Check an existing capture without starting Minecraft")
    args = parser.parse_args()
    workspace = (args.workspace / "quest-visual").resolve()
    check(run.ROOT / "build" in workspace.parents and workspace.name == "quest-visual",
          "Expected an isolated workspace under build/")
    if args.verify:
        root = session(args.verify, workspace)
        source = args.quests or root / "original-quests"
        if args.quests is None and not source.is_dir() and root.parent != workspace:
            source = root.parents[1] / "original-quests"
        verify(root, args.jar, source, reviewing=True, expected_locale=args.lang,
               wide=args.wide, all_panels=args.all_panels)
        return

    args.lang = args.lang or "zh_cn"
    source = (args.quests or QUESTS).resolve()
    check((source / "lang/zh_cn.snbt").is_file() and (source / "chapters/absmod_progression.snbt").is_file(),
          "Missing FTB export")
    base = workspace / str(time.time_ns() // 1_000_000)
    previous = run.TESTS
    try:
        run.TESTS = workspace
        lib, classes, cfg = run.prepare("questvisual", base, args.jar, quests_from=source, private_window=True)
    finally:
        run.TESTS = previous
    if args.compile_only:
        return
    # Keep a copy of the original export for closed-session verification across updates.
    original = base / "original-quests"
    shutil.copytree(base / "config/ftbquests/quests", original)
    snapshot = hashes(original)
    check(snapshot == hashes(source), "Different FTB copy")
    run.write(base / "quests.json", json.dumps(snapshot, indent=2) + "\n")
    print("QUEST_VISUAL_PACK", snapshot[f"lang/{args.lang}.snbt"], flush=True)
    run.write(base / "options.txt", run.read(base / "options.txt").replace("lang:zh_cn", "lang:" + args.lang) + "guiScale:3\n")
    props = ["-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8",
             run.quote("-Dabsmod.questRoot=" + str(workspace)),
             "-Dabsmod.questVisual=absmod-quest-visual-" + base.name, "-Dabsmod.questLanguage=" + args.lang]
    if args.wide:
        props.append("-Dabsmod.questWide=true")
    if args.all_panels:
        props.append("-Dabsmod.questAll=true")
        run.write(base / "all-panels.txt", "\n".join(panel_ids(original)) + "\n")
    timeout = args.timeout if args.timeout is not None else (1150 if args.all_panels else 340)
    code, log = run.launch_client(base, lib, classes, cfg, props, timeout)
    for line in log.splitlines():
        if line.startswith("QUEST_"):
            print(line, flush=True)
    if code:
        raise SystemExit(f"Game failed, inspect {base / 'qa.log'}")
    verify(base, args.jar, original, reviewing=False, expected_locale=args.lang,
           wide=args.wide, all_panels=args.all_panels)


if __name__ == "__main__":
    main()
