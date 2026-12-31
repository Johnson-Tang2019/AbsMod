"""Regression tests for 1.21.1 FTB serialization and upgrade identity."""

from copy import deepcopy
import json
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest

if __package__:
    from .prepare_update import ALIASES, MAIN, QUESTS, comparable, plan, read_table, remap, stage
else:
    from prepare_update import ALIASES, MAIN, QUESTS, comparable, plan, read_table, remap, stage


class QuestUpdateTest(unittest.TestCase):
    def setUp(self):
        self.main = read_table(QUESTS / "chapters" / MAIN)
        self.old = deepcopy(self.main)
        self.old["quests"] = self.old["quests"][:175]

    def test_unloaded_legacy_export(self):
        old = remap(self.old, {new: old for old, new in ALIASES.items()})
        fixed, aliases = plan(old)
        self.assertEqual(fixed, self.main)
        self.assertEqual(aliases, {})
        self.assertEqual(len(ALIASES), 29)
        self.assertEqual(sum(len(q.get("dependencies", [])) for q in fixed["quests"]), 180)

    def test_tempering_appends_only(self):
        previous = deepcopy(self.main)
        old_rows = previous["quests"] = previous["quests"][:191]
        updated, changed = plan(previous)
        self.assertEqual(changed, {})
        self.assertEqual(updated["quests"][:191], old_rows)
        self.assertEqual(len(updated["quests"]), 365)
        self.assertEqual(sum(len(q.get("dependencies", [])) for q in old_rows), 157)
        self.assertTrue(all(row["optional"] and row["tasks"][0]["advancement"].startswith(
            "absmod:progression/tempering/") for row in updated["quests"][191:199]))
        self.assertEqual(plan(updated), (updated, {}))

    def test_patrol_appends_only(self):
        previous = deepcopy(self.main)
        previous["quests"] = previous["quests"][:247]
        updated, aliases = plan(previous)
        self.assertEqual(aliases, {})
        self.assertEqual(updated["quests"][:247], previous["quests"])
        names = ("overworld", "nether", "end", "focus", "relay", "complete")
        for i, (row, key) in enumerate(zip(updated["quests"][247:253], names, strict=True), 0x81):
            self.assertEqual(row["id"], f"56D0715C110000{i:02X}")
            self.assertTrue(row["optional"] and not row.get("dependencies") and not row["rewards"])
            task, = row["tasks"]
            self.assertEqual(task["id"], f"56D0715C220000{i:02X}")
            self.assertEqual(task["advancement"], "absmod:progression/patrol/" + key)
        self.assertEqual(plan(updated), (updated, {}))

    def test_encore_appends_only(self):
        previous = deepcopy(self.main)
        previous["quests"] = previous["quests"][:253]
        updated, aliases = plan(previous)
        self.assertEqual(aliases, {})
        self.assertEqual(updated["quests"][:253], previous["quests"])
        names = ("start", "repeat", "blade", "bow", "staff", "relay")
        for i, (row, key) in enumerate(zip(updated["quests"][253:259], names, strict=True), 0x87):
            self.assertEqual(row["id"], f"56D0715C110000{i:02X}")
            self.assertTrue(row["optional"] and not row.get("dependencies") and not row["rewards"])
            task, = row["tasks"]
            self.assertEqual(task["id"], f"56D0715C220000{i:02X}")
            self.assertEqual(task["advancement"], "absmod:progression/technique_encore/" + key)
        self.assertEqual(plan(updated), (updated, {}))

    def test_field_temper_appends_only(self):
        previous = deepcopy(self.main)
        previous["quests"] = previous["quests"][:259]
        updated, aliases = plan(previous)
        self.assertEqual(aliases, {})
        self.assertEqual(updated["quests"][:259], previous["quests"])
        names = ("sample", "defeat", "complete", "overworld", "nether", "end")
        for i, (row, key) in enumerate(zip(updated["quests"][259:265], names, strict=True), 0x8D):
            self.assertEqual(row["id"], f"56D0715C110000{i:02X}")
            self.assertTrue(row["optional"] and not row.get("dependencies") and not row["rewards"])
            task, = row["tasks"]
            self.assertEqual(task["id"], f"56D0715C220000{i:02X}")
            self.assertEqual(task["advancement"], "absmod:progression/field_temper/" + key)
        self.assertEqual(plan(updated), (updated, {}))

    def test_mineral_step_appends_only(self):
        previous = deepcopy(self.main)
        previous["quests"] = previous["quests"][:265]
        updated, aliases = plan(previous)
        self.assertEqual(aliases, {})
        self.assertEqual(updated["quests"][:265], previous["quests"])
        names = ("first", "dawn", "ember", "tide", "complete", "follow_up")
        for i, (row, key) in enumerate(zip(updated["quests"][265:271], names, strict=True), 0x93):
            self.assertEqual(row["id"], f"56D0715C110000{i:02X}")
            self.assertTrue(row["optional"] and not row.get("dependencies") and not row["rewards"])
            task, = row["tasks"]
            self.assertEqual(task["id"], f"56D0715C220000{i:02X}")
            self.assertEqual(task["advancement"], "absmod:progression/mineral_step/" + key)
        self.assertEqual(plan(updated), (updated, {}))

    def test_listening_guard_appends_only(self):
        previous = deepcopy(self.main)
        previous["quests"] = previous["quests"][:271]
        updated, aliases = plan(previous)
        self.assertEqual(aliases, {})
        self.assertEqual(updated["quests"][:271], previous["quests"])
        names = ("ready", "deflect", "answer", "night", "sidestep", "steadfast")
        for i, (row, key) in enumerate(zip(updated["quests"][271:277], names, strict=True), 0x99):
            self.assertEqual(row["id"], f"56D0715C110000{i:02X}")
            self.assertTrue(row["optional"] and not row.get("dependencies") and not row["rewards"])
            task, = row["tasks"]
            self.assertEqual(task["id"], f"56D0715C220000{i:02X}")
            self.assertEqual(task["advancement"], "absmod:progression/listening_guard/" + key)
        self.assertEqual(plan(updated), (updated, {}))

    def test_picnic_appends_only(self):
        previous = deepcopy(self.main)
        previous["quests"] = previous["quests"][:277]
        updated, aliases = plan(previous)
        self.assertEqual(aliases, {})
        self.assertEqual(updated["quests"][:277], previous["quests"])
        names = ("share", "wish", "pair", "camp", "moon", "album")
        for i, (row, key) in enumerate(zip(updated["quests"][277:283], names, strict=True), 0x9F):
            self.assertEqual(row["id"], f"56D0715C110000{i:02X}")
            self.assertTrue(row["optional"] and not row.get("dependencies") and not row["rewards"])
            task, = row["tasks"]
            self.assertEqual(task["id"], f"56D0715C220000{i:02X}")
            self.assertEqual(task["advancement"], "absmod:progression/picnic/" + key)
        self.assertEqual(plan(updated), (updated, {}))

    def test_treasure_appends_only(self):
        previous = deepcopy(self.main)
        previous["quests"] = previous["quests"][:283]
        updated, aliases = plan(previous)
        self.assertEqual(aliases, {})
        self.assertEqual(updated["quests"][:283], previous["quests"])
        names = ("riddle", "trace", "attune", "clear", "volumes", "all")
        for i, (row, key) in enumerate(zip(updated["quests"][283:289], names, strict=True), 0xA5):
            self.assertEqual(row["id"], f"56D0715C110000{i:02X}")
            self.assertTrue(row["optional"] and not row.get("dependencies") and not row["rewards"])
            task, = row["tasks"]
            self.assertEqual(task["id"], f"56D0715C220000{i:02X}")
            self.assertEqual(task["advancement"], "absmod:progression/treasure/" + key)
        self.assertEqual(plan(updated), (updated, {}))

    def test_ranged_appends_only(self):
        previous = deepcopy(self.main)
        previous["quests"] = previous["quests"][:289]
        updated, aliases = plan(previous)
        self.assertEqual(aliases, {})
        self.assertEqual(updated["quests"][:289], previous["quests"])
        names = ("middle", "close_in", "all_ranges", "left", "right", "reverse")
        for i, (row, key) in enumerate(zip(updated["quests"][289:295], names, strict=True), 0xAB):
            self.assertEqual(row["id"], f"56D0715C110000{i:02X}")
            self.assertTrue(row["optional"] and not row.get("dependencies") and not row["rewards"])
            task, = row["tasks"]
            self.assertEqual(task["id"], f"56D0715C220000{i:02X}")
            self.assertEqual(task["advancement"], "absmod:progression/ranged/" + key)
        self.assertEqual(plan(updated), (updated, {}))

    def test_gun_practice_appends_only(self):
        previous = deepcopy(self.main)
        previous["quests"] = previous["quests"][:295]
        updated, aliases = plan(previous)
        self.assertEqual(aliases, {})
        self.assertEqual(updated["quests"][:295], previous["quests"])
        names = ("tempo", "switch", "loop", "reload", "follow", "reserve")
        for i, (row, key) in enumerate(zip(updated["quests"][295:301], names, strict=True), 0xB1):
            self.assertEqual(row["id"], f"56D0715C110000{i:02X}")
            self.assertTrue(row["optional"] and not row.get("dependencies") and not row["rewards"])
            task, = row["tasks"]
            self.assertEqual(task["id"], f"56D0715C220000{i:02X}")
            self.assertEqual(task["advancement"], "absmod:progression/gun_practice/" + key)
        self.assertEqual(plan(updated), (updated, {}))

    def test_geology_appends_only(self):
        previous = deepcopy(self.main)
        previous["quests"] = previous["quests"][:301]
        updated, aliases = plan(previous)
        self.assertEqual(aliases, {})
        self.assertEqual(updated["quests"][:301], previous["quests"])
        names = ("first", "echo", "layers", "span", "methods", "worlds")
        for i, (row, key) in enumerate(zip(updated["quests"][301:307], names, strict=True), 0xB7):
            self.assertEqual(row["id"], f"56D0715C110000{i:02X}")
            self.assertTrue(row["optional"] and not row.get("dependencies") and not row["rewards"])
            task, = row["tasks"]
            self.assertEqual(task["id"], f"56D0715C220000{i:02X}")
            self.assertEqual(task["advancement"], "absmod:progression/geology/" + key)
        self.assertEqual(plan(updated), (updated, {}))

    def test_reserve_appends_only(self):
        previous = deepcopy(self.main)
        previous["quests"] = previous["quests"][:307]
        updated, aliases = plan(previous)
        self.assertEqual(aliases, {})
        self.assertEqual(updated["quests"][:307], previous["quests"])
        names = ("fit", "trigger", "refill", "dawn", "ember", "tide")
        for i, (row, key) in enumerate(zip(updated["quests"][307:313], names, strict=True), 0xBD):
            self.assertEqual(row["id"], f"56D0715C110000{i:02X}")
            self.assertTrue(row["optional"] and not row.get("dependencies") and not row["rewards"])
            task, = row["tasks"]
            self.assertEqual(task["id"], f"56D0715C220000{i:02X}")
            self.assertEqual(task["advancement"], "absmod:progression/reserve/" + key)
        self.assertEqual(plan(updated), (updated, {}))

    def test_ore_charms_appends_only(self):
        previous = deepcopy(self.main)
        previous["quests"] = previous["quests"][:313]
        updated, aliases = plan(previous)
        self.assertEqual(aliases, {})
        self.assertEqual(updated["quests"][:313], previous["quests"])
        names = ("bind", "trace", "gather", "silk", "duet", "bloom")
        for i, (row, key) in enumerate(zip(updated["quests"][313:319], names, strict=True), 0xC3):
            self.assertEqual(row["id"], f"56D0715C110000{i:02X}")
            self.assertTrue(row["optional"] and not row.get("dependencies") and not row["rewards"])
            task, = row["tasks"]
            self.assertEqual(task["id"], f"56D0715C220000{i:02X}")
            self.assertEqual(task["advancement"], "absmod:progression/ore_charms/" + key)
        self.assertEqual(plan(updated), (updated, {}))

    def test_homecoming_appends_only(self):
        previous = deepcopy(self.main)
        previous["quests"] = previous["quests"][:319]
        updated, aliases = plan(previous)
        self.assertEqual(aliases, {})
        self.assertEqual(updated["quests"][:319], previous["quests"])
        names = ("sample", "victory", "picnic", "deep", "wish", "encore")
        for i, (row, key) in enumerate(zip(updated["quests"][319:325], names, strict=True), 0xC9):
            self.assertEqual(row["id"], f"56D0715C110000{i:02X}")
            self.assertTrue(row["optional"] and not row.get("dependencies") and not row["rewards"])
            task, = row["tasks"]
            self.assertEqual(task["id"], f"56D0715C220000{i:02X}")
            self.assertEqual(task["advancement"], "absmod:progression/homecoming/" + key)
        self.assertEqual(plan(updated), (updated, {}))

    def test_spring_supper_appends_only_optional_personal_advancements(self):
        previous = deepcopy(self.main)
        previous["quests"] = previous["quests"][:359]
        updated, aliases = plan(previous)
        self.assertEqual(aliases, {})
        self.assertEqual(updated["quests"][:359], previous["quests"])
        names = ("meal", "tea", "cordial", "lantern", "cat", "menu")
        for suffix, (row, name) in enumerate(zip(updated["quests"][359:365], names, strict=True), 0xF1):
            self.assertEqual(row["id"], f"56D0715C110000{suffix:02X}")
            self.assertTrue(row["optional"] and not row.get("dependencies") and not row["rewards"])
            task, = row["tasks"]
            self.assertEqual(task["id"], f"56D0715C220000{suffix:02X}")
            self.assertEqual(task["advancement"], "absmod:progression/spring_supper/" + name)
        self.assertEqual(plan(updated), (updated, {}))

    def test_spring_fishing_appends_only_optional_personal_advancements(self):
        previous = deepcopy(self.main)
        previous["quests"] = previous["quests"][:353]
        updated, aliases = plan(previous)
        self.assertEqual(aliases, {})
        self.assertEqual(updated["quests"][:353], previous["quests"])
        names = ("cast", "catch", "lantern", "pair", "steam", "gift")
        for suffix, (row, name) in enumerate(zip(updated["quests"][353:359], names, strict=True), 0xEB):
            self.assertEqual(row["id"], f"56D0715C110000{suffix:02X}")
            self.assertTrue(row["optional"] and not row.get("dependencies") and not row["rewards"])
            task, = row["tasks"]
            self.assertEqual(task["id"], f"56D0715C220000{suffix:02X}")
            self.assertEqual(task["advancement"], "absmod:progression/spring_fishing/" + name)
        self.assertEqual(plan(updated), (updated, {}))

    def test_sounding_appends_only_optional_personal_advancements(self):
        previous = deepcopy(self.main)
        previous["quests"] = previous["quests"][:347]
        updated, aliases = plan(previous)
        self.assertEqual(aliases, {})
        self.assertEqual(updated["quests"][:347], previous["quests"])
        names = ("signal", "closer", "chord", "cradle", "cluster", "sow")
        for suffix, (row, name) in enumerate(zip(updated["quests"][347:353], names, strict=True), 0xE5):
            self.assertEqual(row["id"], f"56D0715C110000{suffix:02X}")
            self.assertTrue(row["optional"] and not row.get("dependencies") and not row["rewards"])
            task, = row["tasks"]
            self.assertEqual(task["id"], f"56D0715C220000{suffix:02X}")
            self.assertEqual(task["advancement"], "absmod:progression/sounding/" + name)
        self.assertEqual(plan(updated), (updated, {}))

    def test_crystal_tray_extends_the_nether_release(self):
        previous = deepcopy(self.main)
        previous["quests"] = previous["quests"][:341]
        updated, aliases = plan(previous)
        self.assertEqual(aliases, {})
        self.assertEqual(updated["quests"][:341], previous["quests"])
        names = ("seed", "chime", "harvest", "tint", "blossom", "harmony")
        for suffix, (row, name) in enumerate(zip(updated["quests"][341:347], names, strict=True), 0xDF):
            self.assertEqual(row["id"], f"56D0715C110000{suffix:02X}")
            self.assertTrue(row["optional"] and not row.get("dependencies") and not row["rewards"])
            task, = row["tasks"]
            self.assertEqual(task["id"], f"56D0715C220000{suffix:02X}")
            self.assertEqual(task["advancement"], "absmod:progression/spring_tray/" + name)
        self.assertEqual(plan(updated), (updated, {}))

    def test_nether_echoes_keep_older_orchard_steps(self):
        previous = deepcopy(self.main)
        previous["quests"] = previous["quests"][:335]
        updated, aliases = plan(previous)
        self.assertEqual(aliases, {})
        self.assertEqual(updated["quests"][:335], previous["quests"])
        names = ("lion", "scorpion", "phoenix", "trio", "exchange", "repeat")
        for i, (row, key) in enumerate(zip(updated["quests"][335:341], names, strict=True), 0xD9):
            self.assertEqual(row["id"], f"56D0715C110000{i:02X}")
            self.assertTrue(row["optional"] and not row.get("dependencies") and not row["rewards"])
            task, = row["tasks"]
            self.assertEqual(task["id"], f"56D0715C220000{i:02X}")
            self.assertEqual(task["advancement"], "absmod:progression/nether_echoes/" + key)
        self.assertEqual(plan(updated), (updated, {}))

    def test_orchard_appends_without_rewriting_duels(self):
        previous = deepcopy(self.main)
        previous["quests"] = previous["quests"][:329]
        updated, aliases = plan(previous)
        self.assertEqual(aliases, {})
        self.assertEqual(updated["quests"][:329], previous["quests"])
        names = ("gather", "pair", "pick", "cordial", "tart", "spring")
        for i, (row, key) in enumerate(zip(updated["quests"][329:335], names, strict=True), 0xD3):
            self.assertEqual(row["id"], f"56D0715C110000{i:02X}")
            self.assertTrue(row["optional"] and not row.get("dependencies") and not row["rewards"])
            task, = row["tasks"]
            self.assertEqual(task["id"], f"56D0715C220000{i:02X}")
            self.assertEqual(task["advancement"], "absmod:progression/orchard/" + key)
        self.assertEqual(plan(updated), (updated, {}))

    def test_duels_append_without_rewriting_homecoming(self):
        previous = deepcopy(self.main)
        previous["quests"] = previous["quests"][:325]
        updated, aliases = plan(previous)
        self.assertEqual(aliases, {})
        self.assertEqual(updated["quests"][:325], previous["quests"])
        names = ("hart_return", "fox_reload", "hare_draw", "wing_cast")
        for i, (row, key) in enumerate(zip(updated["quests"][325:329], names, strict=True), 0xCF):
            self.assertEqual(row["id"], f"56D0715C110000{i:02X}")
            self.assertTrue(row["optional"] and not row.get("dependencies") and not row["rewards"])
            task, = row["tasks"]
            self.assertEqual(task["id"], f"56D0715C220000{i:02X}")
            self.assertEqual(task["advancement"], "absmod:progression/duel/" + key)
        self.assertEqual(plan(updated), (updated, {}))

    def test_reviews_append_without_rewriting_personal_routes(self):
        previous = deepcopy(self.main)
        previous["quests"] = previous["quests"][:241]
        updated, aliases = plan(previous)
        self.assertEqual(aliases, {})
        self.assertEqual(updated["quests"][:241], previous["quests"])
        steps = updated["quests"][241:247]
        self.assertEqual(len(steps), 6)
        for i, name in enumerate(("clear", "again", "clean", "overworld", "nether", "end")):
            row = steps[i]
            self.assertTrue(row["optional"])
            self.assertFalse(row["rewards"])
            self.assertEqual(row["tasks"][0]["advancement"], "absmod:progression/review/" + name)
            self.assertEqual(row.get("dependencies", []), [steps[0]["id"]] if i == 1 else [])
        self.assertEqual(plan(updated), (updated, {}))

    def test_practice_and_treks_preserve_existing_surveys(self):
        previous = deepcopy(self.main)
        previous["quests"] = previous["quests"][:235]
        updated, aliases = plan(previous)
        self.assertEqual(aliases, {})
        self.assertEqual(updated["quests"][:235], previous["quests"])
        steps = updated["quests"][235:241]
        keys = ["practice/draw", "practice/chain", "practice/step", "trek/opal", "trek/silver", "trek/tide"]
        for i, (row, key) in enumerate(zip(steps, keys, strict=True)):
            self.assertTrue(row["optional"])
            self.assertFalse(row["rewards"])
            self.assertEqual(row["tasks"][0]["advancement"], "absmod:progression/" + key)
            self.assertEqual(row.get("dependencies", []), [steps[i - 1]["id"]] if i in (1, 2) else [])
        self.assertEqual(plan(updated), (updated, {}))

    def test_surveys_append_to_existing_journeys(self):
        previous = deepcopy(self.main)
        previous["quests"] = previous["quests"][:223]
        updated, aliases = plan(previous)
        self.assertEqual(aliases, {})
        self.assertEqual(updated["quests"][:223], previous["quests"])
        survey = updated["quests"][223:235]
        self.assertEqual(len(survey), 12)
        self.assertTrue(all(row["optional"] and not row.get("dependencies") and not row["rewards"]
                            and row["tasks"][0]["advancement"].startswith("absmod:progression/survey/")
                            for row in survey))
        self.assertEqual(plan(updated), (updated, {}))

    def test_journeys_append_after_tempering(self):
        previous = deepcopy(self.main)
        original = previous["quests"] = previous["quests"][:199]
        updated, local = plan(previous)
        self.assertEqual((updated["quests"][:199], local), (original, {}))
        self.assertEqual(sum(len(q.get("dependencies", [])) for q in original), 163)
        self.assertEqual(len(updated["quests"][199:223]), 24)
        self.assertTrue(all(q["optional"] and not q["rewards"] for q in updated["quests"][199:]))
        self.assertEqual(plan(updated), (updated, {}))

    def test_previously_loaded_instance(self):
        # FTB assigned different valid IDs and dropped references to unreadable strings.
        retained = {key: f"{0x7510000000000000 + i:016X}" for i, key in enumerate(ALIASES.values())}
        migrated = remap(self.old, retained)
        for quest in migrated["quests"]:
            quest["dependencies"] = [key for key in quest.get("dependencies", []) if key not in retained.values()]
        with TemporaryDirectory() as work:
            old = Path(work) / MAIN
            old.write_text(json.dumps(migrated), encoding="utf-8")
            output = Path(work) / "new"
            stage(old, output)
            self.assertEqual(read_table(old), migrated)
            self.assertEqual(read_table(output / MAIN), remap(self.main, retained))
            self.assertEqual(read_table(output / "local-ids.json"), retained)
            for name in ("en_us", "zh_cn"):
                language = read_table(QUESTS / "lang" / (name + ".snbt"))
                result = read_table(output / f"merge-{name}.snbt")
                self.assertEqual(len(language), len(result))
                for key, value in language.items():
                    kind, identifier, suffix = key.split(".", 2)
                    self.assertEqual(result[f"{kind}.{retained.get(identifier, identifier)}.{suffix}"], value)
            with self.assertRaises(FileExistsError):
                stage(old, output)

    def test_modified_and_colliding_identifiers(self):
        self.old["quests"][2]["id"] = self.old["quests"][1]["id"]
        with self.assertRaisesRegex(ValueError, "collision"):
            plan(self.old)
        self.old["quests"][1]["id"] = "7712345678900001"
        with self.assertRaisesRegex(ValueError, "Unexpected ID change"):
            plan(self.old)

    def test_ftb_resave(self):
        with TemporaryDirectory() as work:
            path = Path(work) / "chapter.snbt"
            path.write_text(
                '{\n images: []\n default_hide_dependency_lines: false\n'
                '  quests: [{ x: -2.0d, y: 4.5d\n icon: { id: "minecraft:map" }\n'
                '    tasks: [{type: "item", count: 8L, item: {count: 1, id: "minecraft:apple"}}] }]\n}',
                encoding="utf-8")
            saved = read_table(path)
        exported = {"quests": [{"x": -2, "y": 4.5, "icon": {"count": 1, "id": "minecraft:map"},
                                "tasks": [{"type": "item", "count": 8, "item": {"count": 1, "id": "minecraft:apple"}}],
                                "rewards": []}]}
        self.assertEqual(comparable(saved), comparable(exported))
        saved["quests"][0]["tasks"][0]["count"] = 1
        self.assertNotEqual(comparable(saved), comparable(exported))


if __name__ == "__main__":
    unittest.main()
