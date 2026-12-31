"""Mutate copies of sealed paw-gate observations, inventory and FTB records in memory."""

import argparse
from copy import deepcopy

from field_nbt import read_player
from paw_gate import GOAL, NORMAL, PAW, TASK, archive, log_text, observations, saved, verify
import reopen
from verify import check, read_table


def probe(base):
    result = verify(base)
    info = read_table(base / "paw-gate.json")
    log = log_text(base)
    world = base / "saves" / info["world"]
    owner = result["owner"]
    stamp = int(result["checks"][-1]["timestamp"])
    team, = reopen.team(world).values()
    snapshot = {
        "owner": owner, "stamp": stamp, "team": team,
        "player": read_player(world / "playerdata" / (owner + ".dat")),
        "embedded": read_player(world / "level.dat", 32 << 20)["Data"]["Player"],
        "adv": read_table(world / "advancements" / (owner + ".json")),
    }
    # Keep only the fields verified by saved(), without copying unrelated typed NBT arrays.
    for key in ("player", "embedded"):
        source = snapshot[key]
        snapshot[key] = {"UUID": bytes(source["UUID"]), "Inventory": source["Inventory"],
                         "playerGameType": source["playerGameType"]}
    saved(**snapshot)
    rejected = []

    def refuse(label, test):
        try:
            test()
        except ValueError:
            rejected.append(label)
        else:
            raise ValueError(f"Accepted negative control {label}")

    def line(label, token, value):
        check(token in log and token != value, f"Cannot alter {label}")
        changed = log.replace(token, value, 1)
        refuse(label, lambda: observations(changed, info))

    def record(label, mutate):
        changed = deepcopy(snapshot)
        mutate(changed)
        refuse(label, lambda: saved(**changed))

    line("ordinary_first", "item=absmod:dark_meow_blade", "item=absmod:meow_blade")
    line("no_engraving", "accepted=true", "accepted=false")
    line("reimprint", "clicks=1", "clicks=2")
    line("repick", "pickups=0", "pickups=1")
    line("early_unlock", "server=1 client=1 progress=0", "server=3 client=3 progress=1")
    line("short_observation", "phase=04-dark-only tick=" + result["checks"][0]["tick"], "phase=04-dark-only tick=1")
    line("unpaid", "paw=1 normal=0 dark=1 offhand=0", "paw=1 normal=0 dark=1 offhand=1")
    line("one_client_behind", "server=7 client=7", "server=7 client=5")
    line("missing_credit", "server=7 client=7 progress=1", "server=5 client=5 progress=0")
    line("lost_personal", "personal=3 server=1", "personal=1 server=1")
    line("lost_transition", "personal=3 ftb=1", "personal=1 ftb=1")
    record("wrong_uuid", lambda s: s["player"].update(UUID=bytes(16)))
    record("creative", lambda s: s["player"].update(playerGameType=1))
    record("missing_advance", lambda s: s["adv"][GOAL].update(done=False))
    record("wrong_team", lambda s: s["team"].update(uuid="0" * 32))
    record("missing_normal", lambda s: s["team"]["completed"].pop(NORMAL))
    record("wrong_stamp", lambda s: s["team"]["completed"].update({PAW: stamp + 1}))
    record("missing_task", lambda s: s["team"]["completed"].pop(TASK))
    record("wrong_count", lambda s: s["team"]["task_progress"].update({TASK: 2}))

    def duplicate(data):
        for key in ("player", "embedded"):
            crystal, = [s for s in data[key]["Inventory"] if s["id"] == "absmod:paw_crystal"]
            crystal["count"] = 2

    record("duplicate", duplicate)
    print("PAW_REJECT", base.name, len(rejected), ",".join(rejected), flush=True)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("sessions", nargs="+")
    args = parser.parse_args()
    for session in args.sessions:
        probe(archive(session))


if __name__ == "__main__":
    main()
