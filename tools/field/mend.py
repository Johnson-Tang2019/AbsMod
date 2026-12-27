"""Compare an unbroken hold and an actual Mending pickup in one fresh 1.21.1 client."""
import argparse
import json
from pathlib import Path
import re
import time
from uuid import UUID

from PIL import Image

import run
from ore_mining import java_tools
from reserve import read_player
from verify import check, read_table


BASE = run.ROOT / "build/season41/mend"


def audit(base, args):
    legacy = args.expect_interrupt
    trial = 1 if legacy else 4
    total = 5 + trial
    text = run.read(base / "qa.log")
    check(read_table(base / "profile.json") == {p.name: run.digest(p) for p in (base / "mods").glob("*.jar")}
          and run.digest(base / "mods" / args.jar.name) == run.digest(args.jar), "Changed test dependencies")

    def rows(label, regex):
        prefix = "MEND_" + label + " "
        values = [re.fullmatch(regex, line[len(prefix):]) for line in text.splitlines() if line.startswith(prefix)]
        check(all(values), "Malformed " + label)
        return [m.groups() for m in values]

    flag = str(legacy).lower()
    check("MEND_FAIL" not in text, "Incomplete session")
    (photos,), = rows("PASS", rf"legacy={flag} hits={total} photos=(\d+)")
    (player,), = rows("START", rf"player=(\S+) legacy={flag}")
    eq = rows("EQUIP", r"blade=(\d) weapon=(\S+) wear=(\d+) tick=(\d+)")
    weapons = [UUID(x[1]) for x in eq]
    check(len(eq) == len(set(weapons)) == 3 and [(int(i), int(wear)) for i, _, wear, _ in eq]
          == [(0, 40), (1, 40), (2, 30+trial)], "Expected three weapons differing by identity at swap")
    check(rows("DOWN", r"index=(\d) acks=(\d+)") == [("1", "0"), ("2", "4"), ("3", str(total-1))]
          and rows("UP", r"index=(\d) acks=(\d+)") == [("1", "4"), ("2", str(total-1)), ("3", str(total))],
          "Multiple presses or early release")
    trace = re.findall(r"AbsMod blade attack player=(\S+) tick=(\d+) attackId=(\S+) epoch=(\d+) stage=(\d+) "
                       r"speed=(\S+) primaryHit=(\w+) stacksBefore=(\d+) stacksAfter=(\d+)", text)
    acks = rows("ACK", r"id=(\S+) seq=(\d+) blade=(\S+) tick=(\d+) interval=(\S+) held=true")
    damage = rows("DAMAGE", r"blade=(\d+) n=(\d+) tick=(\d+) amount=(\S+) remaining=(\S+)")
    check(len(acks) == len(trace) == len(damage) == total == len({UUID(a[0]) for a in acks}),
          "Duplicate ID or unexplained attack")
    ticks = []
    offset = int(acks[0][3]) - int(trace[0][1])
    running = 0.
    for index, (sent, ack, hit) in enumerate(zip(trace, acks, damage)):
        blade = 0 if index < 4 else 1 if index < total - 1 else 2
        combo = index - (0, 4, total-1)[blade]
        speed = 1.6 * (1 + .01 * combo)
        amount = 7 * (1 + .03 * combo)
        running += amount
        tick = int(ack[3])
        ticks.append(tick)
        check(sent[0] == player and int(sent[1])+offset == tick and sent[2] == ack[0]
              and int(sent[3]) == blade+1 and sent[4] == "1" and abs(float(sent[5])-speed) < .0001
              and sent[6:] == ("true", str(combo), str(combo+1)), "Wrong epoch, combo or speed " + repr(sent))
        check(int(ack[1]) == index+1 and UUID(ack[2]) == weapons[blade]
              and abs(float(ack[4])-20/speed) < .0001, "Incorrect swing " + repr(ack))
        check((int(hit[0]), int(hit[1]), int(hit[2])) == (blade, index+1, tick)
              and abs(float(hit[3])-amount) < .001 and abs(float(hit[4])+running-100) < .001,
              "Damage drift " + repr(hit))
    # AttackCadence adds the press tick to the idle budget before spending the opener.
    # With 1.6 base and one percent per hit, the first four land at 0 / 12 / 24 / 36.
    for start, count in ((0, 4), (4, trial)):
        check([t - ticks[start] for t in ticks[start:start+count]] == [0, 12, 24, 36][:count],
              "Gap or extra action at " + str(ticks))
    (orb, created), = rows("ORB", r"uuid=(\S+) tick=(\d+)")
    (at, absorbed), = rows("PICKUP", r"tick=(\d+) uuid=(\S+) xp=5 wear=41")
    (synced,), = rows("SYNC", r"weapon=(\S+) wear=41->31 down=true acks=5")
    check(UUID(orb) == UUID(absorbed) and UUID(synced) == weapons[1]
          and ticks[4] <= int(created) <= int(at) < min(ticks[5], ticks[4]+13), "Pickup outside the attack interval")
    check(rows("SWAPPED", r"stillDown=32 acks=(\d+) weapon=(\S+)") == [(str(total-1), str(weapons[2]))]
          and [uid for uid, down in rows("STOP", r"id=(\S+) held=(true|false)") if down == "true"] == [acks[-2][0]]
          and ticks[-2] <= int(eq[2][3]) <= ticks[-1] - 30, "No clean swap inside the hold")
    summary = rows("CHECK", r"blade=(\d+) hits=(\d+) wear=(\d+) loss=(\S+) tick=(\d+)")
    expected = [(0, 4, 44), (1, 5, 31), (1, total-1, 30+trial), (2, total-1, 30+trial), (2, total, 31+trial)]
    check([(int(b), int(h), int(w)) for b, h, w, _, _ in summary] == expected and
          int(summary[2][4]) - int(at) >= 30 and int(summary[3][4]) - int(eq[2][3]) >= 30
          and abs(float(summary[-1][3])-running) < .001, "Unexpected wear, short hold or extra damage")
    playerdata = read_player(base / "saves" / ("absmod-mend-" + base.name) / "playerdata" / (player + ".dat"))
    bag = {s["Slot"]: s for s in playerdata["Inventory"]}
    check(len(bag) == len(playerdata["Inventory"]) == 3 and playerdata["XpTotal"] == 0, "Unexpected XP or items")
    for slot, uid, wear in zip((9, 10, 0), weapons, (44, 30+trial, 31+trial)):
        row = bag[slot]
        tags = row["components"]
        check(row["id"] == "absmod:meow_blade" and row["count"] == 1 and tags["minecraft:damage"] == wear
              and tags["minecraft:enchantments"]["levels"] == {"minecraft:mending": 1}
              and tags["absmod:weapon_mastery"] == {"id": uid.bytes, "rank": 2, "art": 1, "points": 0, "kills": 0}
              and not any("soul" in k for k in tags), "Wrong stored item " + str(slot))
    frames = [x[0] for x in rows("FRAME", r"(cut-\d+|repaired|replacement)")]
    check(len(set(frames)) == len(frames) == int(photos) and "repaired" in frames and "replacement" in frames
          and f"cut-{total}" in frames and (legacy or "cut-6" in frames), "Missing repair, follow-through or fresh swing")
    hashes = {}
    for name in frames:
        photo = base / "screenshots" / (name + ".png")
        with Image.open(photo) as image:
            check(image.size == (960, 720), "Unexpected viewport")
            image.verify()
        hashes[name] = run.digest(photo)
    if args.verify:
        check(read_table(base / "frames.json") == hashes, "Altered screenshot")
    else:
        run.write(base / "frames.json", json.dumps(hashes, indent=2) + "\n")
    label = "MEND_REPRODUCED" if legacy else "MEND_VERIFIED"
    print(label, base.name, "hits=", [4, trial, 1], "ticks=", ticks, "repair=41->31, loss=", round(running, 3),
          "frames=", len(hashes))


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path, required=True)
    parser.add_argument("--expect-interrupt", action="store_true", help="Negative control only for a known 0.40 build")
    parser.add_argument("--timeout", type=int, default=210)
    action = parser.add_mutually_exclusive_group()
    action.add_argument("--compile-only", action="store_true")
    action.add_argument("--verify")
    args = parser.parse_args()
    if args.expect_interrupt:
        check(args.jar.name.startswith("absmod-neoforge-0.40."), "Interruption is never a successful new build test")
    if args.verify:
        check(re.fullmatch(r"\d{13}", args.verify), "Unknown test profile")
        base = BASE / args.verify
        check(base.resolve() == base, "Linked profile")
    else:
        java_tools()
        run.TESTS = BASE
        base = BASE / str(time.time_ns() // 1_000_000)
        check(base.resolve() == base, "Linked profile")
        libs, classes, cfg = run.prepare("mend", base, args.jar)
        if args.compile_only:
            return
        run.write(base / "options.txt", run.read(base / "options.txt") + "guiScale:3\n")
        props = ["-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8", "-Dabsmod.mendField=absmod-mend-" + base.name,
                 "-Dabsmod.mendControl=" + str(args.expect_interrupt).lower()]
        code, log = run.launch_client(base, libs, classes, cfg, props, args.timeout)
        for line in log.splitlines():
            if line.startswith("MEND_"):
                print(line, flush=True)
        check(code == 0 and "MEND_FAIL" not in log, f"See {base / 'qa.log'}")
    audit(base, args)


if __name__ == "__main__":
    main()
