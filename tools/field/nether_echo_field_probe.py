"""Check that the sealed solo dossier rejects altered trajectories, seals, prizes, and team flags in memory."""
import argparse
from copy import deepcopy
import re
from uuid import UUID

from field_nbt import read_player
from nether_echo_field import archive
from nether_echo_field_check import parse, quests, saved, verify
import run
from verify import check, read_table


def probe(base):
    report = verify(base)
    replay = "parent" in report
    prior = None
    if replay:
        from echo_journal_save import origin
        _, prior, _ = origin("REOPEN", report["parent"])
    world = base / "saves" / report["world"]
    owner = UUID(report["owner"])
    player_file = world / "playerdata" / f"{owner}.dat"
    progress = read_table(world / "advancements" / f"{owner}.json")
    team = read_table(world / "ftbquests" / f"{owner}.snbt")
    lines = run.read(base / "qa.log").splitlines()
    rejected = []

    def reject(name, execute):
        try:
            execute()
        except ValueError:
            rejected.append(name)
        else:
            raise ValueError("Accepted " + name)

    def edit(name, prefix, field, new):
        edited = lines.copy()
        ix = next(i for i, line in enumerate(lines) if line.startswith("ECHO_" + prefix))
        edited[ix] = re.sub(r"\b" + field + r"=\S+", field + "=" + new, edited[ix], count=1)
        check(edited[ix] != lines[ix], "No alteration " + name)
        reject(name, lambda: parse(edited, report["rifles"], replay))

    edit("wrong_catalyst", "PREPARE ", "catalyst", "minecraft:basalt")
    edit("different_role", "PREPARE ", "role", "STAFF")
    edit("wrong_offer", "RITUAL ", "offerings", "0")
    edit("Overworld", "START ", "dimension", "minecraft:overworld")
    edit("half_spawn", "START ", "hp", "210")
    edit("broken_chain", "HIT ", "before", "418")
    edit("foreign_damage", "HIT ", "direct", str(UUID(int=0)))
    edit("early_credit", "AWAKEN ", "mask", "1")
    edit("missing_half", "AWAKEN ", "hp", "209")
    edit("other_finisher", "KILL ", "direct", str(UUID(int=0)))
    edit("teleport", "WIN ", "step", "32")
    edit("wrong_damage", "WIN ", "hits", "1")
    edit("changed_time", "WIN ", "ticks", "1")
    edit("wrong_wear", "WIN ", "wear", "777")
    edit("extra_shot", "WIN ", "shots", "999")
    edit("wrong_projectile", "SHOT ", "type", "Snowball")
    edit("missing_crest", "STATE phase=after wins=2", "mask", "1")
    edit("team_without_trio", "STATE phase=after wins=3", "tasks", "7")
    edit("prior_exchange", "STATE phase=home", "rounds", "0" if replay else "1")
    edit("wrong_player", "STATE phase=home", "owner", str(UUID(int=0)))
    edit("lost_supplies", "SUPPLY ", "ingots", "0")
    if report["rifles"]:
        edit("wrong_reload", "RELOAD ", "stock", "888")
        edit("wrong_magazine", "WIN ", "magazine", "76")
        player = read_player(player_file)
        ammo = next(row for row in player["Inventory"] if row["id"] == "tacz:ammo")
        ammo["components"]["minecraft:custom_data"]["AmmoId"] = "other:charge"
        reject("different_ammo", lambda: saved(player, owner, report["fights"], prior))
        missed = deepcopy(progress)
        missed["absmod:progression/petal_hit"]["done"] = False
        reject("no_gun_impact", lambda: quests(missed, team, owner, replay, True))
        missed = deepcopy(team)
        del missed["completed"]["56D0715C11000067"]
        reject("no_gun_task", lambda: quests(progress, missed, owner, replay, True))

    for name, value in (("mask", 4), ("schema", 2), ("rounds", 0 if replay else 1)):
        player = read_player(player_file)
        player["NeoForgeData"]["PlayerPersisted"]["absmod:nether_echoes"][name] = value
        reject("saved_" + name, lambda: saved(player, owner, report["fights"], prior))
    for name, key in (("lost_trophy", "absmod:cinder_lion_crest"), ("no_guide", "absmod:field_guide"),
                      ("missing_gold", "absmod:rose_gold_ingot"), ("used_shards", "minecraft:amethyst_shard")):
        player = read_player(player_file)
        next(piece for piece in player["Inventory"] if piece["id"] == key)["count"] = 0
        reject(name, lambda: saved(player, owner, report["fights"], prior))
    player = read_player(player_file)
    player["NeoForgeData"]["PlayerPersisted"]["absmod:guardian_roles"]["ember_phoenix"]["wins"] += 1
    reject("copied_role", lambda: saved(player, owner, report["fights"], prior))
    if replay:
        for label, slot in (("old_blade", 1), ("old_staff", 2), ("old_bow", 3), ("old_shard", 4)):
            player = read_player(player_file)
            next(row for row in player["Inventory"] if row["Slot"] == slot)["count"] = 0
            reject(label, lambda: saved(player, owner, report["fights"], prior))
        player = read_player(player_file)
        next(row for row in player["Inventory"] if row["Slot"] == 100)["components"]["minecraft:damage"] = 0
        reject("replaced_armor", lambda: saved(player, owner, report["fights"], prior))
        player = read_player(player_file)
        player["NeoForgeData"]["PlayerPersisted"]["absmod:guardian_reviews"]["cinder_lion"]["best"] += 1
        reject("lost_prior_best", lambda: saved(player, owner, report["fights"], prior))
        player = read_player(player_file)
        player["NeoForgeData"]["PlayerPersisted"]["absmod:technique_records"].pop("blade")
        reject("lost_prior_record", lambda: saved(player, owner, report["fights"], prior))
        old = deepcopy(team)
        del old["completed"]["56D0715C110000DD"]
        reject("lost_first_trade", lambda: quests(progress, old, owner, replay))
        edit("mask_without_history", "STATE phase=before wins=0", "personal", "0")
    duplicate = deepcopy(team)
    duplicate["completed"]["56D0715C110000DE" if replay else "56D0715C110000DD"] = 1
    reject("wrong_exchange", lambda: quests(progress, duplicate, owner, replay))
    unearned = deepcopy(progress)
    unearned["absmod:progression/nether_echoes/trio"]["done"] = False
    reject("no_trio", lambda: quests(unearned, team, owner, replay))
    print("ECHO_REJECT", base.name, len(rejected), ",".join(rejected))


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("session", nargs="+")
    for stamp in parser.parse_args().session:
        probe(archive(stamp))
