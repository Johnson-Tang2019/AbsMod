"""Build the three garden landmarks as native Java 1.21.1 structure templates.

Run with python tools/landmarks/garden_sites.py. The front of each plan is +Z.
All dimensions, route checks and block positions are in local XYZ coordinates.
"""
from argparse import ArgumentParser
from collections import deque
from gzip import GzipFile
from io import BytesIO
from pathlib import Path
from struct import pack


OUTPUT = Path(__file__).resolve().parents[2] / "1.21.1NeoForge/src/main/resources/data/absmod/structure/landmarks"
DIRECTIONS = {"north": (0, -1), "east": (1, 0), "south": (0, 1), "west": (-1, 0)}
PINK = "cherry_planks"
PALE = "birch_planks"
WHITE = "calcite"
STONE = "stone_bricks"
TILE = "polished_diorite"
TURF = "grass_block[snowy=false]"
WATER = "water[level=0]"
CHAIN = "chain[axis=y,waterlogged=false]"
LAMP = "lantern[hanging=false,waterlogged=false]"
PENDANT = "lantern[hanging=true,waterlogged=false]"
CHEST = "chest[facing=south,type=single,waterlogged=false]"


def line(start, end):
    return range(start, end + 1)


def area(x1, z1, x2, z2):
    for z in line(z1, z2):
        for x in line(x1, x2):
            yield x, z


def log(wood, axis="y"):
    return f"{wood}_log[axis={axis}]"


def stair(wood, direction, half="bottom"):
    return f"{wood}_stairs[facing={direction},half={half},shape=straight,waterlogged=false]"


def slab(wood, half="bottom"):
    return f"{wood}_slab[type={half},waterlogged=false]"


def plant(wood):
    return f"{wood}_leaves[distance=7,persistent=true,waterlogged=false]"


def petals(count, direction="north"):
    return f"pink_petals[facing={direction},flower_amount={count}]"


class Site:
    def __init__(self, name, width, depth, threshold, chest):
        self.name = name
        self.width, self.depth = width, depth
        self.threshold, self.chest = threshold, chest
        self.cells = {}
        self.steps = set()

    def set(self, x, y, z, block):
        assert 0 <= x < self.width and 0 <= z < self.depth and y >= 0, (self.name, x, y, z)
        self.cells[x, y, z] = block

    def get(self, x, y, z):
        return self.cells.get((x, y, z), "air")

    def column(self, x, y1, y2, z, block):
        for y in line(y1, y2):
            self.set(x, y, z, block)

    def panel(self, x1, x2, y, z1, z2, block):
        for x, z in area(x1, z1, x2, z2):
            self.set(x, y, z, block)

    def base(self, x, z, surface, foundation=STONE):
        self.set(x, 0, z, foundation)
        self.set(x, 1, z, surface)

    def pendant(self, x, top, z, drop=1):
        self.column(x, top - drop + 1, top - 1, z, CHAIN)
        self.set(x, top - drop, z, PENDANT)

    def flight(self, x0, z0, wood):
        """Two-wide stair, five rises. Keep the top landing and headroom clear."""
        for x in (x0, x0 + 1):
            for rise in range(5):
                y, z = 2 + rise, z0 - rise
                if rise:
                    self.set(x, y - 1, z, stair(wood, "south", "top"))
                self.set(x, y, z, stair(wood, "north"))
                self.steps.add((x, y, z))
                self.column(x, y + 1, y + 3, z, "air")

    def path(self, centers):
        for z, center in enumerate(centers, self.depth - len(centers)):
            for x in line(center - 1, center + 1):
                self.base(x, z, TILE if (x + z) % 3 else "diorite", "stone")

    def posts(self, xs, zs, y1, y2, wood):
        for x in xs:
            for z in zs:
                if x in (xs[0], xs[-1]) or z in (zs[0], zs[-1]):
                    self.column(x, y1, y2, z, log(wood))
        for z in (zs[0], zs[-1]):
            self.panel(xs[0], xs[-1], y2, z, z, log(wood, "x"))
        for x in (xs[0], xs[-1]):
            self.panel(x, x, y2, zs[0] + 1, zs[-1] - 1, log(wood, "z"))


def tea_frame():
    site = Site("bloom_tea_house", 21, 21, (10, 2, 14), (15, 2, 5))
    # Three bays around a central threshold. Turn the veranda corners in by two.
    for x, z in area(2, 2, 18, 16):
        u, v = abs(x - 10), abs(z - 9)
        if u + v > 13:
            continue
        wood = PINK if u in (5, 8) or v in (4, 7) else PALE
        site.base(x, z, wood, "stone" if u < 7 and v < 6 else TILE)
    site.path([10, 10, 10, 10])
    site.posts((4, 7, 13, 16), (4, 9, 14), 2, 6, "stripped_cherry")
    for x in (7, 13):
        site.panel(x, x, 6, 3, 15, log("cherry", "z"))
    for z in (6, 12):
        site.panel(3, 17, 6, z, z, log("cherry", "x"))
    # The upper roof rests on a separate open light well over the tea room.
    site.posts((7, 13), (7, 11), 7, 10, "stripped_cherry")
    site.panel(7, 13, 13, 9, 9, log("cherry", "x"))
    return site


def mill_frame():
    site = Site("brook_wheel", 25, 21, (17, 2, 14), (14, 7, 5))
    for x, z in area(2, 3, 23, 16):
        if x < 11 and (z > 9 or z < 4):
            continue
        site.base(x, z, PALE if 12 <= x <= 22 and 4 <= z <= 14 else STONE)
    site.path([17, 17, 17, 16])
    site.posts((12, 15, 19, 22), (4, 7, 11, 14), 2, 6, "stripped_spruce")
    site.panel(13, 21, 6, 5, 13, PALE)
    site.posts((12, 15, 19, 22), (4, 7, 11, 14), 7, 10, "stripped_spruce")
    site.flight(19, 12, "spruce")
    site.panel(17, 17, 16, 2, 16, log("spruce", "z"))
    site.posts((3, 6, 10, 12), (4, 9), 2, 7, "stripped_spruce")
    site.panel(1, 11, 11, 6, 6, log("spruce", "x"))
    # Ground-level, fully lined mill race. No moving water next to a chunk edge.
    for x, z in area(0, 10, 12, 17):
        dx, dz = abs(x - 6), abs(2 * z - 27)
        if 2 * dx + dz <= 16:
            wet = dx <= 5 and dz <= 5 and 2 * dx + dz <= 13
            site.base(x, z, WATER if wet else STONE, "stone")
    site.panel(6, 6, 7, 7, 14, log("dark_oak", "z"))
    for offset in line(-4, 4):
        site.set(6 + offset, 7, 12, log("spruce", "x"))
        site.set(6, 7 + offset, 12, log("spruce"))
    return site


def tower_frame():
    site = Site("dew_observatory", 23, 23, (11, 2, 17), (10, 7, 7))
    for x, z in area(4, 4, 18, 18):
        u, v = abs(x - 11), abs(z - 11)
        if u + v <= 10:
            site.base(x, z, PALE if u + v < 9 and max(u, v) < 6 else TILE)
    site.path([11, 11, 11, 11])
    for x, z in area(2, 3, 19, 19):
        u, v = abs(x - 11), abs(z - 11)
        if (u <= 8 and u + v <= 12) or (x < 5 and v < 4):
            site.set(x, 6, z, PINK if max(u, v) >= 7 or u + v >= 11 else PALE)
        if (u, v) in ((6, 2), (2, 6), (4, 4)):
            site.column(x, 2, 5, z, log("stripped_birch"))
            site.column(x, 7, 10, z, log("stripped_cherry"))
    for x, z in area(5, 5, 17, 17):
        u, v = abs(x - 11), abs(z - 11)
        if (max(u, v) == 6 and u + v <= 8) or (u + v == 8 and max(u, v) < 6):
            site.set(x, 11, z, PINK)
    for z in (9, 13):
        site.base(3, z, TILE)
        site.column(3, 2, 5, z, log("stripped_cherry"))
        site.panel(3, 6, 5, z, z, log("stripped_birch", "x"))
    site.flight(13, 14, "cherry")
    return site


def shutter(wood, face):
    return f"{wood}_trapdoor[facing={face},half=bottom,open=true,powered=false,waterlogged=false]"


def tea_envelope(site):
    # Keep both long galleries open behind a low guardrail. The rear moon light
    # aligns with the centre bay, framed by two separate serving alcoves.
    for x, z in area(2, 2, 18, 16):
        u, v = abs(x - 10), abs(z - 9)
        if u + v > 13 or u <= 2 and z == 16:
            continue
        if u == 8 or v == 7 or u + v == 13:
            site.set(x, 2, z, PINK if u + v == 13 else "cherry_fence")
    for x in (4, 16):
        for z in line(5, 13):
            if z == 9:
                continue
            site.set(x, 2, z, log("stripped_birch", "z"))
            site.set(x, 5, z, slab("birch", "top"))
            if z in (5, 8, 10, 13):
                site.column(x, 3, 4, z, "birch_fence")
                site.set(x, 5, z, PALE)
        for z in (4, 9, 14):
            site.set(x, 2, z, TILE)
    for x in line(5, 15):
        if x in (7, 13):
            continue
        u = abs(x - 10)
        site.set(x, 2, 4, PALE)
        for y in line(3, 5):
            if u < 3:
                # A rounded five-wide shoji opening. Tint only the corners.
                block = (PINK if u == 2 and y != 4 else
                         "pink_stained_glass" if u == 2 or y != 4 else "white_stained_glass")
            else:
                block = "white_stained_glass_pane" if y < 5 else PALE
            site.set(x, y, 4, block)
    for x in (5, 6, 14, 15):
        site.set(x, 5, 14, shutter("cherry", "south"))
    for x in (7, 13):
        for z in (4, 14):
            site.set(x, 2, z, TILE)
            site.set(x, 5, z + (1 if z == 14 else -1), stair("birch", "north" if z == 14 else "south", "top"))
    for x, z in area(7, 7, 13, 11):
        u, v = abs(x - 10), abs(z - 9)
        if (u == 3) ^ (v == 2):
            site.set(x, 9, z, "pink_stained_glass" if (x + z) % 2 else "white_stained_glass")
            site.set(x, 8, z, log("stripped_birch", "x" if v == 2 else "z"))


def mill_envelope(site):
    # Flush plaster sits between timber courses. Deep sills, half-height arches
    # and a projecting gable distinguish the living loft from the workshop.
    for x, z in area(12, 4, 22, 14):
        if x not in (12, 22) and z not in (4, 14):
            continue
        for y in (*line(2, 5), *line(7, 9)):
            if site.get(x, y, z) != "air":
                continue
            if y < 6 and (z == 14 and 16 <= x <= 18 or x == 12 and z in (5, 6)):
                continue
            window = x in (12, 22) and z in (5, 6, 9, 12, 13) or z in (4, 14) and x in (13, 14, 17, 20, 21)
            if window and y in (3, 4, 8, 9):
                block = "white_stained_glass_pane"
            else:
                block = STONE if y == 2 else "white_terracotta" if y == 7 else WHITE
            site.set(x, y, z, block)
    for z in (4, 14):
        for y in line(11, 15):
            for x in line(17 - (15 - y), 17 + (15 - y)):
                u = abs(x - 17)
                if u == 15 - y or u == 2 and y < 14:
                    block = log("stripped_spruce")
                elif u <= 1 and 11 <= y <= 13:
                    block = "pink_stained_glass" if u + y >= 14 else "white_stained_glass_pane"
                else:
                    block = PINK
                site.set(x, y, z, block)
        site.panel(15, 19, 10, z, z, log("spruce", "x"))
    site.set(16, 5, 14, stair("spruce", "west", "top"))
    site.set(18, 5, 14, stair("spruce", "east", "top"))
    # Lower transverse building shares the side doorway and the waterwheel axle.
    for x, z in area(3, 4, 11, 9):
        if x != 3 and z not in (4, 9):
            continue
        for y in line(2, 6):
            if site.get(x, y, z) != "air":
                continue
            window = (x == 3 or z == 4) and y in (3, 4)
            site.set(x, y, z, "white_stained_glass_pane" if window else STONE if y < 3 else PALE)
    for y in line(8, 10):
        for z in line(y - 4, 16 - y):
            site.set(3, y, z, PINK if z != 6 else log("spruce"))
    # The ground floor stays open to the left annex behind the wheel.
    for x in (3, 6, 10):
        site.set(x, 2, 9, STONE)


def tower_envelope(site):
    for x, z in area(5, 5, 17, 17):
        u, v = abs(x - 11), abs(z - 11)
        if max(u, v) > 6 or (max(u, v) != 6 and u + v != 8) or u + v > 8:
            continue
        if site.get(x, 2, z) != "air":
            site.set(x, 2, z, TILE)
            site.set(x, 5, z, PINK)
            site.set(x, 10, z, PALE)
            continue
        if z == 17 and u <= 1:
            site.set(x, 5, z, WHITE if not u else stair("polished_diorite", "west" if x < 11 else "east", "top"))
            continue
        site.set(x, 2, z, WHITE)
        site.set(x, 5, z, WHITE if max(u, v) == 6 else PINK)
        site.column(x, 3, 4, z, "light_blue_stained_glass" if u and v else "white_stained_glass")
        if max(u, v) < 6:
            site.set(x, 7, z, PINK)
            site.column(x, 8, 9, z, "white_stained_glass")
            site.set(x, 10, z, WHITE)
        elif u + v == 7:
            direction = ("north" if z < 11 else "south") if u == 6 else ("west" if x < 11 else "east")
            site.set(x, 10, z, stair("birch", direction, "top"))
    # Let the second floor open in all four directions, with a guarded path
    # to the optical instrument and a landing at both ends of the stairs.
    for x, z in area(2, 3, 19, 19):
        if site.get(x, 6, z) != PINK:
            continue
        if any(site.get(x + dx, 6, z + dz) == "air" for dx, dz in DIRECTIONS.values()):
            site.set(x, 7, z, "birch_fence")
    for x in (12, 15):
        site.panel(x, x, 7, 10, 13, "cherry_fence")
    site.panel(13, 14, 7, 14, 14, "cherry_fence")


def tea_roof(site):
    # Surface height is in half blocks. The lower and upper eaves turn up only
    # near the last few positions, with solid fingers supporting the lifted ends.
    for rx, rz, heights in ((9, 8, (13, 14, 15, 16, 17, 18)), (5, 4, (21, 22, 24, 26, 27))):
        for x, z in area(10 - rx, 9 - rz, 10 + rx, 9 + rz):
            u, v = x - 10, z - 9
            dx, dz = rx - abs(u), rz - abs(v)
            t = min(dx, dz)
            if t >= len(heights):
                continue
            lift = max(0, (5 if rx == 9 else 3) - dx - dz)
            level = heights[t] + lift
            y = (level - 1) // 2
            rising = ("west" if u > 0 else "east") if dx < dz else ("north" if v > 0 else "south")
            hip = dx == dz
            if hip and t:
                site.set(x, y, z, log("stripped_birch"))
                site.set(x, y + 1, z, slab("birch"))
            elif not t:
                site.set(x, y, z, slab("birch") if level % 2 else PALE)
            elif level % 2:
                site.set(x, y, z, slab("cherry"))
            else:
                site.set(x, y, z, stair("cherry", rising) if not lift else PINK)
            if y > (6 if rx == 9 else 10) and site.get(x, y - 1, z) == "air":
                site.set(x, y - 1, z, PINK if lift else slab("cherry", "top"))
    # Read the soffit separately from the roof edge. These bracket trees sit
    # directly on the post grid and carry the corner trusses and hanging lights.
    for s in (-1, 1):
        for x in (4, 7, 13, 16):
            site.set(x, 5, 9 + 6 * s, stair("birch", "north" if s > 0 else "south", "top"))
            site.panel(x, x, 6, min(9 + 5 * s, 9 + 7 * s), max(9 + 5 * s, 9 + 7 * s), log("cherry", "z"))
        for z in (4, 9, 14):
            site.set(10 + 7 * s, 5, z, stair("birch", "west" if s > 0 else "east", "top"))
            site.panel(min(10 + 6 * s, 10 + 8 * s), max(10 + 6 * s, 10 + 8 * s), 6, z, z, log("cherry", "x"))
        for t in (-1, 1):
            site.set(10 + 7 * s, 6, 9 + 6 * t, PALE)
            site.set(10 + 8 * s, 7, 9 + 7 * t, log("cherry"))
            site.set(10 + 9 * s, 8, 9 + 8 * t, stair("birch", "east" if s > 0 else "west"))
    site.panel(7, 13, 13, 9, 9, log("stripped_cherry", "x"))
    for x in (7, 13):
        site.set(x, 14, 9, stair("birch", "west" if x == 7 else "east"))
    site.set(10, 14, 9, TILE)
    site.set(10, 15, 9, "birch_fence")
    site.set(10, 16, 9, LAMP)


def mill_roof(site):
    # Main roof and offset transverse roof have independent traces and overlap
    # above the workshop door. The main ridge runs front to back.
    for x, z in area(10, 2, 24, 16):
        u = abs(x - 17)
        if not u:
            continue
        y = 16 - u
        side = "east" if x < 17 else "west"
        wood = "spruce" if z in (2, 16) or u == 7 else "cherry"
        site.set(x, y, z, stair(wood, side))
        if site.get(x, y - 1, z) == "air":
            underside = "birch" if z in (2, 16) else "spruce"
            site.set(x, y - 1, z, stair(underside, "west" if x < 17 else "east", "top"))
    site.panel(17, 17, 17, 2, 16, slab("cherry"))
    for z in (2, 16):
        site.set(17, 16, z, log("stripped_birch", "z"))
    for x, z in area(1, 2, 11, 10):
        v = abs(z - 6)
        if not v:
            continue
        y = 11 - v
        site.set(x, y, z, stair("spruce" if x == 1 or v == 4 else "cherry", "south" if z < 6 else "north"))
        if site.get(x, y - 1, z) == "air":
            site.set(x, y - 1, z, stair("birch", "north" if z < 6 else "south", "top"))
    # Stone chimney set back from the gable. The rose awning slopes down
    # towards the pair of entrance posts without resting on the waterwheel.
    site.column(20, 13, 16, 6, "bricks")
    site.set(20, 17, 6, slab("stone_brick"))
    for x in (14, 20):
        site.column(x, 2, 4, 16, log("stripped_spruce"))
    for x in line(13, 21):
        site.set(x, 6, 15, stair("cherry", "north"))
        site.set(x, 5, 16, log("spruce", "x"))
        site.set(x, 5, 17, stair("birch", "north"))
    for x in line(15, 19):
        site.set(x, 10, 15, slab("spruce", "top"))
        site.set(x, 11, 15, "cherry_fence")
    for x in (15, 19):
        site.set(x, 9, 15, stair("spruce", "north", "top"))


def tower_roof(site):
    # One hollow lantern dome. Every smaller course overlaps its neighbour
    # over a ledge. The central ribs continue to the little crescent at the top.
    previous = set()
    for y, radius, diagonal in ((11, 7, 10), (12, 6, 9), (13, 6, 9),
                                (14, 5, 8), (15, 4, 6), (16, 3, 4), (17, 1, 1)):
        disc = {(x, z) for x, z in area(-radius, -radius, radius, radius) if abs(x) + abs(z) <= diagonal}
        for x, z in sorted(previous - disc):
            if site.get(11 + x, y - 1, 11 + z) == "air":
                site.set(11 + x, y - 1, 11 + z, "white_stained_glass" if x and z else WHITE)
        for x, z in sorted(disc):
            u, v = abs(x), abs(z)
            if max(u, v) < radius and u + v < diagonal and y < 17:
                continue
            if y > 11 and site.get(11 + x, y - 1, 11 + z) == "air":
                shoulder = PINK if y == 12 else WHITE if not u or not v else "white_stained_glass"
                site.set(11 + x, y - 1, 11 + z, shoulder)
            if y == 11:
                block = TILE if not x or not z else slab("cherry", "top")
            elif u == v or not x or not z:
                block = WHITE
            else:
                block = "light_blue_stained_glass" if y < 16 else "pink_stained_glass"
            site.set(11 + x, y, 11 + z, block)
        previous = disc
    # A crescent around one suspended point of light.
    for x, y in ((11, 18), (10, 18), (10, 19), (10, 20), (11, 20), (12, 20)):
        site.set(x, y, 11, WHITE)
    site.set(11, 19, 11, PENDANT)
    site.set(12, 18, 11, slab("birch"))
    site.set(12, 20, 11, slab("birch", "top"))


def tea_interior(site):
    # Two separate tea seats face the open central aisle. Unobstructed paths
    # reach the service counter to the left and the storage niche to the right.
    for x in (6, 14):
        for z in (10, 11):
            site.set(x, 2, z, slab("cherry"))
            for dx in (-1, 1):
                site.set(x + dx, 2, z, "pink_carpet" if z == 11 else "white_carpet")
    site.panel(5, 8, 2, 6, 6, log("stripped_cherry", "x"))
    site.set(5, 2, 6, "water_cauldron[level=3]")
    site.set(6, 3, 6, "flower_pot")
    site.set(8, 3, 6, "potted_pink_tulip")
    site.set(13, 2, 5, "bookshelf")
    site.set(13, 3, 5, "potted_flowering_azalea_bush")
    for x in (9, 11):
        site.set(x, 2, 5, stair("cherry", "north"))
    site.set(10, 2, 5, PINK)
    site.set(10, 3, 5, "potted_white_tulip")
    for x, z in ((4, 5), (16, 5), (4, 13), (16, 13)):
        sign = -1 if x < 10 else 1
        site.set(x + sign, 6, z, log("stripped_cherry", "x"))
        site.pendant(x + sign, 6, z, 2)
    for x in (7, 13):
        site.pendant(x, 6, 16, 2)
        site.pendant(x, 6, 9, 2)
    for x in (3, 17):
        for z in (3, 15):
            site.set(x, 2, z, PINK)
            site.set(x, 3, z, "potted_cherry_sapling")


def waterwheel(site):
    # A pair of openwork rims, eight spokes and separate buckets. The lowest
    # paddle grazes the surface while the stone lining below stays intact.
    for dx, dy in area(-4, -4, 4, 4):
        u, v = abs(dx), abs(dy)
        if max(u, v) <= 3 and (u == v or not u or not v):
            axis = "x" if u > v else "y"
            site.set(6 + dx, 7 + dy, 12, log("stripped_spruce", axis))
        if (max(u, v) == 4 and min(u, v) <= 2) or u == v == 3:
            for z in (11, 12):
                site.set(6 + dx, 7 + dy, z, "dark_oak_planks")
        if v == u + 1 and u in (1, 2):
            site.set(6 + dx, 7 + dy, 12, log("stripped_spruce"))
        if u == v == 1:
            site.set(6 + dx, 7 + dy, 13, "spruce_planks")
    for i in (-1, 0, 1):
        for side in (-1, 1):
            site.panel(6 + i, 6 + i, 7 + side * 5, 11, 13, log("stripped_spruce", "z"))
            site.panel(6 + side * 5, 6 + side * 5, 7 + i, 11, 13, log("stripped_spruce", "z"))
    for dx in (-1, 1):
        for dy in (-1, 1):
            for a, b in ((3, 4), (4, 3)):
                site.panel(6 + dx * a, 6 + dx * a, 7 + dy * b, 11, 13, log("stripped_spruce", "z"))
    for dx, dy in ((1, 0), (-1, 0), (0, -1), (0, 1)):
        site.set(6 + dx, 7 + dy, 13, log("stripped_cherry", "z"))
    site.panel(6, 6, 7, 9, 13, log("dark_oak", "z"))
    site.set(6, 7, 14, log("stripped_birch", "z"))
    site.set(6, 7, 15, shutter("spruce", "south"))


def mill_interior(site):
    waterwheel(site)
    # Workshop and grain room open into one another under the cross gable.
    for x, y, z in ((4, 2, 5), (5, 2, 5), (5, 3, 5), (4, 2, 6), (10, 2, 8), (11, 2, 8)):
        site.set(x, y, z, "hay_block[axis=y]")
    site.set(6, 2, 8, STONE)
    site.set(6, 3, 8, "grindstone[face=floor,facing=north]")
    site.column(6, 4, 6, 8, "spruce_fence")
    site.set(13, 2, 9, "crafting_table")
    site.panel(13, 13, 2, 10, 12, log("stripped_spruce", "z"))
    site.set(13, 3, 12, "potted_dandelion")
    site.panel(14, 17, 2, 5, 5, "spruce_planks")
    site.set(15, 3, 5, "flower_pot")
    site.set(17, 3, 5, LAMP)
    site.panel(18, 18, 7, 8, 11, "spruce_fence")
    site.panel(19, 20, 7, 12, 12, "spruce_fence")
    site.panel(21, 21, 7, 8, 11, "spruce_fence")
    site.panel(16, 18, 7, 5, 5, "bookshelf")
    site.set(15, 7, 5, "cartography_table")
    site.set(16, 8, 5, LAMP)
    site.set(18, 8, 5, "potted_azure_bluet")
    site.set(13, 7, 10, stair("spruce", "west"))
    site.set(15, 7, 10, stair("spruce", "east"))
    site.set(14, 7, 10, slab("cherry"))
    site.panel(16, 17, 7, 9, 12, "pink_carpet")
    for x in (14, 20):
        site.set(x, 5, 7, log("spruce", "z"))
        site.pendant(x, 5, 7)
    site.pendant(17, 6, 12, 2)
    site.panel(9, 9, 7, 4, 9, log("spruce", "z"))
    site.pendant(9, 7, 6, 3)
    site.panel(13, 21, 10, 11, 11, log("stripped_spruce", "x"))
    site.pendant(17, 10, 11)
    for x in (15, 19):
        site.pendant(x, 5, 16)
    for x in (13, 21):
        site.set(x, 2, 15, "spruce_planks")
        site.set(x, 3, 15, "potted_pink_tulip")
        site.set(x, 2, 16, shutter("spruce", "south"))
    for x in (13, 14, 20, 21):
        site.set(x, 7, 15, plant("flowering_azalea"))
        site.set(x, 8, 15, "potted_white_tulip" if x in (14, 20) else "potted_pink_tulip")


def telescope(site):
    # The west gallery holds a tapered, angled spyglass with a glazed lens.
    site.panel(3, 5, 7, 10, 12, slab("polished_diorite"))
    site.column(4, 7, 9, 11, log("stripped_spruce"))
    for z in (10, 12):
        site.set(4, 8, z, stair("spruce", "south" if z == 10 else "north"))
        site.set(4, 9, z, shutter("birch", "south" if z == 12 else "north"))
    site.set(6, 9, 11, log("spruce", "x"))
    site.set(5, 9, 11, "light_blue_stained_glass")
    for x, y in ((4, 10), (3, 10), (2, 11), (1, 11)):
        site.set(x, y, 11, log("stripped_spruce", "x"))
        for z in (10, 12):
            site.set(x, y, z, shutter("spruce", "south" if z == 12 else "north"))
        site.set(x, y + 1, 11, slab("spruce"))
        if x < 4:
            site.set(x, y - 1, 11, slab("spruce", "top"))
    for x in (0, 1):
        for y, z in area(10, 10, 12, 12):
            shell = "yellow_terracotta" if not x else "blue_terracotta"
            if y == z == 11:
                shell = "light_blue_stained_glass" if not x else "cyan_stained_glass"
            elif y != 11 and z != 11:
                shell = slab("birch" if not x else "spruce", "top" if y == 10 else "bottom")
            site.set(x, y, z, shell)


def tower_interior(site):
    telescope(site)
    # Four directions of the star chart correspond to upper-level arches.
    for x, z in area(8, 8, 14, 14):
        u, v = abs(x - 11), abs(z - 11)
        if not u or not v:
            site.set(x, 1, z, "light_blue_terracotta" if u + v < 3 else PINK)
        if u == v and u < 3:
            site.set(x, 1, z, WHITE)
    site.set(11, 1, 11, "yellow_terracotta")
    site.panel(10, 12, 2, 6, 6, "bookshelf")
    site.set(10, 3, 6, LAMP)
    site.set(12, 3, 6, "potted_cornflower")
    site.set(6, 2, 11, "cartography_table")
    for z in (10, 12):
        site.set(6, 2, z, stair("birch", "west"))
    site.panel(11, 12, 7, 7, 7, log("stripped_cherry", "x"))
    site.set(12, 8, 7, "potted_blue_orchid")
    for x in (9, 12):
        site.pendant(x, 6, 11, 2)
    for z in (9, 13):
        site.set(11, 6, z, TILE)
        site.pendant(11, 6, z)
    for x, z in ((9, 5), (13, 5), (9, 17), (13, 17), (17, 9), (17, 13)):
        dx, dz = (0, -1 if z == 5 else 1) if x != 17 else (1, 0)
        site.set(x + dx, 10, z + dz, log("stripped_cherry", "z" if dz else "x"))
        site.pendant(x + dx, 10, z + dz)
    site.set(9, 7, 14, stair("birch", "south"))
    site.set(10, 7, 14, slab("cherry"))
    site.set(11, 7, 7, "cartography_table")
    site.set(11, 7, 15, "light_blue_carpet")


def plant_border(site, x, z, rows):
    flowers = {
        "p": "pink_tulip", "w": "white_tulip", "b": "cornflower", "d": "oxeye_daisy",
        ".": petals(2), "*": petals(4, "west"), "l": plant("azalea"),
        "f": plant("flowering_azalea"), "c": plant("cherry"), "~": "short_grass",
    }
    for dz, row in enumerate(rows):
        for dx, mark in enumerate(row):
            if mark == " ":
                continue
            u, v = x + dx, z + dz
            assert site.get(u, 2, v) == "air", (site.name, u, v)
            site.base(u, v, "dirt" if mark in "lfc" else TURF, "dirt")
            site.set(u, 2, v, flowers[mark])


def path_light(site, x, z):
    site.base(x, z, TILE)
    site.set(x, 2, z, PINK)
    site.set(x, 3, z, "birch_fence")
    site.set(x, 4, z, LAMP)


def tea_garden(site):
    plant_border(site, 1, 16, (" *p", "pcclfp*", " .f.cw.", "    .*"))
    plant_border(site, 13, 16, ("    l*", ".pcfc*.", " *lf.w  ", "  .."))
    plant_border(site, 0, 4, (" f", ".l", "w*", ". ", " p", " l", " c", " *"))
    plant_border(site, 18, 1, ("p*", " c ", " fl", "  w"))
    for x in (7, 13):
        path_light(site, x, 17)
    site.set(3, 3, 17, plant("cherry"))
    site.set(16, 3, 17, plant("cherry"))


def mill_garden(site):
    plant_border(site, 1, 17, ("~", "dflw..~dp", " b~ld  .", "  .*"))
    plant_border(site, 10, 17, (" fwp~", "d*lf.", " .*"))
    plant_border(site, 19, 17, ("pflw*", ".dwlf.", "  ~."))
    plant_border(site, 0, 5, (" p", "fl", "~d", " *", "  "))
    plant_border(site, 23, 7, (" d", " l", " p", "b~", "fl", "w~", " ."))
    for x, z in ((2, 14), (9, 15)):
        assert site.get(x, 1, z) == WATER
        site.set(x, 2, z, "lily_pad")
    for x, z in ((12, 17), (20, 17)):
        path_light(site, x, z)


def tower_garden(site):
    plant_border(site, 3, 16, (" b ", "flw ", " wplb.", "  b*f.", "    .*"))
    plant_border(site, 14, 17, ("    wd", "  .bcl.", " *fwld", "  .b*"))
    plant_border(site, 18, 4, ("b~ ", ".lf", " wb", " .l", " d~", "  ."))
    plant_border(site, 2, 6, ("  bw", " *. ", " l", "  ", "b ", "  ", ".p", "w "))
    for x in (8, 14):
        path_light(site, x, 18)
    # Feather-shaped diagonal brackets carry the overhanging gallery.
    for sign in (-1, 1):
        for side in (-1, 1):
            for d in (0, 1, 2):
                x, z = 11 + sign * (4 + d), 11 + side * 5
                site.set(x, 3 + d, z, stair("birch", "west" if sign > 0 else "east", "top"))
                site.set(x, 4 + d, z, WHITE if d < 2 else PINK)


def finish(site):
    assert site.get(*site.chest) == "air"
    site.set(*site.chest, CHEST)
    # Neighbour-derived horizontal joins must still look right when a template
    # is split into multiple generation chunks whose neighbours are not ready.
    for (x, y, z), block in tuple(site.cells.items()):
        if not block.endswith(("_fence", "_pane")):
            continue
        suffix = "_fence" if block.endswith("_fence") else "_pane"
        joins = {}
        for face, (dx, dz) in DIRECTIONS.items():
            other = site.get(x + dx, y, z + dz).split("[")[0]
            joins[face] = other.endswith((suffix, "_log", "_planks", "_terracotta", "_glass")) or other in (WHITE, TILE, STONE)
        props = ",".join(f"{key}={str(value).lower()}" for key, value in joins.items())
        site.set(x, y, z, f"{block}[{props},waterlogged=false]")
    # Clear walking space and enclosed volumes, leaving peripheral terrain
    # alone. In particular, there is no solid rectangular pad under a garden.
    tops = {}
    for x, y, z in site.cells:
        tops[x, z] = max(tops.get((x, z), 0), y)
    for (x, z), top in tops.items():
        if (x, 1, z) in site.cells:
            for y in line(2, max(4, top)):
                site.cells.setdefault((x, y, z), "air")
    return site


def verify(site):
    x, y, z = site.chest
    goal = (x, y, z + 1)
    assert site.get(x, y + 1, z) == "air"
    assert list(site.cells.values()).count(CHEST) == 1
    for (x, y, z), state in site.cells.items():
        if y == 0:
            assert state in ("stone", "dirt", TILE, STONE)
        if state == WATER:
            assert site.get(x, 0, z) == "stone"
            for dx, dz in DIRECTIONS.values():
                assert site.get(x + dx, y, z + dz) in (WATER, STONE, TILE, PALE)
        if state == PENDANT:
            assert site.get(x, y + 1, z) not in ("air", PENDANT)
        if state == CHAIN:
            assert site.get(x, y + 1, z) != "air"
        if state == LAMP:
            assert site.get(x, y - 1, z) != "air"
    for x, y, z in site.steps:
        assert site.get(x, y, z).endswith("facing=north,half=bottom,shape=straight,waterlogged=false]")
        assert all(site.get(x, y + h, z) == "air" for h in range(1, 4))

    remaining = {p for p, block in site.cells.items() if block != "air"}
    frontier = deque(p for p in remaining if p[1] == 0)
    while frontier:
        x, y, z = frontier.popleft()
        if (x, y, z) not in remaining:
            continue
        remaining.remove((x, y, z))
        frontier.extend(((x, y - 1, z), (x, y + 1, z)))
        frontier.extend((x + dx, y, z + dz) for dx, dz in DIRECTIONS.values())
    assert not remaining, (site.name, "unconnected blocks", sorted(remaining)[:5])

    def clear(x, y, z):
        floor = (x, y - 1, z)
        if floor not in site.steps and (y not in (2, 7) or site.get(*floor) in ("air", WATER)):
            return False
        feet = site.cells.get((x, y, z), "")
        return (feet == "air" or feet.endswith("_carpet")) and site.cells.get((x, y + 1, z)) == "air"

    # Check a conservative walking route. Only explicit structural stairs may
    # change level. No jumping on furniture, clipping through a rail or flight.
    start = (site.threshold[0], 2, site.depth - 1)
    assert clear(*start)
    queue, visited = deque([start]), {start}
    while queue:
        x, y, z = queue.popleft()
        for dx, dz in DIRECTIONS.values():
            u, v = x + dx, z + dz
            level = y + (dz == -1 and (u, y, v) in site.steps)
            foot = (u, level, v)
            if foot in visited or not clear(*foot):
                continue
            queue.append(foot)
            visited.add(foot)
    assert site.threshold in visited and goal in visited, (site.name, site.threshold, goal)
    assert all((x, y + 1, z) in visited for x, y, z in site.steps)
    return len(visited)


def string(value):
    data = value.encode("ascii")
    return pack(">H", len(data)) + data


def compound(**fields):
    tags = []
    for name, value in fields.items():
        if isinstance(value, int):
            kind, payload = 3, pack(">i", value)
        elif isinstance(value, str):
            kind, payload = 8, string(value)
        elif isinstance(value, tuple):
            kind, payload = 9, pack(">Bi", 3, len(value)) + b"".join(pack(">i", n) for n in value)
        elif isinstance(value, list):
            kind, payload = 9, pack(">Bi", 10, len(value)) + b"".join(value)
        else:
            kind, payload = 10, value
        tags.append(bytes([kind]) + string(name) + payload)
    return b"".join(tags) + b"\0"


def palette_entry(state):
    name, _, properties = state.partition("[")
    fields = {"Name": "minecraft:" + name}
    if properties:
        fields["Properties"] = compound(**dict(pair.split("=") for pair in properties[:-1].split(",")))
    return compound(**fields)


def template(site):
    palette = {state: index for index, state in enumerate(sorted(set(site.cells.values())))}
    blocks = []
    for x, y, z in sorted(site.cells, key=lambda p: (p[1], p[2], p[0])):
        pos = (x, y, z)
        record = {"pos": pos, "state": palette[site.cells[pos]]}
        if pos == site.chest:
            record["nbt"] = compound(id="minecraft:chest", LootTable="absmod:chests/landmarks/" + site.name)
        blocks.append(compound(**record))
    size = (site.width, 1 + max(y for _, y, _ in site.cells), site.depth)
    root = compound(DataVersion=3955, size=size, palette=[palette_entry(s) for s in palette], blocks=blocks, entities=[])
    target = BytesIO()
    with GzipFile(fileobj=target, mode="wb", mtime=0) as compressed:
        compressed.write(b"\x0a\x00\x00" + root)
    return target.getvalue()


def gardens():
    for site, envelope, roof, interior, garden in (
        (tea_frame(), tea_envelope, tea_roof, tea_interior, tea_garden),
        (mill_frame(), mill_envelope, mill_roof, mill_interior, mill_garden),
        (tower_frame(), tower_envelope, tower_roof, tower_interior, tower_garden),
    ):
        envelope(site)
        roof(site)
        interior(site)
        garden(site)
        yield finish(site)


def main():
    parser = ArgumentParser(description=__doc__)
    parser.add_argument("--check", action="store_true", help="Verify geometry and compare installed templates without writing")
    compare = parser.parse_args().check
    if not compare:
        OUTPUT.mkdir(exist_ok=True, parents=True)
    for landmark in gardens():
        reachable = verify(landmark)
        path = OUTPUT / f"{landmark.name}.nbt"
        data = template(landmark)
        if compare:
            if path.read_bytes() != data:
                raise SystemExit(f"Out-of-date structure template: {landmark.name}")
        else:
            path.write_bytes(data)
        solid = sum(block != "air" for block in landmark.cells.values())
        print(f"{landmark.name} {solid} blocks, {reachable} walk sites, "
              f"entrance {landmark.threshold}, chest {landmark.chest}")


if __name__ == "__main__":
    main()
