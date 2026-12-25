"""Build the three frontier landmarks for Java 1.21.1 with only the Python standard library."""

from argparse import ArgumentParser
from collections import deque
from dataclasses import dataclass, field
import gzip
from io import BytesIO
import math
from pathlib import Path
import struct


OUTPUT = (Path(__file__).resolve().parents[2]
          / "1.21.1NeoForge/src/main/resources/data/absmod/structure/landmarks")
AIR = "air"
POINTS = {"north": (0, -1), "east": (1, 0), "south": (0, 1), "west": (-1, 0)}


def state(block, **properties):
    if properties:
        return block + "[" + ",".join(f"{k}={str(v).lower()}" for k, v in sorted(properties.items())) + "]"
    return block


def log(wood="spruce", axis="y"):
    return state("stripped_" + wood + "_log", axis=axis)


def stairs(material, facing, half="bottom"):
    return state(material + "_stairs", facing=facing, half=half, shape="straight", waterlogged=False)


def slab(material, half="bottom"):
    return state(material + "_slab", type=half, waterlogged=False)


def fence(wood="spruce", *links):
    return state(wood + "_fence", waterlogged=False, **{f: f in links for f in POINTS})


def lantern(hanging=True):
    return state("lantern", hanging=hanging, waterlogged=False)


def chain(axis="y"):
    return state("chain", axis=axis, waterlogged=False)


def shutter(material, facing):
    return state(material + "_trapdoor", facing=facing, half="bottom",
                 open=True, powered=False, waterlogged=False)


def span(a, b):
    return range(a, b + 1)


@dataclass
class Site:
    name: str
    size: tuple[int, int, int]
    entrance: tuple[int, int, int]
    treasure: tuple[int, int, int]
    voxels: dict = field(default_factory=dict)

    def put(self, x, y, z, block):
        if not all(0 <= p < n for p, n in zip((x, y, z), self.size)):
            raise ValueError(f"{self.name}: {(x, y, z)} is out of bounds")
        self.voxels[x, y, z] = block

    def box(self, x0, y0, z0, x1, y1, z1, block):
        for x in span(x0, x1):
            for y in span(y0, y1):
                for z in span(z0, z1):
                    self.put(x, y, z, block)

    def post(self, x, z, low, high, block):
        self.box(x, low, z, x, high, z, block)

    def perimeter(self, x0, z0, x1, z1, low, high, block):
        for z in (z0, z1):
            self.box(x0, low, z, x1, high, z, block)
        for x in (x0, x1):
            self.box(x, low, z0, x, high, z1, block)

    def platform(self, x0, z0, x1, z1, base, surface, clearance):
        if base:
            self.box(x0, 0, z0, x1, 0, z1, base)
        self.box(x0, 1, z0, x1, 1, z1, surface)
        self.box(x0, 2, z0, x1, clearance, z1, AIR)

    def chest(self, facing="south"):
        self.put(*self.treasure, state("chest", facing=facing, type="single", waterlogged=False))


# South is +Z. Use different frame, envelope, roof, interior and trim passes so that
# roof intersections and the travel route can be inspected without furnishings.


def lodge_frame():
    s = Site("snow_bell_lodge", (25, 22, 21), (9, 2, 20), (13, 2, 5))
    s.platform(3, 4, 15, 15, "cobblestone", "spruce_planks", 6)
    s.platform(16, 9, 22, 15, "stone_bricks", "spruce_planks", 15)
    s.platform(3, 16, 21, 17, "cobblestone", "spruce_planks", 4)
    s.platform(6, 18, 12, 18, "cobblestone", "spruce_planks", 5)
    s.platform(8, 19, 10, 20, "cobblestone", "andesite", 4)
    for x in (3, 7, 11, 15):
        for z in (4, 15):
            s.post(x, z, 2, 6, log())
    for x in (3, 15):
        for z in (8, 12):
            s.post(x, z, 2, 6, log())
        s.box(x, 6, 3, x, 6, 16, log(axis="z"))
    for z in (4, 15):
        s.box(2, 6, z, 16, 6, z, log(axis="x"))
    for x in (6, 12):
        s.post(x, 18, 2, 5, log())
    # Two connected gables. A deep edge on each slope carries the snow cap.
    for x in span(1, 17):
        y = 14 - abs(x - 9)
        s.box(x, 7, 3, x, y - 1, 16, AIR)
        s.box(x, y, 2, x, y, 17, log("dark_oak", "z"))
    for x in span(5, 13):
        y = 9 - abs(x - 9)
        s.box(x, y, 16, x, y, 19, log("dark_oak", "z"))
    for x in (16, 22):
        for z in (9, 15):
            s.post(x, z, 2, 15, log())
    for y in (6, 11, 15):
        s.perimeter(16, 9, 22, 15, y, y, log("dark_oak"))
    s.box(16, 11, 9, 22, 11, 15, "spruce_planks")
    for radius in range(4, -1, -1):
        y = 19 - radius
        s.perimeter(19 - radius, 12 - radius, 19 + radius, 12 + radius, y, y, "spruce_planks")
    s.box(3, 2, 6, 5, 12, 8, "stone_bricks")
    return s


ARCADE_Z = (3, 9, 15, 21)
ARCADE_X = (2, 5, 19, 22)


def ruins_frame():
    s = Site("sun_dial_ruins", (25, 14, 25), (12, 2, 24), (16, 3, 3))
    s.platform(2, 3, 22, 21, "sandstone", "smooth_sandstone", 8)
    s.platform(6, 1, 18, 7, "sandstone", "cut_sandstone", 10)
    s.platform(9, 22, 15, 24, "sandstone", "smooth_sandstone", 4)
    for x in ARCADE_X:
        for z in ARCADE_Z:
            s.post(x, z, 2, 7, "cut_sandstone")
        s.box(x, 8, 3, x, 8, 21, "smooth_sandstone")
    for x in (2, 19):
        s.box(x, 8, 3, x + 3, 8, 21, "smooth_sandstone")
    # Treasury sits one step above the gallery. The dial remains entirely open to the sky.
    s.box(6, 2, 1, 18, 2, 7, "smooth_sandstone")
    s.box(10, 2, 8, 14, 2, 8, stairs("sandstone", "north"))
    for x in (6, 9, 15, 18):
        for z in (1, 7):
            s.post(x, z, 3, 9, "cut_sandstone")
    s.box(6, 9, 1, 18, 9, 7, "smooth_sandstone")
    for radius in range(3, 0, -1):
        y = 13 - radius
        s.perimeter(12 - radius, 4 - radius, 12 + radius, 4 + radius, y, y, "cut_sandstone")
    for step in range(4):
        s.post(12, 15 - step, 2, 2 + step, "chiseled_red_sandstone")
    return s


def tower_ring(s, y, radius, block, filled=False):
    for dx in span(-radius, radius):
        for dz in span(-radius, radius):
            distance = abs(dx) + abs(dz)
            if distance <= 2 * radius - 1 and (
                    filled or max(abs(dx), abs(dz)) == radius or distance == 2 * radius - 1):
                s.put(20 + dx, y, 5 + dz, block)


# Heights at successive offsets from the shell axis. The arch and lobed outer lip
# have independent curvature, so the crown is deeper than the springing.
SHELL_INNER = (10, 10, 10, 9, 9, 8, 6, 4, 2, 2)
SHELL_OUTER = (15, 15, 14, 13, 14, 13, 12, 10, 9, 6)


def tide_frame():
    s = Site("tide_arch", (25, 19, 25), (10, 2, 24), (21, 2, 4))
    # Only pilings and the lighthouse foot occupy y=0, allowing water below the deck.
    s.platform(7, 1, 13, 24, None, "jungle_planks", 5)
    s.platform(1, 12, 19, 16, None, "jungle_planks", 15)
    s.platform(12, 5, 22, 10, None, "jungle_planks", 5)
    for x in (7, 13):
        for z in (1, 6, 10, 13, 16, 20, 24):
            s.post(x, z, 0, 1, log("dark_oak"))
    for x in (1, 3, 17, 19):
        for z in (12, 14, 16):
            s.post(x, z, 0, 1, log("dark_oak"))
    for x in (16, 21):
        s.post(x, 10, 0, 1, log("dark_oak"))
    for x in span(1, 19):
        offset = abs(10 - x)
        s.box(x, SHELL_INNER[offset], 13, x, SHELL_OUTER[offset], 15, "calcite")
    s.box(17, 2, 2, 23, 14, 8, AIR)
    for y in span(0, 1):
        tower_ring(s, y, 3, "stone_bricks", True)
    for y in span(2, 6):
        tower_ring(s, y, 3, "smooth_sandstone")
    for y in span(7, 10):
        tower_ring(s, y, 2, "smooth_sandstone")
    tower_ring(s, 7, 3, "smooth_sandstone")
    tower_ring(s, 11, 3, "jungle_planks", True)
    for x in (19, 21):
        for z in (4, 6):
            s.post(x, z, 12, 14, log("dark_oak"))
    for radius in (3, 2, 1):
        tower_ring(s, 18 - radius, radius, "prismarine_bricks", True)
    s.post(20, 5, 15, 18, log("dark_oak"))
    s.post(20, 8, 2, 4, AIR)
    return s


def lodge_envelope(s):
    # The wall is set behind the apron, with the tower reached through a side arch.
    for y in span(2, 5):
        s.perimeter(3, 4, 15, 15, y, y, "stone_bricks" if y == 2 else "white_terracotta")
    for z in (4, 15):
        for x in span(3, 15):
            s.post(x, z, 7, 13 - abs(x - 9), "spruce_planks")
        for x in (3, 7, 11, 15):
            s.post(x, z, 2, 6, log())
        for x in (5, 13):
            s.post(x, z, 3, 4, "glass")
        s.box(6, 9, z, 12, 9, z, log(axis="x"))
        for dx in span(-2, 2):
            for dy in span(-2, 2):
                if abs(dx) + abs(dy) <= 2:
                    s.put(9 + dx, 10 + dy, z, "pink_stained_glass" if not dx or not dy else "glass")
    for x in (3, 15):
        for z in (8, 12):
            s.post(x, z, 2, 6, log())
        for z in (10, 13):
            s.box(x, 3, z, x, 4, z + 1, "glass")
    s.post(9, 4, 3, 4, "glass")
    s.box(15, 3, 6, 15, 4, 7, "glass")
    for y in span(2, 10):
        material = "stone_bricks" if y <= 4 else "white_terracotta"
        s.perimeter(16, 9, 22, 15, y, y, log("dark_oak") if y == 6 else material)
    s.box(17, 6, 10, 17, 7, 14, AIR)
    for x in (16, 22):
        for z in (9, 15):
            s.post(x, z, 2, 15, log())
        for z in (11, 13):
            s.post(x, z, 7, 9, "glass")
    for z in (9, 15):
        for x in (18, 20):
            s.post(x, z, 7, 9, "glass")
        s.post(19, z, 7, 10, log())
    s.post(22, 12, 3, 4, "glass")
    s.post(18, 9, 3, 4, "glass")
    s.box(15, 2, 11, 16, 4, 13, AIR)
    s.post(19, 15, 2, 4, AIR)
    s.post(9, 15, 2, 4, AIR)
    for y, half in ((2, "lower"), (3, "upper")):
        s.put(9, y, 15, state("spruce_door", facing="north", half=half, hinge="left",
                              open=False, powered=False))
    s.put(9, 4, 15, "orange_stained_glass")
    s.box(8, 5, 15, 10, 5, 15, log(axis="x"))
    s.box(3, 2, 6, 5, 12, 8, "stone_bricks")


def ruins_envelope(s):
    # Three equal six-block bays. Top stairs follow each springer back to its pier.
    for x in ARCADE_X:
        for z in ARCADE_Z:
            for y in (2, 5):
                s.put(x, y, z, "chiseled_sandstone")
        for z in ARCADE_Z[:-1]:
            for sign, facing in ((-1, "north"), (1, "south")):
                foot = z + 3 + 2 * sign
                s.put(x, 6, foot, stairs("smooth_sandstone", facing, "top"))
                s.put(x, 7, foot, "smooth_sandstone")
                s.put(x, 7, foot - sign, stairs("sandstone", facing, "top"))
            s.put(x, 8, z + 3, "chiseled_red_sandstone")
    for y in span(3, 8):
        wall = "cut_red_sandstone" if y in (3, 8) else "smooth_sandstone"
        s.perimeter(6, 1, 18, 7, y, y, wall)
    s.box(10, 3, 7, 14, 8, 7, AIR)
    for x in (6, 9, 15, 18):
        s.post(x, 7, 3, 8, "cut_sandstone")
        s.put(x, 6, 7, "chiseled_sandstone")
    for x, facing, sign in ((10, "west", 1), (14, "east", -1)):
        s.put(x, 7, 7, stairs("smooth_sandstone", facing, "top"))
        s.put(x, 8, 7, "cut_sandstone")
        s.put(x + sign, 8, 7, stairs("sandstone", facing, "top"))
    for x in (6, 18):
        s.post(x, 4, 3, 5, AIR)
    for x in (8, 16):
        s.post(x, 1, 5, 6, "pink_stained_glass")
    for x in (7, 8, 16, 17):
        s.post(x, 7, 5, 6, "orange_terracotta")
    # The main plaza opens south. Separate weathered outer piers frame its approach.
    for x in (8, 16):
        s.post(x, 21, 2, 4, "cut_sandstone")
        s.put(x, 5, 21, "chiseled_sandstone")
        s.put(x, 6, 21, slab("sandstone"))


def tide_envelope(s):
    for x in span(1, 19):
        d = abs(10 - x)
        low, high = SHELL_INNER[d], SHELL_OUTER[d]
        s.box(x, low, 13, x, low, 15, "cherry_planks")
        # A scallop's raised ribs follow the lower opening before fanning out to the lip.
        for z in (12, 16):
            s.put(x, low, z, "prismarine")
            s.put(x, high, z, "calcite")
            if d in (0, 4, 7, 9):
                s.post(x, z, low + 1, high - 1, "smooth_sandstone")
            elif d in (2, 6):
                s.post(x, z, low + 1, high - 1, "white_terracotta")
            else:
                s.post(x, z, low + 1, high - 1, AIR)
        if d < 8:
            s.box(x, 2, 12, x, low - 1, 16, AIR)
    for y in (2, 6, 8, 10):
        tower_ring(s, y, 3 if y < 8 else 2, "prismarine" if y != 8 else "cherry_planks")
    s.post(20, 8, 2, 4, AIR)
    for x in (17, 23):
        s.post(x, 5, 3, 4, "light_blue_stained_glass")
    s.post(20, 2, 3, 4, "light_blue_stained_glass")
    for x, z in ((18, 5), (22, 5), (20, 3), (20, 7)):
        s.put(x, 9, z, "light_blue_stained_glass")
    s.box(18, 2, 5, 18, 10, 5, log("dark_oak"))
    s.box(18, 7, 4, 22, 7, 6, "jungle_planks")
    s.post(19, 5, 2, 11, AIR)
    for x, z in ((20, 4), (20, 6), (21, 5)):
        s.post(x, z, 12, 14, "yellow_stained_glass")
    s.post(20, 5, 12, 14, "shroomlight")


def lodge_roof(s):
    # Keep the load-bearing edge visible below a full block of snow. The ridge
    # and the bargeboards have different profiles when seen from a low approach.
    for x in span(1, 17):
        y = 14 - abs(x - 9)
        rise = "east" if x < 9 else "west"
        for z in span(2, 17):
            if 16 <= x and 9 <= z <= 15:
                continue
            s.put(x, y + 1, z, "snow_block")
            if z in (2, 17) and x != 9:
                s.put(x, y - 1, z, stairs("spruce", rise, "top"))
            if x in (1, 17) and z in (4, 8, 12, 15):
                s.put(x, y - 1, z, stairs("dark_oak", rise, "top"))
                s.put(x + (1 if x == 1 else -1), y - 1, z, log(axis="x"))
        if x != 9:
            for z in (1, 18):
                s.put(x, y, z, stairs("dark_oak", rise))
    for z in (1, 18):
        s.put(9, 14, z, log("dark_oak", "z"))
        s.put(9, 15, z, slab("spruce"))
    for x in span(5, 13):
        y = 9 - abs(x - 9)
        s.box(x, y + 1, 16, x, y + 1, 19, "snow_block")
        if x != 9:
            s.put(x, y - 1, 19, stairs("spruce", "east" if x < 9 else "west", "top"))
    # This is an open bell chamber beneath a pyramidal, snow-clad lantern roof.
    s.box(16, 15, 9, 22, 15, 15, "spruce_planks")
    for radius in range(4, -1, -1):
        y = 20 - radius
        s.perimeter(19 - radius, 12 - radius, 19 + radius, 12 + radius, y, y, "snow_block")
    s.put(19, 21, 12, fence("dark_oak"))
    s.box(17, 15, 12, 21, 15, 12, log("dark_oak", "x"))
    s.put(19, 14, 12, state("bell", attachment="ceiling", facing="south", powered=False))
    # Exposed flue on the west slope. The smoke source is a campfire, not spreading fire.
    s.box(3, 9, 6, 5, 13, 8, "stone_bricks")
    s.put(4, 14, 7, state("campfire", facing="south", lit=True, signal_fire=False, waterlogged=False))
    for x, z in ((3, 7), (5, 7), (4, 6), (4, 8)):
        s.put(x, 14, z, slab("stone_brick"))


def ruins_roof(s):
    # Broken parapets stop above complete load-bearing arches. The west gallery
    # has lost more of its parapet than the east, but both remain traversable.
    for x in ARCADE_X:
        for z in span(3, 21):
            if x in (2, 5) and 11 <= z <= 16 or x in (19, 22) and z in (6, 7, 18):
                continue
            s.put(x, 9, z, slab("smooth_sandstone"))
            if z in ARCADE_Z:
                s.put(x, 9, z, "cut_sandstone")
                s.put(x, 10, z, slab("red_sandstone"))
    for x, sign in ((2, -1), (22, 1)):
        for z in span(3, 21):
            s.put(x + sign, 8, z, slab("sandstone", "top"))
    s.box(6, 9, 0, 18, 9, 0, slab("sandstone", "top"))
    s.box(6, 9, 8, 18, 9, 8, slab("sandstone", "top"))
    for z in (0, 8):
        s.box(9, 10, z, 15, 10, z, slab("sandstone"))
    # Clear the stepped throat of the roof light before fitting its colored glass.
    s.box(10, 9, 2, 14, 10, 6, AIR)
    s.box(11, 11, 3, 13, 11, 5, AIR)
    s.perimeter(10, 2, 14, 6, 10, 10, slab("smooth_sandstone", "top"))
    s.perimeter(11, 3, 13, 5, 11, 11, slab("smooth_sandstone", "top"))
    s.put(12, 12, 4, "yellow_stained_glass")
    s.put(12, 13, 4, slab("sandstone"))
    for x, z in ((10, 4), (14, 4), (12, 2), (12, 6)):
        s.put(x, 11, z, "pink_stained_glass")
    for x in (7, 17):
        for z in (2, 6):
            s.put(x, 10, z, "chiseled_sandstone")
            s.put(x, 11, z, slab("sandstone"))


def tide_roof(s):
    # Small ridges on both faces make the shell legible even when the template rotates.
    for x in span(1, 19):
        d = abs(10 - x)
        low, high = SHELL_INNER[d], SHELL_OUTER[d]
        for z in (12, 16):
            if d in (0, 4, 7):
                s.put(x, high, z, "cherry_planks")
            if d in (0, 1, 4, 8):
                s.put(x, high + 1, z, slab("smooth_sandstone"))
        if d in (1, 3, 5, 7):
            for z in (13, 14, 15):
                s.put(x, high, z, "cherry_planks")
        for z in (11, 17):
            if d in (0, 4, 7, 9):
                s.post(x, z, low + 1, high - 1, "calcite")
                s.put(x, high, z, slab("smooth_sandstone"))
            if d in (1, 3, 5):
                s.put(x, low, z, stairs("smooth_sandstone", "east" if x < 10 else "west", "top"))
    # Deep cornice below the copper-colored timber roof and a seaward pennant.
    for radius in (3, 2, 1):
        tower_ring(s, 18 - radius, radius, "warped_planks", True)
    for i in span(-2, 2):
        for side in (-1, 1):
            s.put(20 + i, 15, 5 + 3 * side, stairs("warped", "north" if side == 1 else "south"))
            s.put(20 + 3 * side, 15, 5 + i, stairs("warped", "west" if side == 1 else "east"))
    s.put(20, 18, 5, fence("dark_oak", "east"))
    s.put(21, 18, 5, "pink_wool")
    s.put(22, 18, 5, "white_wool")


def lodge_interior(s):
    # A protected fireplace, a window seat and a sleeping nook face the common table.
    s.put(5, 2, 7, state("campfire", facing="east", lit=True, signal_fire=False, waterlogged=False))
    s.put(5, 3, 7, AIR)
    s.put(6, 2, 7, state("iron_bars", north=True, south=True, east=False, west=False, waterlogged=False))
    for z in (6, 8):
        s.post(6, z, 2, 3, "stone_bricks")
    s.box(6, 4, 6, 6, 4, 8, slab("stone_brick"))
    s.box(4, 2, 10, 4, 2, 12, stairs("spruce", "west"))
    for z, part in ((5, "head"), (6, "foot")):
        s.put(11, 2, z, state("pink_bed", facing="north", part=part, occupied=False))
    s.box(7, 2, 5, 8, 3, 5, "bookshelf")
    s.put(8, 4, 5, lantern(False))
    s.post(14, 9, 2, 4, "bookshelf")
    s.box(8, 2, 9, 9, 2, 9, slab("spruce", "top"))
    for x in (8, 9):
        s.put(x, 2, 8, stairs("cherry", "north"))
        s.put(x, 2, 10, stairs("cherry", "south"))
    s.box(8, 2, 12, 10, 2, 13, "red_carpet")
    s.box(9, 2, 12, 9, 2, 13, "pink_carpet")
    for z in (7, 12):
        s.box(6 if z == 7 else 3, 7, z, 15, 7, z, log(axis="x"))
        for x in (7, 12):
            s.put(x, 6, z, chain())
            s.put(x, 5, z, lantern())
    s.post(21, 10, 2, 11, state("ladder", facing="south", waterlogged=False))
    s.post(19, 12, 8, 10, chain())
    s.put(19, 7, 12, lantern())
    s.put(17, 10, 12, lantern())
    for z in (9, 15):
        s.box(17, 12, z, 21, 12, z, fence("spruce", "east", "west"))
    for x in (16, 22):
        s.box(x, 12, 10, x, 12, 14, fence("spruce", "north", "south"))
    s.chest()


def ruins_interior(s):
    # Twelve hour stones, sunrise and sunset pointers, then a north-facing gnomon.
    for x in span(6, 18):
        for z in span(9, 20):
            dx, dz = x - 12, z - 14
            radius = math.hypot(dx, dz)
            if 5.2 < radius <= 5.8:
                s.put(x, 1, z, "cut_red_sandstone")
            elif radius <= 5.2:
                s.put(x, 1, z, "cut_sandstone" if (dx + dz) % 2 else "smooth_sandstone")
                if abs(dx) == abs(dz) or dx == 0 or dz == 0:
                    s.put(x, 1, z, "white_terracotta")
                if 2.4 <= radius < 3.25:
                    s.put(x, 1, z, "orange_terracotta")
    for hour in range(12):
        angle = hour * math.pi / 6
        x, z = 12 + round(5 * math.sin(angle)), 14 - round(5 * math.cos(angle))
        s.put(x, 1, z, "cyan_terracotta" if hour % 3 == 0 else "chiseled_sandstone")
    for x in (6, 18):
        s.put(x, 1, 14, "chiseled_red_sandstone")
    for step in range(4):
        s.put(12, 3 + step, 15 - step, stairs("red_sandstone", "north"))
    s.put(12, 2, 15, state("redstone_lamp", lit=False))
    s.put(12, 2, 16, state("daylight_detector", inverted=False, power=0))
    # Flank the treasury's central light well with screens, leaving an offset route behind.
    for x in (10, 14):
        s.box(x, 3, 2, x, 5, 4, "cut_sandstone")
        s.put(x, 5, 4, "chiseled_sandstone")
        s.put(x, 6, 4, lantern(False))
    for y in span(3, 7):
        for x in span(10, 14):
            if abs(x - 12) + abs(y - 5) <= 2:
                s.put(x, y, 1, "pink_terracotta" if x != 12 and y != 5 else "chiseled_red_sandstone")
    s.put(12, 5, 1, "shroomlight")
    for x in (8, 16):
        s.put(x, 3, 5, slab("sandstone"))
    for x in (3, 21):
        for z in (6, 12, 18):
            s.put(x, 7, z, chain())
            s.put(x, 6, z, lantern())
    s.chest()


def tide_interior(s):
    # Mooring lines point along the deck, turning right at the tower landing.
    for z in span(1, 24):
        s.put(10, 1, z, "birch_planks")
        if z in (2, 6, 10, 13, 16, 20, 24):
            s.box(8, 1, z, 12, 1, z, log("jungle", "x"))
    s.box(10, 1, 9, 20, 1, 9, "birch_planks")
    s.post(19, 5, 2, 11, state("ladder", facing="east", waterlogged=False))
    # The west panel is open where the ladder crosses the balcony.
    s.put(19, 14, 5, "yellow_stained_glass")
    for side in (-1, 1):
        for i in span(-2, 2):
            s.put(20 + i, 12, 5 + 3 * side, fence("jungle", "east", "west"))
            s.put(20 + 3 * side, 12, 5 + i, fence("jungle", "north", "south"))
    s.box(20, 6, 5, 21, 6, 5, log("dark_oak", "x"))
    s.put(20, 5, 5, lantern())
    s.put(10, 9, 14, chain())
    s.put(10, 8, 14, "sea_lantern")
    for x in (7, 13):
        for z in (10, 20):
            s.post(x, z, 2, 3, log("dark_oak"))
            s.put(x, 4, z, lantern(False))
    s.put(18, 2, 6, "crafting_table")
    s.chest()


def lodge_trim(s):
    for x in (5, 13):
        for dx in (-1, 1):
            s.post(x + dx, 16, 3, 4, shutter("spruce", "south"))
        s.put(x, 2, 16, slab("spruce", "top"))
    for x in (6, 12):
        s.put(x, 2, 18, "stone_bricks")
        s.put(x, 4, 18, log())
    for x in (7, 11):
        s.put(x, 6, 18, chain())
        s.put(x, 5, 18, lantern())
    for x in (17, 21):
        s.post(x, 16, 2, 5, log())
        s.put(x, 6, 16, slab("dark_oak", "top"))
    s.box(17, 6, 16, 21, 6, 16, log(axis="x"))
    s.box(17, 6, 17, 21, 6, 17, stairs("spruce", "north"))
    s.put(19, 5, 16, lantern())
    # Corbels make the lower edges read separately from the snow-covered roof line.
    for side in (-1, 1):
        for offset in (-2, 2):
            s.put(19 + offset, 14, 12 + 3 * side, stairs("spruce", "west" if offset < 0 else "east", "top"))
            s.put(19 + 3 * side, 14, 12 + offset, stairs("spruce", "north" if offset < 0 else "south", "top"))
        for x in (18, 20):
            s.put(x, 10, 12 + 4 * side, slab("cherry", "top"))
    s.box(3, 2, 17, 5, 2, 17, log(axis="z"))
    s.box(3, 3, 17, 4, 3, 17, log(axis="z"))
    for x, z, height in ((2, 14, 2), (4, 18, 1), (14, 18, 1), (22, 17, 2), (2, 5, 1)):
        s.post(x, z, 0, 1, "cobblestone")
        s.post(x, z, 2, height + 1, state("spruce_leaves", persistent=True, distance=7, waterlogged=False))
        s.put(x, height + 2, z, state("snow", layers=2))


def ruins_trim(s):
    # The west corner was damaged, while the hour circle and all twelve arches survive.
    for x, z, h in ((1, 5, 2), (1, 6, 1), (23, 16, 1), (22, 22, 2),
                    (21, 22, 1), (18, 22, 1), (4, 22, 1), (2, 22, 1)):
        s.post(x, z, 0, 1, "sandstone")
        s.post(x, z, 2, h + 1, "cut_sandstone")
        s.put(x, h + 2, z, slab("sandstone"))
    for x in (4, 20):
        for z in (4, 9, 15, 20):
            s.put(x, 1, z, "chiseled_sandstone")
    for x in (8, 16):
        s.put(x, 3, 21, "pink_terracotta")
        s.put(x, 4, 21, "smooth_red_sandstone")
        s.post(x, 8, 2, 3, "cut_sandstone")
        s.put(x, 4, 8, lantern(False))
    for z in (21, 22, 23, 24):
        s.put(12, 1, z, "orange_terracotta")
        for x in (10, 14):
            s.put(x, 1, z, "cut_sandstone")
    for x in (7, 17):
        s.put(x, 4, 7, "chiseled_red_sandstone")
    s.put(12, 9, 8, "chiseled_red_sandstone")
    s.put(12, 10, 8, "orange_terracotta")
    s.put(12, 11, 8, slab("red_sandstone"))


def tide_trim(s):
    # Omit rails where crosswalks leave the main axis. End posts are tied into the piles.
    for x in (7, 13):
        for z in span(1, 24):
            if 12 <= z <= 16 or x == 13 and 5 <= z <= 9:
                continue
            if z in (1, 6, 10, 20, 24):
                s.put(x, 2, z, log("dark_oak"))
            else:
                s.put(x, 2, z, fence("jungle", "north", "south"))
    for z in (12, 16):
        for x in (3, 4, 5, 15, 16, 17):
            s.put(x, 2, z, fence("jungle", "east", "west"))
    for x in (4, 16):
        s.put(x, 2, 14, "dark_prismarine")
        s.put(x, 3, 14, lantern(False))
    for x in (15, 16, 17, 18, 22):
        s.put(x, 2, 10, fence("jungle", "east", "west"))
    for z in (12, 16):
        s.put(10, 12, z, "sea_lantern")
        for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
            s.put(10 + dx, 12 + dy, z, "cherry_planks")
    for z in (11, 17):
        s.put(10, 12, z, "sea_lantern")
    s.box(19, 5, 9, 21, 5, 9, log("jungle", "x"))
    s.put(20, 4, 9, lantern())
    s.put(20, 6, 9, slab("warped"))
    for x in (19, 21):
        s.put(x, 4, 9, stairs("jungle", "north", "top"))


PASSES = (
    (lodge_frame, lodge_envelope, lodge_roof, lodge_interior, lodge_trim),
    (ruins_frame, ruins_envelope, ruins_roof, ruins_interior, ruins_trim),
    (tide_frame, tide_envelope, tide_roof, tide_interior, tide_trim),
)


def build(passes):
    frame, *details = passes
    site = frame()
    for refine in details:
        refine(site)
    return site


def reachability(site):
    """Conservative walk test through explicit clearance, keeping all closed doors shut."""
    blocks = site.voxels
    air = lambda block: block == AIR or "_carpet" in block or block.startswith("ladder[")

    def clear(p):
        x, y, z = p
        floor = blocks.get((x, y - 1, z), AIR)
        feet = blocks.get(p, "")
        head = blocks.get((x, y + 1, z), "")
        return air(feet) and air(head) and (
            feet.startswith("ladder[") or floor.startswith("ladder[")
            or not air(floor) and ("[" not in floor or "_stairs[" in floor or "_log[" in floor))

    assert clear(site.entrance), f"Blocked entrance in {site.name}"
    reached = {site.entrance}
    frontier = deque([site.entrance])
    while frontier:
        p = frontier.popleft()
        x, y, z = p
        for dx, dz in (*POINTS.values(), (0, 0)):
            for dy in (0, 1, -1):
                q = (x + dx, y + dy, z + dz)
                if q in reached or not clear(q):
                    continue
                if dy:
                    low, high = (p, q) if dy == 1 else (q, p)
                    a, b, c = high
                    if dx == dz == 0:
                        if not blocks.get(low, "").startswith("ladder["):
                            continue
                    elif "_stairs[" not in blocks.get((a, b - 1, c), "") and not blocks.get(
                            (low[0], low[1] - 1, low[2]), "").startswith("ladder["):
                        continue
                reached.add(q)
                frontier.append(q)
    x, y, z = site.treasure
    checkpoints = {
        "snow_bell_lodge": ((19, 12, 13), (9, 2, 16), (7, 2, 7)),
        "sun_dial_ruins": ((3, 2, 5), (20, 2, 5), (12, 3, 6)),
        "tide_arch": ((18, 12, 5), (10, 2, 3), (20, 2, 8)),
    }
    for target in (*checkpoints[site.name], (x, y, z + 1)):
        assert target in reached, f"{site.name}: cannot reach {target}"
    return len(reached)


def verify(site):
    blocks = site.voxels
    assert all(n % 2 and n <= 29 for n in (site.size[0], site.size[2]))
    assert [p for p, b in blocks.items() if b.startswith("chest[")] == [site.treasure]
    x, y, z = site.treasure
    assert blocks[x, y + 1, z] == AIR and blocks[x, y - 1, z] != AIR
    supports = {p for p, block in blocks.items() if p[1] == 0}
    allowed = {"stone_bricks", "cobblestone", "sandstone", log("dark_oak")}
    assert supports and all(blocks[p] in allowed for p in supports)
    for (x, y, z), block in blocks.items():
        if block.startswith("lantern["):
            above = 1 if "hanging=true" in block else -1
            assert blocks.get((x, y + above, z), AIR) != AIR, (x, y, z)
        if block.startswith("ladder["):
            dx, dz = POINTS[properties(block)["facing"]]
            assert blocks.get((x - dx, y, z - dz), AIR) != AIR, (x, y, z)
    # Face-connectivity catches unsupported stonework and one-block gaps between stepped roofs.
    solid = {p for p, block in blocks.items() if block != AIR}
    connected = set(supports)
    frontier = list(supports)
    while frontier:
        x, y, z = frontier.pop()
        for q in ((x + 1, y, z), (x - 1, y, z), (x, y + 1, z),
                  (x, y - 1, z), (x, y, z + 1), (x, y, z - 1)):
            if q in solid and q not in connected:
                connected.add(q)
                frontier.append(q)
    assert connected == solid, f"{site.name} floating blocks: {sorted(solid - connected)[:5]}"
    return len(solid), reachability(site)


def properties(block):
    return dict(pair.split("=") for pair in block.split("[", 1)[1][:-1].split(","))


def palette_entry(block):
    name = block.split("[", 1)[0]
    entry = {"Name": "minecraft:" + name}
    if "[" in block:
        entry["Properties"] = properties(block)
    return entry


def template(site):
    palette = sorted(set(site.voxels.values()))
    numbers = {block: index for index, block in enumerate(palette)}
    blocks = []
    for x, y, z in sorted(site.voxels, key=lambda p: (p[1], p[2], p[0])):
        p = x, y, z
        record = {"pos": list(p), "state": numbers[site.voxels[p]]}
        if p == site.treasure:
            record["nbt"] = {"id": "minecraft:chest", "LootTable": "absmod:chests/landmarks/" + site.name}
        blocks.append(record)
    return {"DataVersion": 3955, "size": list(site.size), "palette": list(map(palette_entry, palette)),
            "blocks": blocks, "entities": []}


# Java structure templates use only these four tag types. All strings emitted here are ASCII.
TAGS = {int: 3, str: 8, list: 9, dict: 10}


def encode(value):
    if isinstance(value, int):
        return struct.pack(">i", value)
    if isinstance(value, str):
        data = value.encode("ascii")
        return struct.pack(">H", len(data)) + data
    if isinstance(value, list):
        element = type(value[0]) if value else dict
        assert all(type(entry) is element for entry in value)
        return struct.pack(">Bi", TAGS[element], len(value)) + b"".join(map(encode, value))
    return b"".join(bytes([TAGS[type(v)]]) + encode(k) + encode(v) for k, v in value.items()) + b"\x00"


def main():
    parser = ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true", help="Check layout and existing templates without writing files")
    check = parser.parse_args().check
    if not check:
        OUTPUT.mkdir(parents=True, exist_ok=True)
    for passes in PASSES:
        site = build(passes)
        solid, reached = verify(site)
        raw = b"\x0a\x00\x00" + encode(template(site))
        out = BytesIO()
        with gzip.GzipFile(filename="", mode="wb", fileobj=out, mtime=0) as stream:
            stream.write(raw)
        path = OUTPUT / (site.name + ".nbt")
        if check:
            if path.read_bytes() != out.getvalue():
                raise SystemExit(f"Out-of-date structure template: {site.name}")
        else:
            path.write_bytes(out.getvalue())
        print(f"{site.name} {site.size} {solid} blocks, {reached} walk sites, "
              f"entrance {site.entrance}, chest {site.treasure}")


if __name__ == "__main__":
    main()
