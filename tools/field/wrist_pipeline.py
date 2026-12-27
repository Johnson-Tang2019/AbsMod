"""Check the transformed Minecraft hand renderer and its actual first-person submissions."""

import argparse
from pathlib import Path
import re
import subprocess

from blade_wrist import tool
import run
import shader_profile as shaders
import wrist_showcase as wrist
from verify import check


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
        wrist.verify(base, jar, renderer, True)
        rows = wrist.rows(log.splitlines(), "HAND_PASS")
        required = 2 if shaders.shaders_enabled(renderer) else 1
        check(all(int(row["hand_events"]) == required for row in rows), "Glass did not exercise expected passes")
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
