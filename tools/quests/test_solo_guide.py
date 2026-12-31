"""Exercise the offline guide with the current bilingual release and exported quest pack."""

import json
import unittest

from tools.quests.solo_guide import ROOT, RELEASE, collect, objective, supper_menu


class SoloGuideTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        jar = ROOT / "1.21.1NeoForge/build/libs" / json.loads(RELEASE.read_bytes())["file"]
        data, _ = collect(jar)
        cls.data = data
        cls.quests = {row["id"][1:]: row for row in data["quests"]}

    def test_entry(self):
        text, key = self.quests["5093C5A19DFEFCB0"]["targets"][0]
        self.assertEqual("absmod:progression/root", key)
        self.assertIn("观察手册", text[0])
        self.assertIn("raw cod", text[1])

    def test_quest_objectives_and_levels(self):
        self.assertEqual(396, len(self.quests))
        self.assertEqual(400, sum(len(q["targets"]) for q in self.quests.values()))
        self.assertEqual(20, sum(bool(q["levels"]) for q in self.quests.values()))
        self.assertEqual(1, sum(q["chooseOne"] for q in self.quests.values()))
        self.assertTrue(self.quests["3E60000000000000"]["chooseOne"])
        self.assertEqual(4, len(self.quests["3E60000000000000"]["deps"]))

    def test_paw_imprint_distinguishes_the_tool_from_the_quest_prerequisite(self):
        paw = self.quests["0D575533E7E4BE32"]
        self.assertEqual(["q10D294E7E7DE7BAA"], paw["deps"])
        self.assertEqual("absmod:progression/paw_crystal", paw["targets"][0][1])
        for locale, (dark, replay) in enumerate((("暗刀", "不用重刻"), ("dark blade", "No second imprint"))):
            body = " ".join(paw["body"][locale])
            self.assertIn(self.quests["10D294E7E7DE7BAA"]["title"][locale], body)
            self.assertIn(dark, body)
            self.assertIn(replay, body)

    def test_homecoming(self):
        expected = "sample victory picnic deep wish encore".split()
        recent = [q for q in self.quests.values() if q.get("guide") and int(q["guide"][1:]) >= 173]
        self.assertEqual(84, len(recent))
        for offset, name in enumerate(expected):
            row = self.quests[f"56D0715C110000{0xC9 + offset:02X}"]
            self.assertEqual("p" + str(227 + offset), row["guide"])
            self.assertEqual([], row["deps"])
            self.assertEqual(0, row["levels"])
            self.assertEqual(["absmod:progression/homecoming/" + name], [key for _, key in row["targets"]])

    def test_geode_route_maps_each_tap_to_its_personal_guide_page(self):
        for offset, name in enumerate("signal closer chord cradle cluster sow".split()):
            row = self.quests[f"56D0715C110000{0xE5 + offset:02X}"]
            self.assertEqual("p" + str(239 + offset), row["guide"])
            self.assertEqual([], row["deps"])
            self.assertEqual(0, row["levels"])
            self.assertEqual(["absmod:progression/sounding/" + name], [key for _, key in row["targets"]])

    def test_fishing_stops_have_their_own_page_and_no_payment(self):
        for offset, name in enumerate("cast catch lantern pair steam gift".split()):
            row = self.quests[f"56D0715C110000{0xEB + offset:02X}"]
            self.assertEqual("p" + str(245 + offset), row["guide"])
            self.assertEqual([], row["deps"])
            self.assertEqual(0, row["levels"])
            self.assertEqual(["absmod:progression/spring_fishing/" + name], [key for _, key in row["targets"]])

    def test_supper_pages_and_quests_link_both_ways_without_gates_or_rewards(self):
        self.assertEqual(256, len(self.data["pages"]))
        self.assertEqual(["p245", "p251", "p256"], self.data["stops"][-3:])
        for offset, name in enumerate("meal tea cordial lantern cat menu".split()):
            row = self.quests[f"56D0715C110000{0xF1 + offset:02X}"]
            page = self.data["pages"][250 + offset]
            self.assertEqual("p" + str(251 + offset), row["guide"])
            self.assertEqual(row["guide"], page["id"])
            self.assertEqual([row["id"]], page["links"])
            self.assertEqual([], row["deps"])
            self.assertEqual(0, row["levels"])
            self.assertEqual(["absmod:progression/spring_supper/" + name], [key for _, key in row["targets"]])

    def test_supper_materials_are_for_one_bottle_and_pair_with_each_fish(self):
        tea, cordial = self.data["supper"]
        self.assertEqual({"香樱花": 1, "蜂蜜瓶": 1, "玻璃瓶": 1}, {k[0]: n for k, n in tea["materials"]})
        self.assertEqual({"Dew Cherries": 2, "Sugar": 1, "Glass Bottle": 1}, {k[1]: n for k, n in cordial["materials"]})
        self.assertIn("Fire Resistance", tea["effect"][1])
        self.assertIn("海豚的恩惠", cordial["effect"][0])
        self.assertEqual([["鳕鱼配蜜茶", "Cod with honey tea"], ["鲑鱼配蜜茶", "Salmon with honey tea"]], tea["pairs"])
        self.assertEqual([["鳕鱼配果饮", "Cod with cordial"], ["鲑鱼配果饮", "Salmon with cordial"]], cordial["pairs"])

    def test_menu_rejects_a_single_choice_between_four_pairings(self):
        pairs = ["cod_tea", "cod_cordial", "salmon_tea", "salmon_cordial"]
        menu = {"criteria": dict.fromkeys(pairs), "requirements": [pairs]}
        with self.assertRaisesRegex(ValueError, "four separate supper pairings"):
            supper_menu(None, {"absmod:progression/spring_supper/menu": menu}, [])

    def test_tray_routes_link_to_the_right_instructions(self):
        names = ("seed", "chime", "harvest", "tint", "blossom", "harmony")
        for suffix, (name, page) in enumerate(zip(names, (233, 235, 236, 234, 237, 238), strict=True), 0xDF):
            row = self.quests[f"56D0715C110000{suffix:02X}"]
            self.assertEqual("p" + str(page), row["guide"])
            self.assertEqual([], row["deps"])
            self.assertEqual(0, row["levels"])
            self.assertEqual(["absmod:progression/spring_tray/" + name], [key for _, key in row["targets"]])

    def test_nether_echoes(self):
        for index, name in enumerate(("lion", "scorpion", "phoenix", "trio", "exchange", "repeat"), 0xD9):
            row = self.quests[f"56D0715C110000{index:02X}"]
            self.assertEqual([], row["deps"])
            self.assertEqual(0, row["levels"])
            self.assertEqual(["absmod:progression/nether_echoes/" + name], [key for _, key in row["targets"]])

    def test_orchard_route(self):
        for index, name in enumerate(("gather", "pair", "pick", "cordial", "tart", "spring"), 0xD3):
            row = self.quests[f"56D0715C110000{index:02X}"]
            self.assertEqual([], row["deps"])
            self.assertEqual(0, row["levels"])
            self.assertEqual(["absmod:progression/orchard/" + name], [key for _, key in row["targets"]])

    def test_duel_records(self):
        for index, name in enumerate(("hart_return", "fox_reload", "hare_draw", "wing_cast"), 0xCF):
            row = self.quests[f"56D0715C110000{index:02X}"]
            self.assertEqual([], row["deps"])
            self.assertEqual(0, row["levels"])
            self.assertEqual(["absmod:progression/duel/" + name], [key for _, key in row["targets"]])

    def test_counters(self):
        for uid, name, count in (
            ("3CA0000000000000", "僵尸", 3),
            ("3CB0000000000000", "金苹果", 8),
            ("1C00000000000001", "烈焰人", 5),
            ("2300000000000001", "末地石", 64),
            ("2500000000000001", "末影珍珠", 16),
            ("3E90000000000000", "导灵玉", 4),
        ):
            with self.subTest(id=uid):
                (zh, en), _ = self.quests[uid]["targets"][0]
                self.assertTrue(zh.endswith(f"{name} × {count}"))
                self.assertTrue(en.endswith(f" × {count}"))

    def test_five_distinct_stacks(self):
        row = self.quests["1600000000000001"]
        self.assertEqual(3, row["levels"])
        self.assertEqual(5, len(set(key for _, key in row["targets"])))
        for labels, _ in row["targets"]:
            self.assertTrue(all(text.endswith(" × 3") for text in labels))

    def test_unknown_types_and_invalid_counts(self):
        for task in (
            {"type": "unknown"},
            {"type": "kill", "entity": "minecraft:zombie", "value": 0},
            {"type": "item", "item": {"id": "minecraft:end_stone", "count": 64}},
            {"type": "item", "item": {"id": "minecraft:end_stone", "count": 1}, "count": -4},
            {"type": "advancement", "advancement": "abyssredemptiondaomod:join_sect", "criterion": "other"},
            {"type": "advancement", "advancement": "absmod:missing", "criterion": ""},
        ):
            with self.subTest(task=task), self.assertRaises(ValueError):
                objective(dict(task, id="example"), {}, [])


if __name__ == "__main__":
    unittest.main()
