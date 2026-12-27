"""Isolation, translation ownership and conflict tests for the offline FTB upgrade."""

import json
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest

if __package__:
    from .merge_upgrade import LOCALES, MAIN, QUESTS, owned, prepare, read_table, remap
    from .prepare_update import ALIASES, localized
else:
    from merge_upgrade import LOCALES, MAIN, QUESTS, owned, prepare, read_table, remap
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

    def build(self):
        before = snapshot(self.installed), snapshot(self.original)
        try:
            return prepare(self.installed, self.original, self.output)
        finally:
            self.assertEqual(before, (snapshot(self.installed), snapshot(self.original)))

    def refuse(self, cause):
        with self.assertRaisesRegex(ValueError, cause):
            self.build()
        self.assertFalse(self.output.exists())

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
