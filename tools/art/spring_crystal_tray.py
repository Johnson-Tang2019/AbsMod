"""Generate the tray's multipart geometry. All texture names refer to the installed vanilla resource pack."""

import argparse
import json
from pathlib import Path

ASSETS = Path(__file__).resolve().parents[2] / "1.21.1NeoForge/src/main/resources/assets/absmod"
TRAY = "spring_crystal_tray"
TILES = dict(base="calcite", band="stripped_cherry_log", copper="cut_copper", inlay="cherry_planks",
             pearl="pearlescent_froglight_top", gold="gold_block", dark="pink_terracotta",
             glint="ochre_froglight_top", bed="polished_diorite")
DIRECTIONS = ("north", "east", "south", "west")


def box(start, end, material, turn=None, *, lit=False):
    shape = {"from": start, "to": end}
    if turn:
        axis, angle, *origin = turn
        shape["rotation"] = dict(origin=origin, axis=axis, angle=angle)
    if lit:
        shape["shade"] = False
        shape["neoforge_data"] = dict(block_light=15, ambient_occlusion=False)
    shape["faces"] = {side: {"texture": "#" + material} for side in ("down", "up", *DIRECTIONS)}
    return shape


def model(parts, **tiles):
    textures = {name: "minecraft:block/" + value for name, value in tiles.items()}
    return {"parent": "minecraft:block/block", "textures": {"particle": "minecraft:block/calcite", **textures},
            "elements": parts}


def stem():
    # Chamfer the porcelain saucer, with a copper foot and a ring of pale cherry wood.
    result = []
    for low, high, radius, key in [(0, .65, 5.75, "dark"), (.65, 1.1, 6, "copper"), (1.1, 2, 6.75, "base"),
                                   (2, 2.5, 7, "band"), (2.5, 3.25, 7.5, "base")]:
        result.extend([
            box([8-radius, low, 3], [8+radius, high, 13], key),
            box([3, low, 8-radius], [13, high, 3], key),
            box([3, low, 13], [13, high, 8+radius], key)])
    result.append(box([3.1, 3.25, 3.1], [12.9, 3.5, 12.9], "bed"))
    result.append(box([5.25, 3.5, 5.25], [10.75, 3.7, 10.75], "inlay", ("y", 45, 8, 3.5, 8)))
    return model(result, **TILES)


def rim():
    return model([
        box([3, 3.25, .5], [13, 4, 2.5], "band"),
        box([3, 4, .6], [13, 4.3, 2.4], "base"),
        box([3.45, 4.3, .85], [12.55, 4.5, 1.3], "copper"),
        box([6.8, 4.3, 1], [9.2, 4.6, 3.4], "dark", ("y", 45, 8, 4.3, 2.2)),
        box([7.15, 4.6, 1.35], [8.85, 4.8, 3.05], "inlay", ("y", 45, 8, 4.6, 2.2)),
        box([1.7, 2.1, 1.7], [4.2, 4.4, 4.2], "band", ("y", 45, 2.95, 3, 2.95)),
        box([2.05, 4.4, 2.05], [3.85, 4.7, 3.85], "base", ("y", 45, 2.95, 4.4, 2.95))
    ], **TILES)


def edge():
    # The two fins and raised diamond keep the target readable with bloom or particles off.
    return model([
        box([6.86, 4.82, 1.06], [9.14, 5.2, 3.34], "gold", ("y", 45, 8, 4.82, 2.2), lit=True),
        box([7.23, 5.2, 1.43], [8.77, 5.54, 2.97], "glint", ("y", 45, 8, 5.2, 2.2), lit=True),
        box([4.05, 4.53, 1.35], [6.35, 5, 2.25], "glint", ("z", 22.5, 4.05, 4.53, 1.35), lit=True),
        box([9.65, 4.53, 1.35], [11.95, 5, 2.25], "glint", ("z", -22.5, 11.95, 4.53, 1.35), lit=True)
    ], **TILES)


def cluster(age, pink=False):
    top = [0, 5.1, 7.65, 10.55][age]
    radius = [0, .85, 1.24, 1.83][age]
    shape = [box([8-radius, 3.7, 8-radius], [8+radius, top, 8+radius], "core", ("y", 45, 8, 4, 8))]
    # A stepped diamond cut and two inset highlights catch light without a transparent render layer.
    for index, size in enumerate((.82, .62, .42, .23)):
        y = top + .45 * index
        half = radius * size
        shape.append(box([8-half, y, 8-half], [8+half, y+.45, 8+half],
                         "edge" if index < 2 else "pearl", ("y", 45, 8, y, 8), lit=index >= 2))
    if age >= 2:
        for sign in (-1, 1):
            pivot = ("y", 45, 8, 4, 8)
            z = 8 + sign * radius
            shape.append(box([7.68, top-1.8, z-.035], [7.99, top-.45, z+.035], "pearl", pivot))
            shape.append(box([8.12, top-.88, z-.04], [8.43, top-.45, z+.04], "pearl", pivot))
        for x, angle in [(6.18, 22.5), (9.82, -22.5)]:
            pivot = ("z", angle, x, 4.25, 8)
            shape.extend([box([x-.72, 3.85, 7.06], [x+.72, top-.88, 8.94], "edge", pivot),
                          box([x-.49, top-.88, 7.38], [x+.49, top-.33, 8.62], "pearl", pivot),
                          box([x-.26, top-.33, 7.71], [x+.26, top+.1, 8.29], "pearl", pivot, lit=True)])
        if age == 3:
            for z, angle in [(6.1, -22.5), (9.9, 22.5)]:
                pivot = ("x", angle, 8, 4.1, z)
                shape.extend([box([7.22, 3.85, z-.65], [8.78, 7.64, z+.65], "edge", pivot),
                              box([7.48, 7.64, z-.46], [8.52, 8.12, z+.46], "core", pivot),
                              box([7.73, 8.12, z-.23], [8.27, 8.58, z+.23], "pearl", pivot, lit=True)])
    return model(shape, core="pink_wool" if pink else "amethyst_block",
                 edge="pink_concrete_powder" if pink else "purpur_block", pearl=TILES["pearl"])


def resources():
    parts = []
    output = {}

    def define(key, content):
        output[f"models/block/{TRAY}/{key}.json"] = content

    def attach(key, rot=0, **when):
        row = {"apply": {"model": f"absmod:block/{TRAY}/{key}", "y": rot}}
        if when:
            row["when"] = when
        parts.append(row)

    define("base", stem())
    define("rim", rim())
    define("light", edge())
    define("bead", model([box([2.32, 4.7, 2.32], [3.58, 5.15, 3.58], "gold",
                              ("y", 45, 2.95, 4.7, 2.95), lit=True)], gold="gold_block"))
    attach("base")
    for index, direction in enumerate(DIRECTIONS):
        angle = index * 90
        attach("rim", angle)
        attach("light", angle, age="3", notes="0|1|2", facing=direction)
        attach("bead", angle, age="3", notes=("1|2|3", "2|3", "3", "3")[index])
    for age, key in [(1, "seed"), (2, "bud"), (3, "amethyst")]:
        define(key, cluster(age))
        attach(key, age=str(age), **({"tinted": "false"} if age == 3 else {}))
    define("blossom", cluster(3, pink=True))
    attach("blossom", age="3", tinted="true")
    output[f"blockstates/{TRAY}.json"] = {"multipart": parts}
    # A baked inventory model cannot use multipart rotations. Rotate the rim pieces about the tray center.
    base = stem()
    for index in range(4):
        for piece in rim()["elements"]:
            for _ in range(index):
                start, end = piece["from"], piece["to"]
                piece["from"] = [round(16-end[2], 4), start[1], start[0]]
                piece["to"] = [round(16-start[2], 4), end[1], end[0]]
                if "rotation" in piece:
                    x, y, z = piece["rotation"]["origin"]
                    piece["rotation"]["origin"] = [round(16-z, 4), y, x]
            base["elements"].append(piece)
    base["display"] = {"gui": {"rotation": [36, 225, 0], "translation": [0, 2, 0], "scale": [.72, .72, .72]}}
    output[f"models/item/{TRAY}.json"] = base
    return output


def main():
    parser = argparse.ArgumentParser()
    parser.add_argument("--check", action="store_true")
    args = parser.parse_args()
    generated = resources()
    for name, data in generated.items():
        path = ASSETS / name
        # Compact face definitions make it easier to review individual parts.
        raw = json.dumps(data, ensure_ascii=False, separators=(",", ":")).replace("},{", "},\n{") + "\n"
        if args.check:
            if not path.exists() or path.read_text(encoding="utf-8") != raw:
                raise SystemExit("Model mismatch: " + name)
        else:
            path.parent.mkdir(parents=True, exist_ok=True)
            path.write_text(raw, encoding="utf-8", newline="\n")
    print(f"TRAY_MODELS_OK {len(generated)} files")


if __name__ == "__main__":
    main()
