"""Exercise invalid samples, rebinding, a cold restart and death in a fresh isolated 1.21.1 survival world."""
import argparse
import gzip
import io
import json
from pathlib import Path
import re
import shutil
import time
from uuid import UUID

import run
from verify import check


BASE = run.ROOT / "build/season45/recovery"
TRIALS = ("EMPTY", "PLACED", "PLAIN", "WEAK", "CLONED", "BIND", "REPEAT", "DUPLICATE", "OTHER", "PROTECTED", "SWITCH")
SLOTS = (-1, -1, -1, -1, -1, 40, 40, -2, 31, 31, 40)
MARKS = (0, 0, 0, 0, 0, 1, 1, 1, 1, 1, 3)


def saved_trip(path):
    """Read the small version-one row in the actual compressed player save without loading game classes."""
    raw = gzip.decompress(path.read_bytes())
    key = b"absmod:homecoming"
    start = b"\x0a" + len(key).to_bytes(2, "big") + key
    check(raw.count(start) == 1, "Missing or duplicate Homecoming row")
    source = io.BytesIO(raw.partition(start)[2])

    def read(size):
        data = source.read(size)
        check(len(data) == size, "Truncated Homecoming row")
        return data

    def number(size):
        return int.from_bytes(read(size), "big", signed=True)

    def string():
        return read(int.from_bytes(read(2), "big")).decode("utf-8")

    result = {}
    while tag := read(1)[0]:
        name = string()
        check(name not in result and tag in (3, 4, 8, 11), f"Unexpected NBT field {name}")
        if tag == 11:
            check(number(4) == 4, "Invalid UUID length")
            result[name] = str(UUID(bytes=read(16)))
        else:
            result[name] = string() if tag == 8 else number(4 if tag == 3 else 8)
    return result


def inspect_world(base, expected):
    player, = (base / "playerdata").glob("*.dat")
    check(player.stem == expected["owner"] and saved_trip(player) == expected, "Unexpected saved owner or ledger")
    personal = json.loads(run.read(base / "advancements" / (player.stem + ".json")))
    goals = {k.rsplit("/", 1)[-1]: v for k, v in personal.items() if k.startswith("absmod:progression/homecoming/")}
    check(set(goals) == {"sample", "deep"} and all(v["done"] and set(v["criteria"]) == {"complete"}
          for v in goals.values()), "Unexpected Homecoming advancements")
    return goals


def records(log, kind):
    result = []
    for line in log.splitlines():
        if line.startswith("RECOVERY_" + kind + " "):
            _, label, *fields = line.split()
            result.append((label, dict(pair.split("=", 1) for pair in fields)))
    return result


def verify(base, jar):
    profile = json.loads(run.read(base / "profile.json"))
    check(profile == {p.name: run.digest(p) for p in sorted((base / "mods").glob("*.jar"))}
          and profile.get(jar.name) == run.digest(jar), "Profile differs from the tested candidate")
    world = base / "saves" / ("absmod-recovery-" + base.name)
    owner, first, rebound = None, None, None
    positions, times = [], []
    for phase in ("initial", "reopen"):
        cold = phase == "reopen"
        log = run.read(base / (phase + ".log"))
        check("RECOVERY_FAIL" not in log and re.findall(r"(?m)^RECOVERY_PASS reopen=(\w+)$", log) == [str(cold).lower()],
              f"Incomplete recovery session {phase}")
        grants = re.findall(r"(?m)^RECOVERY_GRANT (\w+)$", log)
        check(grants == ([] if cold else ["sample", "deep"]), "Missing or repeated advancement " + phase)
        check(log.count("RECOVERY_DEATH dropped=1 keepInventory=false") == int(cold), "Unobserved death")
        trials = ("COLD_AGAIN",) if cold else TRIALS
        breaks = records(log, "BREAK")
        check(tuple(label for label, _ in breaks) == trials, "Wrong break sequence")
        for label, fields in breaks:
            expected = dict(natural=label != "PLACED", deep=label in TRIALS[6:],
                            sneak=label in ("REPEAT", "PROTECTED", "SWITCH", "COLD_AGAIN"),
                            silk=label in ("EMPTY", "BIND"))
            pos = fields.pop("pos")
            check(re.fullmatch(r"-?\d+,-?\d+,-?\d+", pos) and (pos in positions) == (label == "PLACED")
                  and fields == {k: str(v).lower() for k, v in expected.items()}, f"Unexpected vein {label}")
            positions.append(pos)
        states = records(log, "STATE")
        labels = ("reopened", "COLD_AGAIN", "before_death", "after_death", "saved") if cold else ("fresh", *TRIALS, "saved")
        slots = (40, 40, 40, -1, -1) if cold else (-1, *SLOTS, 40)
        marks = (3,) * 5 if cold else (0, *MARKS, 3)
        check(tuple(label for label, _ in states) == labels, "Unexpected state sequence")
        for (label, row), slot, mask in zip(states, slots, marks, strict=True):
            owner = owner or str(UUID(row["owner"]))
            check(row["owner"] == owner and int(row["stage"]) == int(mask > 0)
                  and int(row["slot"]) == slot and int(row["marks"]) == mask, f"Unexpected status {label}")
            times.append(int(row["time"]))
            if not mask:
                check(row["weapon"] == "null" and row["round"] == "-" and row["start"] == "-1", "False start")
                continue
            active = dict(round=str(UUID(row["round"])), weapon=str(UUID(row["weapon"])), started=int(row["start"]))
            if label == "BIND":
                first = active
            if label == "SWITCH":
                rebound = active
                check(first["round"] != rebound["round"] and first["weapon"] != rebound["weapon"]
                      and first["started"] < rebound["started"], "Rebinding did not change the ticket")
            check(active == (first if mask == 1 else rebound) and active["started"] <= times[-1],
                  "Trip was lost or silently replaced " + label)
    check(times == sorted(times) and times[-1] > times[-6], "World clock did not survive restart")
    expected = dict(owner=owner, version=1, completions=0, best=0, last=0, role="bow", **rebound)
    check(inspect_world(base / "initial", expected) == inspect_world(world, expected), "Personal stamp changed")
    print(f"RECOVERY_OK {base.name} breaks={len(positions)} generated={len(set(positions))} "
          f"cold_restart=1 dropped=1 grants=2 candidate={profile[jar.name]}", flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path, required=True)
    parser.add_argument("--timeout", type=int, default=420)
    mode = parser.add_mutually_exclusive_group()
    mode.add_argument("--compile-only", action="store_true")
    mode.add_argument("--verify", help="Recheck an existing 13-digit recovery session without launching a game")
    args = parser.parse_args()
    if args.verify:
        check(re.fullmatch(r"[0-9]{13}", args.verify), "Expected a numeric session")
        base = BASE / args.verify
        check(base.resolve() == base, "Linked verification profile")
        verify(base, args.jar)
        return
    run.TESTS = BASE
    base = BASE / str(time.time_ns() // 1_000_000)
    check(base.resolve() == base and not base.exists(), "Expected a fresh recovery folder")
    libs, classes, resources = run.prepare("homecomingrecovery", base, args.jar)
    if args.compile_only:
        return
    name = "absmod-recovery-" + base.name
    world = base / "saves" / name
    run.write(base / "options.txt", run.read(base / "options.txt") + "guiScale:3\nautoJump:false\ngamma:1.0\n")
    for phase in ("initial", "reopen"):
        props = ["-Dstdout.encoding=UTF-8", "-Dstderr.encoding=UTF-8", "-Dabsmod.recoveryField=" + name,
                 "-Dabsmod.recoveryReopen=" + str(phase == "reopen").lower()]
        code, log = run.launch_client(base, libs, classes, resources, props, args.timeout)
        shutil.copy2(base / "qa.log", base / (phase + ".log"))
        shutil.copy2(base / "launch.args", base / (phase + ".args"))
        for line in log.splitlines():
            if line.startswith("RECOVERY_"):
                print(line, flush=True)
        check(code == 0 and "RECOVERY_FAIL" not in log and "RECOVERY_PASS" in log, f"See {base / 'qa.log'}")
        if phase == "initial":
            for part in ("advancements", "playerdata"):
                shutil.copytree(world / part, base / "initial" / part)
    verify(base, args.jar)


if __name__ == "__main__":
    main()
