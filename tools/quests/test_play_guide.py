"""Verify tour links, filters, input paths and read-only archive verification."""

from pathlib import Path
from tempfile import TemporaryDirectory
import unittest

from tools.quests.play_guide import harvest, package, tour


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

    def test_one_capture_folder_per_scene(self):
        path = "media/0.51/sounding/a01-signal.png"
        page = self.page.replace("media/0.45/sample.png", path)
        self.assertEqual(tour(page, self.data, "guide.html")[1], [path])
        for part in ("..", "../a", ".hidden", "..%2fother", "scene/more"):
            with self.subTest(part=part), self.assertRaises(ValueError):
                tour(page.replace("/sounding/", "/" + part + "/"), self.data, "guide.html")

    def test_media_must_be_local(self):
        for path in ("../sample.png", "media/../file.png", "https://example.invalid/photo.png",
                     "media/0.45/archive.zip", "file:///sample.png"):
            with self.subTest(path=path), self.assertRaises(ValueError):
                tour(self.page.replace("media/0.45/sample.png", path), self.data, "guide.html")

    def test_calculator_round_trip(self):
        data = {**self.data, "pages": [{"id": "p233"}]}
        calculator = ("<a href='Start-Here.html'>Tour</a><a href='@@SOLO@@#p233'>Planting</a>"
                      '<img src="media/0.50/heart.png"><img src="media/0.50/heart.png">')
        rendered, images = harvest(calculator, data, "guide.html")
        self.assertIn("guide.html#p233", rendered)
        self.assertEqual(images, ["media/0.50/heart.png"])
        tour(self.page + '<a href="Harvest.html">Plan</a>', self.data, "guide.html")
        for bad in ("Other.html", "Harvest.html", "file:/Start-Here.html", "Start-Here.html#old"):
            with self.subTest(target=bad), self.assertRaises(ValueError):
                harvest(calculator.replace("Start-Here.html", bad), data, "guide.html")
        for bad in ("#p234", ""):
            with self.subTest(anchor=bad), self.assertRaises(ValueError):
                harvest(calculator.replace("#p233", bad), data, "guide.html")

    def test_all_media_and_navigation_targets_are_local(self):
        for tag in ("<img src='//remote.invalid/a.png'>", "<img src=../sample.png>",
                    "<img srcset='ignored.png 2x'>", "<source SRC='https://remote.invalid'>",
                    "<a href='&sol;&sol;remote.invalid'>", "<a href>", "<form action='/'>"):
            with self.subTest(tag=tag), self.assertRaises(ValueError):
                tour(self.page + tag, self.data, "guide.html")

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
