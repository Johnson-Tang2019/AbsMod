"""Negative controls run only in memory on copies of already sealed loopback evidence."""
import argparse
from copy import deepcopy
from uuid import UUID

from echo_party import archive
from echo_party_check import A, B, GOALS, battle, chronology, harvest, party_data, player_data, tended, verify
from field_nbt import read_player
from verify import check, read_table


def probe(base):
    report = verify(base)
    server = base / "server"
    world = server / ("absmod-party-" + base.name)
    mode, team, events = (report[k] for k in ("mode", "team", "events"))
    echoed = mode == "echo"
    lines = (server / "session.log").read_text(encoding="utf-8", errors="replace").splitlines()
    rejected = []

    def reject(key, run):
        try:
            run()
        except ValueError:
            rejected.append(key)
        else:
            raise ValueError("Accepted " + key)

    def alter(label, original, replacement, review):
        copy = list(lines)
        index = next(i for i, line in enumerate(copy) if line.startswith(original))
        copy[index] = copy[index].replace(original, replacement, 1)
        check(copy[index] != lines[index], "Unchanged control")
        reject(label, lambda: review(copy))

    def states(log):
        chronology(log, mode, events)

    alter("absent_partner", "PAIR_STATE step=JOIN player=" + B, "INVALID", states)
    alter("copied_stamps", "PAIR_STATE step=END player=" + B, "PAIR_STATE step=END player=" + A, states)
    if echoed:
        alter("unproven_assist", "PAIR_HIT step=ASSIST player=" + B, "PAIR_HIT step=ASSIST player=" + A, battle)
        alter("withdrawal_missing", "PAIR_LEFT ", "MISSING ", battle)
        alter("interfered_clear", "PAIR_HIT step=LION player=" + A, "PAIR_HIT step=LION player=" + B, battle)
        alter("wrong_hp", "PAIR_HIT step=SCORPION player=" + A + " before=560.0",
              "PAIR_HIT step=SCORPION player=" + A + " before=559.0", battle)
        alter("skipped_guardian", "PAIR_KILL step=PHOENIX ", "INVALID ", battle)
        alter("incorrect_seal", "PAIR_STATE step=ASSIST player=" + A + " personal=0",
              "PAIR_STATE step=ASSIST player=" + A + " personal=1", states)
    else:
        alter("missed_first_click", "PAIR_USE step=PLAIN ", "INVALID ", harvest)
        alter("lost_crop", "PAIR_CROP step=PINK ", "INVALID ", harvest)
        if mode == "relay":
            for phase, actor in (("SOW", A), ("TINT", B), ("FIRST", B), ("SECOND", B), ("THIRD", A)):
                alter("wrong_actor_" + phase, "PAIR_TEND step=" + phase + " player=" + actor,
                      "PAIR_TEND step=" + phase + " player=" + (A if actor == B else B), tended)
            alter("skipped_bud", "PAIR_GROW age=2 ", "INVALID ", tended)
            alter("unripe", "PAIR_GROW age=3 ", "PAIR_GROW age=2 ", tended)
            alter("missing_tint", "PAIR_GARDEN step=TINT age=3 pink=true",
                  "PAIR_GARDEN step=TINT age=3 pink=false", tended)
        for mode_name in ("PLAIN", "PINK"):
            copy = list(lines)
            i = next(i for i, line in enumerate(copy) if line.startswith("PAIR_CROP step=" + mode_name))
            copy[i] = copy[i].replace("replanted=false", "replanted=true")
            reject("replant_" + mode_name, lambda: harvest(copy))
            copy = list(lines)
            i = next(i for i, line in enumerate(copy) if line.startswith("PAIR_USE step=" + mode_name)
                     and "age=0" in line)
            copy[i] = copy[i].replace("age=0", "age=3")
            reject("double_" + mode_name, lambda: harvest(copy))

    for index, name in enumerate((A, B)):
        uid, flags = team[("alpha", "beta")[index]], report["personal"][index]
        path = world / "playerdata" / (uid + ".dat")
        saved = read_player(path)
        progress = read_table(world / "advancements" / (uid + ".json"))

        def validate(snapshot, marks):
            player_data(snapshot, marks, name, uid, mode, flags, events)

        changed = read_player(path)
        changed["UUID"] = UUID(int=0).bytes
        reject("wrong_uuid_" + name, lambda: validate(changed, progress))
        changed = read_player(path)
        changed["Inventory"].append(dict(Slot=35, id="minecraft:echo_shard" if echoed else "minecraft:amethyst_shard", count=1))
        reject("duplicate_reward_" + name, lambda: validate(changed, progress))
        if mode == "relay":
            changed = read_player(path)
            brush, = [slot for slot in changed["Inventory"] if slot["id"] == "minecraft:brush"]
            brush["components"]["minecraft:damage"] = 0
            reject("unpaid_brush_" + name, lambda: validate(changed, progress))
        changed = deepcopy(progress)
        key = "absmod:progression/" + ("nether_echoes/" if echoed else "spring_tray/") + GOALS[mode][0]
        changed[key] = dict(done=not (flags & 1))
        reject("wrong_stamp_" + name, lambda: validate(saved, changed))
        changed = read_player(path)
        tags = changed.setdefault("NeoForgeData", {}).setdefault("PlayerPersisted", {})
        tags["absmod:nether_echoes"] = dict(schema=1, mask=7, rounds=0)
        reject("inherited_seals_" + name, lambda: validate(changed, progress))

    ftb = read_table(world / "ftbquests" / (team["team"] + ".snbt"))
    suffixes = ("D9", "DC", "DD") if echoed else ("E1", "E3", "E4")
    if mode == "relay":
        suffixes = ("DF", "E0", "E1", "E2", "E3", "E4")
    for suffix in suffixes:
        changed = deepcopy(ftb)
        changed["completed"].pop("56D0715C110000" + suffix)
        reject("missing_ftb_" + suffix, lambda: party_data(changed, team, mode, report["shared"]))
    print("PAIR_REJECT", base.name, len(rejected), ",".join(rejected))


if __name__ == "__main__":
    cli = argparse.ArgumentParser(description=__doc__)
    cli.add_argument("sessions", nargs="+")
    for session in cli.parse_args().sessions:
        probe(archive(session))
