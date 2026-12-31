"""Run negative controls in memory on a previously sealed archive. No game process starts."""

from argparse import ArgumentParser
from copy import deepcopy
import re

from tray_party import folder
from tray_party_check import A, B, SIDES, audit_network, closed_bank, closed_player, overlay, verify, verify_timeline
from PIL import Image
from field_nbt import read_player
from spring_tray_check import first_chunk
from verify import check, read_table


def probe(base):
    result = verify(base)
    fixed = "fixedDelayMs" in result
    logs = {side: (base / side / "session.log").read_text(encoding="utf-8", errors="replace").splitlines()
            for side in SIDES}
    count = 0

    def reject(name, review, *inputs):
        nonlocal count
        try:
            review(*inputs)
        except ValueError:
            count += 1
        else:
            raise ValueError("Unexpectedly accepted " + name)

    def alter(side, prefix, field, value, review=None):
        changed = deepcopy(logs)
        rows = changed[side]
        pos = next(i for i, row in enumerate(rows) if row.startswith(prefix))
        rows[pos] = re.sub(r"\b" + field + r"=[^ ]+", field + "=" + value, rows[pos], count=1)
        check(rows[pos] != logs[side][pos], "Invalid probe " + field)
        if review is None:
            reject(prefix + " " + field, verify_timeline, changed, fixed)
        else:
            reject(prefix + " " + field, review, changed)

    for side in SIDES:
        alter(side, "NET_INSTALL ", "delayMs", "0", audit_network)
        alter(side, "NET_READ ", "us", "99999", audit_network)
    for player in (A, B):
        center = base / player / "screenshots/FIRST-center.png"
        with Image.open(center) as image:
            frame = image.convert("RGB")
            start = next(r for r in result["timeline"] if r["step"] == "DYE")
            edge = start["crop"].split("/")[-1]
            reject("opposite viewpoint", overlay, frame, "FIRST-center", B if player == A else A, edge)
            reject("false alignment", overlay, frame, "FIRST-ready", player, edge)
            reject("wrong note count", overlay, frame, "THIRD-center", player, edge)
        alter(player, "NET_AIM step=DYE ", "x", "7")
        alter(player, "NET_PRESS step=PLAIN ", "held", "false")
        alter(player, "NET_CLIENT player=" + player + " step=PLAIN ", "bag", "999/0/0/0")
        alter(player, "NET_AIM step=THIRD ", "hit", "null")
    for field, value in [("valid", "false"), ("bag", "0/0/0/0"), ("tick", "0"), ("x", "3")]:
        alter("server", "NET_USE step=DYE ", field, value)
    alter("server", "NET_USE step=PLAIN ", "crop", "0/0/0/north")
    alter("server", "NET_USE step=RETRY ", "crop", "3/1/0/north")
    alter("server", "NET_GATE step=DYE ", "floorMs", "425" if fixed else "0")
    alter("server", "NET_SNAPSHOT step=SOW_A player=" + B, "personal", "2049")
    alter("server", "NET_SNAPSHOT step=SOW_B player=" + A, "shared", "1")
    alter("server", "NET_GROW x=3 age=2 ", "world", "1")
    alter("server", "NET_GROW x=13 age=3 ", "remaining", "1")
    world = base / "server" / ("absmod-party-" + base.name)
    final = result["timeline"][-1]
    for name, uid in [(A, result["team"]["alpha"]), (B, result["team"]["beta"])]:
        data = read_player(world / "playerdata" / (uid + ".dat"))
        goals = read_table(world / "advancements" / (uid + ".json"))
        expected = (uid, final["bags"][name], final["personal"][name])
        extra = read_player(world / "playerdata" / (uid + ".dat"))
        extra["Inventory"].append(dict(Slot=27, id="absmod:cherry_crystal", count=1))
        reject("duplicated item", closed_player, extra, goals, *expected)
        changed = deepcopy(goals)
        changed["absmod:progression/sounding/sow"] = {"done": name == B}
        reject("shared achievement", closed_player, data, changed, *expected)
        data["SelectedItemSlot"] = 2
        reject("planted without input", closed_player, data, goals, *expected)
    chunk = first_chunk(world / "region/r.0.0.mca")
    reject("late replant", closed_bank, chunk, result["bank"]["deadline"] + 1)
    print("NET_REJECT", base.name, count)


if __name__ == "__main__":
    parser = ArgumentParser(description=__doc__)
    parser.add_argument("sessions", nargs="+")
    for session in parser.parse_args().sessions:
        probe(folder(session))
