"""Pure in-memory stage III controls. No Minecraft process, world writes or fabricated player files."""
from copy import deepcopy
from pathlib import Path
import struct
import unittest
from unittest.mock import patch
from uuid import UUID

HERE = Path(__file__).resolve().parent
import third_cave_check as cave
import third_coast_check as coast
import third_workshop_check as shop

# Positions and faces are intentionally independent of the verifier's constants.
VEINS = [
    ("-305,-28,1569", "-305,-28,1568", "north"),
    ("-304,-28,1568", "-305,-28,1568", "west"),
    ("-315,10,1581", "-315,9,1582", "south"),
    ("-315,9,1581", "-315,9,1582", "south"),
    ("-315,10,1580", "-315,9,1582", "south"),
    ("-315,9,1580", "-315,9,1582", "south"),
]
FISH = [str(UUID(int=n)) for n in range(1, 7)]
OWNER = UUID(int=100)
BLADE = "absmod:meow_blade_stage_"


def change(lines, index, old, new):
    copy = list(lines)
    if old not in copy[index] or old == new:
        raise AssertionError("Negative control does not change a fixture")
    copy[index] = copy[index].replace(old, new, 1)
    return copy


def picks(*blue):
    events = []
    balances = {"diamond": 0, "lapis_lazuli": 0}
    for i, amount in enumerate((1, 1, *blue)):
        pos, feet, side = VEINS[i]
        item, ore = ("diamond", "deepslate_diamond_ore") if i < 2 else ("lapis_lazuli", "lapis_ore")
        tick, xp, wear = 100 + 90*i, 31 + 3*i, 24+i
        events += [
            f"CAVE_AIM tick={tick} pos={pos} feet={feet} face={side} ore=minecraft:{ore} wear={wear} before={balances[item]}",
            f"CAVE_KEY pos={pos} down=true", f"CAVE_BREAK tick={tick+25} pos={pos}",
            f"CAVE_KEY pos={pos} down=false",
        ]
        balances[item] += amount
        events.append(f"CAVE_TAKE tick={tick+65} pos={pos} item=minecraft:{item} gained={amount}"
                      f" total={balances[item]} assisted={amount} wear={wear+1} xp={xp}")
    events.append(f"CAVE_DONE tick={tick+88} diamonds=2 lapis={sum(blue)} mined={len(blue)+2} wear={wear+1} xp={xp}")
    return events


class CaveControls(unittest.TestCase):
    def test_boundaries_and_spare_stones(self):
        for gains in ((9, 7), (7, 5, 4), (4, 4, 4, 4), (9, 6, 9)):
            with self.subTest(gains=gains):
                result = cave.sequence(picks(*gains))
                self.assertEqual((result["lapis"], result["mined"], result["wear"]), (sum(gains), 2+len(gains), 26+len(gains)))

    def test_cannot_overmine_or_force_rolls(self):
        for gains in ((4, 4), (9, 9, 4), (3, 8, 8), (10, 7), (4, 4, 4, 3)):
            with self.subTest(gains=gains), self.assertRaises(ValueError):
                cave.sequence(picks(*gains))

    def test_each_ore_has_an_aim_press_break_release_and_drop(self):
        rows = picks(6, 5, 5)
        for i in range(len(rows)):
            with self.subTest(missing=i), self.assertRaises(ValueError):
                cave.sequence(rows[:i] + rows[i+1:])

    def test_wrong_face_tool_wear_time_and_count(self):
        rows = picks(9, 8)
        for case in ((0, "face=north", "face=east"), (0, "wear=24", "wear=0"),
                     (0, "deepslate_diamond_ore", "diamond_block"), (1, "true", "false"),
                     (2, "tick=125", "tick=105"), (4, "tick=165", "tick=130"),
                     (4, "assisted=1", "assisted=2"), (4, "gained=1", "gained=2"),
                     (9, "wear=26", "wear=25"), (10, "-315,9,1582", "-315,9,1581"),
                     (14, "total=9", "total=10"), (-1, "xp=40", "xp=400")):
            with self.subTest(case=case), self.assertRaises(ValueError):
                cave.sequence(change(rows, *case))


def hunt(ids):
    rows = ["COAST_STOCK tick=100"]
    for i, mob in enumerate(ids):
        t = 150 + 100*i
        rows.append(f"COAST_SWIM mob={mob} tick={t} since={t-12} spawn=NATURAL hp=3.0 ai=true"
                    f" bucket=false move=0.2 dist=1.3 air=231 wear={30+i*2} strength=1.0")
        rows.append(f"COAST_TAKE mob={mob} tick={t+14} total={i+1} assisted=false wear={32+i*2} food=20")
    rows.append("COAST_STOCK tick=900")
    return rows


def school_state(_, at):
    return {"Name": "minecraft:air" if at[1] == 63 else "minecraft:water", "Properties": {"level": "0"}}


class CoastControls(unittest.TestCase):
    def test_school_rejects_escaped_released_still_or_distant_cod(self):
        fish = dict(Pos=[struct.pack(">d", x) for x in coast.SEA], Health=struct.pack(">f", 3.0),
                    **{"neoforge:spawn_type": "NATURAL"})
        changes = [{}, {"FromBucket": 1}, {"NoAI": 1}, {"Health": struct.pack(">f", 2)},
                   {"neoforge:spawn_type": "COMMAND"}, {"Pos": [struct.pack(">d", 0)] * 3}]
        saved = {k: dict(fish, **changes[i]) for i, k in enumerate(FISH)}
        with patch.object(coast, "chunk", return_value=(None, {"Status": "minecraft:full"})), \
             patch.object(coast, "state", side_effect=school_state), patch.object(coast, "saved_cod", return_value=saved):
            self.assertEqual(coast.school(None), FISH[:1])

    def test_carry_enough_and_limit_the_target(self):
        pack = {cave.PICK: {"components": {"minecraft:damage": 29}}}
        with patch.object(coast, "school", return_value=FISH) as eligible, \
             patch.object(coast, "supplies", return_value=({"Inventory": [None]*17}, pack, {})) as supplied:
            props = coast.coast_options(HERE)
            self.assertEqual(props, ["-Dabsmod.thirdCod=4", "-Dabsmod.thirdSchool=" + ",".join(FISH)])
            for target in (2, 6, 3.0, True):
                with self.subTest(target=target), self.assertRaises(ValueError):
                    coast.coast_options(HERE, target)
            eligible.return_value = FISH[:3]
            with self.assertRaises(ValueError):
                coast.coast_options(HERE, 4)
            supplied.return_value = ({"Inventory": [None]*31}, pack, {})
            with self.assertRaises(ValueError):
                coast.coast_options(HERE, 3)

    def test_saved_ids_once_only_and_absent_afterwards(self):
        rows = hunt(FISH[:4])
        self.assertEqual(coast.coast_trace(rows, set(FISH), FISH[4:], 4, 30), 0)
        for lines, ids, remaining in ((rows, FISH[1:], []), (rows, FISH, FISH[2:]),
                                      (hunt(FISH[:3]+FISH[:1]), FISH, []), (rows[:-2]+rows[-1:], FISH, [])):
            with self.subTest(ids=ids, remaining=remaining, lines=len(lines)), self.assertRaises(ValueError):
                coast.coast_trace(lines, ids, remaining, 4, 30)

    def test_ordinary_swimming_pickaxe_melee(self):
        rows = hunt(FISH[:4])
        for case in ((1, "NATURAL", "SPAWNER"), (1, "bucket=false", "bucket=true"), (1, "hp=3.0", "hp=1"),
                     (1, "ai=true", "ai=false"), (1, "move=0.2", "move=0.0"), (1, "move=0.2", "move=inf"),
                     (1, "dist=1.3", "dist=10"), (1, "air=231", "air=60"), (1, "strength=1.0", "strength=0.4"),
                     (2, "tick=164", "tick=152"), (2, "total=1", "total=2"), (2, "wear=32", "wear=31"),
                     (2, "food=20", "food=7")):
            with self.subTest(case=case), self.assertRaises(ValueError):
                coast.coast_trace(change(rows, *case), FISH, [], 4, 30)


def truth(flag):
    return "true" if flag else "false"


def bench(part, stones):
    buy, reload = part == "buyThird", part == "reloadThird"
    initial = 3 if reload else 2
    final = initial + buy
    bond = 24 if part == "blockThird" else 25
    gems = 0 if reload else 2
    left, extra = gems - 2*buy, stones - 16*buy
    payment = 0 if reload else stones

    def button(active):
        return "THIRD_BUTTON enabled=" + truth(active) + " handled=true"

    def stock(event, tick, stage, diamonds, lapis, revision):
        return (f"THIRD_STOCK event={event} tick={tick} soul={shop.SOUL} stage={stage} bond={bond} revision={revision}"
                f" xp=43 diamonds={diamonds} lapis={lapis} third={truth(stage==3)}")

    def move(source, target, item, n):
        return f"THIRD_MOVE from={source} to={target} item={item} count={n}"

    def menu(event, tick, paid):
        stage = final if paid else initial
        return (f"THIRD_MENU event={event} tick={tick} soul={shop.SOUL} stage={stage} next={stage+1} bond={bond}"
                f" revision={456+paid} diamonds={left if paid else gems} lapis={extra if paid else payment}"
                f" paid={truth(paid)} id=1")

    rows = [stock("before", 1, initial, gems, stones, 456), move(60, 0, BLADE + str(initial), 1)]
    if not reload:
        rows += [move(27, 1, cave.DIAMOND, 2), move(29, 2, cave.LAPIS, stones)]
    rows += [menu("ready", 50, False), button(buy), menu("clicked", 80, buy)]
    if buy:
        rows += [button(False), menu("repeat", 100, True)]
    rows += ["THIRD_REPLAY id=1 button=0", menu("late", 120, buy)]
    if not reload and extra:
        rows.append(move(2, 29, cave.LAPIS, extra))
    if left:
        rows.append(move(1, 27, cave.DIAMOND, left))
    rows += [move(0, 60, BLADE + str(final), 1), stock("after", 150, final, left, extra, 456 + buy)]
    return rows


def paid_state(stage):
    player = {6: {"id": BLADE + str(stage), "Slot": 6, "count": 1},
              9: {"id": cave.LAPIS, "Slot": 9, "count": 20 if stage == 2 else 4}}
    if stage == 2:
        player[11] = {"id": cave.DIAMOND, "Slot": 11, "count": 2}
    team = dict(uuid=OWNER.hex, started={}, completed={}, task_progress={}, claimed_rewards={})
    personal = {}
    for i in range(2, stage+1):
        qid, task = shop.IDS[i]
        for code in (qid, task):
            team["started"][code] = 100*i
            team["completed"][code] = 100*i + 8
        team["task_progress"][task] = 1
        personal[shop.ENTRY+str(i)] = {"done": True, "criteria": {"complete": str(i)}}
    return dict(inventory=player, slot=6, selected=6, record=dict(stage=stage, revision=454+stage),
                xp=43, personal=personal, team=team, stats={})


class WorkshopControls(unittest.TestCase):
    def test_block_retry_exact_payment_surplus_and_reload(self):
        for part, stones in (("blockThird", 16), ("buyThird", 16), ("buyThird", 20),
                             ("buyThird", 24), ("reloadThird", 0), ("reloadThird", 5)):
            with self.subTest(part=part, stones=stones):
                buy = part == "buyThird"
                amount = 0 if part == "reloadThird" else 2
                result = shop.workshop_trace(bench(part, stones), part, 456, 43, amount, stones)
                self.assertEqual(result["revision"], 456 + buy)
                self.assertEqual(result["lapis"], stones - 16*buy)

    def test_no_missing_phases_or_unacknowledged_moves(self):
        for part, stones in (("blockThird", 20), ("buyThird", 16), ("buyThird", 20), ("reloadThird", 4)):
            rows = bench(part, stones)
            for i in range(len(rows)):
                with self.subTest(part=part, missing=i), self.assertRaises(ValueError):
                    shop.workshop_trace(rows[:i]+rows[i+1:], part, 456, 43, 0 if part == "reloadThird" else 2, stones)

    def test_disabled_buttons_consuming_input_do_not_prove_payment(self):
        rows = bench("buyThird", 20)
        for case in ((0, "bond=25", "bond=24"), (1, "from=60", "from=12"), (3, "count=20", "count=16"),
                     (4, "next=3", "next=4"), (5, "handled=true", "handled=false"),
                     (7, "enabled=false", "enabled=true"), (8, "revision=457", "revision=458"),
                     (9, "button=0", "button=1"), (10, "lapis=4", "lapis=0"), (10, "id=1", "id=2"),
                     (11, "to=29", "to=28"), (-1, "xp=43", "xp=42"), (-1, "third=true", "third=false")):
            with self.subTest(case=case), self.assertRaises(ValueError):
                shop.workshop_trace(change(rows, *case), "buyThird", 456, 43, 2, 20)

    def test_durable_receipt_and_refunds(self):
        before, after = paid_state(2), paid_state(3)
        untouched = deepcopy(before)
        self.assertEqual(shop.exact_payment(before, after, True), (2, 20))
        self.assertEqual(before, untouched)
        self.assertEqual(shop.exact_payment(before, before, False), (2, 20))
        self.assertEqual(shop.exact_payment(after, after, False), (0, 4))
        for key, wrong in (("revision", 458), ("stage", 4)):
            damaged = deepcopy(after)
            damaged["record"][key] = wrong
            with self.subTest(key=key), self.assertRaises(ValueError):
                shop.exact_payment(before, damaged, True)
        for damage in ("lost", "extra", "moved", "reward", "timestamp"):
            stale = deepcopy(after)
            if damage in ("lost", "extra"):
                stale["inventory"][9]["count"] = 0 if damage == "lost" else 5
            elif damage == "moved":
                stale["inventory"][10] = stale["inventory"].pop(9)
            elif damage == "reward":
                stale["team"]["claimed_rewards"]["stray"] = 1
            else:
                stale["team"]["completed"][shop.IDS[2][0]] += 1
            with self.subTest(damage=damage), self.assertRaises(ValueError):
                shop.exact_payment(before, stale, True)

    def test_both_ftb_and_personal_records_are_required(self):
        state = paid_state(3)
        shop.stamps(state["team"], state["personal"], 3, OWNER)
        for case in ("task", "quest", "partial", "criterion", "owner", "next_stage"):
            sample = deepcopy(state)
            qid, task = shop.IDS[3]
            if case == "task":
                del sample["team"]["task_progress"][task]
            elif case == "quest":
                del sample["team"]["completed"][qid]
            elif case == "partial":
                sample["personal"][shop.ENTRY+"3"]["done"] = False
            elif case == "criterion":
                sample["personal"][shop.ENTRY+"3"]["criteria"] = {"fake": "third"}
            elif case == "owner":
                sample["team"]["uuid"] = UUID(int=200).hex
            else:
                sample["team"]["started"][shop.IDS[4][0]] = 99
            with self.subTest(case=case), self.assertRaises(ValueError):
                shop.stamps(sample["team"], sample["personal"], 3, OWNER)


if __name__ == "__main__":
    unittest.main()
