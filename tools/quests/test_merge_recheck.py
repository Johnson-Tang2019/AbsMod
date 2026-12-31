"""Check the byte-for-byte, read-only FTB review replay and its input boundaries."""

from hashlib import sha256
import json
from pathlib import Path
import shutil
import subprocess
import sys
from tempfile import TemporaryDirectory
import unittest
from unittest.mock import patch

if __package__:
    from . import merge_upgrade as merge
else:
    import merge_upgrade as merge


MAIN = Path("chapters") / merge.MAIN
EN, ZH = Path("lang/en_us.snbt"), Path("lang/zh_cn.snbt")
REPORT = Path("review.json")
GROUP = Path("chapter_groups.snbt")
TABLE = Path("reward_tables/apple.snbt")
SIDE = Path("chapters/apple.snbt")


def encode(data):
    return (json.dumps(data, ensure_ascii=False, indent=2, allow_nan=False) + "\n").encode()


def write(path, data):
    path.parent.mkdir(exist_ok=True, parents=True)
    path.write_bytes(encode(data))


def state(folder):
    return {p.relative_to(folder): (p.stat().st_mtime_ns, p.read_bytes() if p.is_file() else None)
            for p in folder.rglob("*")}


class RecheckTest(unittest.TestCase):
    def setUp(self):
        work = TemporaryDirectory()
        self.addCleanup(work.cleanup)
        self.root = Path(work.name)
        self.old, self.local, self.review = (self.root / name for name in ("old", "local", "review"))
        shutil.copytree(merge.QUESTS, self.old)
        main = merge.read_table(self.old / MAIN)
        future = {q["id"] for q in main["quests"][341:]}
        write(self.old / MAIN, {**main, "quests": main["quests"][:341]})
        for path in (EN, ZH):
            table = merge.read_table(self.old / path)
            write(self.old / path, {k: v for k, v in table.items() if k.split(".")[1] not in future})
        shutil.copytree(self.old, self.local)
        write(self.local / GROUP, {"chapter_groups": [{"id": "750000000000000A"}]})
        write(self.local / TABLE, {"id": "750000000000000B", "rewards": [
            {"id": "750000000000000C", "type": "xp_levels", "xp_levels": 1}]})
        write(self.local / SIDE, {"id": "750000000000000D", "group": "750000000000000A", "quests": []})

    def prepare(self, **options):
        return merge.prepare(self.local, self.old, self.review, **options)

    def replay(self, reason=None, *, old=None, include_dao=False):
        before = state(self.root)
        args = (self.local, old or self.old, self.review)
        if reason:
            with self.assertRaisesRegex((ValueError, OSError), reason):
                merge.recheck(*args, include_dao=include_dao)
        else:
            result = merge.recheck(*args, include_dao=include_dao)
            self.assertEqual(result, merge.read_table(self.review / REPORT))
        self.assertEqual(before, state(self.root))

    def test_same_three_payloads_plus_one_manifest(self):
        report = self.prepare()
        self.assertEqual({p.relative_to(self.review) for p in self.review.rglob("*") if p.is_file()},
                         {MAIN, EN, ZH, REPORT})
        for path in (MAIN, EN, ZH):
            self.assertEqual((self.review / path).read_bytes(), encode(merge.read_table(merge.QUESTS / path)))
        for role, directory in (("export", merge.QUESTS), ("installed", self.local), ("baseline", self.old),
                                ("output", self.review)):
            expected = {p.relative_to(directory).as_posix(): sha256(p.read_bytes()).hexdigest()
                        for p in directory.rglob("*.snbt")}
            self.assertEqual(report["sha256"][role], expected)
        self.replay()
        (self.local / "data.snbt").write_bytes(b"runtime settings")
        (self.local / TABLE.with_suffix(".snbt.bak")).write_bytes(b"inactive")
        (self.review / "notes.txt").write_bytes(b"outside the four review files")
        self.replay()

    def test_reject_byte_changes_even_when_data_is_unchanged(self):
        self.prepare()
        for path in (MAIN, EN, ZH, SIDE, GROUP, TABLE, Path("chapters/sects.snbt")):
            with self.subTest(path=path):
                file = self.local / path
                before = file.read_bytes()
                file.write_bytes(before + b"\n")
                self.replay("Review mismatch")
                file.write_bytes(before)

    def test_reject_added_removed_and_renamed_local_definitions(self):
        self.prepare()
        for path in (GROUP, SIDE, TABLE):
            with self.subTest(path=path):
                file = self.local / path
                inactive = file.with_suffix(".bak")
                file.rename(inactive)
                self.replay("Review mismatch")
                inactive.rename(file)
        table = self.local / TABLE
        renamed = table.with_name("pear.snbt")
        table.rename(renamed)
        self.replay("Review mismatch")
        write(self.local / TABLE, {"id": "750000000000000F", "rewards": []})
        self.replay("Review mismatch")

    def test_recheck_repeats_collision_checks(self):
        self.prepare()
        write(self.local / TABLE, {"id": "56d0715c220000e2", "rewards": []})
        self.replay("ID collision 56D0715C220000E2")

    def test_reject_baseline_and_export_drift(self):
        self.prepare()
        other = self.root / "other"
        shutil.copytree(self.old, other)
        (other / EN).write_bytes((other / EN).read_bytes() + b"\n")
        self.replay("Review mismatch", old=other)
        self.replay("separate untouched", old=self.local)
        exported = self.root / "export"
        shutil.copytree(merge.QUESTS, exported)
        (exported / ZH).write_bytes((exported / ZH).read_bytes() + b"\n")
        with patch.object(merge, "QUESTS", exported):
            self.replay("Review mismatch")

    def test_dao_ownership_requires_same_option(self):
        self.prepare(include_dao=True)
        self.replay(include_dao=True)
        self.replay("Review mismatch")

    def test_missing_or_replaced_review_files(self):
        self.prepare()
        for path in (MAIN, EN, ZH, REPORT):
            with self.subTest(path=path):
                file = self.review / path
                before = file.read_bytes()
                file.write_bytes(before.replace(b"{", b"[", 1))
                self.replay("Review mismatch")
                file.unlink()
                self.replay("Missing review path")
                file.write_bytes(before)
        self.replay()

    def test_refuse_old_report_and_do_not_follow_report_paths(self):
        report = self.prepare()
        report.pop("sha256")
        write(self.review / REPORT, report)
        self.replay("Review mismatch")
        report["sha256"] = {"output": {"../../unknown-file": "0" * 64}}
        write(self.review / REPORT, report)
        self.replay("Review mismatch")

    def test_reject_hardlinked_payload_without_mutation(self):
        self.prepare()
        (self.root / "alias").hardlink_to(self.review / EN)
        self.replay("Unexpected review path")

    def test_stop_before_output_if_inputs_change_during_merge(self):
        original = merge.merge_table

        def late_edit(*args):
            write(self.local / GROUP, {"chapter_groups": []})
            return original(*args)

        with patch.object(merge, "merge_table", late_edit):
            with self.assertRaisesRegex(ValueError, "inputs changed"):
                self.prepare()
        self.assertFalse(self.review.exists())

    def test_detect_input_added_while_reading_output(self):
        self.prepare()
        read = Path.read_bytes
        before = state(self.review)

        def late_edit(file):
            if file == self.review / REPORT:
                write(self.local / TABLE.with_name("another.snbt"), {"id": "750000000000000E", "rewards": []})
            return read(file)

        with patch.object(Path, "read_bytes", late_edit):
            with self.assertRaisesRegex(ValueError, "inputs changed"):
                merge.recheck(self.local, self.old, self.review)
        self.assertEqual(before, state(self.review))

    def test_cli_recheck_does_not_create_a_review_or_modify_an_existing_one(self):
        cmd = [sys.executable, "-B", "-X", "utf8", str(Path(merge.__file__).resolve()),
               str(self.local), str(self.old), str(self.review), "--recheck"]
        for stage, expected in (("absent", 2), ("valid", 0), ("changed", 2)):
            with self.subTest(stage=stage):
                if stage == "valid":
                    self.prepare()
                elif stage == "changed":
                    write(self.local / GROUP, {"chapter_groups": []})
                before = state(self.root)
                result = subprocess.run(cmd, cwd=self.root, capture_output=True, timeout=30)
                self.assertEqual(result.returncode, expected, result.stderr)
                if not expected:
                    self.assertIn(b"No files written", result.stdout)
                self.assertEqual(before, state(self.root))


if __name__ == "__main__":
    unittest.main()
