"""Reject in-memory alterations to a real sealed privacy run. Never rewrite the evidence."""
import argparse
import re
from unittest.mock import patch

import bond_privacy
import bond_privacy_check as proof
from verify import check


def reject(label, audit):
    try:
        audit()
    except ValueError:
        return label
    raise AssertionError("Accepted altered evidence: " + label)


def mutate_step(logs, who, step, key, wrong, marker="BOND_VIEW"):
    prefix = f"{marker} step={step} who={who} "
    modified = list(logs[who])
    n, = [i for i, row in enumerate(modified) if row.startswith(prefix)]
    old = modified[n]
    modified[n], matched = re.subn(r"\b" + key + r"=\S+", key + "=" + wrong, old)
    check(matched == 1 and modified[n] != old, "Broken negative fixture")
    return {**logs, who: modified}


def reject_hovers(logs, ids, labels):
    a, b = proof.A, proof.B
    rejected = []
    for who, step, key, wrong in (
        (a, "OWNER", "who", b), (b, "OWNER", "hint", "BATH"), (a, "REWIND", "flags", "263"),
        (a, "REWIND", "gathers", "0"), (b, "REWIND", "colors", "0"), (a, "SECOND", "walk", "18020"),
        (b, "SECOND", "hits", "0"), (a, "TOMORROW", "left", "0"), (b, "TOMORROW", "rows", "1"),
        (a, "SECOND", "frames", "1"), (b, "RECOVER", "menu", "-1"),
        (a, "BORROW", "colors", "1"), (b, "BORROW", "gathers", "1"), (a, "BORROW", "raw", "1"),
        (b, "BORROW", "box", "4,4,99,36"), (a, "RECOVER", "mouse", "245,26"),
        (b, "SECOND", "size", "320x240"), (a, "RECOVER", "box", "385,193,90,50"),
        (b, "OWNER", "box", "10,270,125,12"), (a, "OWNER", "longest", "0"),
    ):
        changed = mutate_step(logs, who, step, key, wrong, marker="BOND_HOVER")
        rejected.append(reject(f"hover.{who}.{step}.{key}", lambda: proof._hover(changed, ids, labels)))
    for who, step, alteration in (
        (a, "OWNER", "duplicate"), (b, "RECOVER", "missing"), (a, "REWIND", "reordered"),
        (a, "BORROW", "leaked"), (b, "SECOND", "misleading"), (b, "REWIND", "lost-rollback"),
        (a, "TOMORROW", "mistranslated"),
    ):
        rows = list(logs[who])
        n, = [i for i, r in enumerate(rows) if r.startswith("BOND_HOVER step=" + step + " ")]
        original = rows[n]
        if alteration == "duplicate":
            rows.insert(n, original)
        elif alteration == "missing":
            del rows[n]
        elif alteration == "reordered":
            prior, = [i for i, r in enumerate(rows) if r.startswith("BOND_VIEW step=" + step + " ")]
            rows[prior], rows[n] = rows[n], rows[prior]
        elif alteration == "leaked":
            rows[n] = original.partition(" text=")[0] + " text=" + labels["gift"]
        elif alteration == "misleading":
            rows[n] = original.replace(labels["hunt.how"] % 1, labels["hunt.how"] % 10)
        elif alteration == "lost-rollback":
            rows[n] = original.replace(labels["rewound"], labels["locked"])
        else:
            rows[n] = original.replace(labels["talk"], "screen.absmod.resonance.advice.talk")
        check(rows != logs[who], "Broken hover mutation")
        changed = {**logs, who: rows}
        rejected.append(reject(f"hover.{alteration}", lambda: proof._hover(changed, ids, labels)))
    return rejected


def replay(base):
    seal = proof.verify(base)
    files = []
    logs, jar, _ = proof._profile(base, files)
    ids = proof._identity(logs["server"])
    first = next(row["menu"] for row in proof.records(logs[proof.A], "BOND_VIEW") if row["step"] == "OPEN")
    a, b = proof.A, proof.B
    changes = (
        (a, "BORROW", "flags", "283"), (b, "BORROW", "bond", "10.0"),
        (a, "BORROW", "soul", ids[a, "false"]["soul"]),
        (a, "REWIND", "walk", "0"), (b, "THAW", "left", "1200"),
        (b, "TOMORROW", "hint", "GIFT"), (a, "TOMORROW", "left", "0"),
        (a, "SECOND", "walk", "18020"), (b, "SECOND", "hits", "3"),
        (a, "CLEAR", "flags", "271"), (b, "REJECT", "hint", "TALK"),
        (a, "DANGLING", "bond", "0.0"), (b, "BLANK", "flags", "0"),
        (a, "REOPEN", "menu", first), (b, "RECOVER", "hint", "HIDDEN"),
    )
    rejected = []
    for name, step, key, wrong in changes:
        changed = mutate_step(logs, name, step, key, wrong)
        rejected.append(reject(f"{name}.{step}.{key}", lambda: proof._timeline(changed, ids)))
    rejected.extend(reject_hovers(logs, ids, proof._translations(base / a / "mods" / jar)))
    for field, wrong in (("settle", "13"), ("wait", "241"), ("millis", "0")):
        changed = mutate_step(logs, a, "OWNER", field, wrong, marker="BOND_SYNC")
        rejected.append(reject("sync." + field, lambda: proof._timeline(changed, ids)))
    missing = {**logs, "server": [s for s in logs["server"] if not s.startswith("PAIR_READY phase=OWNER ")]}
    rejected.append(reject("missing server readback", lambda: proof._timeline(missing, ids)))
    shortened = {**logs, a: [line for line in logs[a] if not line.startswith("BOND_IDLE step=CLOSE")]}
    rejected.append(reject("missing close", lambda: proof._timeline(shortened, ids)))
    duplicate = dict(logs)
    duplicate["server"] = logs["server"] + [next(s for s in logs["server"] if s.startswith("PAIR_BOND "))]
    rejected.append(reject("duplicate phase", lambda: proof._timeline(duplicate, ids)))
    original = proof.read_player
    world = base / "server" / ("absmod-party-" + base.name)
    uid = ids[a, "false"]["user"]
    for mutation in ("day", "walk", "owner", "revision", "blank", "lore", "copy", "wrong-soul", "escrow"):
        def changed_save(path):
            nbt = original(path)
            if path.name == "absmod_blade_growth.dat" and mutation in ("day", "walk"):
                nbt["data"]["days"][0]["day" if mutation == "day" else "walking"] += 1
            if path.name == "absmod_blade_souls.dat":
                row = nbt["data"]["records"][0]
                if mutation == "owner":
                    row["owner_id"] = bytes(16)
                if mutation == "revision":
                    row["revision"] += 1
            if path.name == uid + ".dat":
                pack = nbt["Inventory"]
                blade, = [s for s in pack if s["id"] == "absmod:meow_blade_stage_2"]
                if mutation == "copy":
                    pack.append(dict(blade))
                if mutation == "escrow":
                    nbt["absmod_resonance"] = {"inputs": [dict(blade)]}
                if mutation == "lore":
                    blade["components"]["minecraft:lore"] = ["leaked hint"]
                if mutation == "wrong-soul":
                    blade["components"]["absmod:blade_soul"]["soul_id"] = bytes(16)
                if mutation == "blank":
                    unbound, = [s for s in pack if s["id"] == "absmod:dark_meow_blade"]
                    unbound["components"] = dict(blade["components"])
            return nbt
        with patch.object(proof, "read_player", changed_save):
            rejected.append(reject("nbt." + mutation, lambda: proof._closed(world, ids, [])))
    check(seal == proof.verify(base), "Evidence changed during replay")
    print("BOND_REPLAY", base.name, "rejected", len(rejected), "without writing to evidence")
    return rejected


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("session")
    replay(bond_privacy.folder(parser.parse_args().session))
