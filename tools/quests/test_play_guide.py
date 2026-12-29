"""Verify tour links, filters, input paths and read-only archive verification."""

from pathlib import Path
from tempfile import TemporaryDirectory
import unittest

from tools.quests.play_guide import package, tour


class PlayGuideTests(unittest.TestCase):
    page = ('<button>All</button><button>Tea</button><article data-tag="Tea">'
            '<a href="@@SOLO@@#p2"><img src="media/0.45/sample.png"></a>'
            '<a href="@@SOLO@@#q1234">@@VERSION@@</a></article>')
    data = {"version": "0.45.0+1.21.1", "pages": [{"id": "p2"}], "quests": [{"id": "q1234"}]}

    def test_links_and_captures(self):
        html, files = tour(self.page, self.data, "guide.html")
        self.assertIn("guide.html#p2", html)
        self.assertIn("guide.html#q1234", html)
        self.assertIn("0.45.0</a>", html)
        self.assertEqual(["media/0.45/sample.png"], files)

    def test_rejects_stale_cards(self):
        for before, after in (("p2", "p3"), ("q1234", "q1235"), ('data-tag="Tea"', 'data-tag="Trip"')):
            with self.subTest(after=after), self.assertRaises(ValueError):
                tour(self.page.replace(before, after), self.data, "guide.html")

    def test_media_must_be_local(self):
        for path in ("../sample.png", "media/../file.png", "https://example.invalid/photo.png",
                     "media/0.45/archive.zip", "file:///sample.png"):
            with self.subTest(path=path), self.assertRaises(ValueError):
                tour(self.page.replace("media/0.45/sample.png", path), self.data, "guide.html")

    def test_stale_archive_is_never_overwritten(self):
        with TemporaryDirectory() as directory:
            file = Path(directory) / "guide.zip"
            package(file, {"index.html": b"one"}, False)
            data = file.read_bytes()
            package(file, {"index.html": b"one"}, True)
            with self.assertRaises(FileExistsError):
                package(file, {"index.html": b"two"}, False)
            with self.assertRaises(ValueError):
                package(file, {"index.html": b"two"}, True)
            self.assertEqual(data, file.read_bytes())
