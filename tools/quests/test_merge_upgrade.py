"""Isolation, translation ownership and conflict tests for the offline FTB upgrade."""

import json
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest

if __package__:
    from .merge_upgrade import DAO_CHAPTERS, LOCALES, MAIN, QUESTS, owned, prepare, read_table, remap
    from .prepare_update import ALIASES, localized
else:
    from merge_upgrade import DAO_CHAPTERS, LOCALES, MAIN, QUESTS, owned, prepare, read_table, remap
    from prepare_update import ALIASES, localized


def write(file, obj):
    file.parent.mkdir(exist_ok=True, parents=True)
    file.write_text(json.dumps(obj, ensure_ascii=False), encoding="utf-8")


def snapshot(root):
    return {p.relative_to(root): p.read_bytes() for p in root.rglob("*") if p.is_file()}


class MergeTest(unittest.TestCase):
    def setUp(self):
        work = TemporaryDirectory()
        self.addCleanup(work.cleanup)
        root = Path(work.name)
        self.original, self.installed, self.output = [root / name for name in ("baseline", "installed", "new")]
        self.chapter = Path("chapters") / MAIN
        self.current = read_table(QUESTS / self.chapter)
        self.old = {**self.current, "quests": self.current["quests"][:265]}
        self.key = "quest." + self.old["quests"][0]["id"] + ".quest_desc"
        self.custom = "quest." + self.old["quests"][1]["id"] + ".title"
        self.extra = "chapter.4000000000000010.title"
        self.en = Path("lang/en_us.snbt")
        for source in (self.original, self.installed):
            write(source / self.chapter, self.old)
            for language in LOCALES:
                relative = Path("lang") / (language + ".snbt")
                previous = owned(read_table(QUESTS / relative), self.old)
                previous[self.key] = ["Earlier instruction"]
                if source == self.installed:
                    previous[self.extra] = language + " extra"
                    previous[self.custom] = "Custom title"
                write(source / relative, previous)

    def add_dao(self):
        self.dao_keys = []
        for name in DAO_CHAPTERS:
            rel = Path("chapters") / name
            chapter = read_table(QUESTS / rel)
            for root in (self.original, self.installed):
                write(root / rel, chapter)
            self.dao_keys.extend("quest." + q["id"] + ".quest_desc" for q in chapter["quests"])
        self.assertEqual(len(set(self.dao_keys)), 31)
        self.dao_title = self.dao_keys[0].replace(".quest_desc", ".title")
        for language in LOCALES:
            rel = Path("lang") / (language + ".snbt")
            for root in (self.original, self.installed):
                table = read_table(root / rel)
                table.update({key: [language + " earlier"] for key in self.dao_keys})
                table[self.dao_title] = "Custom title" if root == self.installed else "Old title"
                write(root / rel, table)

    def build(self, *, include_dao=False):
        before = snapshot(self.installed), snapshot(self.original)
        try:
            return prepare(self.installed, self.original, self.output, include_dao=include_dao)
        finally:
            self.assertEqual(before, (snapshot(self.installed), snapshot(self.original)))

    def refuse(self, cause, *, include_dao=False):
        with self.assertRaisesRegex(ValueError, cause):
            self.build(include_dao=include_dao)
        self.assertFalse(self.output.exists())

    def test_dao_is_opt_in_and_limited_to_descriptions(self):
        self.add_dao()
        default = self.build()
        self.assertNotIn("dao_descriptions", default)
        first = self.output
        self.output = first.with_name("with-dao")
        extra = self.build(include_dao=True)
        self.assertEqual(extra["dao_descriptions"], 31)
        self.assertEqual(snapshot(first / "chapters"), snapshot(self.output / "chapters"))
        self.assertEqual(set(snapshot(self.output / "chapters")), {Path(MAIN)})
        for language in LOCALES:
            rel = Path("lang") / (language + ".snbt")
            before, after = read_table(first / rel), read_table(self.output / rel)
            live, reference = read_table(self.installed / rel), read_table(QUESTS / rel)
            self.assertEqual(before.keys(), after.keys())
            self.assertEqual({k for k in before if before[k] != after[k]}, set(self.dao_keys))
            self.assertEqual(after[self.dao_title], "Custom title")
            for key in self.dao_keys:
                self.assertEqual(before[key], live[key])
                self.assertEqual(after[key], reference[key])
            self.assertEqual(extra["languages"][language]["updated"], default["languages"][language]["updated"] + 31)

    def test_dao_conflict_refuses_both_languages_but_default_preserves_it(self):
        self.add_dao()
        key = self.dao_keys[-1]
        local = read_table(self.installed / self.en)
        local[key] = ["Local directions"]
        write(self.installed / self.en, local)
        self.refuse("en_us " + key, include_dao=True)
        self.build()
        self.assertEqual(read_table(self.output / self.en)[key], local[key])

    def test_dao_preserves_local_only_edits_and_accepts_current_values(self):
        self.add_dao()
        old, local = read_table(self.original / self.en), read_table(self.installed / self.en)
        a, b = self.dao_keys[:2]
        fresh = read_table(QUESTS / self.en)
        old[a] = fresh[a]
        local[a] = ["Local note"]
        local[b] = fresh[b]
        write(self.original / self.en, old)
        write(self.installed / self.en, local)
        self.build(include_dao=True)
        merged = read_table(self.output / self.en)
        for key in (a, b):
            self.assertEqual(merged[key], local[key])

    def test_dao_requires_complete_chapters_and_descriptions_on_both_sides(self):
        self.add_dao()
        for root in (self.original, self.installed):
            with self.subTest(root=root.name):
                path = root / "chapters" / "sects.snbt"
                chapter = read_table(path)
                path.unlink()
                self.refuse("Missing Dao chapter", include_dao=True)
                write(path, chapter)
                original = read_table(root / self.en)
                key = self.dao_keys[0]
                write(root / self.en, {k: v for k, v in original.items() if k != key})
                self.refuse("Missing reference keys", include_dao=True)
                write(root / self.en, {**original, key: ["  "]})
                self.refuse("Empty or incompatible Dao", include_dao=True)
                write(root / self.en, original)

    def test_dao_checks_gameplay_even_when_local_and_original_agree(self):
        self.add_dao()
        rel = Path("chapters/sects.snbt")
        chapter = read_table(self.installed / rel)
        one = next(row for row in chapter["quests"] if row.get("dependency_requirement") == "one_completed")
        del one["dependency_requirement"]
        write(self.installed / rel, chapter)
        self.refuse("Dao chapter differs", include_dao=True)
        write(self.original / rel, chapter)
        self.refuse("Dao chapter differs", include_dao=True)
        self.build()

    def test_preserves_foreign_and_independent_edits(self):
        report = self.build()
        self.assertEqual((report["before"], report["after"]), (265, len(self.current["quests"])))
        self.assertEqual(read_table(self.output / self.chapter), self.current)
        for name in LOCALES:
            rel = Path("lang") / (name + ".snbt")
            merged = read_table(self.output / rel)
            incoming = read_table(QUESTS / rel)
            self.assertEqual(merged[self.custom], "Custom title")
            self.assertEqual(merged[self.extra], name + " extra")
            self.assertEqual(merged[self.key], incoming[self.key])
            self.assertEqual(set(merged), set(owned(incoming, self.current)) | {self.extra})
            self.assertEqual(report["languages"][name]["added"], 2 * (report["after"] - 265))

    def test_two_changes_to_one_line_stop_both_languages(self):
        table = read_table(self.installed / self.en)
        table[self.key] = ["Changed independently"]
        write(self.installed / self.en, table)
        self.refuse("en_us " + self.key)

    def test_unsolicited_key_on_new_quest(self):
        name = "quest." + self.current["quests"][-1]["id"] + ".title"
        table = read_table(self.installed / self.en)
        table[name] = "Already in use"
        write(self.installed / self.en, table)
        self.refuse("en_us " + name)

    def test_missing_translation(self):
        table = read_table(self.installed / self.en)
        del table[self.key]
        write(self.installed / self.en, table)
        self.refuse("Missing reference keys")

    def test_malformed_translation(self):
        data = read_table(self.installed / self.en)
        data[self.extra] = [42]
        write(self.installed / self.en, data)
        self.refuse("Unsupported language value")

    def test_future_task_collides_with_other_reward(self):
        key = self.current["quests"][-1]["tasks"][0]["id"]
        other = {"id": "4000000000000010", "quests": [{"id": "4000000000000020", "rewards": [{"id": key.lower()}]}]}
        write(self.installed / "chapters/extension.snbt", other)
        self.refuse("ID collision")

    def test_custom_reward_in_both_inputs_is_not_lost(self):
        self.old["quests"][0]["rewards"] = [{"id": "4000000000000001", "type": "xp", "xp": 1}]
        for folder in (self.original, self.installed):
            write(folder / self.chapter, self.old)
        self.refuse("unchanged chapter prefix")

    def test_conflicting_dependencies(self):
        self.old["quests"][0]["dependencies"] = [self.old["quests"][1]["id"]]
        write(self.installed / self.chapter, self.old)
        self.refuse("Local chapter differs")

    def old_alloy(self, *dependencies, extra_reward=False, local_only=False):
        quest = next(q for q in self.old["quests"] if q["id"] == "79667ABB4706871A")
        quest["dependencies"] = list(dependencies)
        if extra_reward:
            quest["rewards"] = [{"id": "4000000000000001", "type": "xp", "xp": 1}]
        for root in ((self.installed,) if local_only else (self.original, self.installed)):
            write(root / self.chapter, self.old)

    def test_both_routes_keep_the_old_alloy_task(self):
        self.old_alloy("0D575533E7E4BE32")
        self.build()
        expected = read_table(QUESTS / self.chapter)
        self.assertEqual(read_table(self.output / self.chapter), expected)
        quest = next(q for q in expected["quests"] if q["id"] == "79667ABB4706871A")
        self.assertFalse(quest.get("dependencies"))
        self.assertEqual(quest["tasks"][0]["id"], "1240299B47BFBFA8")

    def test_custom_alloy_dependencies_are_never_discarded(self):
        self.old_alloy("0D575533E7E4BE32", "71E0E638CC9A9003")
        self.refuse("unchanged chapter prefix")

    def test_custom_alloy_rewards_are_never_discarded(self):
        self.old_alloy("0D575533E7E4BE32", extra_reward=True)
        self.refuse("unchanged chapter prefix")

    def test_local_alloy_gate_is_not_a_migration(self):
        self.old_alloy("0D575533E7E4BE32", local_only=True)
        self.refuse("Local chapter differs")

    def test_local_object_ids(self):
        ids = {key: f"{0x7510000000000000 + i:016X}" for i, key in enumerate(ALIASES.values())}
        write(self.installed / self.chapter, remap(self.old, ids))
        for name in LOCALES:
            path = self.installed / "lang" / (name + ".snbt")
            write(path, localized(read_table(path), ids))
        self.build()
        self.assertEqual(read_table(self.output / self.chapter), remap(self.current, ids))
        expected = localized(owned(read_table(QUESTS / self.en), self.current), ids)
        self.assertTrue(expected.keys() <= read_table(self.output / self.en).keys())

    def test_duplicate_keys_at_any_depth(self):
        for source in ('{"intro": {"x": 1, "x": 2}}', '{intro: {x: 1 x: 2}}'):
            (self.installed / self.en).write_text(source, encoding="utf-8")
            self.refuse("Duplicate key")

    def test_boolean_is_not_a_coordinate_or_icon_count(self):
        self.old["quests"][0]["y"] = False
        write(self.installed / self.chapter, self.old)
        self.refuse("Local chapter differs")
        self.old["quests"][0]["y"] = 0
        next(row for row in self.old["quests"] if "icon" in row)["icon"]["count"] = True
        write(self.installed / self.chapter, self.old)
        self.refuse("Local chapter differs")

    def test_invalid_cross_chapter_ids(self):
        for value in ("0000000000000000", "0000000000000001", "8A50000000000000"):
            with self.subTest(value=value):
                write(self.installed / "chapters/extension.snbt", {"id": value, "quests": []})
                self.refuse("unsupported FTB object ID")

    def test_dependency_map_cannot_masquerade_as_a_list(self):
        quest = self.old["quests"][0]
        quest["dependencies"] = dict.fromkeys(quest["dependencies"], "local data")
        write(self.installed / self.chapter, self.old)
        self.refuse("Expected a dependency ID list")

    def test_malformed_quote_cannot_be_dropped(self):
        (self.installed / self.en).write_text('{local: "true}', encoding="utf-8")
        self.refuse("Invalid SNBT")

    def test_invalid_localized_quest_fields(self):
        for key, value in ((self.custom, []), (self.custom, "  "), (self.key, "Not a list"), (self.key, [" "])):
            with self.subTest(key=key, value=value):
                local = read_table(self.original / self.en)
                local[key] = value
                write(self.installed / self.en, local)
                self.refuse("Empty or incompatible")

    def test_outside_only(self):
        self.output = self.installed / "lang/extra"
        self.refuse("outside all inputs")

    def test_repeated_preparation(self):
        self.build()
        expected = snapshot(self.output)
        with self.assertRaisesRegex(ValueError, "Output must be new"):
            self.build()
        self.assertEqual(expected, snapshot(self.output))
        self.installed = self.output
        self.original = QUESTS
        self.output = self.installed.with_name("repeat")
        self.build()
        self.assertEqual(read_table(self.output / self.en), read_table(self.installed / self.en))


if __name__ == "__main__":
    unittest.main()
