"""Small on-disk NBT fixtures for the read-only, solo backup inspector."""

import gzip
from pathlib import Path
import struct
from tempfile import TemporaryDirectory
import unittest
from uuid import UUID

if __package__:
    from .inspect_trophies import INBOX, KEY, NAMES, check_backup
    from .field_nbt import read_player
else:
    from inspect_trophies import INBOX, KEY, NAMES, check_backup
    from field_nbt import read_player


OWNER = UUID(int=1)
HARE = "bell_hare_crest"
HART = "moonveil_heart"


def text(string):
    raw = string.encode("utf-8")
    return struct.pack(">H", len(raw)) + raw


def field(kind, name, contents):
    return bytes([kind]) + text(name) + contents


def compound(name, contents):
    return field(10, name, contents + b"\0")


def entries(kind, *values):
    return struct.pack(">Bi", kind, len(values)) + b"".join(values)


def queue(*tokens):
    return field(9, KEY, entries(8, *(text(value) for value in tokens)))


def inventory(slot=1, key=HARE, count=1):
    return (field(1, "Slot", bytes([slot])) + field(8, "id", text("absmod:" + key))
            + field(3, "count", struct.pack(">i", count)) + b"\0")


def record(pending=b"", items=(), owner=OWNER, persisted=None, inbox=b""):
    saved = compound("PlayerPersisted", pending) if persisted is None else persisted
    return (field(11, "UUID", struct.pack(">i", 4) + owner.bytes)
            + field(9, "Inventory", entries(10, *items)) + compound("NeoForgeData", saved + inbox))


class InspectionTest(unittest.TestCase):
    def setUp(self):
        work = TemporaryDirectory()
        self.addCleanup(work.cleanup)
        self.base = Path(work.name)
        self.host = self.base / "level.dat"
        self.copy = self.base / "playerdata" / (str(OWNER) + ".dat")
        self.copy.parent.mkdir()

    def inspect(self, first, second=None):
        self.host.write_bytes(gzip.compress(compound("", compound("Data", compound("Player", first)))))
        self.copy.write_bytes(gzip.compress(compound("", first if second is None else second)))
        expected = {f: f.read_bytes() for f in (self.host, self.copy)}
        try:
            return check_backup(self.base)
        finally:
            self.assertEqual(expected, {f: f.read_bytes() for f in self.base.rglob("*") if f.is_file()})

    def test_all_nine_and_multiple_identical_prizes(self):
        expected = tuple(NAMES) + (HARE,)
        self.assertEqual(len(expected), 10)
        result = self.inspect(record(queue(*expected), [inventory(0, HART), inventory(150, HARE)]))
        self.assertEqual(result.queue, expected)
        self.assertEqual(result.held, ((-106, HARE), (0, HART)))
        self.assertEqual(result.free, 35)

    def test_missing_and_empty(self):
        for raw in (b"", queue(), field(9, KEY, entries(0))):
            with self.subTest(raw=raw):
                self.assertEqual(self.inspect(record(raw)).queue, ())

    def test_malformed_even_when_both_copies_match(self):
        for raw in (field(8, KEY, text("bad")), field(9, KEY, entries(3)),
                    field(9, KEY, entries(3, struct.pack(">i", 431))),
                    field(11, KEY, struct.pack(">ii", 1, 431)), queue("future_trophy")):
            with self.subTest(raw=raw), self.assertRaises(ValueError):
                self.inspect(record(raw))

    def test_wrong_parent_or_duplicate_field(self):
        for raw in (record(persisted=field(3, "PlayerPersisted", bytes(4))), record(queue() + queue())):
            with self.subTest(raw=raw), self.assertRaises(ValueError):
                self.inspect(raw)

    def test_separate_inbox(self):
        extra = field(9, INBOX, entries(8, text(HARE), text(HARE)))
        first = record(queue(HART), inbox=extra)
        self.assertEqual(self.inspect(first).inbox, (HARE, HARE))
        with self.assertRaisesRegex(ValueError, "records differ"):
            self.inspect(first, record(queue(HART)))
        with self.assertRaisesRegex(ValueError, "Unexpected pending"):
            self.inspect(record(field(8, KEY, text("legacy")), inbox=extra))
        self.assertEqual(check_backup(self.base, inbox_only=True).inbox, (HARE, HARE))
        with self.assertRaisesRegex(ValueError, "Unexpected pending"):
            self.inspect(record(inbox=field(3, INBOX, bytes(4))))

    def test_different_owner(self):
        with self.assertRaisesRegex(ValueError, "Different player"):
            self.inspect(record(), record(owner=UUID(int=2)))

    def test_swapped_order_or_slot(self):
        first = record(queue(HART, HARE), [inventory()])
        for second in (record(queue(HARE, HART), [inventory()]), record(queue(HART, HARE), [inventory(2)])):
            with self.subTest(second=second), self.assertRaisesRegex(ValueError, "records differ"):
                self.inspect(first, second)

    def test_bad_slot_or_amount(self):
        for items in ([inventory(count=2)], [inventory(), inventory()]):
            with self.subTest(items=items), self.assertRaises(ValueError):
                self.inspect(record(items=items))

    def test_read_limits_and_incomplete_input(self):
        for raw in (compound("", record())[:-1], compound("", record()) + b"trailing",
                    compound("", field(9, KEY, struct.pack(">Bi", 8, 10000001))),
                    compound("", field(9, KEY, struct.pack(">Bi", 8, -1)))):
            self.copy.write_bytes(gzip.compress(raw))
            with self.assertRaises(ValueError):
                read_player(self.copy)
        with self.assertRaisesRegex(ValueError, "read limit"):
            read_player(self.copy, limit=5)


if __name__ == "__main__":
    unittest.main()
