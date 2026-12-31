"""Independent upgrade fixtures. All copies are synthetic, never a player's world."""
import json
from pathlib import Path
import shutil
import sys
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch
from zipfile import ZipFile

sys.path.insert(0, str(Path(__file__).resolve().parent))
import empty_upgrade as update
import run
from verify import read_table


def put(path, value):
    run.write(path, json.dumps(value))


class ChapterTest(unittest.TestCase):
    def setUp(self):
        temp = TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.old = Path(temp.name) / "1798733054379"
        self.new = Path(temp.name) / "next"
        self.quests = self.new / "quest-input"
        self.main = self.quests / "chapters/absmod_progression.snbt"
        rows = []
        for i in range(390):
            tasks = [{"id": f"{i + 500:016X}"}]
            if i < 4:
                tasks.append({"id": f"{i + 1000:016X}"})
            rows.append({"id": f"{i + 1:016X}", "tasks": tasks})
        offset = 0
        for name, count in (("absmod_progression", 359), ("cultivation_basics", 11), ("realms", 11), ("sects", 9)):
            put(self.quests / f"chapters/{name}.snbt", {"quests": rows[offset:offset + count]})
            offset += count
        translations = {str(i): "existing" for i in range(819)}
        for lang in ("en_us", "zh_cn"):
            put(self.quests / f"lang/{lang}.snbt", translations)
        shutil.copytree(self.quests, self.old / "quest-input")
        main = read_table(self.main)
        for i, name in enumerate(("meal", "tea", "cordial", "lantern", "cat", "menu"), 1):
            key = f"56D0715C110000F{i}"
            task = {"id": f"56D0715C220000F{i}", "type": "advancement", "criterion": "",
                    "advancement": f"absmod:progression/spring_supper/{name}"}
            main["quests"].append({"id": key, "optional": True, "tasks": [task]})
            translations[f"quest.{key}.title"] = name
            translations[f"quest.{key}.quest_desc"] = [name]
        put(self.main, main)
        for lang in ("en_us", "zh_cn"):
            put(self.quests / f"lang/{lang}.snbt", translations)
        put(self.old / "seal.json", {})
        put(self.old / "profile.json", {"absmod-neoforge-0.52.0+1.21.1.jar": "old"})
        run.write(self.old / "saves/world/data/absmod_save_version.txt", "1\n0.52.0+1.21.1\n")
        (self.new / "mods").mkdir()
        self.write_jar()

    def write_jar(self, grouped=False, version="0.53.0+1.21.1"):
        with ZipFile(self.new / "mods/absmod-neoforge-0.53.0+1.21.1.jar", "w") as jar:
            jar.writestr("META-INF/neoforge.mods.toml", f'[[mods]]\nmodId="absmod"\nversion="{version}"')
            for name in ("meal", "tea", "cordial", "lantern", "cat", "menu"):
                trigger = {"trigger": "minecraft:impossible"}
                data = {"criteria": {"complete": trigger}}
                if name == "menu":
                    pairs = ["cod_tea", "cod_cordial", "salmon_tea", "salmon_cordial"]
                    data = {"criteria": dict.fromkeys(pairs, trigger),
                            "requirements": [pairs] if grouped else [[key] for key in pairs]}
                jar.writestr("data/absmod/advancement/progression/spring_supper/" + name + ".json", json.dumps(data))

    def verify(self):
        with patch.dict(update.SOURCES, {self.old.name: run.digest(self.old / "seal.json")}):
            update.check_inputs(self.new, "migrate53", self.old, {"world": "world"})

    def test_complete_append(self):
        self.verify()

    def test_reject_unsealed_origin(self):
        with self.assertRaisesRegex(ValueError, "sealed 0.52"):
            update.check_inputs(self.new, "migrate53", self.old, {"world": "world"})

    def test_reject_relabelled_jar(self):
        self.write_jar(version="0.52.0+1.21.1")
        with self.assertRaisesRegex(ValueError, "release"):
            self.verify()

    def test_all_four_pairings_required(self):
        self.write_jar(grouped=True)
        with self.assertRaisesRegex(ValueError, "four distinct"):
            self.verify()

    def test_reject_any_reward_change(self):
        for row in (0, -1):
            with self.subTest(row=row):
                data = read_table(self.main)
                data["quests"][row]["rewards"] = [{"xp": 9}]
                put(self.main, data)
                with self.assertRaises(ValueError):
                    self.verify()
                del data["quests"][row]["rewards"]
                put(self.main, data)

    def test_reject_only_one_criterion(self):
        data = read_table(self.main)
        data["quests"][-1]["tasks"][0]["criterion"] = "cod_tea"
        put(self.main, data)
        with self.assertRaisesRegex(ValueError, "Incorrect supper task"):
            self.verify()

    def test_missing_language_key(self):
        path = self.quests / "lang/en_us.snbt"
        table = read_table(path)
        table["unexpected"] = table.pop("quest.56D0715C110000F6.quest_desc")
        put(path, table)
        with self.assertRaisesRegex(ValueError, "translations en_us"):
            self.verify()


class TransferTest(unittest.TestCase):
    def setUp(self):
        temp = TemporaryDirectory()
        self.addCleanup(temp.cleanup)
        self.old, self.new = Path(temp.name) / "old", Path(temp.name) / "new"
        put(self.old / "playerdata/test.dat", {"UUID": "A", "XpLevel": 3, "XpP": 0.1, "XpTotal": 28,
                                             "Inventory": ["sword"], "SelectedItemSlot": 6})
        put(self.old / "ftbquests/test.snbt", {"completed": {"task": 12}, "claimed_rewards": {"coin": 83}})
        put(self.old / "advancements/test.json", {"old": {"done": True}})
        for ledger in ("souls", "growth"):
            put(self.old / f"data/absmod_blade_{ledger}.dat", {"revision": 399})
        shutil.copytree(self.old, self.new)

    def verify(self):
        with patch.object(update, "read_player", read_table):
            update.unchanged(self.new, self.old)

    def test_preserve_claim(self):
        self.verify()

    def test_reject_loss_or_duplication(self):
        cases = [
            ("playerdata/test.dat", "XpTotal", 27),
            ("playerdata/test.dat", "Inventory", ["sword", "sword"]),
            ("data/absmod_blade_souls.dat", "revision", 400),
            ("ftbquests/test.snbt", "claimed_rewards", {}),
            ("ftbquests/test.snbt", "completed", {"task": 13}),
            ("ftbquests/test.snbt", "started", {"56D0715C110000F1": 14}),
            ("ftbquests/test.snbt", "task_progress", {"56D0715C220000F6": 1}),
            ("advancements/test.json", update.ENTRY + "menu", {"done": False, "criteria": {"cod_tea": 1}}),
        ]
        for filename, key, value in cases:
            with self.subTest(filename=filename, key=key):
                path = self.new / filename
                put(path, {**read_table(path), key: value})
                with self.assertRaises(ValueError):
                    self.verify()
                shutil.copyfile(self.old / filename, path)


if __name__ == "__main__":
    unittest.main()
