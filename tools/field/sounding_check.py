"""Check natural geology, primary game actions, personal and team records and the brush overlay."""

from math import floor, hypot
from struct import unpack

from PIL import Image

import run
import shader_profile
import tray_wild_check
from verify import check, check_translations, home_pack, read_table, records


def verify(root, jar=None, archive=False):
    check(root.name.isdecimal() and len(root.name) == 13 and root == root.resolve(), "Unsafe session path")
    package, = (root / "mods").glob("absmod-neoforge-*.jar")
    check(home_pack(package) == (353, 807) and (jar is None or run.digest(jar) == run.digest(package)),
          "Wrong gameplay release")
    report = tray_wild_check.verify(root, archive, sounding=package)
    print("SOUNDING_VERIFIED", root.name, report["locale"], report["fps"], report["sounding"]["tones"])
    return report


def projection(eye, tray, edge):
    """Project a unit rim vector onto a view centered on the tray. The GUI scale is two."""
    x, y, z = (a + b - c for a, b, c in zip(tray, (.5, .3125, .5), eye))
    length = hypot(x, y, z)
    horizontal = hypot(x, z)
    check(horizontal > 0 and 0 < length <= 5, "Unexpected viewpoint")
    dx, dz = {"east": (1, 0), "west": (-1, 0), "north": (0, -1), "south": (0, 1)}[edge]
    right = (x * dz - z * dx) / horizontal
    down = (x * dx + z * dz) * y / (length * horizontal)
    scale = 16 / hypot(right, down)
    return 2 * floor(right * scale + .5), 2 * floor(down * scale + .5)


def hud(home, sequence, rims, tray, player, lines):
    """The player may move during growth. Check the exact projected, scale-two pixel center."""
    saved = [unpack(">d", v)[0] for v in player["Pos"]]
    saved[1] += 1.62
    cameras = records(lines, "SOUND_CAMERA")
    if cameras:
        check([r["name"] for r in cameras] == ["b00-center", "b10-pip", "b11-pip", "b12-pip"],
              "Out-of-order camera samples")
    eyes = {r["name"]: tuple(float(r[key]) for key in ("x", "y", "z")) for r in cameras}
    for name in sequence[18:-1]:
        with Image.open(home / "screenshots" / (name + ".png")) as original:
            picture = original.convert("RGB")
        pixels = picture.load()
        marks = [(x, y) for x in range(430, 530) for y in range(310, 410)
                 if pixels[x, y] == (255, 219, 106)]
        bars = [picture.crop((428 + 36 * n, 288, 460 + 36 * n, 292)) for n in range(3)]
        lit, off = (255, 213, 131), (145, 109, 137)
        if name in ("b31-hidden", "b32-bare"):
            check(not marks and all(bar.getcolors() not in ([(128, lit)], [(128, off)]) for bar in bars),
                  "HUD left on after hiding the GUI or switching items " + name)
            continue
        index = 3 if name == "b30-full" else int(name[2])
        for slot, bar in enumerate(bars):
            check(bar.getcolors() == [(128, lit if slot < index else off)], "Wrong note count " + name)
        aligned = name.endswith("-tap")
        target = (255, 228, 157) if index == 3 else (172, 255, 224) if aligned else (255, 210, 229)
        ink = sum(n for n, rgb in picture.crop((336, 262, 624, 286)).getcolors(1 << 16)
                  if all(abs(v - t) <= 5 for v, t in zip(rgb, target)))
        check(ink >= 100, "Missing brush prompt " + name)
        if aligned or index == 3:
            check(not marks, "Unexpected pip " + name)
        else:
            # Early sessions log the last standing position in level.dat. Any later motion can invalidate
            # this reconstruction, in which case the exact center must fail and the run must be repeated.
            dx, dy = projection(eyes.get(name, saved), tray, rims[index])
            check(len(marks) == 100 and sum(x for x, _ in marks) == (480.5 + dx) * 100
                  and sum(y for _, y in marks) == (360.5 + dy) * 100, "Wrong projected rim " + name)
    print("SOUNDING_HUD", home.name, "10 frames, 3 taps, 2 hidden")


def renderer(home, cfg, lines, sequence):
    mode = cfg.get("renderer", "plain")
    shader_profile.verify(home, mode, read_table(home / "profile.json"), "\n".join(lines))
    if "renderer" not in cfg:
        # Earlier plain recordings predate the frame counter and Iris reflection check.
        return
    seen = records(lines, "SOUND_RENDER")
    active = str(shader_profile.shaders_enabled(mode)).lower()
    installed = str(mode != "plain").lower()
    check([r["name"] for r in seen] == sequence and all(
        r["pack"] == shader_profile.active_pack(mode) and r["active"] == active and r["fallback"] == "false"
        and r["iris"] == installed and r["sodium"] == installed for r in seen), "Renderer changed during play")
    samples = records(lines, "SOUND_FPS")
    check([r["end"] for r in samples] == ["10-ripe", "b32-bare"], "Missing frame counter")
    for sample, duration in zip(samples, (80, 3)):
        seconds = int(sample["nanos"]) / 1e9
        rate = int(sample["frames"]) / seconds
        check(int(sample["limit"]) == cfg["fps"] and seconds >= duration and rate > 0,
              "Unconfirmed FPS setting or missing frames")
        print("SOUNDING_FPS", home.name, mode, sample["end"], round(seconds, 2), round(rate, 2))

def inspect(home, cfg, lines, sequence, ftb, progress, bag, tray, player):
    package, = (home / "mods").glob("absmod-neoforge-*.jar")
    check_translations(package, cfg["locale"], 807, "\n".join(lines))
    expected = "a01-signal a02-closer a03-basalt a04-repeat a05-calcite a06-trio a07-bed a08-ripe".split()
    check(sequence[:8] == expected and sequence[18:-1] == [
        "b00-center", "b10-pip", "b20-tap", "b11-pip", "b21-tap", "b12-pip", "b22-tap",
        "b30-full", "b31-hidden", "b32-bare"
    ], "Missing cave or HUD captures")
    marks = records(lines, "SOUND_MARK")
    check([r["step"] for r in marks] == ["start", *expected, "sown"] and
          [int(r["bits"]) for r in marks] == [0, 32, 48, 48, 48, 48, 56, 60, 62, 63], "Bad progress order")
    vision, = records(lines, "SOUND_VISION")
    check(1760 <= int(vision["remaining"]) <= 1800, "Invalid night vision")
    wall = records(lines, "SOUND_TAP")
    rocks = "stone stone smooth_basalt smooth_basalt calcite amethyst_block budding_amethyst amethyst_cluster".split()
    check([r["name"] for r in wall] == expected and all("minecraft:" + kind + "}" in tap["state"]
          for tap, kind in zip(wall, rocks, strict=True)), "Wrong target blocks")
    hints = records(lines, "WILD_TEXT")
    check(len(hints) == 14 and all(r["translated"] == "true" and 0 < int(r["width"]) < int(r["available"])
          for r in hints), "Untranslated or clipped messages")
    brushes = records(lines, "SOUND_BRUSH")
    check([(r["notes"], r["wear"]) for r in brushes] == [(str(i), str(i)) for i in range(4)], "Brush wear")
    brush, = [row for row in bag if row["id"] == "minecraft:brush"]
    check(brush["components"]["minecraft:damage"] == 3, "Saved wear")
    team, personal = read_table(ftb), read_table(progress)
    for i, key in enumerate(("signal", "closer", "chord", "cradle", "cluster", "sow"), 0xE5):
        task, quest = (f"56D0715C{part}0000{i:02X}" for part in ("22", "11"))
        check(personal["absmod:progression/sounding/" + key]["done"]
              and team["task_progress"].get(task) == 1 and all(team["completed"].get(k, 0) > 0 for k in (task, quest)),
              "Wrong quest completion for " + key)
    rims = [r["facing"] for r in records(lines, "SOUND_RIM")]
    check(len(rims) == 3 and all(a != b for a, b in zip(rims, rims[1:])), "Rim did not move")
    hud(home, sequence, rims, tray, player, lines)
    renderer(home, cfg, lines, sequence)
    return dict(tones=rims, taps=wall, marks=marks, vision=vision, feedback=hints, wear=brushes)
