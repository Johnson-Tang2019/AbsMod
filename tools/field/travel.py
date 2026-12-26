"""Exercise held blade input across worlds and two same-slot swords in a disposable loopback game."""

import argparse
import json
from pathlib import Path
import re
import socket
import time

from blade import BASE, DUELIST, VIEWER, check_capture, check_delay, log, monitor, require, stage
from shader_profile import PROFILES, active_pack, verify as verify_shader
import run


def validate(base, plan):
    manifest = json.loads(run.read(base / "profile.json"))
    server = log(base, "server")
    verify_shader(base / "server", "plain", manifest, server)
    require(f"BLADE_SERVER_PASS travel hits=3 wear=2/1 retained=2 session={base.name}" in server and "BLADE_FAIL " not in server, "Missing server checks")
    hits = re.findall(r"(?m)^TRAVEL_HIT stage=(\d+) tick=(\d+) damage=([\d.]+) world=(\S+)$", server)
    require([s for s, *_ in hits] == ["1", "3", "5"] and all(float(row[2]) > 0 for row in hits)
            and [r[3] for r in hits] == ["minecraft:overworld", "minecraft:the_nether", "minecraft:overworld"],
            "Missing or additional damage after transfer")
    ids = re.findall(r"AbsMod blade attack .*?attackId=(\S+).*?primaryHit=(\w+)", server)
    require(len(ids) == 3 and len(set(ids)) == 3 and all(hit == "true" for _, hit in ids), "Unexpected strikes")
    epochs = re.findall(r"AbsMod blade attack .*?tick=(\d+) .*?epoch=(\d+) stage=9 .*?stacksBefore=0 stacksAfter=1", server)
    require(epochs == [(r[1], str(i + 1)) for i, r in enumerate(hits)], "Reused combo or incorrect attack epoch")
    results = {"attacks": [uid for uid, _ in ids], "hits": [list(row) for row in hits], "clients": {},
               "delay": {"server": check_delay(server, plan, [DUELIST, VIEWER], ["START"])}}
    for name, mode in plan["profiles"].items():
        client = log(base, name)
        verify_shader(base / name, mode, manifest, client)
        require("BLADE_FAIL" not in client and "Error executing task on Client" not in client,
                f"Travel failed on {name}")
        results["delay"][name] = check_delay(client, plan, [name], ["START"])
        owner = name == DUELIST
        expected = [1, 3, 5] if owner else [1, 5]
        rows = re.findall(r"(?m)^TRAVEL_ACK stage=(\d+) id=(\S+) world=(\S+) slot=(-?\d+) history=(\S+) soul=(\S+)$", client)
        require([int(r[0]) for r in rows] == expected, f"Wrong world confirmations on {name}")
        for phase, uid, level, slot, history, soul in rows:
            require(uid == ids[int(phase) // 2][0] and int(slot) == (0 if owner else -1), "Unexpected attack or slot")
            require(level == ("minecraft:the_nether" if phase == "3" else "minecraft:overworld"), "Wrong world")
        require(rows[0][4] != rows[-1][4] and rows[0][5] != rows[-1][5], "Same identity on replacement blade")
        if owner:
            require(rows[0][4:] == rows[1][4:], "First blade lost its history after transfer")
            for phase, world in ((2, "the_nether"), (4, "overworld")):
                prefix = f"TRAVEL_INPUT stage={phase} world=minecraft:{world} held=true key="
                resume = f"TRAVEL_INPUT stage={phase + 1} world=minecraft:{world} held="
                cleared = client.find(prefix + "false focus=true screen=ReceivingLevelScreen")
                restored = client.find(prefix + "true focus=true screen=none overlay=false control=true")
                released = client.find(resume + "false key=false focus=true screen=none")
                pressed = client.find(resume + "true key=true focus=true screen=none")
                require(0 <= cleared < restored < released < pressed, f"Incomplete held-input sequence at {phase}")
        else:
            require([row[4:] for row in rows] == [tuple(row[4:]) for row in results["clients"][DUELIST]["acks"][::2]],
                    "Observer did not see the two real swords")
        ready = re.findall(r"(?m)^TRAVEL_READY stage=(\d+) level=(\S+) frames=(\d+) held=(\d+) pack=(\S+)$", client)
        require([i for i, *_ in ready] == ["0", "2", "4"], "Missing transfer checks")
        for phase, level, frames, held, pack in ready:
            require(level == ("minecraft:the_nether" if owner and phase == "2" else "minecraft:overworld")
                    and int(frames) >= 12 and pack == active_pack(mode), f"Unexpected world, frames or shader {name}")
            require(int(held) >= 34 if owner and phase != "0" else int(held) == 0, f"Unexpected held keys on {name}")
        swings = re.findall(r"(?m)^TRAVEL_SWING stage=(\d+) frames=(\d+)$", client)
        require([int(i) for i, _ in swings] == [1, 3, 5] and
                [int(i) for i, count in swings if int(count)] == expected, "Visible swing count changed")
        shots = [f"travel-{i}-rest.png" for i in (0, 2, 4)] + [f"travel-{i}-swing.png" for i in expected]
        require(f"TRAVEL_CLIENT_PASS attacks={len(expected)} shots={len(shots)}" in client, "Incomplete capture")
        folder = base / name / "screenshots"
        require(sorted(f.name for f in folder.glob("*.png")) == sorted(shots), f"Missing PNG on {name}")
        require(all(check_capture(folder / file) == [1080, 660] for file in shots), f"Bad capture on {name}")
        results["clients"][name] = {"acks": [list(r) for r in rows], "transfers": [list(r) for r in ready],
                                    "swings": [list(r) for r in swings], "photos": {f: run.digest(folder / f) for f in shots}}
        print("TRAVEL_PASS", name, "idle", [r[2] for r in ready], "active", swings, "captures", len(shots), flush=True)
    return results


def main():
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("profile", nargs="?", choices=PROFILES, default="plain")
    cli.add_argument("--viewer", choices=PROFILES, default="plain")
    cli.add_argument("--jar", type=Path)
    cli.add_argument("--one-way-ms", type=int, choices=[0, 25, 50, 75, 100], default=0)
    cli.add_argument("--verify", metavar="ID")
    cli.add_argument("--timeout", type=int, default=600)
    parent = BASE / "travel"
    args = cli.parse_args()
    if args.verify:
        if not re.fullmatch("[0-9]{13}", args.verify):
            cli.error("Invalid session")
        base = parent / args.verify
        plan = json.loads(run.read(base / "plan.json"))
        previous = json.loads(run.read(base / "summary.json"))
        require(previous.pop("exits") == {"server": 0, DUELIST: 0, VIEWER: 0}, "Abnormal exit")
        require(previous == validate(base, plan), "Trace or image changed")
        return
    base = parent / str(time.time_ns() // 1_000_000)
    _, classes, resources = run.prepare("travel", base, args.jar)
    with socket.socket() as listener:
        listener.bind(("127.0.0.1", 0))
        port = listener.getsockname()[1]
    plan = {"profiles": {DUELIST: args.profile, VIEWER: args.viewer}, "port": port, "legacy": False, "fps": 60,
            "oneWayMillis": args.one_way_ms, "defaultKeys": False, "windupCheck": False,
            "sweepCheck": False, "heavyFirst": False}
    run.write(base / "plan.json", json.dumps(plan, indent=2) + "\n")
    stage(base, "server", "plain", plan, classes, resources)
    for name, mode in plan["profiles"].items():
        stage(base, name, mode, plan, classes, resources)
    monitor(base, plan, args.timeout, validate)


if __name__ == "__main__":
    main()
