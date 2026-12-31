"""Read-only checks for the stage III campaign. Never launch a client or change a campaign save.

Run with Python 3.11+ and -B. Set THIRD_CHAIN_ID to replay a particular sealed end point.
Without a local campaign the independent gate and payment tests still run.
"""
from contextlib import redirect_stdout
from copy import deepcopy
from io import StringIO
from pathlib import Path
import os
import re
import struct
import sys
import unittest
from unittest.mock import patch
from uuid import UUID

HERE = Path(__file__).resolve().parent
ROOT = next(p for p in HERE.parents if (p / "tools/field/third_pack_check.py").is_file())
sys.path[:0] = [str(HERE), str(ROOT / "tools/field")]
import third_pack_check as pack
import third_cave_check as cave
import third_coast_check as coast
import third_workshop_check as workshop

OTHER = UUID(int=0)
SWORD = "absmod:meow_blade_stage_2"


def change_marker(rows, event, field, value, index=0):
    """Change exactly one recorded field without writing to the archived log."""
    changed = rows[:]
    where = [i for i, row in enumerate(rows) if row.startswith(event + " ")][index]
    changed[where], hits = re.subn(r"(?<= )" + re.escape(field) + r"=\S+", f"{field}={value}", rows[where])
    if hits != 1 or changed[where] == rows[where]:
        raise AssertionError(f"Invalid fault injection for {event} {field}")
    return changed


def replace_read(reader, target, transform):
    def borrowed(path, *args, **kwargs):
        obj = reader(path, *args, **kwargs)
        if path == target:
            # Each reader creates a fresh object, including non-copyable NBT tag arrays.
            transform(obj)
        return obj
    return borrowed


class StageGate(unittest.TestCase):
    def gate(self, stage, bond, *, prior="blockThird", owner=pack.SOUL, tier=2):
        soul = {"soul_id": UUID(owner).bytes, "stage": tier, "affection": struct.pack(">d", bond)}
        with patch.object(pack, "read_player", return_value={"data": {"records": [soul]}}), \
             patch.object(pack, "read_table", return_value={"part": prior}):
            pack.require_next(Path("dummy"), {"source": pack.SOURCE, "part": "bondWalk"}, stage)

    def test_both_valid_gates(self):
        self.gate("blockThird", 24)
        self.gate("buyThird", 25)

    def test_preflight_fails_before_creating_a_working_copy(self):
        for step, bond, options in (
            ("buyThird", 25, {"prior": "bondDay"}), ("buyThird", 24, {}),
            ("buyThird", 26, {}), ("buyThird", 25, {"owner": str(OTHER)}),
            ("buyThird", 25, {"tier": 3}), ("blockThird", 25, {}),
            ("blockThird", float("nan"), {}), ("blockThird", 24.5, {}),
        ):
            with self.subTest(step=step, bond=bond, case=options), self.assertRaises(ValueError):
                self.gate(step, bond, **options)

    def test_disallowed_edges(self):
        for parent, part in (("recheck53", "coast"), ("cave", "plan"), ("book", "bondDay"),
                             ("blockThird", "buyThird"), ("buyThird", "buyThird"), ("reloadThird", "reloadThird")):
            with self.subTest(parent=parent, part=part), self.assertRaises(ValueError):
                pack.require_next(Path("dummy"), {"part": parent}, part)

    def test_ambiguous_ore_reserves(self):
        row = {"id": pack.DIAMOND, "Slot": 8, "count": 2}
        self.assertEqual(pack._stock({"Inventory": [row]}), (2, 0))
        for stacks in ([row, {**row, "Slot": 9}], [{**row, "Slot": -106}], [{**row, "count": 0}],
                       [{**row, "components": {"minecraft:damage": 1}}]):
            with self.subTest(stacks=stacks), self.assertRaises(ValueError):
                pack._stock({"Inventory": stacks})


    def test_exact_trade_or_refund(self):
        source = {
            "inventory": {6: {"Slot": 6, "id": SWORD, "count": 1},
                          9: {"Slot": 9, "id": pack.DIAMOND, "count": 2},
                          11: {"Slot": 11, "id": pack.LAPIS, "count": 21}},
            "record": {"soul_id": UUID(pack.SOUL).bytes, "revision": 500, "stage": 2,
                       "affection": struct.pack(">d", 25.0)},
            "slot": 6, "selected": 6, "xp": 66, "stats": {},
            "team": {"task_progress": {}, "completed": {}, "started": {}, "claimed_rewards": {}},
            "personal": {},
        }
        paid = deepcopy(source)
        del paid["inventory"][9]
        paid["inventory"][11]["count"] = 5
        paid["inventory"][6]["id"] = workshop.BLADE + "3"
        paid["record"].update(stage=3, revision=501)
        quest, task = workshop.IDS[3]
        paid["personal"][workshop.ENTRY + "3"] = {"done": True}
        paid["team"]["task_progress"][task] = 1
        for phase in ("started", "completed"):
            paid["team"][phase].update({quest: 1, task: 1})
        self.assertEqual(workshop.exact_payment(source, deepcopy(source), False), (2, 21))
        self.assertEqual(workshop.exact_payment(source, paid, True), (2, 21))
        self.assertEqual(workshop.exact_payment(paid, deepcopy(paid), False), (0, 5))
        for buy, change in (
            (True, lambda after: after["inventory"][11].update(count=4)),
            (True, lambda after: after["inventory"].update({9: source["inventory"][9]})),
            (True, lambda after: after["record"].update(revision=502)),
            (True, lambda after: after["record"].update(soul_id=OTHER.bytes)),
            (True, lambda after: after["record"].update(affection=struct.pack(">d", 0.0))),
            (True, lambda after: after["team"]["claimed_rewards"].update({"wrong": 1})),
            (True, lambda after: after.update(xp=67)),
            (False, lambda after: after["inventory"][9].update(count=1)),
            (False, lambda after: after["record"].update(stage=3)),
        ):
            after = deepcopy(paid if buy else source)
            change(after)
            with self.subTest(buy=buy, line=change.__code__.co_firstlineno), self.assertRaises(ValueError):
                workshop.exact_payment(source, after, buy)


class ThirdArchive(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        selection = os.environ.get("THIRD_CHAIN_ID")
        candidates = sorted(p.parent for p in pack.BASE.glob("*/seal.json") if re.fullmatch(r"\d{13}", p.parent.name))
        if not candidates and not selection:
            raise unittest.SkipTest("Requires a local sealed stage III test campaign")
        cls.end = pack.origin(selection) if selection else candidates[-1]
        cls.path = list(pack.chain(cls.end))
        cls.closed = {p / f: pack.run.digest(p / f) for p, _ in cls.path for f in ("qa.log", "seal.json")}
        cls.sealed = {info["part"]: p for p, info in cls.path}
        cls.home, cls.old = cls.sealed["cave"], cls.sealed["recheck53"]
        cls.world = cls.home / "saves" / pack.WORLD
        cls.source = cls.old / "saves" / pack.WORLD
        cls.info = pack.read_table(cls.home / "seal.json")
        cls.level, cls.player, cls.team, cls.journal, _ = pack.closed_files(cls.world)
        cls.rows = pack.run.read(cls.home / "qa.log").splitlines()

    @classmethod
    def tearDownClass(cls):
        for name, digest in cls.closed.items():
            if pack.run.digest(name) != digest:
                raise AssertionError(f"Changed archived record {name}")

    def progress(self, rows=None, info=None):
        return pack.progress(self.world, self.source, self.info if info is None else info,
                             self.rows if rows is None else rows)

    def test_all_saved_chapters(self):
        self.assertEqual(self.path[-1][0].name, pack.SOURCE)
        self.assertEqual(pack.run.digest(self.old / "seal.json"), pack.SOURCE_SEAL)
        for (home, info), (parent, _) in zip(self.path, self.path[1:]):
            with self.subTest(part=info["part"], session=home.name):
                pack.progress(home / "saves" / pack.WORLD, parent / "saves" / pack.WORLD, info,
                              pack.run.read(home / "qa.log").splitlines())

    def test_branch_ancestry(self):
        for key, value in (("world", "decoy"), ("source", "../" + pack.SOURCE), ("previous", "f" * 64),
                           ("part", "coast"), ("part", "recheck53")):
            reader = replace_read(pack.read_table, self.home / "seal.json", lambda data: data.update({key: value}))
            with self.subTest(field=key, value=value), patch.object(pack, "read_table", side_effect=reader), \
                    self.assertRaises(ValueError):
                list(pack.chain(self.home))
        with patch.object(pack, "SOURCE_SEAL", "e" * 64), self.assertRaises(ValueError):
            list(pack.chain(self.home))

    def test_clock_owner_and_soul_trace(self):
        for marker, field, wrong in (
            ("PATH_START", "xp", 777), ("PATH_START", "player", OTHER), ("PATH_START", "empty", "true"),
            ("PATH_START", "difficulty", "HARD"), ("PATH_START", "phase", "coast"),
            ("PATH_START", "wall", 1), ("PATH_END", "wall", 1), ("PATH_END", "xp", 777),
            ("PATH_MARK", "wall", 1), ("PATH_MARK", "day", 1), ("PATH_MOVE", "tick", 1),
            ("CAVE_TAKE", "tick", 10**9), ("PATH_SOUL", "soul", OTHER), ("PATH_SOUL", "stage", 3),
            ("PATH_SOUL", "bond", 25), ("PATH_SOUL", "revision", 400), ("PATH_SOUL", "cod", 5),
            ("PATH_SOUL", "walking", 5900), ("PATH_SOUL", "awards", 4), ("PATH_SOUL", "chat", "false"),
            ("PATH_SOUL", "gift", "false"), ("PATH_SOUL", "form", "spirit"), ("PATH_SOUL", "day", 2),
        ):
            bad = change_marker(self.rows, marker, field, wrong)
            with self.subTest(event=marker, field=field), self.assertRaises(ValueError):
                self.progress(bad)
        for marker, value in (("PATH_START", 1), ("PATH_END", 10**9)):
            bad = change_marker(change_marker(self.rows, marker, "tick", value), marker, "day", value)
            with self.subTest(event=marker, value=value), self.assertRaises(ValueError):
                self.progress(bad)

    def test_duration(self):
        for field, value in (("elapsed", -1), ("elapsed", 0.1), ("elapsed", float("inf")),
                             ("start", float("nan")), ("start", 0)):
            with self.subTest(field=field, value=value), self.assertRaises(ValueError):
                self.progress(info={**self.info, field: value})

    def test_early_save_does_not_count_as_shutdown(self):
        early = ["All dimensions are saved"] + [row for row in self.rows if "All dimensions are saved" not in row]
        with self.assertRaisesRegex(ValueError, "shutdown"):
            self.progress(early)

    def test_end_inventory_must_match(self):
        for original, wrong in (("2 minecraft:diamond", "3 minecraft:diamond"), (SWORD, "absmod:meow_blade_stage_3")):
            bad = [row.replace(original, wrong) if row.startswith("PATH_END ") else row for row in self.rows]
            self.assertNotEqual(bad, self.rows)
            with self.subTest(original=original), self.assertRaisesRegex(ValueError, "bag"):
                self.progress(bad)

    def test_ftb_and_personal_records(self):
        quest, task = workshop.IDS[3]
        for target, alter in (
            (self.team, lambda row: row["task_progress"].clear()),
            (self.team, lambda row: row["completed"].clear()),
            (self.team, lambda row: row["started"].clear()),
            (self.team, lambda row: row["claimed_rewards"].update({"1234": 1})),
            (self.team, lambda row: row["task_progress"].update({task: 1})),
            (self.team, lambda row: row["started"].update({task: 1})),
            (self.team, lambda row: row["completed"].update({quest: 1})),
            (self.journal, lambda row: row.update({workshop.ENTRY + "3": {"done": True}})),
            (self.journal, lambda row: row.pop(workshop.ENTRY + "2")),
        ):
            fake = replace_read(pack.read_table, target, alter)
            with self.subTest(file=target.name, line=alter.__code__.co_firstlineno), \
                    patch.object(pack, "read_table", side_effect=fake), self.assertRaises(ValueError):
                self.progress()

    def test_world_and_blade(self):
        records = self.world / "data/absmod_blade_souls.dat"
        budget = self.world / "data/absmod_blade_growth.dat"
        transfer = self.world / "data/absmod_spirit_transfers" / (pack.SOUL + ".dat")
        for target, alter in (
            (self.level, lambda row: row["Data"]["GameRules"].update(randomTickSpeed="999")),
            (self.level, lambda row: row["Data"].update(allowCommands=1)),
            (self.level, lambda row: row["Data"].update(DayTime=1)),
            (self.level, lambda row: row["Data"].update(LastPlayed=1)),
            (self.player, lambda row: row.update(absmod_resonance={})),
            (records, lambda row: row["data"]["records"][0].update(owner_id=OTHER.bytes)),
            (records, lambda row: row["data"]["records"][0].update(soul_id=OTHER.bytes)),
            (records, lambda row: row["data"]["records"][0].update(stage=3)),
            (records, lambda row: row["data"]["records"][0].update(route="dark")),
            (records, lambda row: row["data"]["records"][0].update(form="spirit")),
            (records, lambda row: row["data"]["records"].append(row["data"]["records"][0])),
            (transfer, lambda row: row.update(revision=-1)),
            (budget, lambda row: row["data"]["days"][0].update(soul=OTHER.bytes)),
            (budget, lambda row: row["data"]["days"][0].update(walking=5900)),
        ):
            fake = replace_read(pack.read_player, target, alter)
            with self.subTest(file=target.name, line=alter.__code__.co_firstlineno), \
                    patch.object(pack, "read_player", side_effect=fake), self.assertRaises(ValueError):
                self.progress()

    def test_consistently_corrupted_player_and_level(self):
        read_nbt = pack.read_player
        for item, values, message in (
            (SWORD, {"count": 2}, "ownership"), (SWORD, {"id": "absmod:meow_blade_stage_3"}, "ownership"),
            (SWORD, {"components": {"absmod:blade_soul": {"soul_id": OTHER.bytes}}}, "ownership"),
            (pack.DIAMOND, {"count": 1}, "reserve"), (pack.LAPIS, {"count": 15}, "reserve"),
        ):
            def changed(path, *args):
                body = read_nbt(path, *args)
                if path in (self.player, self.level):
                    player = body if path == self.player else body["Data"]["Player"]
                    stack, = (r for r in player["Inventory"] if r["id"] == item)
                    stack.update(values)
                return body
            with self.subTest(item=item, values=values), patch.object(pack, "read_player", side_effect=changed), \
                    self.assertRaisesRegex(ValueError, message):
                self.progress()

    def test_cave_rolls_and_input(self):
        self.assertEqual(cave.sequence(self.rows)["diamonds"], 2)
        for flag, key, wrong in (("CAVE_TAKE", "gained", 2), ("CAVE_TAKE", "item", pack.LAPIS),
                                 ("CAVE_BREAK", "tick", 1), ("CAVE_KEY", "down", "false"),
                                 ("CAVE_DONE", "diamonds", 1)):
            bad = change_marker(self.rows, flag, key, wrong)
            with self.subTest(flag=flag, key=key), self.assertRaises(ValueError):
                cave.sequence(bad)

    def test_coast_natural_catches(self):
        if "coast" not in self.sealed:
            self.skipTest("This path has not reached the sea")
        rows = pack.run.read(self.sealed["coast"] / "qa.log").splitlines()
        swims = pack.records(rows, "COAST_SWIM")
        ids = {row["mob"] for row in swims}
        def audit(log):
            coast.coast_trace(log, ids, set(), len(swims), int(swims[0]["wear"]))
        audit(rows)
        for flag, key, wrong in (("COAST_SWIM", "bucket", "true"), ("COAST_SWIM", "mob", swims[1]["mob"]),
                                 ("COAST_SWIM", "ai", "false"), ("COAST_TAKE", "total", 9)):
            bad = change_marker(rows, flag, key, wrong)
            with self.subTest(flag=flag, key=key), self.assertRaises(ValueError):
                audit(bad)

    def test_each_completed_station_rejects_an_altered_receipt(self):
        edits = {
            "shore": ("THIRD_SHORE", "shards", 99), "bondBath": ("THIRD_COMPANY", "gained", 2),
            "book": ("THIRD_BOOK", "guide", 0), "plan": ("PLAN_BILL", "lapis", 17),
            "bondDay": ("THIRD_COMPANY", "spent", 2), "bondWalk": ("THIRD_WALK", "credited", 1),
            "blockThird": ("THIRD_STOCK", "bond", 25), "buyThird": ("THIRD_STOCK", "bond", 24),
            "reloadThird": ("THIRD_STOCK", "stage", 2),
        }
        original = pack.run.read
        for (home, info), (parent, _) in zip(self.path, self.path[1:]):
            part = info["part"]
            if part not in edits:
                continue
            path = home / "qa.log"
            altered = "\n".join(change_marker(original(path).splitlines(), *edits[part], index=-1))
            with self.subTest(part=part, session=home.name), redirect_stdout(StringIO()), \
                    patch.object(pack.run, "read", side_effect=lambda p: altered if p == path else original(p)), \
                    self.assertRaises(ValueError):
                pack.stage(home, parent, part)

    def test_full_campaign(self):
        with redirect_stdout(StringIO()):
            self.assertEqual(pack.verify(self.end, full=True), self.path[0][1])


if __name__ == "__main__":
    unittest.main()
