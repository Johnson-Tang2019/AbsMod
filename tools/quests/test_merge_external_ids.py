"""Protect FTB Quests 2101.1.37 chapter groups and named reward tables during offline merges."""

import json
from pathlib import Path
from tempfile import TemporaryDirectory
import unittest

if __package__:
    from .merge_upgrade import MAIN, QUESTS, prepare, read_table
else:
    from merge_upgrade import MAIN, QUESTS, prepare, read_table


GROUP = "7A000000000000AB"
TABLE = "7B000000000000CD"
WEIGHTED = "7C000000000000EF"
SEED = "56D0715C110000DF"
TINT = "56D0715C220000E2"


def write(file, data):
    file.parent.mkdir(parents=True, exist_ok=True)
    file.write_text(json.dumps(data, ensure_ascii=False), encoding="utf-8")


def files(folder):
    return {p.relative_to(folder): p.read_bytes() for p in folder.rglob("*") if p.is_file()}


class ExternalIDTest(unittest.TestCase):
    def setUp(self):
        work = TemporaryDirectory()
        self.addCleanup(work.cleanup)
        root = Path(work.name)
        self.base, self.live, self.out = (root / name for name in ("base", "local", "review"))
        self.groups = self.live / "chapter_groups.snbt"
        self.table = self.live / "reward_tables/orchard.snbt"
        self.main = Path("chapters") / MAIN
        self.new = read_table(QUESTS / self.main)
        old = {**self.new, "quests": self.new["quests"][:341]}
        self.assertEqual(self.new["quests"][341]["id"], SEED)
        for folder in (self.base, self.live):
            write(folder / self.main, old)
            for locale in ("en_us", "zh_cn"):
                path = Path("lang") / (locale + ".snbt")
                table = read_table(QUESTS / path)
                remove = {row["id"] for row in self.new["quests"][341:]}
                write(folder / path, {k: v for k, v in table.items() if k.split(".")[1] not in remove})

    def merge(self, refusal=None):
        before = files(self.base), files(self.live)
        if refusal:
            with self.assertRaisesRegex(ValueError, refusal):
                prepare(self.live, self.base, self.out)
            self.assertFalse(self.out.exists())
        else:
            prepare(self.live, self.base, self.out)
            self.assertEqual(set(files(self.out)), {self.main, Path("lang/zh_cn.snbt"),
                                                    Path("lang/en_us.snbt"), Path("review.json")})
            self.assertEqual(read_table(self.out / self.main), self.new)
        self.assertEqual(before, (files(self.base), files(self.live)))

    def test_no_external_files(self):
        self.merge()

    def test_empty_groups_and_empty_table(self):
        self.groups.write_text("{ chapter_groups: [ ] }", encoding="utf-8")
        write(self.table, {"id": TABLE, "rewards": []})
        self.table.with_suffix(".snbt.bak").write_text("not active", encoding="utf-8")
        self.merge()

    def test_local_group_table_and_item_references_are_not_definitions(self):
        self.groups.write_text('{ chapter_groups: [{ id: "7a000000000000aB" }] }', encoding="utf-8")
        self.table.parent.mkdir()
        self.table.write_text(
            '{ id: "7b000000000000cD" order_index: 2 loot_size: 1 rewards: ['
            '{ id: "7c000000000000Ef" item: { id: "minecraft:apple" count: 1 } weight: 2.0f }'
            '{ id: "7c000000000000Ed" type: "xp_levels" xp_levels: 1 }] }', encoding="utf-8")
        write(self.live / "chapters/orchard.snbt", {
            "id": "7D00000000000001", "group": GROUP, "quests": [{
                "id": "7D00000000000002", "dependencies": [self.new["quests"][0]["id"]],
                "tasks": [{"id": "7D00000000000003", "type": "item", "item": {"id": "minecraft:apple"}}],
                "rewards": [{"id": "7D00000000000004", "type": "random", "table_id": int(TABLE, 16)}]
            }]})
        self.merge()

    def test_group_occupies_new_quest_or_existing_chapter_id(self):
        for key in (SEED, self.new["id"]):
            with self.subTest(key=key):
                write(self.groups, {"chapter_groups": [{"id": key.lower()}]})
                self.merge("FTB object ID collision " + key)

    def test_table_and_weighted_reward_conflict_with_new_condition_or_quest(self):
        for table, reward, key in ((TINT.lower(), WEIGHTED, TINT), (TABLE, SEED.lower(), SEED)):
            with self.subTest(key=key):
                write(self.table, {"id": table, "rewards": [{"id": reward, "type": "xp_levels", "xp_levels": 1}]})
                self.merge("FTB object ID collision " + key)

    def test_external_definitions_share_one_id_space(self):
        write(self.groups, {"chapter_groups": [{"id": GROUP}, {"id": GROUP.lower()}]})
        self.merge("FTB object ID collision " + GROUP)
        write(self.groups, {"chapter_groups": [{"id": GROUP}]})
        write(self.table, {"id": GROUP.lower(), "rewards": []})
        self.merge("FTB object ID collision " + GROUP)
        write(self.table, {"id": TABLE, "rewards": [{"id": WEIGHTED}]})
        write(self.table.with_name("other.snbt"), {"id": WEIGHTED.lower(), "rewards": []})
        self.merge("FTB object ID collision " + WEIGHTED)

    def test_incompatible_layouts_require_review(self):
        for data in ([], {}, {"chapter_groups": {}}, {"chapter_groups": ["legacy"]}, {"chapter_groups": [{}]}):
            with self.subTest(groups=data):
                write(self.groups, data)
                self.merge("chapter_groups")
        write(self.groups, {"chapter_groups": []})
        for data in ([], {}, {"id": TABLE}, {"id": TABLE, "rewards": {}}, {"id": TABLE, "rewards": [None]},
                     {"id": TABLE, "rewards": [{"item": {"id": "minecraft:apple"}}]}, {"rewards": []}):
            with self.subTest(table=data):
                write(self.table, data)
                self.merge("rewards|object ID")

    def test_external_ids_reject_reserved_numbers_and_unreadable_codes(self):
        for key in (None, True, 13, "0000000000000000", "0000000000000001", "8000000000000001",
                    "7A0000000000000G", "7A000000000000000", "abc", ""):
            with self.subTest(key=key):
                write(self.groups, {"chapter_groups": [{"id": key}]})
                self.merge("Missing or unsupported FTB object ID")


if __name__ == "__main__":
    unittest.main()
