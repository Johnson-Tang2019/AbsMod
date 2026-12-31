"""Small closed-save fixtures for the isolated upgrade and restore workflow."""
from pathlib import Path
import sys
from tempfile import TemporaryDirectory
import unittest
import warnings
from zipfile import ZipFile

sys.path.insert(0, str(Path(__file__).resolve().parent))
from empty_backup import extract_checked, verify_empty, version
from reopen import snapshot
import run


class RestoreTest(unittest.TestCase):
    def setUp(self):
        self.work = TemporaryDirectory()
        self.addCleanup(self.work.cleanup)
        root = Path(self.work.name).resolve()
        self.source, self.copy, self.archive = root / "base/field", root / "new/field", root / "upgrade.zip"
        self.records = {"field/level.dat": b"level", "field/data/ledger": b"123", "field/ftbquests/team.snbt": b"ok"}
        for name, data in self.records.items():
            path = self.source.parent / name
            path.parent.mkdir(exist_ok=True, parents=True)
            path.write_bytes(data)
        (self.source / "session.lock").touch()
        self.digests = snapshot(self.source)

    def pack(self, rows):
        with ZipFile(self.archive, "x") as z:
            z.mkdir("field")
            for name, value in rows:
                z.writestr(name, value)

    def restore(self):
        extract_checked(self.archive, self.source, self.digests, self.copy)

    def rejected(self):
        with self.assertRaises(ValueError):
            self.restore()
        self.assertFalse(self.copy.exists())
        self.assertEqual(snapshot(self.source), self.digests)

    def test_complete(self):
        self.pack(self.records.items())
        extract_checked(self.archive, self.source, self.digests)
        self.assertFalse(self.copy.exists())
        self.restore()
        self.assertEqual(snapshot(self.copy), self.digests)
        self.assertFalse((self.copy / "session.lock").exists())
        self.assertEqual(snapshot(self.source), self.digests)

    def test_reject_world_without_party(self):
        self.pack(list(self.records.items())[:-1])
        self.rejected()

    def test_reject_same_size_changed_ledger(self):
        self.records["field/data/ledger"] = b"234"
        self.pack(self.records.items())
        self.rejected()

    def test_reject_different_save_name(self):
        self.pack((k.replace("field/", "new/"), v) for k, v in self.records.items())
        self.rejected()

    def test_reject_extra_member(self):
        self.pack([*self.records.items(), ("field/unrelated", b"x")])
        self.rejected()

    def test_reject_duplicate(self):
        with warnings.catch_warnings():
            warnings.filterwarnings("ignore", message="Duplicate name:.*", category=UserWarning)
            self.pack([*self.records.items(), next(iter(self.records.items()))])
        self.rejected()

    def test_do_not_overwrite(self):
        self.pack(self.records.items())
        self.copy.mkdir(parents=True)
        marker = self.copy / "level.dat"
        marker.write_bytes(b"keep")
        with self.assertRaises(ValueError):
            self.restore()
        self.assertEqual(marker.read_bytes(), b"keep")

    def test_repeat_launch(self):
        base = self.archive.parent
        verify_empty(base)
        extra = base / "saves/absmod-upgrade-backups/again.zip"
        extra.parent.mkdir(parents=True)
        extra.touch()
        with self.assertRaises(ValueError):
            verify_empty(base)

    def test_marker_matches_build(self):
        base = self.archive.parent
        marker = base / "saves/field/data/absmod_save_version.txt"
        run.write(base / "profile.json", '{"absmod-neoforge-0.52.0+1.21.1.jar":"digest"}')
        run.write(marker, "1\n0.52.0+1.21.1\n")
        self.assertEqual(version(base, {"world": "field"}), "0.52.0+1.21.1")
        run.write(marker, "1\n0.51.0+1.21.1\n")
        with self.assertRaises(ValueError):
            version(base, {"world": "field"})


if __name__ == "__main__":
    unittest.main()
