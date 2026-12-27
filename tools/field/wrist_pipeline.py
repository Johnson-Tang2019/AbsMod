"""Check the transformed Minecraft hand renderer and its actual first-person submissions."""

import argparse
from pathlib import Path
import re
import subprocess
from zipfile import ZipFile

from blade_wrist import tool
import run
import shader_profile as shaders
import wrist_showcase as wrist
from verify import check


def hand_passes(base, renderer, offhand):
    """Read the glass layer override from the verified pack. Stained glass is already translucent."""
    check(offhand in ("glass", "pink_stained_glass"), "Unrecognized glass sample")
    if not shaders.shaders_enabled(renderer):
        return 1
    if offhand == "pink_stained_glass":
        return 2
    with ZipFile(base / "shaderpacks" / shaders.active_pack(renderer)) as pack:
        text = pack.read("shaders/block.properties").decode("utf-8-sig")
    # The pinned Complementary packs override clear glass. MakeUp keeps its vanilla layer.
    layers = re.sub(r"\\\r?\n", " ", text)
    names = re.findall(r"(?m)^[ \t]*layer\.translucent[ \t]*=[ \t]*([^#\r\n]*)", layers)
    translucent = any(block in ("glass", "minecraft:glass") for line in names for block in line.split())
    check(translucent == (renderer in ("prism", "unbound")), "Unexpected clear glass layer in shader pack")
    return 2 if translucent else 1


def inspect(jar, identity, negative):
    base = wrist.folder(identity)
    report = wrist.load(base / "wrist.json")
    renderer = report["renderer"]
    check(report["jar"] == jar.name and run.digest(jar) == report["sha256"]
          == run.digest(base / "mods" / jar.name), "Mismatched release")
    binary = base / ".mixin.out/class/net/minecraft/client/renderer/ItemInHandRenderer.class"
    check(binary.is_file() and binary.resolve() == binary, "Missing or linked Mixin export")
    code = subprocess.run([tool("javap"), "-c", "-p", str(binary)], capture_output=True,
                          encoding="utf-8", errors="replace", timeout=30, check=True).stdout
    body, = re.findall(r"void renderArmWithItem\([^\n]*\);\s+Code:(.*?)(?:\n\s*\n|\Z)", code, re.S)

    def offset(method):
        match, = re.findall(r"^\s*(\d+):\s+invoke\w+[^\n]*" + re.escape(method) + ":", body, re.M)
        return int(match)

    draw = offset("$absmod$bladeMotion")
    filtered = renderer != "plain"
    if filtered:
        gate = offset("$iris$skipTranslucentHands")
        if not negative:
            check(gate < draw, "Blade cancels the hand pass before Iris")
            segment = body.split("$iris$skipTranslucentHands:", 1)[1].split("$absmod$bladeMotion:", 1)[0]
            check(re.search(r"CallbackInfo\.isCancelled:.*?ifeq\s+\d+.*?\d+:\s+return", segment, re.S),
                  "Missing early Iris return")
    else:
        gate = None
        check("$iris$" not in body, "Unexpected Iris in plain run")
    log = run.read(base / "qa.log")
    if negative:
        check(shaders.shaders_enabled(renderer) and draw < gate and "WRIST_PASS " not in log
              and re.search(r"^WRIST_FAIL .*hand_events=2 .*draws=2 ", log, re.M),
              "Not the requested original double-draw failure")
        label = "WRIST_DUPLICATE_REPRODUCED"
    else:
        take = wrist.verify(base, jar, renderer, True)
        rows = wrist.rows(log.splitlines(), "HAND_PASS")
        offhand = take["setup"]["offhand"]
        required = hand_passes(base, renderer, offhand)
        check(len(rows) == len(wrist.SHOTS) and all(int(row["hand_events"]) == required for row in rows),
              "Glass did not exercise expected passes")
        print("WRIST_CHECKED_HANDS", identity, offhand, "per_shot", required, "samples", len(rows))
        label = "WRIST_PASS_ORDER_OK"
    print(label, identity, renderer, "iris", gate, "blade", draw, "class", run.digest(binary), flush=True)


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--jar", type=Path, required=True)
    parser.add_argument("take", nargs="+")
    parser.add_argument("--negative-control", action="store_true", help="Only for an archived double-draw failure")
    args = parser.parse_args()
    for take in args.take:
        inspect(args.jar, take, args.negative_control)
