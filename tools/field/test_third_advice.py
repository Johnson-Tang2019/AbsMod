"""Synthetic evidence for rejection tests only. No client, saved game or screenshot is produced."""
import json
from pathlib import Path
import tempfile
import unittest
from unittest.mock import MagicMock, patch

import run
import third_advice_check as advice


HERE = Path(__file__).resolve().parent
LANG = HERE if (HERE / "zh_cn.json").is_file() else run.ROOT / "1.21.1NeoForge/src/main/language"
TABLES = {loc: json.loads((LANG / (loc + ".json")).read_text(encoding="utf8")) for loc in ("zh_cn", "en_us")}
DAY = dict(day=1, walking=20, follow=3, talked=True, gifted=True, bathed=False)


def sample(tick=44534):
    def menu(time):
        return ("THIRD_ADVICE_MENU blockThird step=BATH bond=24.0 walk=18020 hits=0 flags=103 left="
                + str((48019-time)//20))
    rows = [menu(tick)]
    for i, (locale, w, h) in enumerate(advice.LAYOUTS):
        for low in (0, 1):
            left = (48019-tick)//20 - 2*i - low
            lines = advice._text(TABLES[locale], ("BATH", 18020, 0, 103, left))
            mx = (w-216)//2 + (122 if low else 127)
            x = mx - 12 - 145 if w == 320 else mx + 12
            y = (h-226)//2 + (103 if low else 34) - 12
            anchor = "bottom" if low else "top"
            count = len(lines) + 2
            rows.append(f"THIRD_ADVICE_HOVER locale={locale} size={w}x{h} anchor={anchor}"
                        f" step=BATH walk=18020 hits=0 flags=103 left={left}"
                        f" box={x},{y},145,{count*10} raw={len(lines)} rows={count} max=290 frames=3 text="
                        + " | ".join(lines))
    return rows + [menu(tick+180), advice.RESTORED]


def trace(rows, day=DAY, part="blockThird"):
    return advice._trace(rows, part, day, 0, 44534, 44890, TABLES)


class AdviceCheck(unittest.TestCase):
    def test_known_day(self):
        self.assertEqual(advice._view(DAY, 0, 44534), ("BATH", 18020, 0, 103, 174))
        self.assertEqual(advice._view(DAY, 0, 47999), ("PREPARE", 18020, 0, 231, 1))
        self.assertEqual(advice._view(DAY, 0, 48000), ("TALK", 0, 0, 33, 1200))
        self.assertEqual(advice._view(dict(DAY, bathed=True), 0, 44534)[0], "PREPARE")
        self.assertEqual(advice._view(dict(DAY, gifted=False), 1, 44534)[0], "GIFT")
        self.assertEqual(advice._view(dict(DAY, gifted=False), 0, 44534)[0], "BATH")
        self.assertEqual(advice._view(dict(DAY, follow=4, bathed=True), 0, 44534)[0], "REST")
        self.assertEqual(advice._view(dict(DAY, bathed=True), 0, 36000)[0], "WALK")

    def test_menu_and_layouts(self):
        result = trace(sample())
        self.assertEqual(len(result["hovers"]), 8)
        self.assertTrue(result["restored"])
        self.assertEqual(json.loads(json.dumps(result))["hovers"][-1]["anchor"], "bottom")

    def test_ready_and_reload(self):
        buy = "THIRD_ADVICE_MENU buyThird step=HIDDEN bond=25.0 walk=0 hits=0 flags=0 left=0"
        reload = "THIRD_ADVICE_MENU reloadThird step=BATH bond=25.0 walk=18020 hits=0 flags=103 left=174"
        for phase, row in (("buyThird", buy), ("reloadThird", reload)):
            self.assertFalse(trace([row], part=phase)["hovers"])
        for phase, row in (("buyThird", buy.replace("flags=0", "flags=1")),
                           ("buyThird", buy.replace("HIDDEN", "TALK")),
                           ("reloadThird", buy.replace("buyThird", "reloadThird")),
                           ("reloadThird", reload.replace("25.0", "24.0"))):
            with self.subTest(phase=phase, row=row), self.assertRaises(ValueError):
                trace([row], part=phase)

    def test_reject_mutated_rows(self):
        original = sample()
        for i, a, b in [
            (0, "24.0", "23.0"), (0, "flags=103", "flags=39"), (1, "left=174", "left=179"),
            (1, "step=BATH", "step=GIFT"), (1, "frames=3", "frames=0"), (1, "hits=0", "hits=1"),
            (1, "walk=18020", "walk=18030"), (1, "size=320x240", "size=321x240"),
            (1, "anchor=top", "anchor=bottom"), (1, "raw=9", "raw=7"),
            (1, "box=22,29", "box=1,29"), (1, "box=22,29", "box=22,219"),
            (1, "rows=11", "rows=7"), (1, "max=290", "max=12"),
            (2, "zh_cn", "en_us"), (5, "en_us", "zh_cn"), (8, " | ", " ... "),
            (9, "left=165", "left=174"), (10, "zh_cn", "en_us"),
            (10, "1080x720", "640x480"), (10, "debug=false", "debug=true"),
        ]:
            with self.subTest(row=i, fault=a):
                rows = original[:]
                self.assertIn(a, rows[i])
                rows[i] = rows[i].replace(a, b)
                with self.assertRaises(ValueError):
                    trace(rows)
        for rows in (original[:8], original + original[1:2], [original[0]] + original[2:]):
            with self.assertRaises(ValueError):
                trace(rows)

    def test_camera_and_language_rejections(self):
        with tempfile.TemporaryDirectory(dir=HERE if LANG == HERE else run.ROOT / "build") as tmp:
            home = Path(tmp).resolve()
            folder = home / "screenshots"
            folder.mkdir()
            self.assertEqual(advice._photos(home, "buyThird"), {})
            with self.assertRaises(ValueError):
                advice._photos(home, "blockThird")
            for name in advice.SHOTS:
                (folder / name).write_bytes(name.encode("ascii"))
            with self.assertRaises(ValueError):
                advice._photos(home, "reloadThird")
            def image(path):
                mock = MagicMock()
                mock.__enter__.return_value = mock
                mock.format = "PNG"
                mock.size = advice.SHOTS[path.name]
                return mock
            with patch.object(advice.Image, "open", side_effect=image):
                self.assertEqual(len(advice._photos(home, "blockThird")), 4)
                with patch.object(advice.run, "digest", return_value="duplicate"), self.assertRaises(ValueError):
                    advice._photos(home, "blockThird")
                with patch.dict(advice.SHOTS, {"advice-en_us-320.png": (640, 481)}):
                    wrong = image(folder / "advice-en_us-320.png")
                with patch.object(advice.Image, "open", return_value=wrong), self.assertRaises(ValueError):
                    advice._photos(home, "blockThird")
            (folder / "advice-spare.png").touch()
            with self.assertRaises(ValueError):
                advice._photos(home, "blockThird")


if __name__ == "__main__":
    unittest.main()
